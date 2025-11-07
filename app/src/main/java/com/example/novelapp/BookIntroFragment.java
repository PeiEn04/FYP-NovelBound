package com.example.novelapp;

import android.content.Intent;
import android.graphics.*;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.FirebaseDatabase;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.*;

public class BookIntroFragment extends Fragment {

    private static final String ARG_ID = "id";
    private static final String ARG_TITLE = "title";
    private static final String ARG_AUTHOR_UID = "author_uid";
    private static final String ARG_COVER = "cover";
    private static final String ARG_DESC = "desc";

    public static BookIntroFragment newInstance(String id, String title, String authorUid, String coverUrl, String desc) {
        BookIntroFragment f = new BookIntroFragment();
        Bundle b = new Bundle();
        b.putString(ARG_ID, id);
        b.putString(ARG_TITLE, title);
        b.putString(ARG_AUTHOR_UID, authorUid);
        b.putString(ARG_COVER, coverUrl);
        b.putString(ARG_DESC, desc);
        f.setArguments(b);
        return f;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.fragment_book_intro, container, false);

        // --- 基础 UI ---
        ImageView cover = v.findViewById(R.id.bookCover);
        TextView title = v.findViewById(R.id.bookTitle);
        TextView author = v.findViewById(R.id.authorName);
        TextView synopsis = v.findViewById(R.id.synopsisText);
        TextView moreBtn = v.findViewById(R.id.moreButton);
        TextView moreReviews = v.findViewById(R.id.moreComments);
        LinearLayout tagContainer = v.findViewById(R.id.tagContainer);
        TextView sampleTag = v.findViewById(R.id.sampleTag); // 用作隐藏模板

        sampleTag.setVisibility(View.GONE); // 默认隐藏样本Tag

        // --- 评论部分 ---
        LinearLayout reviewContainer = v.findViewById(R.id.commentContainer);
        TextView noReviewsText = v.findViewById(R.id.noCommentsText);

        // --- 参数 ---
        Bundle args = getArguments();
        String bookId = args != null ? args.getString(ARG_ID, "") : "";
        String bookTitle = args != null ? args.getString(ARG_TITLE, "") : "";
        String authorUid = args != null ? args.getString(ARG_AUTHOR_UID, "") : "";
        String desc = args != null ? args.getString(ARG_DESC, "") : "";
        String coverUrl = args != null ? args.getString(ARG_COVER, "") : "";

        title.setText(bookTitle);
        synopsis.setText(desc);

        // --- Cover Loading ---
        if (!TextUtils.isEmpty(coverUrl))
            new LoadImageTask(cover, false).execute(coverUrl);

        // --- Author Name Loading ---
        if (!TextUtils.isEmpty(authorUid)) {
            FirebaseDatabase.getInstance().getReference("Users")
                    .child(authorUid).child("name")
                    .get().addOnCompleteListener(task -> {
                        if (!isAdded()) return;
                        if (task.isSuccessful()) {
                            DataSnapshot snap = task.getResult();
                            String name = snap != null ? String.valueOf(snap.getValue()) : null;
                            author.setText(!TextUtils.isEmpty(name) ? name : authorUid);
                        }
                    });
        }

        // --- Tags Loading ---
        if (!TextUtils.isEmpty(bookId)) {
            FirebaseDatabase.getInstance().getReference("Books")
                    .child(bookId).child("tags")
                    .get().addOnCompleteListener(task -> {
                        if (!isAdded()) return;
                        tagContainer.removeAllViews();

                        if (task.isSuccessful() && task.getResult().exists()) {
                            for (DataSnapshot tagSnap : task.getResult().getChildren()) {
                                String tag = String.valueOf(tagSnap.getValue());
                                if (!TextUtils.isEmpty(tag)) {
                                    TextView tagView = createTagView(tag);
                                    tagContainer.addView(tagView);
                                }
                            }

                            if (tagContainer.getChildCount() == 0)
                                tagContainer.setVisibility(View.GONE);
                            else
                                tagContainer.setVisibility(View.VISIBLE);
                        } else {
                            tagContainer.setVisibility(View.GONE);
                        }
                    });
        }

        // --- 简介更多按钮 ---
        moreBtn.setOnClickListener(view -> showFullSynopsis(desc));

        // --- 评论加载 ---
        if (!TextUtils.isEmpty(bookId)) {
            loadTopReviews(bookId, reviewContainer, noReviewsText);
        }

        // --- More Reviews 跳转 ---
        moreReviews.setOnClickListener(view -> {
            Intent intent = new Intent(getContext(), ReviewsActivity.class);
            intent.putExtra("bookId", bookId);
            startActivity(intent);
        });

        return v;
    }

    /** 创建单个标签View */
    private TextView createTagView(String tagText) {
        TextView tagView = new TextView(getContext());
        tagView.setText("#" + tagText);
        tagView.setTextSize(13);
        tagView.setTextColor(getResources().getColor(R.color.black));
        tagView.setPadding(20, 10, 20, 10);
        tagView.setBackgroundResource(R.drawable.tag_background);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        lp.setMargins(0, 0, 12, 0);
        tagView.setLayoutParams(lp);
        return tagView;
    }

    /** 展示完整简介（BottomSheet） */
    private void showFullSynopsis(String desc) {
        View bottomView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_full_synopsis, null);
        TextView fullText = bottomView.findViewById(R.id.fullSynopsisText);
        ImageButton btnCollapse = bottomView.findViewById(R.id.btnCollapse);
        Button readBtn = bottomView.findViewById(R.id.readContextButton);

        fullText.setText(desc != null ? desc : "");

        BottomSheetDialog dialog = new BottomSheetDialog(requireContext(), R.style.BottomSheetDialogTheme);
        dialog.setContentView(bottomView);
        dialog.setCancelable(true);
        dialog.setCanceledOnTouchOutside(true);
        dialog.show();

        FrameLayout bottomSheet = dialog.findViewById(
                getResources().getIdentifier("design_bottom_sheet", "id", requireContext().getPackageName())
        );
        if (bottomSheet != null) {
            int screenHeight = getResources().getDisplayMetrics().heightPixels;
            int desiredHeight = (int) (screenHeight * 0.66f);
            bottomSheet.getLayoutParams().height = desiredHeight;
            bottomSheet.requestLayout();

            BottomSheetBehavior<FrameLayout> behavior = BottomSheetBehavior.from(bottomSheet);
            behavior.setPeekHeight(desiredHeight);
            behavior.setFitToContents(true);
            behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
            behavior.setDraggable(true);
        }

        btnCollapse.setOnClickListener(v1 -> dialog.dismiss());
        readBtn.setOnClickListener(v12 -> {
            dialog.dismiss();
            if (getActivity() instanceof BookReadingActivity) {
                ((BookReadingActivity) getActivity()).goToReaderPage();
            }
        });
    }

    /** 加载前 3 条评论 */
    private void loadTopReviews(String bookId, LinearLayout reviewContainer, TextView noReviewsText) {
        FirebaseDatabase.getInstance().getReference("BookReviews")
                .child(bookId)
                .get()
                .addOnCompleteListener(task -> {
                    if (!isAdded()) return;

                    if (task.isSuccessful() && task.getResult().exists()) {
                        List<Review> reviews = new ArrayList<>();
                        for (DataSnapshot snap : task.getResult().getChildren()) {
                            Review r = snap.getValue(Review.class);
                            if (r != null) reviews.add(r);
                        }

                        reviews.sort((a, b) -> Long.compare(b.getTimestamp(), a.getTimestamp()));
                        List<Review> topReviews = reviews.size() > 3 ? reviews.subList(0, 3) : reviews;

                        if (topReviews.isEmpty()) {
                            reviewContainer.setVisibility(View.GONE);
                            noReviewsText.setVisibility(View.VISIBLE);
                            return;
                        }

                        reviewContainer.setVisibility(View.VISIBLE);
                        noReviewsText.setVisibility(View.GONE);
                        reviewContainer.removeAllViews();

                        LayoutInflater inflater = LayoutInflater.from(getContext());
                        for (Review r : topReviews) {
                            View reviewView = inflater.inflate(R.layout.item_review_simple, reviewContainer, false);
                            ImageView avatar = reviewView.findViewById(R.id.commentUserAvatar);
                            TextView content = reviewView.findViewById(R.id.commentText);
                            content.setText(r.getContent());

                            FirebaseDatabase.getInstance().getReference("Users")
                                    .child(r.getUserId()).child("profileImage")
                                    .get().addOnSuccessListener(profile -> {
                                        String url = String.valueOf(profile.getValue());
                                        if (!TextUtils.isEmpty(url))
                                            new LoadImageTask(avatar, true).execute(url);
                                    });

                            reviewContainer.addView(reviewView);
                        }
                    } else {
                        reviewContainer.setVisibility(View.GONE);
                        noReviewsText.setVisibility(View.VISIBLE);
                    }
                });
    }

    // 异步加载图片，可选圆形裁剪
    static class LoadImageTask extends AsyncTask<String, Void, Bitmap> {
        private final ImageView imageView;
        private final boolean circleCrop;

        LoadImageTask(ImageView imageView, boolean circleCrop) {
            this.imageView = imageView;
            this.circleCrop = circleCrop;
        }

        @Override
        protected Bitmap doInBackground(String... urls) {
            try {
                HttpURLConnection connection = (HttpURLConnection) new URL(urls[0]).openConnection();
                connection.setDoInput(true);
                connection.connect();
                try (InputStream input = connection.getInputStream()) {
                    Bitmap bitmap = BitmapFactory.decodeStream(input);
                    return circleCrop ? cropToCircle(bitmap) : bitmap;
                }
            } catch (Exception ignored) {}
            return null;
        }

        @Override
        protected void onPostExecute(Bitmap bitmap) {
            if (imageView == null) return;
            if (bitmap != null) imageView.setImageBitmap(bitmap);
            else imageView.setImageResource(R.drawable.ic_person_outline);
        }

        private Bitmap cropToCircle(Bitmap bitmap) {
            if (bitmap == null) return null;
            int size = Math.min(bitmap.getWidth(), bitmap.getHeight());
            int x = (bitmap.getWidth() - size) / 2;
            int y = (bitmap.getHeight() - size) / 2;
            Bitmap square = Bitmap.createBitmap(bitmap, x, y, size, size);
            Bitmap output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(output);
            Paint paint = new Paint();
            Rect rect = new Rect(0, 0, size, size);
            paint.setAntiAlias(true);
            canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint);
            paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
            canvas.drawBitmap(square, rect, rect, paint);
            square.recycle();
            return output;
        }
    }

}
