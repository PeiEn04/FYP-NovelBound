package com.example.novelapp;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatButton;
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
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;

public class CategoryPageActivity extends AppCompatActivity {

    public static final String EXTRA_CATEGORY = "category";

    // 顶部与状态/排序按钮
    private ImageButton btnBack;
    private TextView searchEntry;

    private AppCompatButton btnStatusAll, btnStatusCompleted, btnStatusOngoing;
    private AppCompatButton btnSortOverall, btnSortNew, btnSortHigh, btnSortWord;

    // 列表与状态视图
    private RecyclerView recyclerView;
    private ProgressBar progressBar;
    private View emptyView;

    // 数据引用
    private final DatabaseReference booksRef =
            FirebaseDatabase.getInstance().getReference("Books");

    private final List<Book> allBooksInCategory = new ArrayList<>();
    private final List<Book> displayList = new ArrayList<>();
    private BookAdapter adapter;

    // 当前筛选/排序
    private String category = "Unknown";
    private String status = "All";
    private String sortBy = "Overall";

    // 其它
    private String userId;
    private final HybridRecommender hybrid = new HybridRecommender();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_category_page);

        // 读取分类名
        String c = getIntent().getStringExtra(EXTRA_CATEGORY);
        if (c != null && !c.trim().isEmpty()) category = c.trim();

        bindViews();
        bindButtons();

        // RecyclerView
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.addItemDecoration(BookAdapter.createSoftDivider(this, 0));
        adapter = new BookAdapter(this, displayList);
        adapter.setOnItemClickListener(book -> {
            Intent i = new Intent(this, BookReadingActivity.class);
            i.putExtra(BookReadingActivity.EXTRA_BOOK_ID, book.getBookId());
            i.putExtra(BookReadingActivity.EXTRA_BOOK_TITLE, book.getTitle());
            i.putExtra(BookReadingActivity.EXTRA_BOOK_DESC, book.getDescription());
            i.putExtra(BookReadingActivity.EXTRA_AUTHOR_UID, book.getAuthorUid());
            i.putExtra("bookCoverUrl", book.getCoverUrl());
            startActivity(i);
        });
        recyclerView.setAdapter(adapter);

        // 默认选中
        setStatusSelected(btnStatusAll);
        setSortSelected(btnSortOverall);

        userId = FirebaseAuth.getInstance().getUid();
        loadBooks();  // 首次加载
    }

    private void bindViews() {
        btnBack = findViewById(R.id.btnBack);
        searchEntry = findViewById(R.id.searchEntry);

        btnStatusAll = findViewById(R.id.btnStatusAll);
        btnStatusCompleted = findViewById(R.id.btnStatusCompleted);
        btnStatusOngoing = findViewById(R.id.btnStatusOngoing);

        btnSortOverall = findViewById(R.id.btnSortOverall);
        btnSortNew = findViewById(R.id.btnSortNew);
        btnSortHigh = findViewById(R.id.btnSortHigh);
        btnSortWord = findViewById(R.id.btnSortWord);

        recyclerView = findViewById(R.id.recyclerView);
        progressBar = findViewById(R.id.progressBar);
        emptyView = findViewById(R.id.emptyView);

        btnBack.setOnClickListener(v -> finish());

        // —— 把“假搜索框”作为入口：点击进入 SearchActivity（分类模式） ——
        searchEntry.setText(category);
        searchEntry.setOnClickListener(v -> openSearchActivityFromCategory());
    }

    private void openSearchActivityFromCategory() {
        Intent intent = new Intent(this, SearchActivity.class);
        intent.putExtra(SearchActivity.EXTRA_MODE, "category");   // 分类内搜索
        intent.putExtra(SearchActivity.EXTRA_CATEGORY, category); // 当前分类
        intent.putExtra(SearchActivity.EXTRA_SEARCH_TYPE, "title");
        startActivity(intent);
    }

    private void bindButtons() {
        View.OnClickListener statusClick = v -> {
            AppCompatButton b = (AppCompatButton) v;
            status = b.getText().toString(); // All / Completed / Ongoing
            setStatusSelected(b);
            applyFilterAndSort();
        };
        btnStatusAll.setOnClickListener(statusClick);
        btnStatusCompleted.setOnClickListener(statusClick);
        btnStatusOngoing.setOnClickListener(statusClick);

        View.OnClickListener sortClick = v -> {
            AppCompatButton b = (AppCompatButton) v;
            sortBy = b.getText().toString(); // Overall / New Book / High Rating / Word Count
            setSortSelected(b);
            applyFilterAndSort();
        };
        btnSortOverall.setOnClickListener(sortClick);
        btnSortNew.setOnClickListener(sortClick);
        btnSortHigh.setOnClickListener(sortClick);
        btnSortWord.setOnClickListener(sortClick);
    }

    // —— 单选样式（与 Reviews 页一致） ——
    private void setStatusSelected(AppCompatButton selected) {
        setBtnStyle(btnStatusAll,       R.drawable.filter_button_unselected);
        setBtnStyle(btnStatusCompleted, R.drawable.filter_button_unselected);
        setBtnStyle(btnStatusOngoing,   R.drawable.filter_button_unselected);
        setBtnStyle(selected,           R.drawable.filter_button_selected);
    }

    private void setSortSelected(AppCompatButton selected) {
        setBtnStyle(btnSortOverall, R.drawable.filter_button_unselected);
        setBtnStyle(btnSortNew,     R.drawable.filter_button_unselected);
        setBtnStyle(btnSortHigh,    R.drawable.filter_button_unselected);
        setBtnStyle(btnSortWord,    R.drawable.filter_button_unselected);
        setBtnStyle(selected,       R.drawable.filter_button_selected);
    }

    private void setBtnStyle(AppCompatButton btn, int bgRes) {
        btn.setBackgroundResource(bgRes);
        btn.setTextColor(getColor(R.color.black));
    }

    // ======================== 数据加载与排序 ========================

    /** 仅加载本分类书籍，并“通用解析” tags，保证能显示 */
    private void loadBooks() {
        progressBar.setVisibility(View.VISIBLE);
        emptyView.setVisibility(View.GONE);

        booksRef.orderByChild("category").equalTo(category)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        allBooksInCategory.clear();

                        for (DataSnapshot ds : snapshot.getChildren()) {
                            Book b = ds.getValue(Book.class);
                            if (b == null) b = new Book();
                            String id = ds.getKey();
                            if (id != null) b.setBookId(id);

                            // 兼容 tags
                            List<String> tags = extractTags(ds.child("tags"));
                            b.setTags(tags);

                            // completed 兼容
                            Boolean comp = safeBoolean(ds.child("completed").getValue());
                            if (comp != null) b.setCompleted(comp);

                            Long createdAt = safeLong(ds.child("createdAt").getValue());
                            if (createdAt != null) b.setCreatedAt(createdAt);

                            Long wc = safeLong(ds.child("wordCount").getValue());
                            if (wc != null) b.setWordCount(Math.max(0L, wc));

                            allBooksInCategory.add(b);
                        }

                        progressBar.setVisibility(View.GONE);
                        applyFilterAndSort();
                    }

                    @Override public void onCancelled(@NonNull DatabaseError error) {
                        progressBar.setVisibility(View.GONE);
                        Toast.makeText(CategoryPageActivity.this, error.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
    }

    /** 兼容 List/Map/String 的 tags */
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

        // 去重并最多保留 4 个（你的 UI 预期）
        LinkedHashSet<String> set = new LinkedHashSet<>(out);
        out = new ArrayList<>(set);
        if (out.size() > 4) out = out.subList(0, 4);
        return out;
    }

    private void applyFilterAndSort() {
        displayList.clear();

        for (Book b : allBooksInCategory) {
            boolean keep = true;
            if ("Completed".equalsIgnoreCase(status) && !b.isCompleted()) keep = false;
            if ("Ongoing".equalsIgnoreCase(status)   &&  b.isCompleted()) keep = false;
            if (keep) displayList.add(b);
        }

        if ("Overall".equalsIgnoreCase(sortBy)) {
            sortByOverallWithHybrid();
            return;
        }
        if ("High Rating".equalsIgnoreCase(sortBy)) {
            sortByRating();
            return;
        }

        Comparator<Book> cmp;
        switch (sortBy) {
            case "New Book":
                cmp = (a, b) -> {
                    int t = Long.compare(safeCreatedAt(b), safeCreatedAt(a));
                    return (t != 0) ? t : a.getTitle().compareToIgnoreCase(b.getTitle());
                };
                break;
            case "Word Count":
                cmp = (a, b) -> {
                    int t = Long.compare(b.getWordCount(), a.getWordCount());
                    return (t != 0) ? t : a.getTitle().compareToIgnoreCase(b.getTitle());
                };
                break;
            default:
                cmp = (a, b) -> 0;
        }
        Collections.sort(displayList, cmp);
        adapter.notifyDataSetChanged();
        emptyView.setVisibility(displayList.isEmpty() ? View.VISIBLE : View.GONE);
    }

    /** Overall：用 Hybrid 分数作为排序信号，在本分类集合中排序 */
    private void sortByOverallWithHybrid() {
        progressBar.setVisibility(View.VISIBLE);

        hybrid.getRecommendations(userId, 200, new HybridRecommender.Callback() {
            @Override public void onSuccess(List<Book> recommended) {
                HashMap<String, Double> scoreMap = new HashMap<>();
                double base = Math.max(1, recommended.size());
                for (int i = 0; i < recommended.size(); i++) {
                    Book b = recommended.get(i);
                    if (b.getBookId() == null) continue;
                    scoreMap.put(b.getBookId(), (base - i) / base); // 0..1
                }

                Collections.sort(displayList, (a, b) -> {
                    double sb = scoreMap.getOrDefault(b.getBookId(), 0.0);
                    double sa = scoreMap.getOrDefault(a.getBookId(), 0.0);
                    if (sb == sa) return Long.compare(safeCreatedAt(b), safeCreatedAt(a));
                    return Double.compare(sb, sa);
                });

                progressBar.setVisibility(View.GONE);
                adapter.notifyDataSetChanged();
                emptyView.setVisibility(displayList.isEmpty() ? View.VISIBLE : View.GONE);
            }

            @Override public void onFailure(Exception e) {
                // 失败兜底：按新书
                Collections.sort(displayList, (a, b) -> Long.compare(safeCreatedAt(b), safeCreatedAt(a)));
                progressBar.setVisibility(View.GONE);
                adapter.notifyDataSetChanged();
                emptyView.setVisibility(displayList.isEmpty() ? View.VISIBLE : View.GONE);
            }
        });
    }

    /** High Rating：从 BookReviews 动态计算平均分排序 */
    private void sortByRating() {
        progressBar.setVisibility(View.VISIBLE);

        DatabaseReference reviewsRef = FirebaseDatabase.getInstance().getReference("BookReviews");
        HashMap<String, Float> avgMap = new HashMap<>();
        List<Book> current = new ArrayList<>(displayList);

        if (current.isEmpty()) {
            progressBar.setVisibility(View.GONE);
            adapter.notifyDataSetChanged();
            emptyView.setVisibility(View.VISIBLE);
            return;
        }

        for (Book b : current) {
            String bid = b.getBookId();
            if (bid == null) {
                avgMap.put(null, 0f);
                continue;
            }

            reviewsRef.child(bid).addListenerForSingleValueEvent(new ValueEventListener() {
                @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                    float total = 0;
                    int count = 0;
                    for (DataSnapshot r : snapshot.getChildren()) {
                        Object val = r.child("rating").getValue();
                        if (val instanceof Number) {
                            total += ((Number) val).floatValue();
                            count++;
                        }
                    }
                    float avg = (count > 0) ? (total / count) : 0f;
                    avgMap.put(bid, avg);

                    // 等全部 book 的平均分返回后再统一排序刷新
                    if (avgMap.size() == current.size()) {
                        Collections.sort(displayList, (a, b) -> {
                            float rb = avgMap.getOrDefault(b.getBookId(), 0f);
                            float ra = avgMap.getOrDefault(a.getBookId(), 0f);
                            if (rb == ra) return Long.compare(safeCreatedAt(b), safeCreatedAt(a));
                            return Float.compare(rb, ra);
                        });
                        progressBar.setVisibility(View.GONE);
                        adapter.notifyDataSetChanged();
                        emptyView.setVisibility(displayList.isEmpty() ? View.VISIBLE : View.GONE);
                    }
                }
                @Override public void onCancelled(@NonNull DatabaseError error) {
                    progressBar.setVisibility(View.GONE);
                }
            });
        }
    }

    // ---------- 安全兜底 ----------
    private static Boolean safeBoolean(Object v) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        return null;
    }

    private static Long safeLong(Object v) {
        if (v instanceof Long) return (Long) v;
        if (v instanceof Integer) return ((Integer) v).longValue();
        if (v instanceof Double) return ((Double) v).longValue();
        if (v instanceof Number) return ((Number) v).longValue();
        return null;
    }

    private long safeCreatedAt(Book b) {
        long t = b.getCreatedAt();
        return (t == 0 ? 1L : t);
    }
}
