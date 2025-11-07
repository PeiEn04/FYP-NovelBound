package com.example.novelapp;

import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.viewpager2.widget.ViewPager2;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;

/**
 * BookReadingActivity
 * - Hosts intro page (BookIntroFragment) and reader page (BookReaderFragment) in a vertical ViewPager2.
 * - Tracks reading time when user is actually on the reader page.
 * - Uploads accumulated reading duration to Firebase safely (with null checks).
 * - Marks user as unique reader in BookStats if reading time exceeds MIN_VALID_READING_TIME_MS.
 */
public class BookReadingActivity extends AppCompatActivity {

    public static final String EXTRA_BOOK_ID = "bookId";
    public static final String EXTRA_BOOK_TITLE = "bookTitle";
    public static final String EXTRA_BOOK_DESC = "bookDescription";
    public static final String EXTRA_AUTHOR_UID = "authorUid";
    public static final String EXTRA_COVER_URL = "coverUrl";
    public static final String EXTRA_USER_ID = "userId";

    // Minimum total reading time (per user per book) considered "real reader"
    public static final long MIN_VALID_READING_TIME_MS = 10 * 60 * 1000L; // 10 minutes

    private static final String TAG = "BookReadingActivity";

    private ViewPager2 viewPager;
    private BookPagerAdapter adapter;

    // Book / user metadata
    private String bookId;
    private String bookTitle;
    private String bookDesc;
    private String authorUid;
    private String coverUrl;
    private String userId;

    // Reading session timing
    private long sessionStartMs = 0L;
    private long intentStartMs = 0L; // optional: passed in by adapter just as reference

    // Track if user is/was actually in the reader page
    private boolean inReaderPage = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_book_reading);

        // ---- 1. 取 Intent 里的信息 -------------------------------------------------
        bookId    = getIntent().getStringExtra(EXTRA_BOOK_ID);
        bookTitle = getIntent().getStringExtra(EXTRA_BOOK_TITLE);
        bookDesc  = getIntent().getStringExtra(EXTRA_BOOK_DESC);
        authorUid = getIntent().getStringExtra(EXTRA_AUTHOR_UID);
        coverUrl  = getIntent().getStringExtra(EXTRA_COVER_URL);
        userId    = getIntent().getStringExtra(EXTRA_USER_ID);

        // userId 兜底：如果 adapter 没传，但当前用户其实是已登录的
        if ((userId == null || userId.isEmpty()) &&
                FirebaseAuth.getInstance().getCurrentUser() != null) {
            userId = FirebaseAuth.getInstance().getCurrentUser().getUid();
        }

        // 不是核心，但你之前有用到
        intentStartMs = getIntent().getLongExtra("startTimeMs", 0L);

        Log.d(TAG, "onCreate() bookId=" + bookId + " userId=" + userId);

        // ---- 2. 设置 ViewPager2 ----------------------------------------------------
        viewPager = findViewById(R.id.viewPager);
        viewPager.setOrientation(ViewPager2.ORIENTATION_VERTICAL);

        adapter = new BookPagerAdapter(
                this,
                BookIntroFragment.newInstance(bookId, bookTitle, authorUid, coverUrl, bookDesc),
                BookReaderFragment.newInstance(bookId, bookTitle, authorUid, userId)
        );
        viewPager.setAdapter(adapter);

        // 轻微视觉效果
        viewPager.setPageTransformer((page, position) -> {
            page.setAlpha(1f - Math.abs(position) * 0.08f);
            page.setTranslationY(position * 40);
        });

        // 如果一开始就停在阅读页（一般不会，但以防）
        if (viewPager.getCurrentItem() == 1) {
            startSession();
            inReaderPage = true;
        }

        // ---- 3. 翻页监听：我们只在“离开阅读页时”才 stop & upload -------------------
        viewPager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
            @Override
            public void onPageSelected(int position) {
                Log.d(TAG, "onPageSelected position=" + position);

                if (position == 1) {
                    inReaderPage = true;
                    startSession();
                    Log.d(TAG, "Entered reader page. sessionStartMs=" + sessionStartMs);
                } else {
                    if (inReaderPage) {
                        Log.d(TAG, "Leaving reader page, stopping session.");
                        stopSessionAndUploadIfNeeded();
                        inReaderPage = false;
                    } else {
                        Log.d(TAG, "Not previously in reader page, no session to stop.");
                    }
                }
            }
        });
    }

    /**
     * Called when entering the reader page.
     * If we don't already have an active session, start one.
     */
    private void startSession() {
        if (sessionStartMs == 0L) {
            sessionStartMs = System.currentTimeMillis();
            Log.d(TAG, "startSession() -> sessionStartMs=" + sessionStartMs);
        } else {
            Log.d(TAG, "startSession() skipped; already running. sessionStartMs=" + sessionStartMs);
        }
    }

    /**
     * Called when leaving the reader page OR activity going background/destroy.
     * - Computes this session duration.
     * - Updates Firebase safely (with null checks).
     * - Marks uniqueReaders if threshold reached.
     */
    private void stopSessionAndUploadIfNeeded() {
        if (sessionStartMs == 0L) {
            Log.d(TAG, "stopSessionAndUploadIfNeeded() -> no active session, return.");
            return;
        }

        long now = System.currentTimeMillis();
        long delta = now - sessionStartMs;
        sessionStartMs = 0L; // clear active session
        Log.d(TAG, "stopSessionAndUploadIfNeeded() delta=" + delta + "ms");

        if (delta <= 0) {
            Log.w(TAG, "Delta <= 0, skip upload.");
            return;
        }

        // 1. 尝试交给父 Activity（几乎不会触发，但保留以防你以后用嵌套 Activity）
        try {
            if (getParent() instanceof NovelReadingActivity) {
                Log.d(TAG, "Delegating to parent NovelReadingActivity.recordReadingSession()");
                ((NovelReadingActivity) getParent()).recordReadingSession(bookId, delta);
            }
        } catch (Exception e) {
            Log.w(TAG, "recordReadingSession via parent failed: " + e.getMessage());
        }

        // 2. 我们自己直接写 Firebase (fallback)
        //    但是！！！一定要确保 bookId / userId 都存在，否则会 .child(null) 崩溃
        if (bookId == null || bookId.isEmpty() || userId == null || userId.isEmpty()) {
            Log.e(TAG, "skip upload: missing bookId/userId. bookId=" + bookId
                    + " userId=" + userId
                    + " delta=" + delta);
            return;
        }

        Log.d(TAG, "Uploading readingDuration for user=" + userId + " book=" + bookId);

        DatabaseReference durRef = FirebaseDatabase.getInstance()
                .getReference("UserInteractions")
                .child(userId)
                .child(bookId)
                .child("readingDuration");

        durRef.runTransaction(new Transaction.Handler() {
            @NonNull
            @Override
            public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                Long prev = currentData.getValue(Long.class);
                if (prev == null) {
                    currentData.setValue(delta);
                } else {
                    currentData.setValue(prev + delta);
                }
                return Transaction.success(currentData);
            }

            @Override
            public void onComplete(
                    @androidx.annotation.Nullable DatabaseError error,
                    boolean committed,
                    @androidx.annotation.Nullable DataSnapshot currentData
            ) {
                if (!committed || currentData == null) {
                    Log.w(TAG, "Transaction not committed or null snapshot.");
                    return;
                }

                Long total = currentData.getValue(Long.class);
                Log.d(TAG, "Transaction committed. totalReading=" + total);

                if (total == null) return;

                // 达到阈值就把这个用户记为这本书的有效读者
                if (total >= MIN_VALID_READING_TIME_MS) {
                    Log.d(TAG, "Reading time >= threshold. Marking uniqueReaders.");

                    DatabaseReference ur = FirebaseDatabase.getInstance()
                            .getReference("BookStats")
                            .child(bookId)
                            .child("uniqueReaders")
                            .child(userId);

                    ur.setValue(true);
                }
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        // 如果当前正在阅读页，且会话在跑，先停一下
        if (inReaderPage) {
            Log.d(TAG, "onPause() while in reader page -> stopping session");
            stopSessionAndUploadIfNeeded();
            inReaderPage = false;
        } else {
            Log.d(TAG, "onPause() not in reader page -> nothing to stop");
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // 双保险：如果 activity 被杀之前还在阅读页，别忘了上报
        if (inReaderPage) {
            Log.d(TAG, "onDestroy() while in reader page -> stopping session");
            stopSessionAndUploadIfNeeded();
            inReaderPage = false;
        } else {
            Log.d(TAG, "onDestroy() not in reader page -> nothing to stop");
        }
    }

    /**
     * Called by BookIntroFragment when user taps "Read" in the synopsis bottom sheet.
     * Smoothly switches ViewPager to the reader page.
     */
    public void goToReaderPage() {
        if (viewPager != null) {
            viewPager.setCurrentItem(1, true);
        }
    }
}
