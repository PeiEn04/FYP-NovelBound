package com.example.novelapp;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.util.Log;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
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
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import android.view.View;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class ProfileActivity extends AppCompatActivity {

    private static final String TAG = "PROFILE_TAG";

    private FirebaseAuth firebaseAuth;

    private TextView emailTv, nameTv, memberDateTv, accountTypeTv;
    private ImageView profileTv;
    private ImageButton profileEditBtn;
    private ImageButton logoutBtn;

    private RecyclerView favoriteBooksRecyclerView;
    private final List<Book> myBooks = new ArrayList<>();
    private BookAdapter myBooksAdapter;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_profile);

        // 底栏：当前属于 “Me”
        BottomNavUtils.bind(this, Tab.ME, () -> {
            if (favoriteBooksRecyclerView != null) favoriteBooksRecyclerView.smoothScrollToPosition(0);
        });

        // 视图绑定
        emailTv = findViewById(R.id.emailTv);
        nameTv = findViewById(R.id.nameTv);
        memberDateTv = findViewById(R.id.memberDateTv);
        accountTypeTv = findViewById(R.id.accountTypeTv);
        profileTv = findViewById(R.id.profileTv);
        profileEditBtn = findViewById(R.id.profileEditBtn);
        logoutBtn = findViewById(R.id.logoutBtn); // ✅ 新增绑定

        favoriteBooksRecyclerView = findViewById(R.id.favoriteBooksRecyclerView);
        favoriteBooksRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        myBooksAdapter = new BookAdapter(this, myBooks, R.layout.item_book);
        myBooksAdapter.setOnItemClickListener(book -> {
            Intent i = new Intent(ProfileActivity.this, WritingPageActivity.class);
            i.putExtra("bookId", book.getBookId());
            i.putExtra("bookTitle", book.getTitle());
            i.putExtra("bookDescription", book.getDescription());
            i.putExtra("bookCoverUrl", book.getCoverUrl());
            i.putExtra("bookCategories", book.getCategory());
            startActivity(i);
        });

        favoriteBooksRecyclerView.setAdapter(myBooksAdapter);


        // Edge-to-edge 内边距
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // 初始化 Firebase Auth
        firebaseAuth = FirebaseAuth.getInstance();

        // 检查用户状态
        checkUserAuthentication();

        logoutBtn.setOnClickListener(v -> {
            firebaseAuth.signOut(); // 登出 Firebase 用户
            Toast.makeText(ProfileActivity.this, "Logged out successfully", Toast.LENGTH_SHORT).show();

            Intent intent = new Intent(ProfileActivity.this, SplashActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
            finish();
        });

        // 加载“我上传的书”
        if (firebaseAuth.getCurrentUser() != null) {
            loadMyUploadedBooks(firebaseAuth.getUid());
        }
    }

    private void loadMyUploadedBooks(String uid) {
        DatabaseReference booksRef = FirebaseDatabase.getInstance().getReference("Books");
        booksRef.orderByChild("authorUid").equalTo(uid)
                .addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot dataSnapshot) {
                        myBooks.clear();
                        for (DataSnapshot snap : dataSnapshot.getChildren()) {
                            Book b = snap.getValue(Book.class);
                            if (b != null) {
                                b.setBookId(snap.getKey());
                                myBooks.add(b);
                            }
                        }
                        myBooksAdapter.notifyDataSetChanged();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e(TAG, "loadMyUploadedBooks error: " + error.getMessage());
                        Toast.makeText(ProfileActivity.this, "Failed to load your books", Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void checkUserAuthentication() {
        if (firebaseAuth.getCurrentUser() == null) {
            profileEditBtn.setEnabled(false);
            profileEditBtn.setAlpha(0.5f);
            profileEditBtn.setOnClickListener(view ->
                    Toast.makeText(ProfileActivity.this, "You need to log in to edit your profile", Toast.LENGTH_SHORT).show()
            );
        } else {
            loadUserInfo();
            profileEditBtn.setOnClickListener(view ->
                    startActivity(new Intent(ProfileActivity.this, ProfileEditActivity.class))
            );
        }
    }

    private void loadUserInfo() {
        Log.d(TAG, "LoadUserInfo: Loading user info of user " + firebaseAuth.getUid());

        DatabaseReference reference = FirebaseDatabase.getInstance().getReference("Users");
        reference.child(firebaseAuth.getUid())
                .addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String email = String.valueOf(snapshot.child("email").getValue());
                        String name = String.valueOf(snapshot.child("name").getValue());
                        String profileImage = String.valueOf(snapshot.child("profileImage").getValue());
                        String timestamp = String.valueOf(snapshot.child("timestamp").getValue());
                        String userType = String.valueOf(snapshot.child("userType").getValue());

                        String formattedDate = "N/A";
                        try {
                            formattedDate = formatTimestamp(Long.parseLong(timestamp));
                        } catch (Exception ignored) {}

                        emailTv.setText(email);
                        nameTv.setText(name);
                        memberDateTv.setText(formattedDate);
                        accountTypeTv.setText(userType);

                        // 顶部横条里的邮箱
                        TextView toolbarEmail = findViewById(R.id.toolbarEmailTv);
                        if (toolbarEmail != null) {
                            toolbarEmail.setText(email);
                        }

                        if (profileImage != null && !profileImage.isEmpty()) {
                            new LoadImageTask(profileTv).execute(profileImage);
                        } else {
                            profileTv.setImageResource(R.drawable.ic_person_gray);
                        }
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        Log.e(TAG, "onCancelled: " + error.getMessage());
                    }
                });
    }

    public static String formatTimestamp(long timestamp) {
        Calendar cal = Calendar.getInstance(Locale.ENGLISH);
        cal.setTimeInMillis(timestamp);
        return DateFormat.format("dd/MM/yyyy", cal).toString();
    }

    private static class LoadImageTask extends AsyncTask<String, Void, Bitmap> {
        private final ImageView imageView;

        LoadImageTask(ImageView imageView) {
            this.imageView = imageView;
        }

        @Override
        protected Bitmap doInBackground(String... params) {
            String url = params[0];
            Bitmap bitmap = null;
            try {
                URL imageUrl = new URL(url);
                HttpURLConnection connection = (HttpURLConnection) imageUrl.openConnection();
                connection.setDoInput(true);
                connection.connect();
                InputStream input = connection.getInputStream();
                bitmap = BitmapFactory.decodeStream(input);
            } catch (Exception e) {
                Log.e(TAG, "Error loading image: " + e.getMessage());
            }
            return bitmap;
        }

        @Override
        protected void onPostExecute(Bitmap result) {
            if (result != null) {
                imageView.setImageBitmap(result);
            } else {
                imageView.setImageResource(R.drawable.ic_person_gray);
            }
        }
    }
}
