package com.example.novelapp;

import android.graphics.*;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.AppCompatButton;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.*;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;

public class ReviewsActivity extends AppCompatActivity {

    private RecyclerView recyclerView;
    private ReviewsAdapter adapter;
    private final List<Review> reviewList = new ArrayList<>();
    private RatingBar ratingBar;
    private TextView avgScoreText, totalRatingsText;

    private AppCompatButton filterAll, filterLatest, filterMostLiked;
    private String bookId, currentUserId, currentUserName = "Anonymous";
    private String currentUserAvatarUrl = null;
    private DatabaseReference reviewsRef;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_review);

        recyclerView = findViewById(R.id.commentsRecyclerView);
        ratingBar = findViewById(R.id.ratingBar);
        avgScoreText = findViewById(R.id.avgScoreText);
        totalRatingsText = findViewById(R.id.totalRatingsText);
        filterAll = findViewById(R.id.filterAll);
        filterLatest = findViewById(R.id.filterLatest);
        filterMostLiked = findViewById(R.id.filterMostLiked);

        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        bookId = getIntent().getStringExtra("bookId");
        currentUserId = FirebaseAuth.getInstance().getUid();

        adapter = new ReviewsAdapter(this, reviewList, bookId);
        recyclerView.setAdapter(adapter);

        reviewsRef = FirebaseDatabase.getInstance().getReference("BookReviews").child(bookId);

        // 🔹 获取当前用户信息（名字 + 头像）
        DatabaseReference userRef = FirebaseDatabase.getInstance().getReference("Users").child(currentUserId);
        userRef.child("name").get().addOnSuccessListener(snap -> {
            if (snap.exists()) currentUserName = String.valueOf(snap.getValue());
        });
        userRef.child("profileImage").get().addOnSuccessListener(snap -> {
            if (snap.exists()) currentUserAvatarUrl = String.valueOf(snap.getValue());
        });

        // 默认加载 “All”
        loadReviews("all");
        updateFilterButtons("all");

        // 🔹 星星点击：先检查是否已评论
        ratingBar.setOnRatingBarChangeListener((bar, rating, fromUser) -> {
            if (fromUser) checkIfUserHasReviewed(rating);
        });

        // 🔹 三个筛选按钮
        filterAll.setOnClickListener(v -> {
            loadReviews("all");
            updateFilterButtons("all");
        });

        filterLatest.setOnClickListener(v -> {
            loadReviews("latest");
            updateFilterButtons("latest");
        });

        filterMostLiked.setOnClickListener(v -> {
            loadReviews("mostLiked");
            updateFilterButtons("mostLiked");
        });
    }

    /** 更新按钮选中状态 */
    private void updateFilterButtons(String selected) {
        filterAll.setBackgroundResource(selected.equals("all") ? R.drawable.filter_button_selected : R.drawable.filter_button_unselected);
        filterLatest.setBackgroundResource(selected.equals("latest") ? R.drawable.filter_button_selected : R.drawable.filter_button_unselected);
        filterMostLiked.setBackgroundResource(selected.equals("mostLiked") ? R.drawable.filter_button_selected : R.drawable.filter_button_unselected);
    }

    /** 加载评论 + 排序 */
    private void loadReviews(String filter) {
        reviewsRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                reviewList.clear();
                float total = 0;
                int count = 0;

                for (DataSnapshot snap : snapshot.getChildren()) {
                    Review r = snap.getValue(Review.class);
                    if (r != null) {
                        reviewList.add(r);
                        total += r.getRating();
                        count++;
                    }
                }

                // 排序逻辑
                switch (filter) {
                    case "latest":
                        reviewList.sort((a, b) -> Long.compare(b.getTimestamp(), a.getTimestamp()));
                        break;
                    case "mostLiked":
                        reviewList.sort((a, b) -> Integer.compare(b.getLikeCount(), a.getLikeCount()));
                        break;
                    default: // all：按点赞再按时间
                        reviewList.sort((a, b) -> {
                            int likeCompare = Integer.compare(b.getLikeCount(), a.getLikeCount());
                            return likeCompare != 0 ? likeCompare : Long.compare(b.getTimestamp(), a.getTimestamp());
                        });
                        break;
                }

                adapter.notifyDataSetChanged();
                avgScoreText.setText(count > 0 ? String.format("%.1f", total / count) : "–");
                totalRatingsText.setText(count + " people rated");
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    /** 检查是否已评论（每人仅限一条） */
    private void checkIfUserHasReviewed(float rating) {
        reviewsRef.child(currentUserId).get().addOnSuccessListener(snapshot -> {
            if (snapshot.exists()) {
                Toast.makeText(this, "You’ve already left a review. You can edit it instead.", Toast.LENGTH_SHORT).show();
            } else {
                showReviewDialog(rating);
            }
        });
    }

    private void showReviewDialog(float rating) {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Leave a review");

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(50, 20, 50, 10);

        // ✅ 修正版 RatingBar（只显示 5 星）
        RatingBar ratingInput = new RatingBar(this, null, android.R.attr.ratingBarStyleSmall);
        ratingInput.setNumStars(5);
        ratingInput.setStepSize(1);
        ratingInput.setRating(rating);
        ratingInput.setIsIndicator(false);
        ratingInput.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));
        layout.addView(ratingInput);

        EditText input = new EditText(this);
        input.setHint("Write your thoughts...");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setLines(3);
        layout.addView(input);

        builder.setView(layout);

        builder.setPositiveButton("Submit", (dialog, which) -> {
            String content = input.getText().toString().trim();
            float newRating = ratingInput.getRating();
            if (!content.isEmpty()) submitReview(content, newRating);
        });

        builder.setNegativeButton("Cancel", (d, w) -> d.cancel());
        builder.show();
    }

    /** 上传评论到 Firebase */
    private void submitReview(String content, float rating) {
        Review review = new Review(
                currentUserId,
                currentUserName,
                content,
                rating,
                System.currentTimeMillis(),
                currentUserAvatarUrl
        );

        reviewsRef.child(currentUserId).setValue(review).addOnSuccessListener(unused ->
                Toast.makeText(this, "Review added!", Toast.LENGTH_SHORT).show());
    }

    /** 编辑 / 删除评论 */
    public void handleMenuAction(int itemId, Review review) {
        DatabaseReference ref = reviewsRef.child(review.getUserId());

        if (itemId == R.id.action_edit) {
            AlertDialog.Builder editDialog = new AlertDialog.Builder(this);
            editDialog.setTitle("Edit Review");

            LinearLayout layout = new LinearLayout(this);
            layout.setOrientation(LinearLayout.VERTICAL);
            layout.setPadding(50, 20, 50, 10);

            // ✅ 修正版 RatingBar（同样只显示 5 星）
            RatingBar ratingInput = new RatingBar(this, null, android.R.attr.ratingBarStyleIndicator);
            ratingInput.setNumStars(5);
            ratingInput.setStepSize(1);
            ratingInput.setRating(review.getRating());
            ratingInput.setIsIndicator(false);
            ratingInput.setScaleX(1.2f);
            ratingInput.setScaleY(1.2f);

            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
            );
            params.gravity = android.view.Gravity.CENTER_HORIZONTAL;
            ratingInput.setLayoutParams(params);

            layout.addView(ratingInput);

            EditText input = new EditText(this);
            input.setText(review.getContent());
            input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            input.setLines(3);
            layout.addView(input);

            editDialog.setView(layout);

            editDialog.setPositiveButton("Save", (d, w) -> {
                String newText = input.getText().toString().trim();
                float newRating = ratingInput.getRating();
                if (!newText.isEmpty()) {
                    ref.child("content").setValue(newText);
                    ref.child("rating").setValue(newRating);
                    Toast.makeText(this, "Review updated", Toast.LENGTH_SHORT).show();
                }
            });
            editDialog.setNegativeButton("Cancel", null);
            editDialog.show();

        } else if (itemId == R.id.action_delete) {
            new AlertDialog.Builder(this)
                    .setTitle("Delete Review")
                    .setMessage("Are you sure you want to delete this review?")
                    .setPositiveButton("Delete", (d, w) -> {
                        ref.removeValue();
                        Toast.makeText(this, "Review deleted", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    /** 异步加载头像 */
    public static class LoadImageTask extends AsyncTask<String, Void, Bitmap> {
        private final ImageView imageView;

        public LoadImageTask(ImageView imageView) {
            this.imageView = imageView;
        }

        @Override
        protected Bitmap doInBackground(String... urls) {
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(urls[0]).openConnection();
                connection.setDoInput(true);
                connection.connect();
                try (InputStream input = connection.getInputStream()) {
                    Bitmap bitmap = BitmapFactory.decodeStream(input);
                    return cropToCircle(bitmap);
                }
            } catch (Exception ignored) {}
            return null;
        }

        @Override
        protected void onPostExecute(Bitmap bitmap) {
            if (bitmap != null && imageView != null) {
                imageView.setImageBitmap(bitmap);
            } else if (imageView != null) {
                imageView.setImageResource(R.drawable.ic_person_outline);
            }
        }

        private static Bitmap cropToCircle(Bitmap bitmap) {
            if (bitmap == null) return null;
            int size = Math.min(bitmap.getWidth(), bitmap.getHeight());
            Bitmap output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(output);
            Paint paint = new Paint();
            paint.setAntiAlias(true);
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(bitmap, new Rect(0, 0, size, size), new Rect(0, 0, size, size), paint);
            return output;
        }
    }
}
