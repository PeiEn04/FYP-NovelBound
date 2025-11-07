package com.example.novelapp;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Locale;

public class ContentsNotesBottomSheet extends BottomSheetDialogFragment {

    public interface OnChapterSelect { void onSelect(int index); }

    private ArrayList<Chapter> chapters = new ArrayList<>();
    private ArrayList<Integer> bookmarks = new ArrayList<>();
    private int currentIndex = 0;
    private OnChapterSelect callback;

    private final SimpleDateFormat timeFmt =
            new SimpleDateFormat("M-d HH:mm", Locale.getDefault());

    public static ContentsNotesBottomSheet newInstance(java.util.List<Chapter> chapters,
                                                       int currentIndex,
                                                       ArrayList<Integer> bookmarks,
                                                       OnChapterSelect cb) {
        ContentsNotesBottomSheet f = new ContentsNotesBottomSheet();
        f.chapters = new ArrayList<>(chapters);
        f.currentIndex = currentIndex;
        f.bookmarks = (bookmarks == null) ? new ArrayList<>() : bookmarks;
        f.callback = cb;
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.dialog_contents, container, false);

        TextView tabContents = v.findViewById(R.id.tabContents);
        TextView tabNotes    = v.findViewById(R.id.tabNotes);
        LinearLayout list    = v.findViewById(R.id.chapterListContainer);
        TextView endOfBook   = v.findViewById(R.id.endOfBook);

        // 初始展示 Contents
        styleTabs(tabContents, tabNotes, true);
        renderContents(list);
        endOfBook.setText("End of Book");

        tabContents.setOnClickListener(view -> {
            styleTabs(tabContents, tabNotes, true);
            renderContents(list);
            endOfBook.setText("End of Book");
        });

        tabNotes.setOnClickListener(view -> {
            styleTabs(tabContents, tabNotes, false);
            renderBookmarks(list);
            endOfBook.setText(bookmarks.isEmpty() ? "No bookmarks yet" : "End");
        });

        return v;
    }

    private void styleTabs(TextView contents, TextView notes, boolean showContents) {
        contents.setTextColor(getResources().getColor(showContents ? R.color.black : R.color.gray01));
        notes.setTextColor(getResources().getColor(showContents ? R.color.gray01 : R.color.black));
    }

    private void renderContents(LinearLayout container) {
        if (container == null) return;

        // 先把 endOfBook 拿出来，等会儿再放回末尾
        View end = container.findViewById(R.id.endOfBook);
        if (end != null) ((ViewGroup) end.getParent()).removeView(end);

        container.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(getContext());

        for (int i = 0; i < chapters.size(); i++) {
            Chapter c = chapters.get(i);
            View item = inf.inflate(R.layout.item_chapter, container, false);

            TextView tvTitle = item.findViewById(R.id.chapterTitle);
            TextView tvWords = item.findViewById(R.id.chapterWordCount);
            TextView tvTime  = item.findViewById(R.id.chapterTime);

            String title = c.getTopic() == null ? ("Chapter " + (i + 1)) : c.getTopic();
            tvTitle.setText(title);

            Integer wc = null;
            try { wc = c.getWordCount(); } catch (Exception ignored) {}
            if (wc != null && wc > 0) {
                tvWords.setVisibility(View.VISIBLE);
                tvWords.setText(wc + " words");
            } else {
                tvWords.setText("");
                tvWords.setVisibility(View.GONE);
            }

            Long ts = coerceToLong(c.getTimestamp());
            if (ts != null && ts > 0) {
                tvTime.setVisibility(View.VISIBLE);
                tvTime.setText(timeFmt.format(new java.util.Date(ts)));
            } else {
                tvTime.setText("");
                tvTime.setVisibility(View.GONE);
            }

            final int idx = i;
            item.setOnClickListener(v -> { if (callback != null) callback.onSelect(idx); dismiss(); });
            container.addView(item);
        }

        if (end != null) container.addView(end);
    }

    private void renderBookmarks(LinearLayout container) {
        if (container == null) return;

        View end = container.findViewById(R.id.endOfBook);
        if (end != null) ((ViewGroup) end.getParent()).removeView(end);

        container.removeAllViews();
        LayoutInflater inf = LayoutInflater.from(getContext());

        if (bookmarks == null || bookmarks.isEmpty()) {
            // 留空，由外面的 endOfBook 替换文案为 "No bookmarks yet"
        } else {
            for (Integer idx : bookmarks) {
                if (idx == null || idx < 0 || idx >= chapters.size()) continue;
                Chapter c = chapters.get(idx);

                View item = inf.inflate(R.layout.item_chapter, container, false);
                TextView tvTitle = item.findViewById(R.id.chapterTitle);
                TextView tvWords = item.findViewById(R.id.chapterWordCount);
                TextView tvTime  = item.findViewById(R.id.chapterTime);

                String title = c.getTopic() == null ? ("Chapter " + (idx + 1)) : c.getTopic();
                tvTitle.setText(title + "  ★");

                Integer wc = null;
                try { wc = c.getWordCount(); } catch (Exception ignored) {}
                if (wc != null && wc > 0) {
                    tvWords.setVisibility(View.VISIBLE);
                    tvWords.setText(wc + " words");
                } else {
                    tvWords.setText("");
                    tvWords.setVisibility(View.GONE);
                }

                Long ts = coerceToLong(c.getTimestamp());
                if (ts != null && ts > 0) {
                    tvTime.setVisibility(View.VISIBLE);
                    tvTime.setText(timeFmt.format(new java.util.Date(ts)));
                } else {
                    tvTime.setText("");
                    tvTime.setVisibility(View.GONE);
                }

                item.setOnClickListener(v -> { if (callback != null) callback.onSelect(idx); dismiss(); });
                container.addView(item);
            }
        }

        if (end != null) container.addView(end);
    }

    private @Nullable Long coerceToLong(Object raw) {
        if (raw == null) return null;
        try {
            if (raw instanceof Long)    return (Long) raw;
            if (raw instanceof Integer) return ((Integer) raw).longValue();
            if (raw instanceof Double)  return ((Double) raw).longValue();
            if (raw instanceof String)  return Long.parseLong((String) raw);
        } catch (Exception ignored) {}
        return null;
    }

    @Override public void onStart() {
        super.onStart();
        View sheet = getDialog() == null ? null :
                getDialog().findViewById(com.google.android.material.R.id.design_bottom_sheet);
        if (sheet != null) {
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            int desiredHeight = (int) (screenHeight * 0.66f);
            sheet.getLayoutParams().height = desiredHeight;
            sheet.requestLayout();

            BottomSheetBehavior<?> behavior = BottomSheetBehavior.from(sheet);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setSkipCollapsed(true);
        }
    }
}
