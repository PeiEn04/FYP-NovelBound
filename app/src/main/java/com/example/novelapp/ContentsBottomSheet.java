package com.example.novelapp;

import android.content.Context;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.*;

import java.text.SimpleDateFormat;
import java.util.List;
import java.util.Locale;

public class ContentsBottomSheet extends BottomSheetDialogFragment {

    public interface OnChapterSelectedListener { void onChapterSelected(int index); }

    private String bookId;
    private List<Chapter> chapters;

    private DatabaseReference bookmarkRef;
    private FirebaseAuth mAuth;

    private String currentBookmarkTitle;
    private OnChapterSelectedListener listener;

    private LinearLayout chapterContainer; // 承载章节 item 的容器
    private View endOfBookView;            // @+id/endOfBook

    private final SimpleDateFormat timeFmt =
            new SimpleDateFormat("M-d HH:mm", Locale.getDefault());

    public ContentsBottomSheet(String bookId, List<Chapter> chapters) {
        this.bookId = bookId;
        this.chapters = chapters;
    }

    /** 推荐：外部设置回调 */
    public ContentsBottomSheet setOnChapterSelectedListener(OnChapterSelectedListener l) {
        this.listener = l;
        return this;
    }

    @Override public void onAttach(@NonNull Context context) { super.onAttach(context); }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater,
                             @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {

        View view = inflater.inflate(R.layout.dialog_contents, container, false);

        chapterContainer = view.findViewById(R.id.chapterListContainer);
        endOfBookView    = view.findViewById(R.id.endOfBook);

        // tab 样式（只是前景色切换）
        TextView tabContents = view.findViewById(R.id.tabContents);
        TextView tabNotes    = view.findViewById(R.id.tabNotes);
        tabContents.setTextColor(getResources().getColor(R.color.black));
        tabNotes.setTextColor(getResources().getColor(R.color.gray01));
        // 如果需要 Notes 页，这里可跳转到另一个 BottomSheet
        tabNotes.setOnClickListener(v -> {
            dismissAllowingStateLoss();
            // 可由外部再弹出 ContentsNotesBottomSheet
        });

        mAuth = FirebaseAuth.getInstance();

        if (mAuth.getCurrentUser() == null) {
            currentBookmarkTitle = null;
            populateChapters();
            return view;
        }

        bookmarkRef = FirebaseDatabase.getInstance()
                .getReference("Users")
                .child(mAuth.getCurrentUser().getUid())
                .child("Bookmarks")
                .child(bookId);

        bookmarkRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                currentBookmarkTitle = snapshot.exists() ? snapshot.getValue(String.class) : null;
                populateChapters();
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {
                currentBookmarkTitle = null;
                populateChapters();
            }
        });

        return view;
    }

    @Override
    public void onStart() {
        super.onStart();
        View sheet = getDialog() instanceof BottomSheetDialog
                ? ((BottomSheetDialog) getDialog()).findViewById(com.google.android.material.R.id.design_bottom_sheet)
                : null;
        if (sheet != null) {
            DisplayMetrics dm = requireContext().getResources().getDisplayMetrics();
            int desired = (int) (dm.heightPixels * 0.66f);
            sheet.getLayoutParams().height = desired;
            sheet.requestLayout();

            BottomSheetBehavior<View> behavior = BottomSheetBehavior.from(sheet);
            behavior.setPeekHeight(desired);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setSkipCollapsed(true);
        }
    }

    private void populateChapters() {
        if (chapterContainer == null) return;

        // 确保 endOfBook 最后：先把它从原父节点移除，稍后再加回章节容器末尾
        View endBackup = endOfBookView;
        if (endBackup != null) {
            ViewGroup p = (ViewGroup) endBackup.getParent();
            if (p != null) p.removeView(endBackup);
        }

        chapterContainer.removeAllViews();

        if (chapters == null || chapters.isEmpty()) {
            TextView empty = new TextView(getContext());
            empty.setText("No chapters available.");
            chapterContainer.addView(empty);
            if (endBackup != null) chapterContainer.addView(endBackup);
            return;
        }

        LayoutInflater inflater = LayoutInflater.from(getContext());

        for (int i = 0; i < chapters.size(); i++) {
            Chapter c = chapters.get(i);
            View item = inflater.inflate(R.layout.item_chapter, chapterContainer, false);

            TextView tvTitle = item.findViewById(R.id.chapterTitle);
            TextView tvWords = item.findViewById(R.id.chapterWordCount);
            TextView tvTime  = item.findViewById(R.id.chapterTime);

            String topic = c.getTopic() == null ? ("Chapter " + (i + 1)) : c.getTopic();
            tvTitle.setText(topic);

            if (currentBookmarkTitle != null && currentBookmarkTitle.equals(topic)) {
                tvTitle.setTextColor(getResources().getColor(R.color.teal_700));
            }

            // wordCount
            Integer wc = null;
            try {
                wc = c.getWordCount();
            } catch (Exception ignored) {}
            if (wc != null && wc > 0) {
                tvWords.setVisibility(View.VISIBLE);
                tvWords.setText(wc + " words");
            } else {
                tvWords.setText("");
                tvWords.setVisibility(View.GONE);
            }

            // timestamp（ms）
            Long ts = coerceToLong(c.getTimestamp());
            if (ts != null && ts > 0) {
                tvTime.setVisibility(View.VISIBLE);
                tvTime.setText(timeFmt.format(new java.util.Date(ts)));
            } else {
                tvTime.setText("");
                tvTime.setVisibility(View.GONE);
            }

            final int idx = i;
            item.setOnClickListener(v -> {
                if (listener != null) listener.onChapterSelected(idx);
                dismissAllowingStateLoss();
            });

            chapterContainer.addView(item);
        }

        if (endBackup != null) {
            endBackup.setVisibility(View.VISIBLE);
            chapterContainer.addView(endBackup);
        }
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
}
