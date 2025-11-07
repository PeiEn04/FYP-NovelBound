package com.example.novelapp;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.AsyncTask;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

public class ProfileAdapter extends RecyclerView.Adapter<ProfileAdapter.ProfileViewHolder> {

    private Context context;
    private List<Book> bookList;
    private boolean isSelectionMode = false;
    private List<Book> selectedBooks = new ArrayList<>();
    private OnItemLongClickListener longClickListener;

    public ProfileAdapter(Context context, List<Book> bookList) {
        this.context = context;
        this.bookList = bookList;
    }

    // Listener for long-click behavior
    public interface OnItemLongClickListener {
        void onItemLongClick(Book book);
    }

    public void setOnItemLongClickListener(OnItemLongClickListener listener) {
        this.longClickListener = listener;
    }

    @NonNull
    @Override
    public ProfileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.item_book, parent, false);
        return new ProfileViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ProfileViewHolder holder, int position) {
        Book book = bookList.get(position);

        // Populate book details
        holder.titleTextView.setText(book.getTitle());
        holder.descriptionTextView.setText(book.getDescription());
        new LoadImageTask(holder.coverImageView).execute(book.getCoverUrl());

        // Handle checkbox visibility and state
        if (isSelectionMode) {
            holder.bookCheckBox.setVisibility(View.VISIBLE);
            holder.bookCheckBox.setChecked(selectedBooks.contains(book));
        } else {
            holder.bookCheckBox.setVisibility(View.GONE);
        }

        // Handle item click
        holder.itemView.setOnClickListener(v -> {
            if (isSelectionMode) {
                boolean isChecked = !holder.bookCheckBox.isChecked();
                holder.bookCheckBox.setChecked(isChecked);
            } else {
                // ✅ 改为进入写作页
                Intent i = new Intent(context, WritingPageActivity.class);
                i.putExtra("bookId", book.getBookId());
                i.putExtra("bookTitle", book.getTitle());
                i.putExtra("bookDescription", book.getDescription());
                i.putExtra("bookCoverUrl", book.getCoverUrl());
                i.putExtra("bookCategories", book.getCategory());
                context.startActivity(i);
            }
        });

        // Handle long click to enable selection mode
        holder.itemView.setOnLongClickListener(v -> {
            if (!isSelectionMode) {
                isSelectionMode = true;
                selectedBooks.add(book);
                notifyDataSetChanged();
                if (longClickListener != null) {
                    longClickListener.onItemLongClick(book);
                }
            }
            return true;
        });

        // Handle checkbox selection
        holder.bookCheckBox.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (isChecked) {
                selectedBooks.add(book);
            } else {
                selectedBooks.remove(book);
            }
        });
    }

    @Override
    public int getItemCount() {
        return bookList.size();
    }

    // Exit selection mode and clear selected books
    public void exitSelectionMode() {
        isSelectionMode = false;
        selectedBooks.clear();
        notifyDataSetChanged();
    }

    // Get selected books
    public List<Book> getSelectedBooks() {
        return selectedBooks;
    }

    public static class ProfileViewHolder extends RecyclerView.ViewHolder {
        ImageView coverImageView;
        TextView titleTextView;
        TextView descriptionTextView;
        CheckBox bookCheckBox;

        public ProfileViewHolder(@NonNull View itemView) {
            super(itemView);
            coverImageView = itemView.findViewById(R.id.coverImageView);
            titleTextView = itemView.findViewById(R.id.titleTextView);
            descriptionTextView = itemView.findViewById(R.id.descriptionTextView);
            bookCheckBox = itemView.findViewById(R.id.bookCheckBox); // Initialize checkbox
        }
    }

    private static class LoadImageTask extends AsyncTask<String, Void, Bitmap> {
        private ImageView imageView;

        public LoadImageTask(ImageView imageView) {
            this.imageView = imageView;
        }

        @Override
        protected Bitmap doInBackground(String... urls) {
            String url = urls[0];
            Bitmap bitmap = null;
            try {
                URL imageUrl = new URL(url);
                HttpURLConnection connection = (HttpURLConnection) imageUrl.openConnection();
                connection.setDoInput(true);
                connection.connect();
                InputStream input = connection.getInputStream();
                bitmap = BitmapFactory.decodeStream(input);
            } catch (Exception e) {
                e.printStackTrace();
            }
            return bitmap;
        }

        @Override
        protected void onPostExecute(Bitmap bitmap) {
            if (bitmap != null) {
                imageView.setImageBitmap(bitmap);
            } else {
                imageView.setImageResource(R.drawable.ic_image_placeholder);
            }
        }
    }

    public void updateBookList(List<Book> newBookList) {
        this.bookList = newBookList;
        notifyDataSetChanged();
    }
}
