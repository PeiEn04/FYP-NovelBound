package com.example.novelapp;

import android.os.Bundle;
import android.text.TextUtils;
import android.graphics.Rect;
import android.view.View;
import android.widget.EditText;
import android.content.Intent;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.novelapp.ui.BottomNavUtils;
import com.example.novelapp.ui.BottomNavUtils.Tab;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.util.ArrayList;
import java.util.List;

/**
 * NovelReadingActivity
 * - displays recommended books using HybridRecommender
 * - clicking the (fake) search bar -> SearchActivity
 */
public class NovelReadingActivity extends AppCompatActivity {

    private static final String TAG = "NovelReadingActivity";

    private RecyclerView bookRecyclerView;
    private NovelAdapter novelAdapter;

    private final HybridRecommender recommender = new HybridRecommender();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_novel_reading);

        BottomNavUtils.bind(this, Tab.FEATURE, () -> {
            if (bookRecyclerView != null) bookRecyclerView.smoothScrollToPosition(0);
        });

        bookRecyclerView = findViewById(R.id.book_list);
        EditText searchBar = findViewById(R.id.search_bar);

        // —— 把搜索框当“入口按钮”用：不可编辑，点击跳转到 SearchActivity ——
        makeSearchBarReadOnly(searchBar);
        searchBar.setOnClickListener(v -> openSearchActivityFromHome(searchBar.getText()));

        bookRecyclerView.setLayoutManager(new GridLayoutManager(this, 2));
        novelAdapter = new NovelAdapter(this, new ArrayList<>());
        bookRecyclerView.setAdapter(novelAdapter);

        final int spacingInPixels = getResources().getDimensionPixelSize(R.dimen.recycler_view_spacing);
        bookRecyclerView.addItemDecoration(new RecyclerView.ItemDecoration() {
            @Override public void getItemOffsets(@NonNull Rect outRect, @NonNull View view,
                                                 @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
                int position = parent.getChildAdapterPosition(view);
                int column = position % 2;
                outRect.left  = (column == 0) ? spacingInPixels : spacingInPixels / 2;
                outRect.right = (column == 1) ? spacingInPixels : spacingInPixels / 2;
                if (position >= 2) outRect.top = spacingInPixels;
            }
        });

        String uid = getCurrentUid();
        if (uid != null) {
            loadRecommendations(uid);
        } else {
            // guest fallback
            recommender.getRecommendations(null, 20, new HybridRecommender.Callback() {
                @Override public void onSuccess(List<Book> recommended) {
                    runOnUiThread(() -> novelAdapter.updateBookList(recommended));
                }
                @Override public void onFailure(Exception e) { Log.w(TAG, "fallback failed", e); }
            });
        }
    }

    private void makeSearchBarReadOnly(EditText et) {
        et.setFocusable(false);
        et.setFocusableInTouchMode(false);
        et.setCursorVisible(false);
        et.setLongClickable(false);
        // 可选：et.setInputType(InputType.TYPE_NULL);
    }

    private void openSearchActivityFromHome(CharSequence currentText) {
        Intent intent = new Intent(this, SearchActivity.class);
        intent.putExtra(SearchActivity.EXTRA_MODE, "global");         // 全局搜索
        if (currentText != null && currentText.length() > 0) {
            intent.putExtra(SearchActivity.EXTRA_QUERY, currentText.toString());
        }
        intent.putExtra(SearchActivity.EXTRA_SEARCH_TYPE, "title");   // 默认以标题搜索
        startActivity(intent);
    }

    private void loadRecommendations(String uid) {
        recommender.getRecommendations(uid, 40, new HybridRecommender.Callback() {
            @Override public void onSuccess(List<Book> recommended) {
                runOnUiThread(() -> novelAdapter.updateBookList(recommended));
            }
            @Override public void onFailure(Exception e) { Log.e(TAG, "recommendation failed", e); }
        });
    }

    private String getCurrentUid() {
        if (FirebaseAuth.getInstance().getCurrentUser() == null) return null;
        return FirebaseAuth.getInstance().getCurrentUser().getUid();
    }

    /**
     * Called by Adapter when user clicks a book item.
     * Records click into UserInteractions/{uid}/{bookId}/lastClick (timestamp) and increments Books.clickCount (如果你后来加了此字段的话)
     */
    public void recordBookClick(String bookId) {
        String uid = getCurrentUid();
        if (uid == null || TextUtils.isEmpty(bookId)) return;

        DatabaseReference uiRef = FirebaseDatabase.getInstance()
                .getReference("UserInteractions").child(uid).child(bookId).child("lastClick");
        uiRef.setValue(System.currentTimeMillis());

        // 如果你没有 clickCount，就可以把下面这段注释掉
        DatabaseReference clickCountRef = FirebaseDatabase.getInstance()
                .getReference("Books").child(bookId).child("clickCount");
        clickCountRef.runTransaction(new com.google.firebase.database.Transaction.Handler() {
            @NonNull
            @Override public com.google.firebase.database.Transaction.Result doTransaction(
                    @NonNull com.google.firebase.database.MutableData currentData) {
                Long v = currentData.getValue(Long.class);
                if (v == null) currentData.setValue(1L);
                else currentData.setValue(v + 1L);
                return com.google.firebase.database.Transaction.success(currentData);
            }
            @Override public void onComplete(DatabaseError error, boolean committed, DataSnapshot currentData) { /* no-op */ }
        });
    }

    /**
     * Called by BookReadingActivity when a reading session ends (delta ms for that session).
     * It accumulates UserInteractions/{uid}/{bookId}/readingDuration and triggers BookStatsUpdater if threshold reached.
     */
    public void recordReadingSession(String bookId, long sessionMillis) {
        String uid = getCurrentUid();
        if (uid == null || TextUtils.isEmpty(bookId)) return;

        DatabaseReference durRef = FirebaseDatabase.getInstance()
                .getReference("UserInteractions").child(uid).child(bookId).child("readingDuration");
        durRef.runTransaction(new com.google.firebase.database.Transaction.Handler() {
            @NonNull
            @Override public com.google.firebase.database.Transaction.Result doTransaction(
                    @NonNull com.google.firebase.database.MutableData currentData) {
                Long prev = currentData.getValue(Long.class);
                if (prev == null) currentData.setValue(sessionMillis);
                else currentData.setValue(prev + sessionMillis);
                return com.google.firebase.database.Transaction.success(currentData);
            }
            @Override public void onComplete(DatabaseError error, boolean committed, DataSnapshot snapshot) {
                if (committed && snapshot != null && snapshot.getValue() != null) {
                    Long total = snapshot.getValue(Long.class);
                    if (total != null && total >= BookReadingActivity.MIN_VALID_READING_TIME_MS) {
                        BookStatsUpdater.markUserIfActive(bookId, uid, total, BookReadingActivity.MIN_VALID_READING_TIME_MS);
                    }
                }
            }
        });
    }
}
