package com.example.novelapp;

import com.example.novelapp.util.AuthUtils;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.LayoutInflater;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;
import androidx.fragment.app.Fragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class BookReaderFragment extends Fragment {

    private static final String PREF = "reader_prefs";
    private static final String KEY_FONT = "font_size";
    private static final String KEY_BG   = "bg_index";

    private String bookId, bookTitle, authorUid, userId;
    private DatabaseReference chaptersRef, userRef, libraryRef;
    private TextView chapterTitle, chapterContent, btnPrevText, btnNextText, tvBookTitle, tvAuthorNote;
    private ImageButton btnAddToLibrary, btnBookmark, btnContents, btnSettings, btnComment;
    private SeekBar readingProgress;
    private LinearLayout bottomBar;
    private View topBar;
    private ImageView backButton;
    private NestedScrollView readingScrollView;
    private LinearLayout authorNoteSection;

    private final List<Chapter> chapterList = new ArrayList<>();
    private int currentChapterIndex = 0;

    private FirebaseAuth mAuth;
    private boolean barsVisible = false;
    private boolean autoAdvancedThisChapter = false; // 防止在顶/底重复触发

    // ---------- 自动翻章参数（更稳 & 不拦滑） ----------
    // 底部：到达进度 >=98% 或 剩余<=96dp，且向下滚，停留≥700ms 才下一章
    private static final int  AUTO_NEXT_PERCENT        = 98;
    private static final int  AUTO_NEXT_MARGIN_DP      = 96;
    private static final long AUTO_NEXT_DELAY_MS       = 700;

    // 顶部：到达进度 <=2% 或 顶部<=96dp，且向上滚，停留≥700ms 才上一章
    private static final int  AUTO_PREV_PERCENT        = 2;
    private static final int  AUTO_PREV_MARGIN_DP      = 96;
    private static final long AUTO_PREV_DELAY_MS       = 700;

    // 内容过短保护：小于该可滚动距离不自动翻章，避免误触（像素）
    private static final int  MIN_SCROLL_DISTANCE_PX   = 300;

    private boolean userDraggingScroll = false;   // 是否手指在滚动正文
    private boolean userDraggingSeekbar = false;  // 是否在拖 SeekBar
    private boolean scrollingDown       = false;  // 当前是否向下滚

    private final android.os.Handler autoHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private final Runnable autoAdvanceNextRunnable = () -> {
        if (!autoAdvancedThisChapter && isAtBottomThreshold()) {
            autoAdvancedThisChapter = true;
            showNextChapter();
        }
    };
    private final Runnable autoAdvancePrevRunnable = () -> {
        if (!autoAdvancedThisChapter && isAtTopThreshold()) {
            autoAdvancedThisChapter = true;
            showPreviousChapter();
        }
    };

    public static BookReaderFragment newInstance(String bookId, String bookTitle, String authorUid, String userId) {
        BookReaderFragment fragment = new BookReaderFragment();
        Bundle args = new Bundle();
        args.putString("bookId", bookId);
        args.putString("bookTitle", bookTitle);
        args.putString("authorUid", authorUid);
        args.putString("userId", userId);
        fragment.setArguments(args);
        return fragment;
    }

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable android.view.ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_reader_page, container, false);

        mAuth = FirebaseAuth.getInstance();

        if (getArguments() != null) {
            bookId = getArguments().getString("bookId");
            bookTitle = getArguments().getString("bookTitle");
            authorUid = getArguments().getString("authorUid");
            userId = getArguments().getString("userId");
        }

        if (bookId == null) {
            // 不再弹 Toast，静默返回
            return view;
        }

        // Firebase（仅初始化章节路径）
        FirebaseDatabase db = FirebaseDatabase.getInstance();
        chaptersRef = db.getReference("Chapters").child(bookId);

        // 绑定视图
        tvBookTitle = view.findViewById(R.id.readerBookTitle);
        chapterTitle = view.findViewById(R.id.chapterTitle);
        chapterContent = view.findViewById(R.id.readerTextView);
        authorNoteSection = view.findViewById(R.id.authorNoteSection);
        tvAuthorNote = view.findViewById(R.id.authorNoteView);
        btnPrevText = view.findViewById(R.id.btnPrevText);
        btnNextText = view.findViewById(R.id.btnNextText);
        btnAddToLibrary = view.findViewById(R.id.btnAddToLibrary);
        btnBookmark = view.findViewById(R.id.btnBookmark);
        btnContents = view.findViewById(R.id.btnContents);
        btnSettings = view.findViewById(R.id.btnSettings);
        btnComment  = view.findViewById(R.id.btnComment);
        readingProgress = view.findViewById(R.id.readingProgress);
        bottomBar = view.findViewById(R.id.bottomBar);
        topBar = view.findViewById(R.id.topBar);
        backButton = view.findViewById(R.id.backButton);
        readingScrollView = view.findViewById(R.id.readingScrollView);

        if (tvBookTitle != null && bookTitle != null) {
            tvBookTitle.setText(bookTitle);
        }

        // 登录相关按钮降级处理（未登录时仅提示）
        setupLoginSensitiveButtons();

        refreshLibraryIcon();

        // 加载章节
        loadChapters();

        // 点击事件
        btnPrevText.setOnClickListener(v -> showPreviousChapter());
        btnNextText.setOnClickListener(v -> showNextChapter());

        btnContents.setOnClickListener(v -> showContentsBottomSheet());

        btnSettings.setOnClickListener(v -> openSettingsBottomSheet());
        backButton.setOnClickListener(v -> requireActivity().getOnBackPressedDispatcher().onBackPressed());

        btnComment.setOnClickListener(v -> openChapterComments());

        // SeekBar/Scroll 同步 + 顶/底自动翻章（更稳），并合并手势监听（只 set 一次）
        setupScrollSeekAndGestures();

        // 进入时套用全局设定（字号/背景）
        applyGlobalReaderPrefs();

        return view;
    }

    private void setupLoginSensitiveButtons() {
        boolean loggedIn = AuthUtils.isLoggedIn();

        btnAddToLibrary.setOnClickListener(v -> {
            if (!AuthUtils.isLoggedIn()) { promptLogin(); return; }
            ensureUserRefs();
            toggleLibrary();
        });

        btnBookmark.setOnClickListener(v -> {
            if (!AuthUtils.isLoggedIn()) { promptLogin(); return; }
            toggleBookmark();
        });

        float alpha = loggedIn ? 1f : 0.45f;
        btnAddToLibrary.setAlpha(alpha);
        btnBookmark.setAlpha(alpha);
    }

    private void ensureUserRefs() {
        if (libraryRef != null && userRef != null) return;
        String uid = AuthUtils.safeUid();
        if (uid != null) {
            FirebaseDatabase db = FirebaseDatabase.getInstance();
            userRef    = db.getReference("Users").child(uid);
            libraryRef = db.getReference("Library").child(uid);
        }
    }

    private void promptLogin() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Login required")
                .setMessage("Please log in to use this feature.")
                .setPositiveButton("Go to Login", (d, w) -> {
                    startActivity(new Intent(requireContext(), ProfileActivity.class));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void applyGlobalReaderPrefs() {
        SharedPreferences sp = requireContext().getSharedPreferences(PREF, 0);
        float font = sp.getFloat(KEY_FONT, 21f);
        int bgIdx = sp.getInt(KEY_BG, 2);
        applyReaderSettings(bgIdx, font);
    }

    // 合并：单击切换顶部/底部栏 + 滚动方向/拖拽追踪（只设置一个 OnTouchListener）
    private void setupScrollSeekAndGestures() {
        // SeekBar
        readingProgress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                scrollToProgress(progress);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {
                userDraggingSeekbar = true;
                cancelAutoAdvanceAll();
            }
            @Override public void onStopTrackingTouch(SeekBar seekBar) {
                userDraggingSeekbar = false;
                maybeScheduleAutoAdvance();
            }
        });

        // Scroll change（不要设置第二个 OnTouchListener，避免覆盖）
        readingScrollView.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener)
                (v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
                    updateSeekBarFromScroll();
                    scrollingDown = (scrollY - oldScrollY) > 0;

                    if (userDraggingSeekbar) {
                        cancelAutoAdvanceAll();
                        return;
                    }

                    // 可滚动距离过短，不启用自动翻章
                    if (getMaxScrollY() < MIN_SCROLL_DISTANCE_PX) {
                        cancelAutoAdvanceAll();
                        return;
                    }

                    if (userDraggingScroll) {
                        if (scrollingDown && isAtBottomThreshold()) {
                            scheduleNext();
                        } else if (!scrollingDown && isAtTopThreshold()) {
                            schedulePrev();
                        } else {
                            cancelAutoAdvanceAll();
                        }
                    }
                });

        // 单击切换顶/底栏的手势
        GestureDetector tapDetector = new GestureDetector(getContext(),
                new GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onSingleTapUp(MotionEvent e) {
                        toggleBars();
                        // 返回 true 表示手势识别，但我们依然返回 false 让 ScrollView 继续处理
                        return true;
                    }
                });

        // 只设置一次 touch listener：跟踪手指状态 + 让 tapDetector 参与，但**总是返回 false**不拦滑
        readingScrollView.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_MOVE:
                    userDraggingScroll = true;
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    userDraggingScroll = false;
                    maybeScheduleAutoAdvance();
                    break;
            }
            tapDetector.onTouchEvent(ev);
            return false; // 关键：不拦截，交给 ScrollView 正常滚动
        });
    }

    private void toggleBars() {
        barsVisible = !barsVisible;
        if (topBar != null) topBar.setVisibility(barsVisible ? View.VISIBLE : View.GONE);
        if (bottomBar != null) bottomBar.setVisibility(barsVisible ? View.VISIBLE : View.GONE);
    }

    private void loadChapters() {
        chaptersRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                chapterList.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    Chapter chapter = ds.getValue(Chapter.class);
                    if (chapter != null && "published".equals(chapter.getStatus())) {
                        chapterList.add(chapter);
                    }
                }

                Collections.sort(chapterList, (a, b) -> {
                    int orderCompare = a.getOrderIndex().compareTo(b.getOrderIndex());
                    if (orderCompare == 0) return a.getTopic().compareToIgnoreCase(b.getTopic());
                    return orderCompare;
                });

                if (!chapterList.isEmpty()) {
                    currentChapterIndex = 0;
                    displayCurrentChapter();
                }
            }
            @Override public void onCancelled(@NonNull DatabaseError error) { }
        });
    }

    @SuppressLint("SetTextI18n")
    private void displayCurrentChapter() {
        if (chapterList.isEmpty() || currentChapterIndex < 0 || currentChapterIndex >= chapterList.size()) return;

        Chapter current = chapterList.get(currentChapterIndex);
        if (chapterTitle != null) chapterTitle.setText(current.getTopic());
        if (chapterContent != null) chapterContent.setText(current.getContent());

        // 作者留言（仅展示 pinned）
        if (authorNoteSection != null && tvAuthorNote != null) {
            String note = current.getAuthorNote();
            Boolean pinned = current.getAuthorNotePinned();
            if (pinned != null && pinned && note != null && !note.trim().isEmpty()) {
                tvAuthorNote.setText(note);
                authorNoteSection.setVisibility(View.VISIBLE);
            } else {
                authorNoteSection.setVisibility(View.GONE);
            }
        }

        // 重置滚动与进度
        readingScrollView.post(() -> {
            readingScrollView.scrollTo(0, 0);
            updateSeekBarFromScroll();
        });
        refreshBookmarkIcon();

        // 关键：进入新章节时重置自动翻章状态 & 取消任何待触发任务
        autoAdvancedThisChapter = false;
        cancelAutoAdvanceAll();
    }

    private void showNextChapter() {
        if (currentChapterIndex < chapterList.size() - 1) {
            currentChapterIndex++;
            displayCurrentChapter();
        } else {
            // 静默，不提示
        }
    }

    private void showPreviousChapter() {
        if (currentChapterIndex > 0) {
            currentChapterIndex--;
            displayCurrentChapter();
        } else {
            // 静默，不提示
        }
    }

    /** 打开 Contents / Bookmarks BottomSheet */
    private void showContentsBottomSheet() {
        if (chapterList.isEmpty()) return;

        String uid = FirebaseAuth.getInstance().getCurrentUser() != null
                ? FirebaseAuth.getInstance().getCurrentUser().getUid() : null;

        if (uid == null) {
            ContentsNotesBottomSheet sheet = ContentsNotesBottomSheet.newInstance(
                    chapterList, currentChapterIndex, new ArrayList<>(), index -> {
                        currentChapterIndex = index;
                        displayCurrentChapter();
                    });
            sheet.show(getParentFragmentManager(), "ContentsNotesBottomSheet");
            return;
        }

        DatabaseReference bmRef = FirebaseDatabase.getInstance().getReference("UserBookmarks")
                .child(uid).child(bookId);
        bmRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                ArrayList<Integer> bookmarked = new ArrayList<>();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    try {
                        int idx = Integer.parseInt(ds.getKey());
                        bookmarked.add(idx);
                    } catch (Exception ignored) {}
                }
                ContentsNotesBottomSheet sheet = ContentsNotesBottomSheet.newInstance(
                        chapterList, currentChapterIndex, bookmarked, index -> {
                            currentChapterIndex = index;
                            displayCurrentChapter();
                        });
                sheet.show(getParentFragmentManager(), "ContentsNotesBottomSheet");
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {
                ContentsNotesBottomSheet sheet = ContentsNotesBottomSheet.newInstance(
                        chapterList, currentChapterIndex, new ArrayList<>(), index -> {
                            currentChapterIndex = index;
                            displayCurrentChapter();
                        });
                sheet.show(getParentFragmentManager(), "ContentsNotesBottomSheet");
            }
        });
    }

    /** 打开按章评论 */
    private void openChapterComments() {
        Chapter current = (chapterList.isEmpty() ? null : chapterList.get(currentChapterIndex));
        Intent i = new Intent(requireContext(), ChapterCommentsActivity.class);
        i.putExtra("bookId", bookId);
        i.putExtra("chapterIndex", currentChapterIndex);
        i.putExtra("chapterTitle", current != null ? current.getTopic() : "");
        startActivity(i);
    }

    private int getMaxScrollY() {
        View child = readingScrollView.getChildAt(0);
        if (child == null) return 0;
        int contentHeight = child.getHeight();
        int containerHeight = readingScrollView.getHeight();
        return Math.max(0, contentHeight - containerHeight);
    }

    private void scrollToProgress(int progress) {
        readingScrollView.post(() -> {
            int max = getMaxScrollY();
            int targetY = (int) (max * (progress / 100f));
            readingScrollView.smoothScrollTo(0, targetY);
        });
    }

    private void updateSeekBarFromScroll() {
        int max = getMaxScrollY();
        int y = readingScrollView.getScrollY();
        int p = (max == 0) ? 0 : Math.min(100, Math.max(0, Math.round(100f * y / max)));
        readingProgress.setProgress(p);
    }

    private void openSettingsBottomSheet() {
        SettingsBottomSheet sheet = new SettingsBottomSheet((colorIndex, textSize) -> {
            SharedPreferences sp = requireContext().getSharedPreferences(PREF, 0);
            sp.edit().putFloat(KEY_FONT, textSize).putInt(KEY_BG, colorIndex).apply();
            applyReaderSettings(colorIndex, textSize);
        });
        sheet.show(getParentFragmentManager(), "SettingsBottomSheet");
    }

    private void applyReaderSettings(int colorIndex, float textSize) {
        if (chapterContent != null) {
            chapterContent.setTextSize(textSize);
        }
        if (tvAuthorNote != null) {
            tvAuthorNote.setTextSize(textSize);
        }
        if (readingScrollView != null) {
            int colorRes;
            switch (colorIndex) {
                case 1: colorRes = R.color.white; break;
                case 2: colorRes = R.color.brown04; break;
                case 3: colorRes = R.color.gray03; break;
                case 4: colorRes = R.color.yellow; break;
                case 5: colorRes = R.color.gray06; break;
                default: colorRes = R.color.brown04; break;
            }
            readingScrollView.setBackgroundColor(requireContext().getResources().getColor(colorRes));
            boolean dark = (colorIndex == 5);
            int fg = requireContext().getResources().getColor(dark ? R.color.white : R.color.black);

            if (chapterContent != null) chapterContent.setTextColor(fg);
            if (tvAuthorNote != null)   tvAuthorNote.setTextColor(fg);
        }
    }

    private void toggleLibrary() {
        String uid = AuthUtils.safeUid();
        if (uid == null || bookId == null) {
            promptLogin();
            return;
        }

        ensureUserRefs();
        DatabaseReference bookRef = libraryRef.child(bookId);

        bookRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    // 已在书架 → 移除
                    bookRef.removeValue();
                    btnAddToLibrary.setImageResource(R.drawable.ic_add_library);
                    Toast.makeText(getContext(), "Removed from Library", Toast.LENGTH_SHORT).show();
                } else {
                    // 未在书架 → 添加
                    bookRef.setValue(true);
                    btnAddToLibrary.setImageResource(R.drawable.ic_added_library);
                    Toast.makeText(getContext(), "Added to Library", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(getContext(), "Failed to update Library", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void toggleBookmark() {
        String uid = AuthUtils.safeUid();
        if (uid == null || bookId == null) {
            promptLogin();
            return;
        }

        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("UserBookmarks")
                .child(uid)
                .child(bookId)
                .child(String.valueOf(currentChapterIndex));

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (snapshot.exists()) {
                    // 已收藏 → 取消
                    ref.removeValue();
                    btnBookmark.setImageResource(R.drawable.ic_bookmark_off);
                    Toast.makeText(getContext(), "Bookmark removed", Toast.LENGTH_SHORT).show();
                } else {
                    // 未收藏 → 添加
                    Chapter cur = chapterList.get(currentChapterIndex);
                    ref.setValue(cur.getTopic() == null ? true : cur.getTopic());
                    btnBookmark.setImageResource(R.drawable.ic_bookmark_on);
                    Toast.makeText(getContext(), "Bookmark added", Toast.LENGTH_SHORT).show();
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(getContext(), "Failed to update Bookmark", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void refreshLibraryIcon() {
        String uid = AuthUtils.safeUid();
        if (uid == null || bookId == null) {
            btnAddToLibrary.setImageResource(R.drawable.ic_add_library);
            return;
        }
        ensureUserRefs();
        libraryRef.child(bookId).addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                boolean inLib = snapshot.exists();
                btnAddToLibrary.setImageResource(inLib ? R.drawable.ic_added_library : R.drawable.ic_add_library);
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    private void refreshBookmarkIcon() {
        String uid = AuthUtils.safeUid();
        if (uid == null || bookId == null) {
            btnBookmark.setImageResource(R.drawable.ic_bookmark_off);
            return;
        }
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("UserBookmarks")
                .child(uid).child(bookId).child(String.valueOf(currentChapterIndex));

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                boolean bookmarked = snapshot.exists();
                btnBookmark.setImageResource(bookmarked ? R.drawable.ic_bookmark_on : R.drawable.ic_bookmark_off);
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {}
        });
    }

    // -------------- 自动翻章工具 --------------

    private int dp(int dp) {
        return Math.round(dp * getResources().getDisplayMetrics().density);
    }

    private boolean isAtBottomThreshold() {
        int max = getMaxScrollY();
        if (max < MIN_SCROLL_DISTANCE_PX) return false;

        int y = readingScrollView.getScrollY();

        int progress = Math.round(100f * y / max);
        int marginPx = Math.max(dp(AUTO_NEXT_MARGIN_DP), Math.round(max * 0.05f)); // 5% 兜底

        boolean nearBottomByPixels  = (y >= max - marginPx);
        boolean nearBottomByPercent = (progress >= AUTO_NEXT_PERCENT);

        return (nearBottomByPixels || nearBottomByPercent) && scrollingDown && !userDraggingSeekbar;
    }

    private boolean isAtTopThreshold() {
        int max = getMaxScrollY();
        if (max < MIN_SCROLL_DISTANCE_PX) return false;

        int y = readingScrollView.getScrollY();

        int progress = Math.round(100f * y / max);
        int marginPx = Math.max(dp(AUTO_PREV_MARGIN_DP), Math.round(max * 0.05f)); // 5% 兜底

        boolean nearTopByPixels  = (y <= marginPx);
        boolean nearTopByPercent = (progress <= AUTO_PREV_PERCENT);

        return (nearTopByPixels || nearTopByPercent) && !scrollingDown && !userDraggingSeekbar;
    }

    private void maybeScheduleAutoAdvance() {
        if (userDraggingSeekbar) return;

        if (isAtBottomThreshold()) {
            scheduleNext();
        } else if (isAtTopThreshold()) {
            schedulePrev();
        } else {
            cancelAutoAdvanceAll();
        }
    }

    private void scheduleNext() {
        if (autoAdvancedThisChapter) return;
        cancelAutoAdvanceAll();
        autoHandler.postDelayed(autoAdvanceNextRunnable, AUTO_NEXT_DELAY_MS);
    }

    private void schedulePrev() {
        if (autoAdvancedThisChapter) return;
        cancelAutoAdvanceAll();
        autoHandler.postDelayed(autoAdvancePrevRunnable, AUTO_PREV_DELAY_MS);
    }

    private void cancelAutoAdvanceAll() {
        autoHandler.removeCallbacks(autoAdvanceNextRunnable);
        autoHandler.removeCallbacks(autoAdvancePrevRunnable);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        cancelAutoAdvanceAll();
    }
}
