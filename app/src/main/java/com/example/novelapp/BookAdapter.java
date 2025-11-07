package com.example.novelapp;

import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.os.AsyncTask;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ReplacementSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;

/**
 * BookAdapter（兼容 item_book_row 和 item_book）
 * - item_book_row 需要：ivCover / tvIndex / tvTitle / tvDesc / tvTags
 * - item_book     需要：coverImageView / titleTextView / descriptionTextView（可选 bookCheckBox）
 *
 * 若布局不存在某些ID，会保持为 null，并在 onBind 时做 null 判断，避免 NPE。
 */
public class BookAdapter extends RecyclerView.Adapter<BookAdapter.BookVH> {

    public interface OnItemClickListener { void onBookClick(Book book); }

    private final Context context;
    private final List<Book> data;
    private final int layoutResId;
    private OnItemClickListener clickListener;

    public BookAdapter(Context context, List<Book> data) {
        this(context, data, R.layout.item_book_row);
    }

    public BookAdapter(Context context, List<Book> data, @LayoutRes int layoutResId) {
        this.context = context;
        this.data = data;
        this.layoutResId = layoutResId;
        setHasStableIds(true);
    }

    public void setOnItemClickListener(OnItemClickListener l) { this.clickListener = l; }
    public List<Book> getCurrentList() { return data; }

    @NonNull @Override
    public BookVH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(context).inflate(layoutResId, parent, false);
        return new BookVH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull BookVH h, int position) {
        Book b = data.get(position);

        // ------- 标题 / 描述 -------
        if (h.tvTitle != null) h.tvTitle.setText(safe(b.getTitle()));
        if (h.tvDesc  != null) h.tvDesc.setText(safe(b.getDescription()));
        if (h.titleTextView != null) h.titleTextView.setText(safe(b.getTitle()));
        if (h.descriptionTextView != null) h.descriptionTextView.setText(safe(b.getDescription()));

        // ------- 序号（只有 row 布局才有）-------
        if (h.tvIndex != null) h.tvIndex.setText(String.valueOf(position + 1));

        // ------- 封面 -------
        String cover = b.getCoverUrl();
        if (!TextUtils.isEmpty(cover)) {
            if (h.ivCover != null) new LoadImageTask(h.ivCover).execute(cover);
            if (h.coverImageView != null) new LoadImageTask(h.coverImageView).execute(cover);
        } else {
            if (h.ivCover != null) h.ivCover.setImageResource(R.drawable.ic_image_placeholder);
            if (h.coverImageView != null) h.coverImageView.setImageResource(R.drawable.ic_image_placeholder);
        }

        // ------- 标签（只有 row 布局里有 tvTags；item_book 没有就跳过）-------
        if (h.tvTags != null) {
            List<String> tags = b.getTags();
            if (tags != null && !tags.isEmpty()) {
                h.tvTags.setVisibility(View.VISIBLE);
                applyTagChips(h.tvTags, tags);
            } else {
                h.tvTags.setVisibility(View.GONE);
            }
        }

        // ------- 点击行为 -------
        h.itemView.setOnClickListener(v -> {
            if (clickListener != null) {
                clickListener.onBookClick(b);
            } else {
                // 默认去阅读页（分类页场景）
                Intent i = new Intent(context, BookReadingActivity.class);
                i.putExtra(BookReadingActivity.EXTRA_BOOK_ID, b.getBookId());
                i.putExtra(BookReadingActivity.EXTRA_BOOK_TITLE, b.getTitle());
                i.putExtra(BookReadingActivity.EXTRA_BOOK_DESC, b.getDescription());
                i.putExtra(BookReadingActivity.EXTRA_AUTHOR_UID, b.getAuthorUid());
                i.putExtra("bookCoverUrl", b.getCoverUrl());
                context.startActivity(i);
            }
        });
    }

    @Override public int getItemCount() { return data == null ? 0 : data.size(); }

    @Override public long getItemId(int position) {
        Book b = data.get(position);
        String id = (b != null) ? b.getBookId() : null;
        return (id == null) ? RecyclerView.NO_ID : id.hashCode();
    }

    // ---------------- ViewHolder：同时尝试两套ID ----------------
    static class BookVH extends RecyclerView.ViewHolder {
        // item_book_row
        ImageView ivCover;     // R.id.ivCover
        TextView tvIndex;      // R.id.tvIndex
        TextView tvTitle;      // R.id.tvTitle
        TextView tvDesc;       // R.id.tvDesc
        TextView tvTags;       // R.id.tvTags

        // item_book
        ImageView coverImageView;       // R.id.coverImageView
        TextView titleTextView;         // R.id.titleTextView
        TextView descriptionTextView;   // R.id.descriptionTextView

        BookVH(@NonNull View itemView) {
            super(itemView);
            // 尝试 row 布局的ID
            ivCover = safeFind(itemView, R.id.ivCover);
            tvIndex = safeFind(itemView, R.id.tvIndex);
            tvTitle = safeFind(itemView, R.id.tvTitle);
            tvDesc  = safeFind(itemView, R.id.tvDesc);
            tvTags  = safeFind(itemView, R.id.tvTags);

            // 尝试 profile 布局的ID
            coverImageView     = safeFind(itemView, R.id.coverImageView);
            titleTextView      = safeFind(itemView, R.id.titleTextView);
            descriptionTextView= safeFind(itemView, R.id.descriptionTextView);
        }

        @SuppressWarnings("unchecked")
        private static <T extends View> T safeFind(View root, int id) {
            try { return root.findViewById(id); } catch (Throwable t) { return null; }
        }
    }

    // ---------------- 标签渲染为“胶囊” ----------------
    private void applyTagChips(TextView tv, List<String> tags) {
        StringBuilder all = new StringBuilder();
        java.util.List<int[]> ranges = new java.util.ArrayList<>();

        for (String raw : tags) {
            if (TextUtils.isEmpty(raw)) continue;
            String t = raw.trim();
            if (t.isEmpty()) continue;
            int start = all.length();
            all.append("  ").append(t).append("  ");
            int end = all.length();
            all.append("   ");
            ranges.add(new int[]{start, end});
        }
        if (all.length() == 0) { tv.setText(""); return; }

        SpannableString ss = new SpannableString(all.toString());
        int bg = Color.parseColor("#F4E8DE"); // 浅棕底
        int fg = Color.parseColor("#5A4E47"); // 深棕字
        int radius = dp(tv.getContext(), 10);

        for (int[] r : ranges) {
            ss.setSpan(new RoundedTagSpan(bg, fg, radius), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        tv.setText(ss);
    }

    private static class RoundedTagSpan extends ReplacementSpan {
        private final int bgColor, fgColor, radiusPx;
        private final int padV = 6;  // px
        private final int padH = 10; // px（这里只是语义保留，绘制用 ascent/descent）
        RoundedTagSpan(int bgColor, int fgColor, int radiusPx) {
            this.bgColor = bgColor; this.fgColor = fgColor; this.radiusPx = radiusPx;
        }
        @Override public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return Math.round(paint.measureText(text, start, end));
        }
        @Override public void draw(Canvas c, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint p) {
            float width = p.measureText(text, start, end);
            int old = p.getColor();
            RectF rect = new RectF(x, y + p.ascent() - padV, x + width, y + p.descent() + padV);
            p.setAntiAlias(true);
            p.setColor(bgColor);
            c.drawRoundRect(rect, radiusPx, radiusPx, p);
            p.setColor(fgColor);
            c.drawText(text, start, end, x, y, p);
            p.setColor(old);
        }
    }

    // ---------------- 柔和分隔线 ----------------
    public static RecyclerView.ItemDecoration createSoftDivider(Context ctx, int insetStartDp) {
        return new SoftDividerDecoration(ctx, insetStartDp);
    }

    private static class SoftDividerDecoration extends RecyclerView.ItemDecoration {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int heightPx;
        private final int insetStartPx;
        SoftDividerDecoration(Context c, int insetStartDp) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.parseColor("#F3ECE6"));
            heightPx = dp(c, 1);
            insetStartPx = dp(c, insetStartDp);
        }
        @Override public void getItemOffsets(@NonNull android.graphics.Rect outRect, @NonNull View view,
                                             @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            outRect.bottom = heightPx;
        }
        @Override public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state) {
            int left = parent.getPaddingLeft() + insetStartPx;
            int right = parent.getWidth() - parent.getPaddingRight();
            int childCount = parent.getChildCount();
            for (int i = 0; i < childCount - 1; i++) {
                View child = parent.getChildAt(i);
                int top = child.getBottom();
                int bottom = top + heightPx;
                c.drawRect(left, top, right, bottom, paint);
            }
        }
    }

    // ---------------- 工具 ----------------
    private static String safe(String s) { return s == null ? "" : s; }

    private static int dp(Context c, int v) {
        float d = c.getResources().getDisplayMetrics().density;
        return (int) (v * d + 0.5f);
    }

    private static class LoadImageTask extends AsyncTask<String, Void, Bitmap> {
        private final ImageView imageView;
        LoadImageTask(ImageView imageView) { this.imageView = imageView; }
        @Override protected Bitmap doInBackground(String... urls) {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(urls[0]).openConnection();
                conn.setDoInput(true); conn.connect();
                try (InputStream in = conn.getInputStream()) {
                    return BitmapFactory.decodeStream(in);
                }
            } catch (Exception ignored) {}
            return null;
        }
        @Override protected void onPostExecute(Bitmap bitmap) {
            if (imageView == null) return;
            if (bitmap != null) imageView.setImageBitmap(bitmap);
            else imageView.setImageResource(R.drawable.ic_image_placeholder);
        }
    }
}
