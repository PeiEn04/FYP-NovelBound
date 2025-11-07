package com.example.novelapp;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.novelapp.ui.BottomNavUtils;
import com.example.novelapp.ui.BottomNavUtils.Tab;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.List;

/**
 * DashboardUserActivity
 * - 展示当前用户的「书架 Library」
 * - 从 Firebase /Library/{uid} 读取用户收藏的书籍
 * - 显示布局使用 item_book（卡片样式）
 */
public class DashboardUserActivity extends AppCompatActivity {

    private RecyclerView booksRecyclerView;
    private final List<Book> bookList = new ArrayList<>();
    private BookAdapter bookAdapter;
    private FirebaseAuth firebaseAuth;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_dashboard_user);

        // 底部导航
        BottomNavUtils.bind(this, Tab.LIBRARY, () -> {
            if (booksRecyclerView != null) booksRecyclerView.smoothScrollToPosition(0);
        });

        booksRecyclerView = findViewById(R.id.booksRecyclerView);
        booksRecyclerView.setLayoutManager(new LinearLayoutManager(this));

        bookAdapter = new BookAdapter(this, bookList, R.layout.item_book);
        booksRecyclerView.setAdapter(bookAdapter);

        // 点击书本进入阅读页
        bookAdapter.setOnItemClickListener(book -> {
            if (book == null || book.getBookId() == null) return;

            Intent i = new Intent(DashboardUserActivity.this, BookReadingActivity.class);
            i.putExtra("bookId", book.getBookId());
            i.putExtra("bookTitle", book.getTitle());
            i.putExtra("bookDescription", book.getDescription());
            i.putExtra("authorUid", book.getAuthorUid());
            i.putExtra("coverUrl", book.getCoverUrl());

            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user != null) {
                i.putExtra("userId", user.getUid());
            } else {
                i.putExtra("skipLogin", true);
            }

            startActivity(i);
        });

        // 「+」按钮（作者添加书）
        ImageButton addBookBtn = findViewById(R.id.addBookBtn);
        addBookBtn.setOnClickListener(v -> {
            Intent intent = new Intent(DashboardUserActivity.this, AddBookActivity.class);
            boolean isSkipLogin = getIntent().getBooleanExtra("skipLogin", false);
            intent.putExtra("skipLogin", isSkipLogin);
            startActivityForResult(intent, 1001);
        });

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (view, insets) -> {
            Insets sys = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            view.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            return insets;
        });

        firebaseAuth = FirebaseAuth.getInstance();
        checkUser();
        loadLibraryBooksFromFirebase(); // ✅ 改为加载 Library
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK) {
            loadLibraryBooksFromFirebase();
        }
    }

    private void checkUser() {
        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
        boolean isSkipLogin = getIntent().getBooleanExtra("skipLogin", false);

        if (firebaseUser == null && !isSkipLogin) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
        }
    }

    /**
     * ✅ 从 Library/{uid} 读取收藏书单并拉取 Books 详情
     */
    private void loadLibraryBooksFromFirebase() {
        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
        boolean isSkipLogin = getIntent().getBooleanExtra("skipLogin", false);

        if (firebaseUser == null && !isSkipLogin) {
            bookList.clear();
            bookAdapter.notifyDataSetChanged();
            return;
        }

        if (firebaseUser == null && isSkipLogin) {
            bookList.clear();
            bookAdapter.notifyDataSetChanged();
            return;
        }

        String userId = firebaseUser.getUid();
        DatabaseReference libRef = FirebaseDatabase.getInstance()
                .getReference("Library")
                .child(userId);

        libRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(DataSnapshot libSnap) {
                bookList.clear();

                if (!libSnap.exists() || libSnap.getChildrenCount() == 0) {
                    bookAdapter.notifyDataSetChanged();
                    return;
                }

                final long total = libSnap.getChildrenCount();
                final int[] loaded = {0};

                for (DataSnapshot one : libSnap.getChildren()) {
                    String bookId = one.getKey();
                    if (bookId == null) {
                        loaded[0]++;
                        continue;
                    }

                    DatabaseReference bookRef = FirebaseDatabase.getInstance()
                            .getReference("Books")
                            .child(bookId);

                    bookRef.addListenerForSingleValueEvent(new ValueEventListener() {
                        @Override
                        public void onDataChange(DataSnapshot bookSnap) {
                            Book b = bookSnap.getValue(Book.class);
                            if (b != null) {
                                b.setBookId(bookId);
                                bookList.add(b);
                            }
                            loaded[0]++;
                            if (loaded[0] >= total) bookAdapter.notifyDataSetChanged();
                        }

                        @Override
                        public void onCancelled(DatabaseError error) {
                            loaded[0]++;
                            Log.e("DashboardUserActivity", "load book failed: " + error.getMessage());
                            if (loaded[0] >= total) bookAdapter.notifyDataSetChanged();
                        }
                    });
                }
            }

            @Override
            public void onCancelled(DatabaseError error) {
                Toast.makeText(DashboardUserActivity.this, "Failed to load library", Toast.LENGTH_SHORT).show();
                Log.e("DashboardUserActivity", "library error: " + error.getMessage());
                bookList.clear();
                bookAdapter.notifyDataSetChanged();
            }
        });
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        loadLibraryBooksFromFirebase();
    }
}
