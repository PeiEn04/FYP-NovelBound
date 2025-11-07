package com.example.novelapp;

import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.firebase.auth.FirebaseAuth;

import java.util.ArrayList;
import java.util.List;

/**
 * NovelAdapter
 * - Uses Glide for images
 * - Calls NovelReadingActivity.recordBookClick(...) on click
 * - Passes a startTimeMs into BookReadingActivity for redundancy
 */
public class NovelAdapter extends RecyclerView.Adapter<NovelAdapter.NovelViewHolder> {

    private final Context context;
    private List<Book> bookList;

    public NovelAdapter(Context context, List<Book> initial) {
        this.context = context;
        this.bookList = initial != null ? initial : new ArrayList<>();
    }

    @NonNull @Override
    public NovelViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(context).inflate(R.layout.book_item, parent, false);
        return new NovelViewHolder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull NovelViewHolder holder, int position) {
        Book book = bookList.get(position);
        if (book == null) return;

        holder.titleTextView.setText(book.getTitle() != null ? book.getTitle() : "");
        holder.descriptionTextView.setText(book.getDescription() != null ? book.getDescription() : "");
        Glide.with(context).load(book.getCoverUrl()).placeholder(R.drawable.ic_image_placeholder).into(holder.coverImageView);

        holder.itemView.setOnClickListener(v -> {
            try {
                if (context instanceof NovelReadingActivity) {
                    ((NovelReadingActivity) context).recordBookClick(book.getBookId());
                }
            } catch (Exception e) { Log.w("NovelAdapter", "recordBookClick failed", e); }

            Intent i = new Intent(context, BookReadingActivity.class);
            i.putExtra(BookReadingActivity.EXTRA_BOOK_ID, book.getBookId());
            i.putExtra(BookReadingActivity.EXTRA_BOOK_TITLE, book.getTitle());
            i.putExtra(BookReadingActivity.EXTRA_BOOK_DESC, book.getDescription());
            i.putExtra(BookReadingActivity.EXTRA_AUTHOR_UID, book.getAuthorUid());
            i.putExtra(BookReadingActivity.EXTRA_COVER_URL, book.getCoverUrl());
            if (FirebaseAuth.getInstance().getCurrentUser() != null) {
                i.putExtra(BookReadingActivity.EXTRA_USER_ID, FirebaseAuth.getInstance().getCurrentUser().getUid());
            }
            i.putExtra("startTimeMs", System.currentTimeMillis());
            context.startActivity(i);
        });
    }

    @Override public int getItemCount() { return bookList.size(); }

    public static class NovelViewHolder extends RecyclerView.ViewHolder {
        ImageView coverImageView;
        TextView titleTextView;
        TextView descriptionTextView;
        public NovelViewHolder(@NonNull View itemView) {
            super(itemView);
            coverImageView = itemView.findViewById(R.id.bookCoverImageView);
            titleTextView = itemView.findViewById(R.id.bookTitleTextView);
            descriptionTextView = itemView.findViewById(R.id.bookDescriptionTextView);
        }
    }

    public void updateBookList(List<Book> newList) {
        this.bookList = newList != null ? newList : new ArrayList<>();
        notifyDataSetChanged();
    }

    public List<Book> getCurrentList() { return bookList; }
}
