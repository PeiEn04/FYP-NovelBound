package com.example.novelapp;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.RatingBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.List;
import java.util.Map;

public class ReviewsAdapter extends RecyclerView.Adapter<ReviewsAdapter.ReviewViewHolder> {

    private final Context context;
    private final List<Review> reviews;
    private final String bookId;
    private final String currentUserId;

    public ReviewsAdapter(Context context, List<Review> reviews, String bookId) {
        this.context = context;
        this.reviews = reviews;
        this.bookId = bookId;
        this.currentUserId = FirebaseAuth.getInstance().getUid();
    }

    @NonNull
    @Override
    public ReviewViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(context).inflate(R.layout.item_review, parent, false);
        return new ReviewViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull ReviewViewHolder holder, int position) {
        Review r = reviews.get(position);
        holder.userName.setText(r.getUserName());
        holder.commentContent.setText(r.getContent());
        holder.commentRating.setRating(r.getRating());
        holder.commentTime.setText(TimeUtils.getTimeAgo(r.getTimestamp()));
        holder.likeCount.setText(String.valueOf(r.getLikeCount()));

        // 加载用户头像
        FirebaseDatabase.getInstance().getReference("Users")
                .child(r.getUserId()).child("profileImage")
                .get().addOnSuccessListener(snap -> {
                    String url = String.valueOf(snap.getValue());
                    if (url != null && !url.isEmpty()) {
                        new BookIntroFragment.LoadImageTask(holder.commentAvatar, true).execute(url);
                    } else {
                        holder.commentAvatar.setImageResource(R.drawable.ic_person_outline);
                    }
                });

        // 初始化点赞状态
        boolean likedByMe = r.getLikes() != null && r.getLikes().containsKey(currentUserId);
        holder.likeIcon.setImageResource(likedByMe ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);

        // 点击爱心：切换状态
        holder.likeIcon.setOnClickListener(v -> toggleLike(holder, r));

        // 三点菜单：编辑 / 删除（仅限本人）
        holder.commentMenu.setVisibility(r.getUserId().equals(currentUserId) ? View.VISIBLE : View.GONE);
        holder.commentMenu.setOnClickListener(view -> showPopupMenu(view, r));
    }

    @Override
    public int getItemCount() {
        return reviews.size();
    }

    // ❤️ 切换点赞状态
    private void toggleLike(ReviewViewHolder holder, Review review) {
        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("BookReviews").child(bookId).child(review.getUserId());

        boolean likedByMe = review.getLikes() != null && review.getLikes().containsKey(currentUserId);

        if (likedByMe) {
            // 取消点赞
            ref.child("likes").child(currentUserId).removeValue();
            ref.child("likeCount").setValue(Math.max(0, review.getLikeCount() - 1));
            holder.likeIcon.setImageResource(R.drawable.ic_heart_outline);
            review.getLikes().remove(currentUserId);
            review.setLikeCount(Math.max(0, review.getLikeCount() - 1));
        } else {
            // 点赞
            ref.child("likes").child(currentUserId).setValue(true);
            ref.child("likeCount").setValue(review.getLikeCount() + 1);
            holder.likeIcon.setImageResource(R.drawable.ic_heart_filled);
            if (review.getLikes() != null) review.getLikes().put(currentUserId, true);
            review.setLikeCount(review.getLikeCount() + 1);
        }

        holder.likeCount.setText(String.valueOf(review.getLikeCount()));
    }

    // ⋮ 菜单（编辑 / 删除）
    private void showPopupMenu(View view, Review review) {
        PopupMenu popup = new PopupMenu(context, view);
        MenuInflater inflater = popup.getMenuInflater();
        inflater.inflate(R.menu.menu_review_options, popup.getMenu());
        popup.setOnMenuItemClickListener(item -> handleMenuClick(item, review));
        popup.show();
    }

    private boolean handleMenuClick(MenuItem item, Review review) {
        if (context instanceof ReviewsActivity) {
            ((ReviewsActivity) context).handleMenuAction(item.getItemId(), review);
            return true;
        }
        return false;
    }

    // --- ViewHolder ---
    public static class ReviewViewHolder extends RecyclerView.ViewHolder {
        ImageView commentAvatar, commentMenu, likeIcon;
        TextView userName, commentTime, commentContent, likeCount;
        RatingBar commentRating;

        public ReviewViewHolder(@NonNull View itemView) {
            super(itemView);
            commentAvatar = itemView.findViewById(R.id.commentAvatar);
            commentMenu = itemView.findViewById(R.id.commentMenu);
            likeIcon = itemView.findViewById(R.id.likeIcon);
            userName = itemView.findViewById(R.id.commentUser);
            commentTime = itemView.findViewById(R.id.commentTime);
            commentContent = itemView.findViewById(R.id.commentContent);
            commentRating = itemView.findViewById(R.id.commentRating);
            likeCount = itemView.findViewById(R.id.likeCount);
        }
    }
}
