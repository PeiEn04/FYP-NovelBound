package com.example.novelapp;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.AdapterView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * SearchResultActivity
 * - 左侧搜索框（只读，点击回到 SearchActivity）
 * - 右侧灰字切换搜索维度（PopupMenu）
 * - 排序：默认 Most Popular（BookStats），也支持 Newest / Rating
 */
public class SearchResultActivity extends AppCompatActivity {

    // 与 SearchActivity 共用
    public static final String EXTRA_QUERY        = "extra_query";
    public static final String EXTRA_SEARCH_TYPE  = "extra_search_type";
    public static final String EXTRA_MODE         = "extra_mode";
    public static final String EXTRA_CATEGORY     = "extra_category";

    // Firebase
    private final DatabaseReference booksRef   = FirebaseDatabase.getInstance().getReference("Books");
    private final DatabaseReference reviewsRef = FirebaseDatabase.getInstance().getReference("BookReviews");
    private final DatabaseReference usersRef   = FirebaseDatabase.getInstance().getReference("Users");
    private final DatabaseReference statsRef   = FirebaseDatabase.getInstance().getReference("BookStats");

    // UI
    private ImageButton btnBack;
    private Spinner spinnerSort;
    private TextView tvKeyword;
    private TextView tvSearchType; // 右侧灰字
    private RecyclerView rvResults;
    private ProgressBar progressBar;
    private View emptyContainer;
    private TextView btnBackHome;
    private View searchBarReadonly;

    // 数据
    private final List<Book> allBooks = new ArrayList<>();
    private final List<Book> displayList = new ArrayList<>();

    // 状态
    private String query = "";
    private String searchType = "title"; // title/author/keywords
    private String mode = "global";      // global/category
    private String category = null;

    private ResultAdapter resultAdapter;

    // 缓存
    private final HashMap<String, String> authorNameCache = new HashMap<>();  // authorUid -> name
    private final HashMap<String, Double> popularityScores = new HashMap<>(); // bookId -> score

    // ==== Advanced Search facets (all multi-select; empty = All) ====
    private ArrayList<String> fPubTimes     = new ArrayList<>();
    private ArrayList<String> fLastUpdateds = new ArrayList<>();
    private ArrayList<String> fProgressSet  = new ArrayList<>();
    private ArrayList<String> fLengths      = new ArrayList<>();
    private ArrayList<String> fCategories   = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.search_result);

        bindViews();
        readExtrasAndPrefill();
        setupRecycler();
        setupTopBarInteractions();
        setDefaultSortMostPopular(); // 默认选 Most Popular
        loadBooksOnce();
    }

    private void bindViews() {
        btnBack = findViewById(R.id.btnBack);
        spinnerSort = findViewById(R.id.spinnerSort);

        tvKeyword = findViewById(R.id.tvKeyword);
        tvSearchType = findViewById(R.id.tvSearchType);
        searchBarReadonly = findViewById(R.id.searchBarReadonly);

        rvResults = findViewById(R.id.rvResults);
        progressBar = findViewById(R.id.progressBar);
        emptyContainer = findViewById(R.id.emptyContainer);
        btnBackHome = findViewById(R.id.btnBackHome);
    }

    private void readExtrasAndPrefill() {
        Intent i = getIntent();
        if (i != null) {
            String q = i.getStringExtra(EXTRA_QUERY);
            String st = i.getStringExtra(EXTRA_SEARCH_TYPE);
            String m  = i.getStringExtra(EXTRA_MODE);
            String c  = i.getStringExtra(EXTRA_CATEGORY);

            if (!TextUtils.isEmpty(q)) query = q.trim();
            if (!TextUtils.isEmpty(st)) searchType = normalizeType(st);
            if (!TextUtils.isEmpty(m))  mode = m;
            if (!TextUtils.isEmpty(c))  category = c;
        }
        tvKeyword.setText(TextUtils.isEmpty(query) ? "Search keyword" : query);
        applySearchTypeText();

        ArrayList<String> t;
        t = getIntent().getStringArrayListExtra(PreciseSearchActivity.EXTRA_PUB_TIMES);
        if (t != null) fPubTimes = t;
        t = getIntent().getStringArrayListExtra(PreciseSearchActivity.EXTRA_LAST_UPDATEDS);
        if (t != null) fLastUpdateds = t;
        t = getIntent().getStringArrayListExtra(PreciseSearchActivity.EXTRA_PROGRESS_SET);
        if (t != null) fProgressSet = t;
        t = getIntent().getStringArrayListExtra(PreciseSearchActivity.EXTRA_LENGTHS);
        if (t != null) fLengths = t;
        t = getIntent().getStringArrayListExtra(PreciseSearchActivity.EXTRA_CATEGORIES);
        if (t != null) fCategories = t;
    }

    private String normalizeType(String t) {
        if (t == null) return "title";
        switch (t.toLowerCase()) {
            case "author": return "author";
            case "keywords": return "keywords";
            default: return "title";
        }
    }

    private void setupRecycler() {
        rvResults.setLayoutManager(new LinearLayoutManager(this));
        rvResults.addItemDecoration(BookAdapter.createSoftDivider(this, 0));
        resultAdapter = new ResultAdapter(this, displayList);
        rvResults.setAdapter(resultAdapter);
    }

    private void setupTopBarInteractions() {
        btnBack.setOnClickListener(v -> finish());

        // 左侧搜索框：回到 SearchActivity 编辑
        View.OnClickListener goEdit = v -> {
            Intent backToSearch = new Intent(this, SearchActivity.class);
            backToSearch.putExtra(EXTRA_QUERY, query);
            backToSearch.putExtra(EXTRA_SEARCH_TYPE, searchType);
            backToSearch.putExtra(EXTRA_MODE, mode);
            backToSearch.putExtra(EXTRA_CATEGORY, category);
            startActivity(backToSearch);
        };
        searchBarReadonly.setOnClickListener(goEdit);
        tvKeyword.setOnClickListener(goEdit);

        // 右侧灰字：切换搜索维度
        tvSearchType.setOnClickListener(v -> showTypeMenu());

        // 排序切换
        spinnerSort.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                applySortOnly();
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        // 空态返回主页（跳 NovelReadingActivity）
        btnBackHome.setOnClickListener(v -> {
            Intent home = new Intent(this, NovelReadingActivity.class);
            home.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(home);
            finish();
        });
    }

    private void setDefaultSortMostPopular() {
        spinnerSort.post(() -> {
            if (spinnerSort.getAdapter() != null && spinnerSort.getAdapter().getCount() >= 2) {
                spinnerSort.setSelection(1, false); // index=1 -> Most Popular
            }
        });
    }

    // ================ 数据加载 ================
    private void loadBooksOnce() {
        showLoading(true);
        booksRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                allBooks.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    Book b = ds.getValue(Book.class);
                    if (b == null) b = new Book();
                    b.setBookId(ds.getKey());

                    if (b.getTitle() == null) b.setTitle("");

                    Long createdAt = toLongObj(ds.child("createdAt").getValue());
                    if (createdAt != null) b.setCreatedAt(createdAt);

                    Boolean comp = toBoolean(ds.child("completed").getValue());
                    if (comp != null) b.setCompleted(comp);

                    Object catRaw = ds.child("category").getValue();
                    if (catRaw != null && b.getCategory() == null) b.setCategory(String.valueOf(catRaw));

                    b.setTags(extractTags(ds.child("tags")));

                    allBooks.add(b);
                }
                showLoading(false);
                applyFilterThenSort();
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {
                showLoading(false);
                Toast.makeText(SearchResultActivity.this, error.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private List<String> extractTags(DataSnapshot tagsSnap) {
        List<String> out = new ArrayList<>();
        if (tagsSnap == null || !tagsSnap.exists()) return out;
        Object raw = tagsSnap.getValue();
        if (raw instanceof List) {
            for (Object o : (List<?>) raw) if (o != null) out.add(String.valueOf(o).trim());
        } else if (raw instanceof java.util.Map) {
            java.util.Map<?,?> map = (java.util.Map<?,?>) raw;
            for (java.util.Map.Entry<?,?> e : map.entrySet()) {
                Object v = e.getValue();
                if (v != null) out.add(String.valueOf(v).trim());
            }
        } else {
            String s = String.valueOf(raw).trim();
            if (!s.isEmpty()) out.add(s);
        }
        LinkedHashSet<String> set = new LinkedHashSet<>(out);
        out = new ArrayList<>(set);
        if (out.size() > 6) out = out.subList(0, 6);
        return out;
    }

    // ================ 维度切换（右侧灰字）================
    private void showTypeMenu() {
        PopupMenu menu = new PopupMenu(this, tvSearchType);
        menu.getMenu().add(0, 1, 0, "Book Title");
        menu.getMenu().add(0, 2, 1, "Author Name");
        menu.getMenu().add(0, 3, 2, "Keywords");
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 1: searchType = "title";    break;
                case 2: searchType = "author";   break;
                case 3: searchType = "keywords"; break;
            }
            applySearchTypeText();
            applyFilterThenSort(); // 维度变更后重查
            return true;
        });
        menu.show();
    }

    private void applySearchTypeText() {
        switch (searchType) {
            case "author":   tvSearchType.setText("Author Name"); break;
            case "keywords": tvSearchType.setText("Keywords");    break;
            default:         tvSearchType.setText("Book Title");
        }
    }

    // ================ 过滤 & 排序 ================
    private void applyFilterThenSort() {
        displayList.clear();
        String q = query == null ? "" : query.toLowerCase();

        for (Book b : allBooks) {
            if ("category".equalsIgnoreCase(mode) && category != null) {
                String c = b.getCategory() == null ? "" : b.getCategory();
                if (!category.equalsIgnoreCase(c)) continue;
            }
            if (matchesQuery(b, q) && matchesFacets(b)) displayList.add(b);
        }

        // 若过滤完就是空，立刻刷新空态并返回
        if (displayList.isEmpty()) {
            resultAdapter.notifyDataSetChanged();
            refreshStateViews();
            return;
        }

        applySortOnly();
        refreshStateViews();
    }

    private boolean matchesQuery(Book b, String qLower) {
        if (TextUtils.isEmpty(qLower)) return true;

        switch (searchType) {
            case "author":
                String uid = b.getAuthorUid();
                if (TextUtils.isEmpty(uid)) return false;
                String cached = authorNameCache.get(uid);
                if (cached != null) return cached.toLowerCase().contains(qLower);

                // 异步拉作者名，回填后刷新
                usersRef.child(uid).child("name").get().addOnCompleteListener(task -> {
                    if (task.isSuccessful()) {
                        DataSnapshot snap = task.getResult();
                        String name = snap != null ? String.valueOf(snap.getValue()) : null;
                        if (!TextUtils.isEmpty(name)) authorNameCache.put(uid, name);
                        applyFilterThenSort();
                    }
                });
                return false;

            case "keywords":
                if (b.getTags() != null)
                    for (String t : b.getTags())
                        if (t != null && t.toLowerCase().contains(qLower)) return true;
                String desc = b.getDescription() == null ? "" : b.getDescription();
                if (!TextUtils.isEmpty(desc) && desc.toLowerCase().contains(qLower)) return true;
                return (b.getTitle() != null && b.getTitle().toLowerCase().contains(qLower));

            default: // title
                return (b.getTitle() != null && b.getTitle().toLowerCase().contains(qLower));
        }
    }

    private void applySortOnly() {
        String sel = String.valueOf(spinnerSort.getSelectedItem()); // Newest / Most Popular / Rating

        if ("Most Popular".equalsIgnoreCase(sel)) {
            sortByPopularityAsync();
            return;
        }
        if ("Rating".equalsIgnoreCase(sel)) {
            sortByRatingAsync();
            return;
        }

        // Newest
        Collections.sort(displayList, (a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
        resultAdapter.notifyDataSetChanged();
        refreshStateViews();
    }

    // BookStats-based popularity
    private void sortByPopularityAsync() {
        if (displayList.isEmpty()) {
            resultAdapter.notifyDataSetChanged();
            refreshStateViews();
            return;
        }

        boolean needFetch = false;
        for (Book b : displayList) {
            String id = b.getBookId();
            if (id != null && !popularityScores.containsKey(id)) { needFetch = true; break; }
        }

        if (!needFetch) {
            Collections.sort(displayList, (a, b) -> {
                double sb = popularityScores.getOrDefault(b.getBookId(), 0.0);
                double sa = popularityScores.getOrDefault(a.getBookId(), 0.0);
                int t = Double.compare(sb, sa);
                if (t != 0) return t;
                return Long.compare(b.getCreatedAt(), a.getCreatedAt());
            });
            resultAdapter.notifyDataSetChanged();
            refreshStateViews();
            return;
        }

        showLoading(true);
        statsRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot statsSnap) {
                for (Book b : displayList) {
                    String bid = b.getBookId();
                    if (bid == null) continue;

                    DataSnapshot s = statsSnap.child(bid);
                    long activeReaders = toLong(s.child("activeReadersCount").getValue());
                    long totalReading  = toLong(s.child("totalReadingTime").getValue());

                    double aNorm = Math.tanh(activeReaders / 1000.0);
                    double tNorm = Math.tanh(totalReading  / 10000.0);
                    double pop   = 0.7 * aNorm + 0.3 * tNorm;

                    popularityScores.put(bid, pop);
                }

                Collections.sort(displayList, (a, b) -> {
                    double sb = popularityScores.getOrDefault(b.getBookId(), 0.0);
                    double sa = popularityScores.getOrDefault(a.getBookId(), 0.0);
                    int t = Double.compare(sb, sa);
                    if (t != 0) return t;
                    return Long.compare(b.getCreatedAt(), a.getCreatedAt());
                });

                showLoading(false);
                resultAdapter.notifyDataSetChanged();
                refreshStateViews();
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {
                showLoading(false);
                // 兜底：Newest
                Collections.sort(displayList, (a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
                resultAdapter.notifyDataSetChanged();
                refreshStateViews();
            }
        });
    }

    private void sortByRatingAsync() {
        if (displayList.isEmpty()) {
            resultAdapter.notifyDataSetChanged();
            refreshStateViews();
            return;
        }
        showLoading(true);

        final HashMap<String, Float> avgMap = new HashMap<>();
        final List<Book> snap = new ArrayList<>(displayList);

        for (Book b : snap) {
            String bid = b.getBookId();
            if (bid == null) { avgMap.put(null, 0f); checkAndApplyRatingSort(avgMap, snap.size()); continue; }

            reviewsRef.child(bid).addListenerForSingleValueEvent(new ValueEventListener() {
                @Override public void onDataChange(@NonNull DataSnapshot s) {
                    float total = 0; int count = 0;
                    for (DataSnapshot r : s.getChildren()) {
                        Object val = r.child("rating").getValue();
                        if (val instanceof Number) { total += ((Number) val).floatValue(); count++; }
                    }
                    avgMap.put(bid, count > 0 ? total / count : 0f);
                    checkAndApplyRatingSort(avgMap, snap.size());
                }
                @Override public void onCancelled(@NonNull DatabaseError error) {
                    avgMap.put(bid, 0f);
                    checkAndApplyRatingSort(avgMap, snap.size());
                }
            });
        }
    }

    private void checkAndApplyRatingSort(HashMap<String, Float> avgMap, int total) {
        if (avgMap.size() < total) return;
        Collections.sort(displayList, (a, b) -> {
            float rb = avgMap.getOrDefault(b.getBookId(), 0f);
            float ra = avgMap.getOrDefault(a.getBookId(), 0f);
            if (rb == ra) return Long.compare(b.getCreatedAt(), a.getCreatedAt());
            return Float.compare(rb, ra);
        });
        showLoading(false);
        resultAdapter.notifyDataSetChanged();
        refreshStateViews();
    }

    // ================ UI 状态 ================
    private void refreshStateViews() {
        boolean empty = displayList.isEmpty();
        rvResults.setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyContainer.setVisibility(empty ? View.VISIBLE : View.GONE);
        TextView tvCount = findViewById(R.id.tvResultCount);
        if (tvCount != null) tvCount.setText(displayList.size() + " results");
    }

    private void showLoading(boolean show) {
        progressBar.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    // ================ 工具 ================
    private static Boolean toBoolean(Object v) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        return null;
    }

    private static Long toLongObj(Object v) {
        if (v == null) return null;
        if (v instanceof Number) return ((Number) v).longValue();
        try { return Long.parseLong(String.valueOf(v)); } catch (Exception e) { return null; }
    }

    private static long toLong(Object v) {
        Long l = toLongObj(v);
        return l == null ? 0L : l;
    }

    // ======= SearchResult 专用适配器：Title + Author(可见) + Description =======
    private static class ResultAdapter extends RecyclerView.Adapter<ResultAdapter.VH> {

        private final Context ctx;
        private final List<Book> data;
        private final DatabaseReference usersRef = FirebaseDatabase.getInstance().getReference("Users");
        private final HashMap<String, String> authorNameCache = new HashMap<>();

        ResultAdapter(Context c, List<Book> bindList) {
            this.ctx = c;
            this.data = bindList;
        }

        @NonNull @Override public VH onCreateViewHolder(@NonNull android.view.ViewGroup parent, int viewType) {
            android.view.View v = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_book, parent, false);
            return new VH(v);
        }

        @Override public void onBindViewHolder(@NonNull VH h, int position) {
            Book b = data.get(position);
            if (b == null) return;

            // 封面（可以用你已有的 LoadImageTask，或 Glide）
            String coverUrl = b.getCoverUrl();
            if (!TextUtils.isEmpty(coverUrl)) new BookIntroFragment.LoadImageTask(h.cover, false).execute(coverUrl);
            else h.cover.setImageDrawable(null);

            // 标题
            h.title.setText(b.getTitle() == null ? "" : b.getTitle());

            // 作者（本页需要显示）
            if (h.author != null) {
                h.author.setVisibility(View.VISIBLE);
                String uid = b.getAuthorUid();
                if (TextUtils.isEmpty(uid)) {
                    h.author.setText("");
                } else {
                    String cached = authorNameCache.get(uid);
                    if (!TextUtils.isEmpty(cached)) {
                        h.author.setText(cached);
                    } else {
                        h.author.setText("Author");
                        usersRef.child(uid).child("name").get().addOnCompleteListener(task -> {
                            if (task.isSuccessful() && task.getResult() != null) {
                                String name = String.valueOf(task.getResult().getValue());
                                if (!TextUtils.isEmpty(name)) {
                                    authorNameCache.put(uid, name);
                                    h.author.setText(name);
                                }
                            }
                        });
                    }
                }
            }

            // 简介
            h.desc.setText(b.getDescription() == null ? "" : b.getDescription());

            // 点击
            h.itemView.setOnClickListener(v -> {
                Intent in = new Intent(ctx, BookReadingActivity.class);
                in.putExtra(BookReadingActivity.EXTRA_BOOK_ID, b.getBookId());
                in.putExtra(BookReadingActivity.EXTRA_BOOK_TITLE, b.getTitle());
                in.putExtra(BookReadingActivity.EXTRA_BOOK_DESC, b.getDescription());
                in.putExtra(BookReadingActivity.EXTRA_AUTHOR_UID, b.getAuthorUid());
                in.putExtra(BookReadingActivity.EXTRA_COVER_URL, b.getCoverUrl());
                ctx.startActivity(in);
            });
        }

        @Override public int getItemCount() { return data == null ? 0 : data.size(); }

        static class VH extends RecyclerView.ViewHolder {
            android.widget.ImageView cover;
            android.widget.TextView title;
            android.widget.TextView author;  // 新增
            android.widget.TextView desc;
            android.widget.CheckBox box;
            VH(@NonNull View itemView) {
                super(itemView);
                cover  = itemView.findViewById(R.id.coverImageView);
                title  = itemView.findViewById(R.id.titleTextView);
                author = itemView.findViewById(R.id.authorTextView);        // 可能为 null（如果老布局）
                desc   = itemView.findViewById(R.id.descriptionTextView);
                box    = itemView.findViewById(R.id.bookCheckBox);
                if (box != null) box.setVisibility(View.GONE);
            }
        }
    }

    // =============== Facet AND 组合过滤 ===============
    private boolean matchesFacets(Book b) {
        return matchPublicationTime(b)
                && matchLastUpdated(b)
                && matchProgress(b)
                && matchLength(b)
                && matchCategory(b);
    }

    private boolean matchPublicationTime(Book b) {
        if (fPubTimes == null || fPubTimes.isEmpty()) return true; // All
        long created = b.getCreatedAt(); // 你在 loadBooksOnce() 里已写入 createdAt
        long now = System.currentTimeMillis();

        for (String opt : fPubTimes) {
            if (opt == null) continue;
            String s = opt.trim().toLowerCase();

            // 相对时间窗
            if (s.contains("last 7"))     { if (created >= now - days(7))  return true; }
            else if (s.contains("last 2")){ if (created >= now - months(2))return true; }
            else if (s.contains("last 6")){ if (created >= now - months(6))return true; }
            else if (s.contains("last 1 year") || s.contains("last 1year") || s.contains("last one year")) {
                if (created >= now - days(365)) return true;
            }
            // 绝对年份
            else if (s.contains("2025")) { if (yearOf(created) == 2025) return true; }
            else if (s.contains("2024")) { if (yearOf(created) == 2024) return true; }
        }
        return false; // 分区内 OR，没有命中则不通过
    }

    private boolean matchLastUpdated(Book b) {
        if (fLastUpdateds == null || fLastUpdateds.isEmpty()) return true; // All
        long updated = safeUpdatedAt(b);
        long now = System.currentTimeMillis();

        for (String opt : fLastUpdateds) {
            if (opt == null) continue;
            String s = opt.trim().toLowerCase();
            if (s.contains("within 3"))       { if (updated >= now - days(3))   return true; }
            else if (s.contains("within 1 week") || s.contains("within one week")) { if (updated >= now - days(7))   return true; }
            else if (s.contains("within 1 month") || s.contains("within one month")){ if (updated >= now - days(30))  return true; }
            else if (s.contains("within 3 months")) { if (updated >= now - days(90))  return true; }
        }
        return false;
    }

    private boolean matchProgress(Book b) {
        if (fProgressSet == null || fProgressSet.isEmpty()) return true; // All
        boolean isCompleted = b.isCompleted();
        // 分区内 OR
        for (String p : fProgressSet) {
            if (p == null) continue;
            String s = p.trim().toLowerCase();
            if (s.contains("ongoing") && !isCompleted) return true;
            if (s.contains("completed") &&  isCompleted) return true;
        }
        return false;
    }

    private boolean matchLength(Book b) {
        if (fLengths == null || fLengths.isEmpty()) return true; // All
        long wc = safeWordCount(b); // 若没有字数字段，返回 -1 表示不可判断 -> 放行
        if (wc < 0) return true;

        for (String L : fLengths) {
            if (L == null) continue;
            String s = L.toLowerCase();
            if (s.contains("below"))   { if (wc < 10000)         return true; }
            else if (s.contains("10k") && s.contains("300k")) { if (wc >= 10000 && wc <= 300000) return true; }
            else if (s.contains("above"))   { if (wc > 300000)       return true; }
        }
        return false;
    }

    private boolean matchCategory(Book b) {
        if (fCategories == null || fCategories.isEmpty()) return true; // All
        String bookCat = b.getCategory() == null ? "" : b.getCategory();
        for (String c : fCategories) {
            if (c != null && bookCat.equalsIgnoreCase(c.trim())) return true;
        }
        return false;
    }

    // ---- 时间工具 ----
    private static long days(int d)   { return d * 24L * 60L * 60L * 1000L; }
    private static long months(int m) { return (long) m * 30L * 24L * 60L * 60L * 1000L; } // 简化按30天
    private static int yearOf(long millis) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(millis);
        return cal.get(java.util.Calendar.YEAR);
    }

    // ---- 字段兜底：updatedAt / wordCount 可能不存在 ----
    private long safeUpdatedAt(Book b) {
        try {
            // 若你的 Book 有 getUpdatedAt() 就优先用它
            java.lang.reflect.Method m = b.getClass().getMethod("getUpdatedAt");
            Object v = m.invoke(b);
            if (v instanceof Number) return ((Number) v).longValue();
        } catch (Exception ignore) {}
        // 兜底：用 createdAt
        return b.getCreatedAt();
    }

    private long safeWordCount(Book b) {
        try {
            java.lang.reflect.Method m = b.getClass().getMethod("getWordCount");
            Object v = m.invoke(b);
            if (v instanceof Number) return ((Number) v).longValue();
        } catch (Exception ignore) {}
        // 若没有字数字段，返回 -1 表示“不限制”
        return -1L;
    }


}
