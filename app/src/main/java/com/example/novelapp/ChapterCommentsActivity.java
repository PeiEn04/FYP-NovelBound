package com.example.novelapp;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.Transaction;
import com.google.firebase.database.ValueEventListener;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * ChapterCommentsActivity
 * - 使用 item_comment.xml（无星星）
 * - 发送/编辑/删除/点赞（事务）
 * - 仅作者本人显示三点菜单
 */
public class ChapterCommentsActivity extends AppCompatActivity {

    private String bookId;
    private int chapterIndex;
    private String chapterTitle;

    private RecyclerView rv;
    private EditText etComment;
    private ImageButton btnSend, btnBack;
    private TextView tvHeader;
    private ProgressBar progress;

    private DatabaseReference commentsRef;
    private ValueEventListener listListener;
    private final List<Comment> data = new ArrayList<>();
    private CommentsAdapter adapter;

    private String currentUid;
    private String currentUserName = "User";   // 可按需从 Users 表拉
    private String currentUserAvatar;          // 可按需从 Users 表拉

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_chapter_comments);

        // ---- 读取参数 ----
        bookId = getIntent().getStringExtra("bookId");
        chapterIndex = getIntent().getIntExtra("chapterIndex", 0);
        chapterTitle = getIntent().getStringExtra("chapterTitle");

        currentUid = FirebaseAuth.getInstance().getCurrentUser() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getUid() : "anonymous";

        // ---- 绑定视图 ----
        tvHeader = findViewById(R.id.tvHeader);
        btnBack = findViewById(R.id.btnBack);
        rv = findViewById(R.id.rvComments);
        etComment = findViewById(R.id.etComment);
        btnSend = findViewById(R.id.btnSend);
        progress = findViewById(R.id.progress);

        tvHeader.setText("Chapter " + (chapterIndex + 1) + ". Comments");
        btnBack.setOnClickListener(v -> finish());

        // ---- RecyclerView ----
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new CommentsAdapter(
                data,
                currentUid,
                this::showEditDialog,
                this::confirmDelete,
                this::toggleLikeTransaction
        );
        rv.setAdapter(adapter);

        // ---- Firebase 引用 ----
        FirebaseDatabase db = FirebaseDatabase.getInstance();
        commentsRef = db.getReference("ChapterComments")
                .child(bookId == null ? "unknown" : bookId)
                .child(String.valueOf(chapterIndex)); // 每章一层节点

        // 可选：当前用户昵称/头像
        DatabaseReference userRef = db.getReference("Users").child(currentUid);
        userRef.child("name").get().addOnSuccessListener(s -> {
            if (s.exists() && s.getValue() != null) currentUserName = String.valueOf(s.getValue());
        });
        userRef.child("profileImage").get().addOnSuccessListener(s -> {
            if (s.exists() && s.getValue() != null) currentUserAvatar = String.valueOf(s.getValue());
        });

        // ---- 监听评论列表 ----
        progress.setVisibility(View.VISIBLE);
        listListener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                data.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    Comment c = ds.getValue(Comment.class);
                    if (c != null) data.add(c);
                }
                adapter.notifyDataSetChanged();
                progress.setVisibility(View.GONE);
                rv.scrollToPosition(Math.max(0, data.size() - 1));
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {
                progress.setVisibility(View.GONE);
                Toast.makeText(ChapterCommentsActivity.this, "Failed to load comments.", Toast.LENGTH_SHORT).show();
            }
        };
        commentsRef.addValueEventListener(listListener);

        // ---- 发送评论 ----
        btnSend.setOnClickListener(v -> sendComment());
    }

    private void sendComment() {
        String content = etComment.getText().toString().trim();
        if (TextUtils.isEmpty(content)) {
            etComment.setError("Write something...");
            return;
        }
        String key = commentsRef.push().getKey();
        if (key == null) return;

        HashMap<String, Object> map = new HashMap<>();
        map.put("commentId", key);
        map.put("userId", currentUid);
        map.put("userName", currentUserName);
        map.put("content", content);
        map.put("timestamp", ServerValue.TIMESTAMP);
        map.put("likeCount", 0);
        if (!TextUtils.isEmpty(currentUserAvatar)) {
            map.put("userAvatar", currentUserAvatar);
        }

        commentsRef.child(key).setValue(map)
                .addOnSuccessListener(unused -> etComment.setText(""))
                .addOnFailureListener(e -> Toast.makeText(this, "Failed to comment.", Toast.LENGTH_SHORT).show());
    }

    private void showEditDialog(Comment c) {
        if (c == null) return;
        final EditText input = new EditText(this);
        input.setText(c.content);
        input.setMinLines(3);
        input.setGravity(Gravity.TOP | Gravity.START);

        new AlertDialog.Builder(this)
                .setTitle("Edit Comment")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String newText = input.getText().toString().trim();
                    if (!newText.isEmpty()) {
                        commentsRef.child(c.commentId).child("content").setValue(newText);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete(Comment c) {
        if (c == null) return;
        new AlertDialog.Builder(this)
                .setTitle("Delete Comment")
                .setMessage("Are you sure you want to delete this comment?")
                .setPositiveButton("Delete", (d, w) ->
                        commentsRef.child(c.commentId).removeValue())
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (commentsRef != null && listListener != null) {
            commentsRef.removeEventListener(listListener);
        }
    }

    // ===================== 数据模型 =====================
    public static class Comment {
        public String commentId;
        public String userId;
        public String userName;
        public String userAvatar;      // 可选
        public String content;
        public Object timestamp;       // ServerValue 或 long
        public Integer likeCount;
        public HashMap<String, Boolean> likes; // uid -> true

        public Comment() {}
    }

    // ===================== 适配器 =====================
    private static class CommentsAdapter extends RecyclerView.Adapter<CommentVH> {

        // 单方法回调接口（都能用 lambda）
        interface OnEditClick { void onEdit(Comment c); }
        interface OnDeleteClick { void onDelete(Comment c); }
        interface OnLikeClick { void onLike(String commentId); }

        private final List<Comment> list;
        private final String meUid;
        private final OnEditClick onEditClick;
        private final OnDeleteClick onDeleteClick;
        private final OnLikeClick onLikeClick;

        CommentsAdapter(List<Comment> list, String meUid,
                        OnEditClick onEditClick,
                        OnDeleteClick onDeleteClick,
                        OnLikeClick onLikeClick) {
            this.list = list;
            this.meUid = meUid;
            this.onEditClick = onEditClick;
            this.onDeleteClick = onDeleteClick;
            this.onLikeClick = onLikeClick;
        }

        @NonNull @Override
        public CommentVH onCreateViewHolder(@NonNull android.view.ViewGroup parent, int viewType) {
            android.view.View v = android.view.LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_comment, parent, false);
            return new CommentVH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull CommentVH h, int pos) {
            Comment c = list.get(pos);

            h.user.setText(isEmpty(c.userName) ? "User" : c.userName);
            h.content.setText(isEmpty(c.content) ? "" : c.content);
            h.time.setText(formatAgo(asLong(c.timestamp)));
            h.likeCount.setText(String.valueOf(c.likeCount == null ? 0 : c.likeCount));

            // 头像（若有 URL）
            if (!isEmpty(c.userAvatar)) {
                new LoadImageTask(h.avatar).execute(c.userAvatar);
            } else {
                h.avatar.setImageResource(R.drawable.ic_person_outline);
            }

            // 菜单：仅作者本人可见
            boolean isMine = c.userId != null && c.userId.equals(meUid);
            h.menu.setVisibility(isMine ? View.VISIBLE : View.GONE);
            h.menu.setOnClickListener(v -> {
                PopupMenu pm = new PopupMenu(v.getContext(), v);
                pm.getMenu().add("Edit");
                pm.getMenu().add("Delete");
                pm.setOnMenuItemClickListener(item -> {
                    CharSequence t = item.getTitle();
                    if ("Edit".contentEquals(t)) onEditClick.onEdit(c);
                    else if ("Delete".contentEquals(t)) onDeleteClick.onDelete(c);
                    return true;
                });
                pm.show();
            });

            // 点赞状态
            boolean likedByMe = c.likes != null && c.likes.containsKey(meUid);
            h.likeIcon.setImageResource(likedByMe ? R.drawable.ic_heart_filled : R.drawable.ic_heart_outline);

            // 点赞点击 -> 回调到 Activity 做事务
            h.likeIcon.setOnClickListener(v -> {
                if (c.commentId != null) onLikeClick.onLike(c.commentId);
            });
        }

        @Override public int getItemCount() { return list.size(); }

        // 工具
        private static boolean isEmpty(String s) { return s == null || s.trim().isEmpty(); }
        private static long asLong(Object ts) {
            if (ts == null) return 0L;
            if (ts instanceof Long) return (Long) ts;
            if (ts instanceof Double) return ((Double) ts).longValue();
            try { return Long.parseLong(String.valueOf(ts)); } catch (Exception ignored) {}
            return 0L;
        }
        private static String formatAgo(long ms) {
            if (ms <= 0) return "";
            long diffSec = Math.max(1, (System.currentTimeMillis() - ms) / 1000);
            if (diffSec < 60) return "just now";
            long min = diffSec / 60;
            if (min < 60) return min + " min ago";
            long hr = min / 60;
            if (hr < 24) return hr + " hrs ago";
            long d = hr / 24;
            return d + " days ago";
        }

        // 头像加载为圆形
        private static class LoadImageTask extends AsyncTask<String, Void, Bitmap> {
            private final ImageView target;
            LoadImageTask(ImageView target) { this.target = target; }

            @Override protected Bitmap doInBackground(String... urls) {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL(urls[0]).openConnection();
                    conn.setDoInput(true);
                    conn.connect();
                    try (InputStream in = conn.getInputStream()) {
                        Bitmap raw = BitmapFactory.decodeStream(in);
                        return cropCircle(raw);
                    }
                } catch (Exception ignored) {}
                return null;
            }

            @Override protected void onPostExecute(Bitmap bmp) {
                if (bmp != null && target != null) target.setImageBitmap(bmp);
                else if (target != null) target.setImageResource(R.drawable.ic_person_outline);
            }

            private static Bitmap cropCircle(Bitmap src) {
                if (src == null) return null;
                int size = Math.min(src.getWidth(), src.getHeight());
                Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(out);
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                canvas.drawCircle(size/2f, size/2f, size/2f, p);
                p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
                canvas.drawBitmap(src, 0, 0, p);
                return out;
            }
        }
    }

    private static class CommentVH extends RecyclerView.ViewHolder {
        ImageView avatar, menu, likeIcon;
        TextView user, time, content, likeCount;

        CommentVH(@NonNull View itemView) {
            super(itemView);
            avatar = itemView.findViewById(R.id.commentAvatar);
            menu = itemView.findViewById(R.id.commentMenu);       // item_comment.xml 里是 ImageView
            likeIcon = itemView.findViewById(R.id.likeIcon);
            user = itemView.findViewById(R.id.commentUser);
            time = itemView.findViewById(R.id.commentTime);
            content = itemView.findViewById(R.id.commentContent);
            likeCount = itemView.findViewById(R.id.likeCount);
        }
    }

    // ===================== 点赞事务（并发安全） =====================
    private void toggleLikeTransaction(String commentId) {
        DatabaseReference ref = commentsRef.child(commentId);
        final String me = currentUid;

        ref.runTransaction(new Transaction.Handler() {
            @NonNull @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                Comment c = currentData.getValue(Comment.class);
                if (c == null) return Transaction.success(currentData);
                if (c.likes == null) c.likes = new HashMap<>();

                boolean liked = c.likes.containsKey(me);
                if (liked) {
                    c.likes.remove(me);
                    c.likeCount = Math.max(0, (c.likeCount == null ? 0 : c.likeCount) - 1);
                } else {
                    c.likes.put(me, true);
                    c.likeCount = (c.likeCount == null ? 0 : c.likeCount) + 1;
                }
                currentData.setValue(c);
                return Transaction.success(currentData);
            }
            @Override public void onComplete(@Nullable DatabaseError error, boolean committed, @Nullable DataSnapshot currentData) {
                // UI 会被列表监听自动刷新
            }
        });
    }
}
