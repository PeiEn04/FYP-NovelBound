package com.example.novelapp;

import android.content.Context;
import android.content.Intent;
import android.util.SparseBooleanArray;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class ChapterAdapter extends RecyclerView.Adapter<ChapterAdapter.ChapterViewHolder> {

    private final Context context;
    private final List<Chapter> chapterList;
    private final SparseBooleanArray selectedItems = new SparseBooleanArray(); // Track selected items
    private boolean selectionMode = false; // Track if selection mode is active
    private OnItemClickListener onItemClickListener;
    private OnLongItemClickListener onLongItemClickListener;

    public ChapterAdapter(Context context, List<Chapter> chapterList) {
        this.context = context;
        this.chapterList = chapterList;
    }

    public interface OnItemClickListener {
        void onItemClick(String chapterId);
    }


    public interface OnLongItemClickListener {
        void onLongItemClick();
    }

    public void setOnItemClickListener(OnItemClickListener listener) {
        this.onItemClickListener = listener;
    }

    public void setOnLongItemClickListener(OnLongItemClickListener listener) {
        this.onLongItemClickListener = listener;
    }

    @NonNull
    @Override
    public ChapterViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.chapter_item, parent, false);
        return new ChapterViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ChapterViewHolder holder, int position) {
        Chapter chapter = chapterList.get(position);

        // Display chapter title
        holder.chapterTitle.setText(chapter.getTopic());

        // Show checkbox if selection mode is active
        holder.checkBox.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
        holder.checkBox.setChecked(selectedItems.get(position, false));

        // Handle item clicks
        holder.itemView.setOnClickListener(v -> {
            if (selectionMode) {
                toggleSelection(position);
            } else if (onItemClickListener != null && chapter.getChapterId() != null) {
                onItemClickListener.onItemClick(chapter.getChapterId());
            }
        });

        // Handle long press for enabling selection mode
        holder.itemView.setOnLongClickListener(v -> {
            if (!selectionMode) {
                selectionMode = true;
                if (onLongItemClickListener != null) onLongItemClickListener.onLongItemClick();
                toggleSelection(position);
            }
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return chapterList.size();
    }

    // Toggle selection for an item
    private void toggleSelection(int position) {
        if (selectedItems.get(position, false)) {
            selectedItems.delete(position);
        } else {
            selectedItems.put(position, true);
        }
        notifyItemChanged(position);
    }

    public void clearSelection() {
        selectedItems.clear();
        selectionMode = false;
        notifyDataSetChanged();
    }

    public List<String> getSelectedChapterIds() {
        List<String> selectedChapterIds = new ArrayList<>();
        for (int i = 0; i < selectedItems.size(); i++) {
            int key = selectedItems.keyAt(i);
            selectedChapterIds.add(chapterList.get(key).getChapterId());
        }
        return selectedChapterIds;
    }

    public static class ChapterViewHolder extends RecyclerView.ViewHolder {
        TextView chapterTitle;
        CheckBox checkBox;

        public ChapterViewHolder(@NonNull View itemView) {
            super(itemView);
            chapterTitle = itemView.findViewById(R.id.chapterTitle);
            checkBox = itemView.findViewById(R.id.checkbox);
        }
    }
}

