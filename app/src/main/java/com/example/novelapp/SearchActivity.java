package com.example.novelapp;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * SearchActivity
 * - 顶部：搜索维度 + 文本框 + 搜索
 * - 历史：横向 chips，固定容器宽度，超出不再显示（等价于旧记录被顶掉）
 * - Others Are Reading：共读推荐；无读书记录时用 BookStats 热门兜底
 * - 列表 item 使用 item_book，作者名显示在 descriptionTextView
 */
public class SearchActivity extends AppCompatActivity {

    // ======== 外部参数 ========
    public static final String EXTRA_QUERY        = "extra_query";
    public static final String EXTRA_SEARCH_TYPE  = "extra_search_type";  // "title" / "author" / "keywords"
    public static final String EXTRA_MODE         = "extra_mode";         // "global" / "category"
    public static final String EXTRA_CATEGORY     = "extra_category";     // when mode=category

    // ======== 本地历史 ========
    private static final String SP_NAME = "search_prefs";
    private static final String KEY_HISTORY = "history_list"; // Set<String>，最新在前

    // ======== Firebase ========
    private final DatabaseReference usersRef = FirebaseDatabase.getInstance().getReference("Users");
    private final DatabaseReference booksRef = FirebaseDatabase.getInstance().getReference("Books");
    private final DatabaseReference statsRef = FirebaseDatabase.getInstance().getReference("BookStats");
    private final DatabaseReference interactionsRef = FirebaseDatabase.getInstance().getReference("UserInteractions");

    // ======== 视图 ========
    private ImageButton btnBack, btnClear, btnSearch, btnClearHistory;
    private TextView tvSearchType, btnAdvancedSearch, tvHistoryHeader, tvOthersHeader;
    private EditText etQuery;
    private LinearLayout historyContainer; // 横向
    private RecyclerView rvOthers;

    // ======== 状态 ========
    private String mode = "global";
    private String category = null;
    private String searchType = "title";

    // Others adapter & 缓存
    private OthersAdapter othersAdapter;
    private final Map<String, String> authorNameCache = new HashMap<>(); // authorUid -> name
    private final Map<String, Double> popularityScores = new HashMap<>(); // bid -> pop score

    // 与 HybridRecommender 对齐的“已读阈值”
    private static final long MIN_READ_MS = BookReadingActivity.MIN_VALID_READING_TIME_MS;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);

        bindViews();
        readExtrasAndPrefill();
        setupListeners();

        // 1) 历史：标题默认显示，渲染横向 chips（根据容器宽度裁剪）
        renderHistory();

        // 2) Others Are Reading：加载共读推荐（兜底热门）
        setupOthersList();
        loadOthersAreReading();
    }

    // 绑定控件
    private void bindViews() {
        btnBack = findViewById(R.id.btnBack);
        btnClear = findViewById(R.id.btnClear);
        btnSearch = findViewById(R.id.btnSearch);

        tvSearchType = findViewById(R.id.tvSearchType);
        etQuery = findViewById(R.id.etQuery);
        btnAdvancedSearch = findViewById(R.id.btnAdvancedSearch);

        tvHistoryHeader = findViewById(R.id.tvHistoryHeader);
        btnClearHistory = findViewById(R.id.btnClearHistory); // 需要在 XML 新增
        historyContainer = findViewById(R.id.historyContainer);
        tvOthersHeader = findViewById(R.id.tvOthersHeader);
        rvOthers = findViewById(R.id.rvOthers);
    }

    private void readExtrasAndPrefill() {
        Intent i = getIntent();
        if (i != null) {
            String q = i.getStringExtra(EXTRA_QUERY);
            String st = i.getStringExtra(EXTRA_SEARCH_TYPE);
            String m = i.getStringExtra(EXTRA_MODE);
            String cat = i.getStringExtra(EXTRA_CATEGORY);

            if (!TextUtils.isEmpty(q)) etQuery.setText(q);
            if (!TextUtils.isEmpty(st)) setSearchType(st);
            if (!TextUtils.isEmpty(m))  mode = m;
            if (!TextUtils.isEmpty(cat)) category = cat;
        }
        applySearchTypeUi();
        toggleClear(etQuery.getText());

        // 历史标题默认显示
        if (tvHistoryHeader != null) tvHistoryHeader.setVisibility(View.VISIBLE);
        if (btnClearHistory != null) btnClearHistory.setVisibility(View.VISIBLE);
    }

    private void setupListeners() {
        btnBack.setOnClickListener(v -> finish());

        tvSearchType.setOnClickListener(v -> showTypeMenu());

        btnClear.setOnClickListener(v -> etQuery.setText(""));

        btnSearch.setOnClickListener(v -> performSearchOrWarn());

        etQuery.setOnEditorActionListener((TextView v, int actionId, KeyEvent event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performSearchOrWarn();
                return true;
            }
            return false;
        });

        etQuery.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { toggleClear(s); }
            @Override public void afterTextChanged(Editable s) {}
        });

        if (btnClearHistory != null) {
            btnClearHistory.setOnClickListener(v -> {
                clearHistory();
                renderHistory();
            });
        }

        btnAdvancedSearch.setOnClickListener(v -> {
            Intent adv = new Intent(this, PreciseSearchActivity.class);
            adv.putExtra(EXTRA_MODE, mode);
            adv.putExtra(EXTRA_CATEGORY, category);
            startActivity(adv);
        });
    }

    private void setupOthersList() {
        rvOthers.setLayoutManager(new LinearLayoutManager(this, RecyclerView.VERTICAL, false));
        othersAdapter = new OthersAdapter(this, authorNameCache);
        rvOthers.setAdapter(othersAdapter);
        tvOthersHeader.setVisibility(View.VISIBLE);
        rvOthers.setVisibility(View.VISIBLE);
    }

    // =============== 搜索类型下拉 ===============
    private void showTypeMenu() {
        PopupMenu menu = new PopupMenu(this, tvSearchType);
        menu.getMenu().add(0, 1, 0, "Book Title");
        menu.getMenu().add(0, 2, 1, "Author Name");
        menu.getMenu().add(0, 3, 2, "Keywords");
        menu.setOnMenuItemClickListener(this::onTypeChosen);
        menu.show();
    }

    private boolean onTypeChosen(MenuItem item) {
        switch (item.getItemId()) {
            case 1: setSearchType("title");    break;
            case 2: setSearchType("author");   break;
            case 3: setSearchType("keywords"); break;
        }
        applySearchTypeUi();
        return true;
    }

    private void setSearchType(String type) {
        if (type == null) return;
        switch (type.toLowerCase()) {
            case "author":
            case "keywords":
            case "title":
                this.searchType = type.toLowerCase();
                break;
            default:
                this.searchType = "title";
        }
    }

    private void applySearchTypeUi() {
        switch (searchType) {
            case "author":
                tvSearchType.setText("Author Name");
                etQuery.setHint("Author Name");
                break;
            case "keywords":
                tvSearchType.setText("Keywords");
                etQuery.setHint("Keywords");
                break;
            default:
                tvSearchType.setText("Book Title");
                etQuery.setHint("Book Title");
        }
    }

    private void toggleClear(CharSequence s) {
        btnClear.setVisibility((s != null && s.length() > 0) ? View.VISIBLE : View.GONE);
    }

    // =============== 执行搜索 ===============
    private void performSearchOrWarn() {
        String q = etQuery.getText() == null ? "" : etQuery.getText().toString().trim();
        if (q.isEmpty()) {
            Toast.makeText(this, "Please enter a keyword", Toast.LENGTH_SHORT).show();
            return;
        }
        saveToHistory(q);
        openResultPage(q);
    }

    private void openResultPage(String q) {
        Intent intent = new Intent(this, SearchResultActivity.class);
        intent.putExtra(EXTRA_QUERY, q);
        intent.putExtra(EXTRA_SEARCH_TYPE, searchType);
        intent.putExtra(EXTRA_MODE, mode);
        if (!TextUtils.isEmpty(category)) intent.putExtra(EXTRA_CATEGORY, category);
        startActivity(intent);
    }

    // =============== 历史：横向 + 宽度裁剪 + 清空 ===============
    private void renderHistory() {
        List<String> list = getHistoryList();
        if (tvHistoryHeader != null) tvHistoryHeader.setVisibility(View.VISIBLE);
        if (btnClearHistory != null) btnClearHistory.setVisibility(View.VISIBLE);

        historyContainer.setOrientation(LinearLayout.HORIZONTAL);
        historyContainer.removeAllViews();

        if (list.isEmpty()) return;

        // 等容器测量完拿到宽度后再渲染并“裁剪”
        historyContainer.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                historyContainer.getViewTreeObserver().removeOnPreDrawListener(this);
                int containerWidth = historyContainer.getWidth();
                if (containerWidth <= 0) {
                    // 兜底：直接限制最多 6 个
                    renderHistoryWithCap(list, 6);
                } else {
                    renderHistoryFitWidth(list, containerWidth);
                }
                return true;
            }
        });
    }

    // 渲染：根据容器宽度裁剪（从最新开始，放不下就不再添加）
    private void renderHistoryFitWidth(List<String> list, int containerWidthPx) {
        int used = 0;
        int marginRight = dp(10);
        int padH = dp(12);
        int padV = dp(8);
        TextPaint paint = new TextPaint();
        paint.setTextSize(spToPx(13));

        for (String item : list) {
            int textWidth = (int) Math.ceil(paint.measureText(item));
            int chipWidth = textWidth + padH * 2;
            int addWidth = chipWidth + marginRight;
            if (used + addWidth > containerWidthPx) break;

            TextView chip = createChip(item);
            historyContainer.addView(chip);
            used += addWidth;

            chip.setOnClickListener(v -> {
                etQuery.setText(item);
                etQuery.setSelection(item.length());
                performSearchOrWarn();
            });
        }
    }

    // 渲染：简单 cap 数量
    private void renderHistoryWithCap(List<String> list, int cap) {
        int count = 0;
        for (String item : list) {
            if (count >= cap) break;
            TextView chip = createChip(item);
            chip.setOnClickListener(v -> {
                etQuery.setText(item);
                etQuery.setSelection(item.length());
                performSearchOrWarn();
            });
            historyContainer.addView(chip);
            count++;
        }
    }

    private TextView createChip(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(13f);
        tv.setTextColor(getColor(R.color.black));
        tv.setBackgroundResource(R.drawable.bg_orange_pill);
        int padH = dp(12), padV = dp(8);
        tv.setPadding(padH, padV, padH, padV);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.topMargin = dp(8);
        lp.rightMargin = dp(10);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void saveToHistory(String q) {
        if (TextUtils.isEmpty(q)) return;
        SharedPreferences sp = getSharedPreferences(SP_NAME, Context.MODE_PRIVATE);
        Set<String> set = sp.getStringSet(KEY_HISTORY, new LinkedHashSet<>());
        LinkedHashSet<String> newSet = new LinkedHashSet<>();
        newSet.add(q);
        if (set != null) {
            for (String s : set) {
                if (!s.equalsIgnoreCase(q)) newSet.add(s);
            }
        }
        sp.edit().putStringSet(KEY_HISTORY, newSet).apply();
        renderHistory();
    }

    private void clearHistory() {
        SharedPreferences sp = getSharedPreferences(SP_NAME, Context.MODE_PRIVATE);
        sp.edit().putStringSet(KEY_HISTORY, new LinkedHashSet<>()).apply();
    }

    private List<String> getHistoryList() {
        SharedPreferences sp = getSharedPreferences(SP_NAME, Context.MODE_PRIVATE);
        Set<String> set = sp.getStringSet(KEY_HISTORY, new LinkedHashSet<>());
        return new ArrayList<>(set);
    }

    private int dp(int v) {
        float d = getResources().getDisplayMetrics().density;
        return Math.round(v * d);
    }

    private float spToPx(float sp) {
        return sp * getResources().getDisplayMetrics().scaledDensity;
    }

    // =============== Others Are Reading ===============
    private void loadOthersAreReading() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            loadPopularFallback();
            return;
        }

        interactionsRef.child(uid).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot mySnap) {
                final Set<String> myRead = new HashSet<>();
                for (DataSnapshot bookSnap : mySnap.getChildren()) {
                    String bid = bookSnap.getKey();
                    if (bid == null) continue;
                    long dur = toLong(bookSnap.child("readingDuration").getValue());
                    if (dur >= MIN_READ_MS) myRead.add(bid);
                }

                if (myRead.isEmpty()) {
                    loadPopularFallback();
                    return;
                }

                // 统计：候选书 -> 分数（同好人数 + 阅读时长信号）
                final Map<String, Double> score = new HashMap<>();

                interactionsRef.addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot allSnap) {
                        for (DataSnapshot userSnap : allSnap.getChildren()) {
                            String other = userSnap.getKey();
                            if (other == null || other.equals(uid)) continue;

                            boolean hasOverlap = false;
                            Set<String> otherRead = new HashSet<>();

                            for (DataSnapshot ob : userSnap.getChildren()) {
                                String obid = ob.getKey();
                                if (obid == null) continue;
                                long dur = toLong(ob.child("readingDuration").getValue());
                                if (dur >= MIN_READ_MS) {
                                    otherRead.add(obid);
                                    if (!hasOverlap && myRead.contains(obid)) hasOverlap = true;
                                }
                            }

                            if (!hasOverlap) continue;

                            // 将对方读过而我没读过的加入候选，并打分
                            for (String cand : otherRead) {
                                if (myRead.contains(cand)) continue;
                                double prev = score.getOrDefault(cand, 0.0);
                                // +1（同好人数），再加上一个柔和的时长加成（用 tanh 安全压缩）
                                // 这里没有单个用户对某书的时长，无法逐条读取就简化为 +1；如果以后要细化，可读取 dur 再加权。
                                score.put(cand, prev + 1.0);
                            }
                        }

                        if (score.isEmpty()) { loadPopularFallback(); return; }

                        // 把候选 bookId 拉出 Book 实体，并按分数排序
                        booksRef.addListenerForSingleValueEvent(new ValueEventListener() {
                            @Override public void onDataChange(@NonNull DataSnapshot books) {
                                List<BookScore> list = new ArrayList<>();
                                for (Map.Entry<String, Double> e : score.entrySet()) {
                                    String bid = e.getKey();
                                    double sc = e.getValue();
                                    DataSnapshot bs = books.child(bid);
                                    if (!bs.exists()) continue;
                                    Book b = bs.getValue(Book.class);
                                    if (b == null) continue;
                                    b.setBookId(bid);
                                    list.add(new BookScore(b, sc));
                                }
                                // 按分数降序，如果分数相同，按创建时间降序
                                Collections.sort(list, (a, b) -> {
                                    int t = Double.compare(b.score, a.score);
                                    if (t != 0) return t;
                                    return Long.compare(b.book.getCreatedAt(), a.book.getCreatedAt());
                                });

                                // 取前 10
                                List<Book> top = new ArrayList<>();
                                for (int i = 0; i < Math.min(10, list.size()); i++) top.add(list.get(i).book);

                                othersAdapter.submit(top);
                            }

                            @Override public void onCancelled(@NonNull DatabaseError error) { /* no-op */ }
                        });
                    }

                    @Override public void onCancelled(@NonNull DatabaseError error) {
                        loadPopularFallback();
                    }
                });
            }

            @Override public void onCancelled(@NonNull DatabaseError error) {
                loadPopularFallback();
            }
        });
    }

    // 热门兜底：用 BookStats 的活跃度（与你 Hybrid 的思路一致）
    private void loadPopularFallback() {
        statsRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot stats) {
                // 先把活跃度算好
                for (DataSnapshot s : stats.getChildren()) {
                    String bid = s.getKey();
                    if (bid == null) continue;
                    long active = toLong(s.child("activeReadersCount").getValue());
                    long total = toLong(s.child("totalReadingTime").getValue());
                    double aNorm = Math.tanh(active / 1000.0);
                    double tNorm = Math.tanh(total  / 10000.0);
                    double pop   = 0.7 * aNorm + 0.3 * tNorm;
                    popularityScores.put(bid, pop);
                }

                booksRef.addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot books) {
                        List<Book> all = new ArrayList<>();
                        for (DataSnapshot b : books.getChildren()) {
                            Book bk = b.getValue(Book.class);
                            if (bk == null) continue;
                            bk.setBookId(b.getKey());
                            all.add(bk);
                        }
                        // 按活跃度降序
                        Collections.sort(all, new Comparator<Book>() {
                            @Override public int compare(Book o1, Book o2) {
                                double s2 = popularityScores.getOrDefault(o2.getBookId(), 0.0);
                                double s1 = popularityScores.getOrDefault(o1.getBookId(), 0.0);
                                int t = Double.compare(s2, s1);
                                if (t != 0) return t;
                                return Long.compare(o2.getCreatedAt(), o1.getCreatedAt());
                            }
                        });
                        // 取前 10
                        List<Book> top = all.subList(0, Math.min(10, all.size()));
                        othersAdapter.submit(top);
                    }
                    @Override public void onCancelled(@NonNull DatabaseError error) { /* no-op */ }
                });
            }
            @Override public void onCancelled(@NonNull DatabaseError error) { /* no-op */ }
        });
    }

    private static long toLong(Object v) {
        if (v == null) return 0L;
        if (v instanceof Number) return ((Number) v).longValue();
        try { return Long.parseLong(String.valueOf(v)); } catch (Exception e) { return 0L; }
    }

    // ======= Others 列表适配器：显示 Title + Author(可见) + Description =======
    private static class OthersAdapter extends RecyclerView.Adapter<OthersAdapter.VH> {

        private final Context ctx;
        private final List<Book> data = new ArrayList<>();
        private final Map<String, String> authorNameCache;
        private final DatabaseReference usersRef = FirebaseDatabase.getInstance().getReference("Users");

        OthersAdapter(Context c, Map<String,String> cache) {
            this.ctx = c;
            this.authorNameCache = cache;
        }

        void submit(List<Book> list) {
            data.clear();
            if (list != null) data.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull @Override public VH onCreateViewHolder(@NonNull android.view.ViewGroup parent, int viewType) {
            android.view.View v = android.view.LayoutInflater.from(ctx).inflate(R.layout.item_book, parent, false);
            return new VH(v);
        }

        @Override public void onBindViewHolder(@NonNull VH h, int position) {
            Book b = data.get(position);

            // 封面
            String coverUrl = b.getCoverUrl();
            if (!TextUtils.isEmpty(coverUrl)) new BookIntroFragment.LoadImageTask(h.cover, false).execute(coverUrl);
            else h.cover.setImageDrawable(null);

            // 标题
            h.title.setText(b.getTitle() == null ? "" : b.getTitle());

            // 作者：在本页需要显示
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
                        // 先临时占位，避免闪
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

            // 描述：显示简介
            h.desc.setText(b.getDescription() == null ? "" : b.getDescription());

            // 点击：进入阅读页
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

        @Override public int getItemCount() { return data.size(); }

        static class VH extends RecyclerView.ViewHolder {
            android.widget.ImageView cover;
            android.widget.TextView title;
            android.widget.TextView author; // 新增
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

    private static class BookScore {
        Book book;
        double score;
        BookScore(Book b, double s) { book = b; score = s; }
    }
}
