package com.example.novelapp;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ImageView;
import android.widget.ImageButton;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.switchmaterial.SwitchMaterial;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.database.MutableData;
import com.google.firebase.database.Transaction;

import android.text.Editable;
import android.text.Html;
import android.text.Layout;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.AlignmentSpan;
import android.text.style.BulletSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Full version with: paragraph auto-indent, global editor zoom (topic+content) persisted per author,
// paragraph-based alignment & bullets, bold/italic selection-based as before,
// content saved as HTML for reader plus plain text for compatibility.

public class WritingPageActivity extends AppCompatActivity {

    // ----- Incoming book context -----
    private String bookId;
    private String bookTitle;
    private String bookDescription;
    private String bookCoverUrl;
    private ArrayList<String> bookCategories;

    // ----- Chapter list / drawer -----
    private DrawerLayout drawerLayout;
    private RecyclerView chapterList;
    private List<Chapter> chapterDataList = new ArrayList<>();
    private ChapterAdapter chapterAdapter;
    private ImageView deleteIcon;
    private boolean selectionModeActive = false;
    private boolean scrollToTopAfterFetch = false;
    private ValueEventListener chaptersListener;

    // ----- Writing editor views -----
    private EditText topicEditText;
    private EditText contentEditText;     // main editor (Spannable)
    private EditText authorNoteEditText;  // author's note
    private SwitchMaterial swShowNote;

    // Bottom toolbar buttons
    private ImageButton btnFontDown, btnFontUp, btnBold, btnItalic, btnAlignLeft, btnAlignCenter, btnBullet;

    // Save state
    private boolean isPublished = false;
    private String currentChapterId = null;

    // Global editor zoom (applies to topic & content; author-side only)
    private static final float MIN_SCALE = 0.8f;
    private static final float MAX_SCALE = 2.0f;
    private static final float SCALE_STEP = 0.1f;
    private float editorScale = 1.0f;

    // authorId for persisting editor zoom
    private String authorId = "anon";

    // Guard for indent watcher (not strictly necessary with new logic but kept for safety)
    private boolean isHandlingIndent = false;

    // File import
    private static final int REQ_PICK_TXT = 10021;
    private static final int REQUEST_EDIT_BOOK = 1;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_writing_page); // ensure this matches your XML file name

        // ----- Get intent extras -----
        Intent intent = getIntent();
        bookId = intent.getStringExtra("bookId");
        bookTitle = intent.getStringExtra("bookTitle");
        bookDescription = intent.getStringExtra("bookDescription");
        bookCoverUrl = intent.getStringExtra("bookCoverUrl");
        bookCategories = intent.getStringArrayListExtra("bookCategories");
        boolean isNewChapter = intent.getBooleanExtra("isNewChapter", false);

        // Try resolve authorId (intent extra > FirebaseAuth uid > anon)
        String fromIntentAuthorId = intent.getStringExtra("authorId");
        if (fromIntentAuthorId != null && !fromIntentAuthorId.isEmpty()) {
            authorId = fromIntentAuthorId;
        } else {
            try {
                com.google.firebase.auth.FirebaseUser u = com.google.firebase.auth.FirebaseAuth.getInstance().getCurrentUser();
                if (u != null && u.getUid() != null) authorId = u.getUid();
            } catch (Exception ignore) {}
        }

        // ----- Init drawer & chapter list -----
        drawerLayout = findViewById(R.id.drawer_layout);
        chapterList = findViewById(R.id.chapterList);
        chapterAdapter = new ChapterAdapter(this, chapterDataList);
        chapterList.setLayoutManager(new LinearLayoutManager(this));
        chapterList.setAdapter(chapterAdapter);

        deleteIcon = findViewById(R.id.deleteChapterButton);
        ImageView menuIcon = findViewById(R.id.menuIcon);
        ImageView threeDotMenu = findViewById(R.id.threeDotMenu);
        TextView chapterCountTextView = findViewById(R.id.chapterCountTextView);
        TextView bookTitleInMenu = findViewById(R.id.bookTitleInMenu);
        TextView bookTitleTextView = findViewById(R.id.bookTitleTextView);
        if (bookTitle != null) {
            bookTitleInMenu.setText(bookTitle);
            bookTitleTextView.setText(bookTitle);
        }

        // ----- Bind writing views -----
        topicEditText = findViewById(R.id.topicEditText);
        contentEditText = findViewById(R.id.contentEditText);
        authorNoteEditText = findViewById(R.id.etAuthorNote);
        swShowNote = findViewById(R.id.swShowNote);

        // Bottom toolbar buttons
        btnFontDown   = findViewById(R.id.btnFontDown);
        btnFontUp     = findViewById(R.id.btnFontUp);
        btnBold       = findViewById(R.id.btnBold);
        btnItalic     = findViewById(R.id.btnItalic);
        btnAlignLeft  = findViewById(R.id.btnAlignLeft);
        btnAlignCenter= findViewById(R.id.btnAlignCenter);
        btnBullet     = findViewById(R.id.btnBullet);

        // ----- Listeners -----
        chapterAdapter.setOnItemClickListener(chapterId -> {
            drawerLayout.closeDrawer(findViewById(R.id.chapterPanel));
            loadChapterData(chapterId);
        });
        chapterAdapter.setOnLongItemClickListener(this::enableSelectionMode);

        deleteIcon.setOnClickListener(v -> deleteSelectedChapters());
        deleteIcon.setVisibility(View.GONE);

        menuIcon.setOnClickListener(v -> drawerLayout.openDrawer(findViewById(R.id.chapterPanel)));
        findViewById(R.id.backArrow).setOnClickListener(v -> onBackPressed());
        threeDotMenu.setOnClickListener(v -> openSettingsMenu());

        FloatingActionButton addChapterButton = findViewById(R.id.addChapterButton);
        addChapterButton.setOnClickListener(view -> {
            clearContent();

            int nextChapterNum = (chapterDataList == null || chapterDataList.isEmpty())
                    ? 1 : chapterDataList.size() + 1;

            String defaultTitle = "Chapter " + nextChapterNum + ": ";
            topicEditText.setText(defaultTitle);
            topicEditText.requestFocus();
            topicEditText.setSelection(defaultTitle.length());

            DatabaseReference chaptersRef = FirebaseDatabase.getInstance()
                    .getReference("Chapters")
                    .child(bookId);
            currentChapterId = chaptersRef.push().getKey();
            isPublished = false;

            if (drawerLayout.isDrawerOpen(findViewById(R.id.chapterPanel))) {
                drawerLayout.closeDrawer(findViewById(R.id.chapterPanel));
            }

            Toast.makeText(
                    WritingPageActivity.this,
                    "New chapter created",
                    Toast.LENGTH_SHORT
            ).show();

            fetchChapters(findViewById(R.id.chapterCountTextView));
        });

        FloatingActionButton saveButton = findViewById(R.id.saveButton);
        saveButton.setOnClickListener(v -> showSaveOptions());

        // ----- Rich editor setup -----
        setupAutoParagraphIndent(contentEditText);    // Enter indent + backspace merge behavior
        setupFirstParagraphIndentOnFocus(contentEditText); // indent immediately when focus if empty
        setupToolbarActions();                        // bold/italic (selection), align/bullets (paragraph), zoom (global)

        // Load persisted editor zoom for this author and apply
        editorScale = loadEditorScaleForAuthor(authorId, 1.0f);
        applyEditorScale(editorScale);

        // ----- Load chapters -----
        fetchChapters(chapterCountTextView);
        if (!isNewChapter) {
            loadLatestChapter();
        } else {
            clearContent();
        }
        startChaptersListener(chapterCountTextView);

        // 自动生成 Chapter 1 (仅当该书还没有章节时)
        DatabaseReference chaptersRef = FirebaseDatabase.getInstance().getReference("Chapters").child(bookId);
        chaptersRef.get().addOnCompleteListener(task -> {
            if (task.isSuccessful() && task.getResult() != null && !task.getResult().exists()) {
                clearContent();

                String firstChapterTitle = "Chapter 1: ";
                topicEditText.setText(firstChapterTitle);
                topicEditText.requestFocus();
                topicEditText.setSelection(firstChapterTitle.length());

                // 创建新的章节 ID
                currentChapterId = chaptersRef.push().getKey();
                isPublished = false;

                Toast.makeText(
                        WritingPageActivity.this,
                        "New book started — begin writing Chapter 1!",
                        Toast.LENGTH_SHORT
                ).show();
            }
        });

    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        DatabaseReference chaptersRef = FirebaseDatabase.getInstance().getReference("Chapters").child(bookId);
        if (chaptersListener != null) {
            chaptersRef.removeEventListener(chaptersListener);
            chaptersListener = null;
        }
    }

    // ---------------------------
    // Selection mode for deletion
    // ---------------------------

    private void enableSelectionMode() {
        selectionModeActive = true;
        deleteIcon.setVisibility(View.VISIBLE);
        findViewById(R.id.threeDotMenu).setVisibility(View.GONE);
    }

    private void disableSelectionMode() {
        selectionModeActive = false;
        deleteIcon.setVisibility(View.GONE);
        findViewById(R.id.threeDotMenu).setVisibility(View.VISIBLE);
        chapterAdapter.clearSelection();
    }

    private void deleteSelectedChapters() {
        List<String> selectedChapterIds = chapterAdapter.getSelectedChapterIds();
        if (selectedChapterIds == null || selectedChapterIds.isEmpty()) {
            Toast.makeText(this, "No chapters selected.", Toast.LENGTH_SHORT).show();
            return;
        }

        new AlertDialog.Builder(this)
                .setTitle("Confirm Deletion")
                .setMessage("Are you sure you want to delete the selected chapters? This action cannot be undone.")
                .setPositiveButton("Delete", (dialog, which) -> {
                    DatabaseReference chaptersRef = FirebaseDatabase.getInstance()
                            .getReference("Chapters").child(bookId);
                    DatabaseReference bookRef = FirebaseDatabase.getInstance()
                            .getReference("Books").child(bookId);

                    // 逐个处理：读 -> 事务减 wordCount（若需）-> 删
                    for (String chapterId : selectedChapterIds) {
                        DatabaseReference chapterRef = chaptersRef.child(chapterId);

                        chapterRef.get().addOnSuccessListener(snap -> {
                            if (!snap.exists()) {
                                // 不存在，直接跳过（或尝试 removeValue）
                                chapterRef.removeValue();
                                return;
                            }

                            String status = "draft";
                            long wc = 0L;

                            Object s = snap.child("status").getValue();
                            if (s instanceof String) status = (String) s;

                            Object w = snap.child("wordCount").getValue();
                            if (w instanceof Number) wc = ((Number) w).longValue();

                            // 只有已发布章节需要回滚 wordCount
                            if ("published".equals(status) && wc > 0L) {
                                long delta = -wc;
                                bookRef.child("wordCount").runTransaction(new Transaction.Handler() {
                                    @NonNull
                                    @Override
                                    public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                                        Long cur = currentData.getValue(Long.class);
                                        if (cur == null) cur = 0L;
                                        long next = cur + delta; // delta 为负
                                        if (next < 0) next = 0; // 兜底不为负
                                        currentData.setValue(next);
                                        return Transaction.success(currentData);
                                    }

                                    @Override
                                    public void onComplete(@Nullable DatabaseError error, boolean committed, @Nullable DataSnapshot currentData) {
                                        // 无论事务是否成功，都尝试删除章节；如果失败你也可以给个提示
                                        chapterRef.removeValue();
                                    }
                                });
                            } else {
                                // 草稿/无字数 → 直接删
                                chapterRef.removeValue();
                            }

                        }).addOnFailureListener(e -> {
                            // 读取失败也尝试直接删除，避免卡死
                            chaptersRef.child(chapterId).removeValue();
                        });
                    }

                    Toast.makeText(this, "Selected chapters deleted", Toast.LENGTH_SHORT).show();
                    disableSelectionMode();
                })
                .setNegativeButton("Cancel", (dialog, which) -> dialog.dismiss())
                .show();
    }

    // ---------------------------
    // Writing helpers: Indent & Zoom
    // ---------------------------

    // Indent first paragraph immediately on focus if empty or missing
    private void setupFirstParagraphIndentOnFocus(EditText editText) {
        editText.setOnFocusChangeListener((v, hasFocus) -> {
            if (!hasFocus) return;
            Editable ed = editText.getText();
            if (ed == null) return;
            if (ed.length() == 0) {
                ed.insert(0, "    ");
                editText.setSelection(2);
            } else if (ed.length() > 0 && ed.charAt(0) != ' ') {
                ed.insert(0, "    ");
            }
        });
    }

    // Auto indent on Enter; continuous backspace merge by removing next line's indent when newline is deleted
    private void setupAutoParagraphIndent(EditText editText) {
        editText.addTextChangedListener(new TextWatcher() {
            int lastStart = -1, lastBefore = 0, lastCount = 0;
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                lastStart = start; lastBefore = count; lastCount = after;
            }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable editable) {
                if (editable == null) return;

                if (lastBefore == 0 && lastCount == 1 && lastStart >= 0) {
                    if (lastStart < editable.length() && editable.charAt(lastStart) == '\n') {

                        // 检查是否是连续换行（用户已经空一行了）
                        boolean isDoubleEnter = lastStart > 0 && editable.charAt(lastStart - 1) == '\n';

                        if (!isDoubleEnter) {
                            // 如果不是连续换行 → 插入一个空行 + 四个空格缩进
                            editable.insert(lastStart + 1, "\n    ");
                            int sel = contentEditText.getSelectionStart();
                            if (sel == lastStart + 1) {
                                contentEditText.setSelection(lastStart + 5);
                            }
                        } else {
                            // 如果已经是连续换行 → 只插入四个空格
                            editable.insert(lastStart + 1, "    ");
                            int sel = contentEditText.getSelectionStart();
                            if (sel == lastStart + 1) {
                                contentEditText.setSelection(lastStart + 4);
                            }
                        }
                        return;
                    }
                }

                // (B) When deleting a newline, remove the two spaces that start the next line
                if (lastBefore > 0 && lastCount == 0 && lastStart >= 0) {
                    int pos = lastStart;
                    if (pos < editable.length()) {
                        if (editable.charAt(pos) == ' ' && pos + 1 < editable.length() && editable.charAt(pos + 1) == ' ') {
                            editable.delete(pos, pos + 2);
                        }
                    }
                }
            }
        });

        // Optional: when pressing backspace at the very start of a paragraph after two spaces, eat both at once
        editText.setOnKeyListener((v, keyCode, event) -> {
            if (event.getAction() == android.view.KeyEvent.ACTION_DOWN
                    && keyCode == android.view.KeyEvent.KEYCODE_DEL) {
                int pos = editText.getSelectionStart();
                if (pos >= 2) {
                    Editable ed = editText.getText();
                    boolean beforeIsSpacePair = ed.charAt(pos - 1) == ' ' && ed.charAt(pos - 2) == ' ';
                    boolean isParagraphStart = (pos - 2 == 0) || (pos - 3 >= 0 && ed.charAt(pos - 3) == '\n');
                    if (beforeIsSpacePair && isParagraphStart) {
                        ed.delete(pos - 2, pos);
                        return true;
                    }
                }
            }
            return false;
        });
    }

    // Apply zoom to topic & content
    private void applyEditorScale(float scale) {
        float topicSp = 18f * scale;   // base from XML
        float contentSp = 17f * scale; // base from XML
        topicEditText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, topicSp);
        contentEditText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, contentSp);
    }

    private float loadEditorScaleForAuthor(String aid, float def) {
        android.content.SharedPreferences sp = getSharedPreferences("writer_prefs", MODE_PRIVATE);
        return sp.getFloat("editor_scale_" + aid, def);
    }

    private void saveEditorScaleForAuthor(String aid, float scale) {
        android.content.SharedPreferences sp = getSharedPreferences("writer_prefs", MODE_PRIVATE);
        sp.edit().putFloat("editor_scale_" + aid, scale).apply();
    }

    // ---------------------------
    // Toolbar actions
    // ---------------------------

    private void setupToolbarActions() {
        // Bold (selection-based; unchanged as requested)
        btnBold.setOnClickListener(v -> withSelection(contentEditText, (s, e) ->
                toggleSpan(contentEditText.getText(), s, e,
                        span -> (span instanceof StyleSpan) && ((StyleSpan) span).getStyle() == Typeface.BOLD,
                        () -> new StyleSpan(Typeface.BOLD))
        ));

        // Italic (selection-based; unchanged as requested)
        btnItalic.setOnClickListener(v -> withSelection(contentEditText, (s, e) ->
                toggleSpan(contentEditText.getText(), s, e,
                        span -> (span instanceof StyleSpan) && ((StyleSpan) span).getStyle() == Typeface.ITALIC,
                        () -> new StyleSpan(Typeface.ITALIC))
        ));

        // Global zoom up/down (topic + content); persisted per author
        btnFontUp.setOnClickListener(v -> {
            editorScale = Math.min(MAX_SCALE, editorScale + SCALE_STEP);
            applyEditorScale(editorScale);
            saveEditorScaleForAuthor(authorId, editorScale);
        });
        btnFontDown.setOnClickListener(v -> {
            editorScale = Math.max(MIN_SCALE, editorScale - SCALE_STEP);
            applyEditorScale(editorScale);
            saveEditorScaleForAuthor(authorId, editorScale);
        });

        // Paragraph-based alignment: operates on current paragraph if no selection,
        // or on all paragraphs touched by the selection.
        btnAlignLeft.setOnClickListener(v -> alignParagraphs(Layout.Alignment.ALIGN_NORMAL));
        btnAlignCenter.setOnClickListener(v -> alignParagraphs(Layout.Alignment.ALIGN_CENTER));

        // Paragraph-based bullets: toggle bullets for all paragraphs in selection,
        // or current paragraph if no selection.
        btnBullet.setOnClickListener(v -> toggleBulletsByParagraphs());
    }

    // ----- selection & span helpers -----

    private interface SelectionAction { void run(int start, int end); }
    private interface SpanMatcher { boolean match(Object span); }
    private interface SpanFactory { Object create(); }

    private void withSelection(EditText et, SelectionAction action) {
        int start = et.getSelectionStart();
        int end = et.getSelectionEnd();
        if (start < 0 || end < 0 || start == end) return;
        int s = Math.min(start, end);
        int e = Math.max(start, end);
        action.run(s, e);
    }

    private void toggleSpan(Editable text, int start, int end, SpanMatcher isMatch, SpanFactory spanFactory) {
        Object[] spans = text.getSpans(start, end, Object.class);
        List<Object> matches = new ArrayList<>();
        for (Object sp : spans) if (isMatch.match(sp)) matches.add(sp);
        if (!matches.isEmpty()) {
            for (Object sp : matches) text.removeSpan(sp);
        } else {
            Object span = spanFactory.create();
            text.setSpan(span, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private <T> void applyExclusiveSpanReplace(Editable text, int start, int end, Class<T> cls, Object newSpan) {
        T[] existing = text.getSpans(start, end, cls);
        for (T sp : existing) text.removeSpan(sp);
        text.setSpan(newSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private int lastIndexOf(CharSequence s, char ch, int from) {
        if (from >= s.length()) from = s.length() - 1;
        for (int i = from; i >= 0; i--) if (s.charAt(i) == ch) return i;
        return -1;
    }
    private int indexOf(CharSequence s, char ch, int from) {
        for (int i = Math.max(0, from); i < s.length(); i++) if (s.charAt(i) == ch) return i;
        return -1;
    }

    // ----- paragraph utils -----

    private int[] getParagraphRangeForIndex(CharSequence cs, int index) {
        int pStart = lastIndexOf(cs, '\n', index - 1);
        pStart = (pStart == -1) ? 0 : pStart + 1;
        int pEndNl = indexOf(cs, '\n', index);
        int pEnd = (pEndNl == -1) ? cs.length() : pEndNl;
        return new int[]{pStart, pEnd};
    }

    private List<int[]> getParagraphRangesForSelection(EditText et) {
        List<int[]> ranges = new ArrayList<>();
        int start = et.getSelectionStart();
        int end = et.getSelectionEnd();
        if (start < 0 || end < 0) return ranges;
        int s = Math.min(start, end);
        int e = Math.max(start, end);
        CharSequence cs = et.getText();

        // expand to include all paragraphs touched by [s,e)
        int pStart = lastIndexOf(cs, '\n', s - 1);
        pStart = (pStart == -1) ? 0 : pStart + 1;
        int pEndNl = indexOf(cs, '\n', e);
        int pEnd = (pEndNl == -1) ? cs.length() : pEndNl;

        int cursor = pStart;
        while (cursor <= pEnd) {
            int nl = indexOf(cs, '\n', cursor);
            int lineEnd = (nl == -1 || nl > pEnd) ? pEnd : nl;
            ranges.add(new int[]{cursor, lineEnd});
            if (nl == -1 || nl >= pEnd) break;
            cursor = nl + 1;
        }
        return ranges;
    }

    // ----- alignment by paragraphs -----

    private void alignParagraphs(Layout.Alignment alignment) {
        Editable text = contentEditText.getText();
        int selStart = contentEditText.getSelectionStart();
        int selEnd = contentEditText.getSelectionEnd();
        if (selStart == selEnd) {
            // no selection: align current paragraph
            int[] range = getParagraphRangeForIndex(text, selStart);
            applyExclusiveSpanReplace(text, range[0], range[1],
                    AlignmentSpan.class, new AlignmentSpan.Standard(alignment));
            contentEditText.setSelection(Math.min(range[1], text.length()));
        } else {
            // selection: align all paragraphs touched
            for (int[] r : getParagraphRangesForSelection(contentEditText)) {
                applyExclusiveSpanReplace(text, r[0], r[1],
                        AlignmentSpan.class, new AlignmentSpan.Standard(alignment));
            }
            contentEditText.setSelection(selEnd);
        }
    }

    // ----- bullets by paragraphs (toggle) -----

    private void toggleBulletsByParagraphs() {
        Editable text = contentEditText.getText();
        int selStart = contentEditText.getSelectionStart();
        int selEnd = contentEditText.getSelectionEnd();

        List<int[]> ranges;
        if (selStart == selEnd) {
            ranges = new ArrayList<>();
            ranges.add(getParagraphRangeForIndex(text, selStart));
        } else {
            ranges = getParagraphRangesForSelection(contentEditText);
        }

        // Decide toggle mode: if all selected paragraphs already have bullets, remove; else add to all.
        boolean allBulleted = true;
        for (int[] r : ranges) {
            BulletSpan[] existing = text.getSpans(r[0], r[1], BulletSpan.class);
            if (existing == null || existing.length == 0) {
                allBulleted = false;
                break;
            }
        }

        for (int[] r : ranges) {
            BulletSpan[] existing = text.getSpans(r[0], r[1], BulletSpan.class);
            if (allBulleted) {
                // remove bullets
                for (BulletSpan sp : existing) text.removeSpan(sp);
            } else {
                // add bullet
                if (existing == null || existing.length == 0) {
                    text.setSpan(new BulletSpan(24), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }

        // move caret to end of last affected paragraph for stability
        int end = ranges.get(ranges.size() - 1)[1];
        contentEditText.setSelection(Math.min(end, text.length()));
    }

    // ---------------------------
    // Save / Load chapter
    // ---------------------------

    private void showSaveOptions() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Save Options")
                .setMessage("Choose how you want to save this chapter:");
        if (!isPublished) {
            builder.setPositiveButton("Save Only", (dialog, which) -> saveChapter("draft"));
        }
        builder.setNegativeButton("Save & Upload", (dialog, which) -> saveChapter("published"));
        builder.show();
    }

    private void saveChapter(String newStatus) {
        DatabaseReference chaptersRef = FirebaseDatabase.getInstance()
                .getReference("Chapters").child(bookId);

        String chapterId = (currentChapterId != null) ? currentChapterId : chaptersRef.push().getKey();
        if (chapterId == null) {
            Toast.makeText(this, "Failed to create chapter id.", Toast.LENGTH_SHORT).show();
            return;
        }

        String topic = safeText(topicEditText);

        Spanned spanned = contentEditText.getText();
        String contentHtml = Html.toHtml(spanned, Html.TO_HTML_PARAGRAPH_LINES_CONSECUTIVE);
        String contentPlain = Html.fromHtml(contentHtml, Html.FROM_HTML_MODE_LEGACY).toString();

        String authorNote = safeText(authorNoteEditText);
        boolean showNote = (swShowNote != null && swShowNote.isChecked());

        long newWordCount = estimateWordCount(contentPlain);

        DatabaseReference chapterRef = chaptersRef.child(chapterId);
        DatabaseReference bookRef = FirebaseDatabase.getInstance()
                .getReference("Books").child(bookId);

        // 先读取旧状态/字数，算 delta
        chapterRef.get().addOnSuccessListener(oldSnap -> {
            String oldStatus = "draft";
            long oldWordCount = 0L;

            if (oldSnap.exists()) {
                Object s = oldSnap.child("status").getValue();
                if (s instanceof String) oldStatus = (String) s;

                Object wc = oldSnap.child("wordCount").getValue();
                if (wc instanceof Number) oldWordCount = ((Number) wc).longValue();
            }

            long oldContribution = "published".equals(oldStatus) ? oldWordCount : 0L;
            long newContribution = "published".equals(newStatus) ? newWordCount : 0L;
            long delta = newContribution - oldContribution;

            // 先更新章节
            Map<String, Object> chapterData = new HashMap<>();
            chapterData.put("chapterId", chapterId);
            chapterData.put("topic", topic);
            chapterData.put("content", contentPlain);
            chapterData.put("contentHtml", contentHtml);
            chapterData.put("status", newStatus);
            chapterData.put("timestamp", System.currentTimeMillis());
            chapterData.put("authorNote", showNote ? authorNote : "");
            chapterData.put("authorNotePinned", showNote);
            chapterData.put("wordCount", newWordCount);

            chapterRef.updateChildren(chapterData).addOnCompleteListener(task -> {
                if (!task.isSuccessful()) {
                    Toast.makeText(WritingPageActivity.this, "Failed to save chapter.", Toast.LENGTH_SHORT).show();
                    return;
                }

                // 再用事务把 delta 加到 Books/{bookId}/wordCount（并发安全）
                if (delta != 0L) {
                    bookRef.child("wordCount").runTransaction(new Transaction.Handler() {
                        @NonNull
                        @Override
                        public Transaction.Result doTransaction(@NonNull MutableData currentData) {
                            Long cur = currentData.getValue(Long.class);
                            if (cur == null) cur = 0L;
                            currentData.setValue(cur + delta);
                            return Transaction.success(currentData);
                        }

                        @Override
                        public void onComplete(@Nullable DatabaseError error, boolean committed, @Nullable DataSnapshot currentData) {
                            // 失败也不影响章节保存，但你可以 Toast 一下
                            if (error != null) {
                                Toast.makeText(WritingPageActivity.this, "Saved, but failed to update word count.", Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                }

                Toast.makeText(WritingPageActivity.this, "Chapter saved as " + newStatus, Toast.LENGTH_SHORT).show();
                isPublished = "published".equals(newStatus);
                currentChapterId = chapterId;
                fetchChapters(findViewById(R.id.chapterCountTextView));
            });

        }).addOnFailureListener(e ->
                Toast.makeText(WritingPageActivity.this, "Failed to read chapter for diff.", Toast.LENGTH_SHORT).show()
        );
    }

    /** 估算字/词数（对中英文混排更稳） */
    private long estimateWordCount(String plain) {
        if (plain == null) return 0L;
        String s = plain.replaceAll("[\\u00A0\\s]+", " ").trim();
        if (s.isEmpty()) return 0L;

        String[] words = s.split("\\s+");
        long englishLike = 0L;
        for (String w : words) {
            if (w.matches(".*[A-Za-z0-9].*")) englishLike++;
        }
        long cjkChars = s.replaceAll("\\s+", "")
                .replaceAll("[\\p{Punct}]", "")
                .length();

        return Math.max(englishLike, cjkChars);
    }

    private void loadChapterData(String chapterId) {
        currentChapterId = chapterId;
        DatabaseReference chapterRef = FirebaseDatabase.getInstance().getReference("Chapters").child(bookId).child(chapterId);
        chapterRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                String topic = snapshot.child("topic").getValue(String.class);
                String contentHtml = snapshot.child("contentHtml").getValue(String.class);
                String contentPlain = snapshot.child("content").getValue(String.class);
                String status = snapshot.child("status").getValue(String.class);
                String authorNote = snapshot.child("authorNote").getValue(String.class);
                Boolean pinned = snapshot.child("authorNotePinned").getValue(Boolean.class);

                if (topic != null) topicEditText.setText(topic);
                if (contentHtml != null && !contentHtml.isEmpty()) {
                    Spanned sp = Html.fromHtml(contentHtml, Html.FROM_HTML_MODE_LEGACY);
                    contentEditText.setText(sp);
                } else {
                    contentEditText.setText(contentPlain != null ? contentPlain : "");
                }
                isPublished = "published".equals(status);

                if (authorNoteEditText != null) authorNoteEditText.setText(authorNote != null ? authorNote : "");
                if (swShowNote != null) swShowNote.setChecked(pinned != null ? pinned : false);
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(WritingPageActivity.this, "Failed to load chapter data", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void loadLatestChapter() {
        DatabaseReference chaptersRef = FirebaseDatabase.getInstance().getReference("Chapters").child(bookId);
        chaptersRef.orderByChild("timestamp").limitToLast(1).get().addOnCompleteListener(task -> {
            if (task.isSuccessful() && task.getResult() != null && task.getResult().exists()) {
                for (DataSnapshot chapterSnapshot : task.getResult().getChildren()) {
                    currentChapterId = chapterSnapshot.getKey();
                    String topic = chapterSnapshot.child("topic").getValue(String.class);
                    String contentHtml = chapterSnapshot.child("contentHtml").getValue(String.class);
                    String contentPlain = chapterSnapshot.child("content").getValue(String.class);
                    String status = chapterSnapshot.child("status").getValue(String.class);
                    String authorNote = chapterSnapshot.child("authorNote").getValue(String.class);
                    Boolean pinned = chapterSnapshot.child("authorNotePinned").getValue(Boolean.class);

                    if (topic != null) topicEditText.setText(topic);
                    if (contentHtml != null && !contentHtml.isEmpty()) {
                        Spanned sp = Html.fromHtml(contentHtml, Html.FROM_HTML_MODE_LEGACY);
                        contentEditText.setText(sp);
                    } else {
                        contentEditText.setText(contentPlain != null ? contentPlain : "");
                    }
                    isPublished = "published".equals(status);

                    if (authorNoteEditText != null) authorNoteEditText.setText(authorNote != null ? authorNote : "");
                    if (swShowNote != null) swShowNote.setChecked(pinned != null ? pinned : false);
                }
            } else {
                Toast.makeText(WritingPageActivity.this, "No chapters found for this book.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    // ---------------------------
    // Chapter list fetch / listen
    // ---------------------------

    private void fetchChapters(TextView chapterCountTextView) {
        DatabaseReference chaptersRef = FirebaseDatabase.getInstance().getReference("Chapters").child(bookId);
        chaptersRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                chapterDataList.clear();
                for (DataSnapshot chapterSnapshot : snapshot.getChildren()) {
                    Chapter chapter = chapterSnapshot.getValue(Chapter.class);
                    if (chapter != null) chapterDataList.add(chapter);
                }
                java.util.Collections.sort(chapterDataList, (a, b) -> a.getOrderIndex().compareTo(b.getOrderIndex()));
                chapterAdapter.notifyDataSetChanged();
                chapterCountTextView.setText("Chapters(" + chapterDataList.size() + ")");
                if (chapterList != null) chapterList.post(() -> chapterList.scrollToPosition(0));
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(WritingPageActivity.this, "Failed to load chapters.", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void startChaptersListener(TextView chapterCountTextView) {
        DatabaseReference chaptersRef = FirebaseDatabase.getInstance().getReference("Chapters").child(bookId);
        if (chaptersListener != null) chaptersRef.removeEventListener(chaptersListener);

        chaptersListener = new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                chapterDataList.clear();
                for (DataSnapshot ds : snapshot.getChildren()) {
                    Chapter c = ds.getValue(Chapter.class);
                    if (c != null) chapterDataList.add(c);
                }
                java.util.Collections.sort(chapterDataList, (a, b) -> a.getOrderIndex().compareTo(b.getOrderIndex()));
                chapterAdapter.notifyDataSetChanged();
                chapterCountTextView.setText("Chapters(" + chapterDataList.size() + ")");

                if (scrollToTopAfterFetch && chapterList != null) {
                    chapterList.post(() -> {
                        chapterList.scrollToPosition(0);
                        scrollToTopAfterFetch = false;
                    });
                }
            }
            @Override public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(WritingPageActivity.this, "Failed to load chapters.", Toast.LENGTH_SHORT).show();
            }
        };
        chaptersRef.addValueEventListener(chaptersListener);
    }

    // ---------------------------
    // Misc existing features
    // ---------------------------

    private void clearContent() {
        if (topicEditText != null) topicEditText.setText("");
        if (contentEditText != null) contentEditText.setText("");
        if (authorNoteEditText != null) authorNoteEditText.setText("");
        if (swShowNote != null) swShowNote.setChecked(true);
        isPublished = false;
        currentChapterId = null;
    }

    private void openSearchAndReplaceDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_search_replace, null);
        builder.setView(dialogView);

        EditText searchField = dialogView.findViewById(R.id.searchField);
        EditText replaceField = dialogView.findViewById(R.id.replaceField);

        builder.setPositiveButton("Replace", (dialog, which) -> {
            String searchText = searchField.getText().toString();
            String replaceText = replaceField.getText().toString();
            replaceTextInContent(searchText, replaceText);
        });
        builder.setNegativeButton("Cancel", null);
        builder.show();
    }

    private void replaceTextInContent(String searchText, String replaceText) {
        String content = contentEditText.getText().toString();
        String newContent = content.replace(searchText, replaceText);
        contentEditText.setText(newContent);
    }

    private void confirmClearContext() {
        new AlertDialog.Builder(this)
                .setTitle("Clear Content?")
                .setMessage("Are you sure you want to clear the entire content?")
                .setPositiveButton("Yes", (dialog, which) -> contentEditText.setText(""))
                .setNegativeButton("No", null)
                .show();
    }

    private void pickTxtFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("text/plain");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, REQ_PICK_TXT);
    }

    private String readTextFromUri(android.net.Uri uri) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (java.io.InputStream in = getContentResolver().openInputStream(uri);
             java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) sb.append(line).append("\n");
        }
        return sb.toString();
    }

    private static class ParsedChapter {
        String title;
        String body;
        ParsedChapter(String t, String b) { title = t; body = b; }
    }

    private List<ParsedChapter> parseChaptersFromTxt(String raw) {
        String text = raw.replace("\r\n", "\n").replace("\r", "\n");
        String headerRegex = "(?im)^[ \\t]*\\b(?:chapter|chap\\.|ch\\.)\\b\\s*(\\d+|[ivxlcdm]+)\\b.*$";
        java.util.regex.Pattern p = java.util.regex.Pattern.compile(headerRegex);
        java.util.regex.Matcher m = p.matcher(text);

        List<Integer> starts = new ArrayList<>();
        List<String> titles = new ArrayList<>();
        while (m.find()) {
            starts.add(m.start());
            titles.add(text.substring(m.start(), m.end()).trim());
        }

        List<ParsedChapter> out = new ArrayList<>();
        if (starts.isEmpty()) {
            out.add(new ParsedChapter("Chapter 1", text.trim()));
            return out;
        }
        for (int i = 0; i < starts.size(); i++) {
            int from = starts.get(i);
            int to = (i + 1 < starts.size()) ? starts.get(i + 1) : text.length();
            String header = titles.get(i);
            int lineEnd = text.indexOf('\n', from);
            int bodyStart = (lineEnd >= 0) ? lineEnd + 1 : from;
            String body = text.substring(bodyStart, to).trim();
            String safeTitle = normalizeHeader(header, i);
            if (body.isEmpty()) body = "(empty)";
            out.add(new ParsedChapter(safeTitle, body));
        }
        return out;
    }

    private String normalizeHeader(String header, int idx) {
        String h = header.replaceAll("(?im)^\\s+|\\s+$", "");
        h = h.replaceAll("(?i)^ch\\.|(?i)^chap\\.|(?i)^chapter", "Chapter");
        return "Chapter " + (idx + 1);
    }

    private void showManageStatusDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Manage Novel Status")
                .setMessage("These actions are irreversible. Choose one to continue:")
                .setPositiveButton("Mark as Completed", (d, w) -> {
                    showPasswordDialog("complete"); // 完结路径
                })
                .setNegativeButton("Delete Permanently", (d, w) -> {
                    showPasswordDialog("delete");   // 删除路径
                })
                .setNeutralButton("Cancel", null)
                .show();
    }

    private void showPasswordDialog(String action) {
        final EditText et = new EditText(this);
        et.setHint("Enter account password");
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);

        new AlertDialog.Builder(this)
                .setTitle("Confirm with Password")
                .setMessage("For security, please re-enter your account password.")
                .setView(et)
                .setPositiveButton("Confirm", (d, w) -> {
                    String pwd = et.getText().toString().trim();
                    if (pwd.isEmpty()) {
                        Toast.makeText(this, "Password required.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    reauthenticateAndRun(pwd, () -> {
                        if ("complete".equals(action)) {
                            markBookCompletedWithCheck(bookId);  // 先内容检查再完结
                        } else {
                            confirmDeleteThenRun(bookId);        // 再弹一次最终确认
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void reauthenticateAndRun(String password, Runnable onOk) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || user.getEmail() == null) {
            Toast.makeText(this, "Not logged in with email/password.", Toast.LENGTH_SHORT).show();
            return;
        }
        AuthCredential cred = EmailAuthProvider.getCredential(user.getEmail(), password);
        user.reauthenticate(cred)
                .addOnSuccessListener(unused -> onOk.run())
                .addOnFailureListener(e ->
                        Toast.makeText(this, "Auth failed: " + e.getMessage(), Toast.LENGTH_SHORT).show()
                );
    }

    private void markBookCompletedWithCheck(String bookId) {
        DatabaseReference chaptersRef = FirebaseDatabase.getInstance()
                .getReference("Chapters").child(bookId);

        // 查有没有至少 1 篇已发布章节
        chaptersRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override public void onDataChange(@NonNull DataSnapshot snap) {
                boolean hasPublished = false;
                for (DataSnapshot c : snap.getChildren()) {
                    String status = String.valueOf(c.child("status").getValue());
                    if ("published".equalsIgnoreCase(status)) {
                        hasPublished = true;
                        break;
                    }
                }
                if (!hasPublished) {
                    Toast.makeText(WritingPageActivity.this,
                            "You can't mark as completed without any published chapter.",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                // 通过检查，允许完结
                DatabaseReference bookRef = FirebaseDatabase.getInstance()
                        .getReference("Books").child(bookId);
                Map<String, Object> updates = new HashMap<>();
                updates.put("completed", true);
                updates.put("completedAt", ServerValue.TIMESTAMP); // 可选：记录完结时间
                bookRef.updateChildren(updates)
                        .addOnSuccessListener(u -> Toast.makeText(WritingPageActivity.this,
                                "Marked as completed.", Toast.LENGTH_SHORT).show())
                        .addOnFailureListener(e -> Toast.makeText(WritingPageActivity.this,
                                "Failed: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }

            @Override public void onCancelled(@NonNull DatabaseError error) {
                Toast.makeText(WritingPageActivity.this, error.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void confirmDeleteThenRun(String bookId) {
        new AlertDialog.Builder(this)
                .setTitle("Delete Permanently")
                .setMessage("This action cannot be undone. Are you absolutely sure?")
                .setPositiveButton("Delete", (dialog, which) -> deleteNovelEverywhere(bookId))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void deleteNovelEverywhere(String bookId) {
        DatabaseReference root = FirebaseDatabase.getInstance().getReference();

        Task<Void> tBooks   = root.child("Books").child(bookId).removeValue();
        Task<Void> tChaps   = root.child("Chapters").child(bookId).removeValue();
        Task<Void> tReviews = root.child("BookReviews").child(bookId).removeValue();
        Task<Void> tStats   = root.child("BookStats").child(bookId).removeValue();

        // 可选：删除所有用户的交互（数据量大建议云函数做；这里做一个安全的“当前作者自己”的清理示例）
        String uid = FirebaseAuth.getInstance().getUid();
        Task<Void> tMyInteractions = (uid == null)
                ? Tasks.forResult(null)
                : root.child("UserInteractions").child(uid).child(bookId).removeValue();

        Tasks.whenAll(tBooks, tChaps, tReviews, tStats, tMyInteractions)
                .addOnSuccessListener(unused -> {
                    Toast.makeText(this, "Novel deleted successfully.", Toast.LENGTH_SHORT).show();
                    Intent intent = new Intent();
                    intent.putExtra("deletedBookId", bookId);
                    setResult(RESULT_OK, intent);
                    finish();
                })
                .addOnFailureListener(e -> {
                    Toast.makeText(this, "Failed to delete: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void openSettingsMenu() {
        View view = getLayoutInflater().inflate(R.layout.bottom_sheet_menu, null);
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        dialog.setContentView(view);

        view.findViewById(R.id.editDetailsButton).setOnClickListener(v -> {
            Intent editIntent = new Intent(this, AddBookActivity.class);
            editIntent.putExtra("isEditing", true);
            editIntent.putExtra("bookId", bookId);
            editIntent.putExtra("bookTitle", bookTitle);
            editIntent.putExtra("bookDescription", bookDescription);
            editIntent.putExtra("bookCoverUrl", bookCoverUrl);
            editIntent.putStringArrayListExtra("bookCategories", bookCategories);
            startActivityForResult(editIntent, REQUEST_EDIT_BOOK);
        });

        view.findViewById(R.id.searchAndReplaceButton).setOnClickListener(v -> {
            dialog.dismiss();
            openSearchAndReplaceDialog();
        });

        view.findViewById(R.id.clearContextButton).setOnClickListener(v -> {
            dialog.dismiss();
            confirmClearContext();
        });

        view.findViewById(R.id.importTxtButton).setOnClickListener(v -> {
            dialog.dismiss();
            pickTxtFile();
        });

        view.findViewById(R.id.manageButton).setOnClickListener(v -> {
            dialog.dismiss();
            showManageStatusDialog();
        });

        dialog.show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (requestCode == REQUEST_EDIT_BOOK && resultCode == RESULT_OK && data != null) {
            bookTitle = data.getStringExtra("bookTitle");
            bookDescription = data.getStringExtra("bookDescription");
            bookCoverUrl = data.getStringExtra("bookCoverUrl");
            bookCategories = data.getStringArrayListExtra("bookCategories");
            TextView bookTitleTextView = findViewById(R.id.bookTitleTextView);
            if (bookTitleTextView != null) bookTitleTextView.setText(bookTitle);
            return;
        }

        if (requestCode == REQ_PICK_TXT && resultCode == RESULT_OK && data != null) {
            android.net.Uri uri = data.getData();
            if (uri == null) {
                Toast.makeText(this, "No file selected.", Toast.LENGTH_SHORT).show();
                return;
            }

            try {
                getContentResolver().takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                );
            } catch (Exception ignore) {}

            android.app.ProgressDialog loading = new android.app.ProgressDialog(this);
            loading.setMessage("Importing chapters…");
            loading.setIndeterminate(true);
            loading.setCancelable(false);
            loading.show();

            try {
                String content = readTextFromUri(uri);
                List<ParsedChapter> parsed = parseChaptersFromTxt(content);
                if (parsed.isEmpty()) parsed.add(new ParsedChapter("Chapter 1", content));

                DatabaseReference chaptersRef = FirebaseDatabase.getInstance().getReference("Chapters").child(bookId);
                final int total = parsed.size();
                final java.util.concurrent.atomic.AtomicInteger pending = new java.util.concurrent.atomic.AtomicInteger(total);
                final int startIndex = chapterDataList.size();

                for (int i = 0; i < parsed.size(); i++) {
                    ParsedChapter pc = parsed.get(i);
                    final int orderIndex = startIndex + i;

                    String newId = chaptersRef.push().getKey();
                    if (newId == null) {
                        if (pending.decrementAndGet() == 0) {
                            loading.dismiss();
                            Toast.makeText(this, "Imported " + total + " chapter(s).", Toast.LENGTH_SHORT).show();
                            scrollToTopAfterFetch = true;
                            loadLatestChapter();
                        }
                        continue;
                    }

                    Chapter ch = new Chapter(newId, pc.title, pc.body, "draft");
                    chaptersRef.child(newId).setValue(ch).addOnCompleteListener(task -> {
                        chaptersRef.child(newId).child("timestamp").setValue(System.currentTimeMillis());
                        chaptersRef.child(newId).child("orderIndex").setValue(orderIndex);

                        if (pending.decrementAndGet() == 0) {
                            loading.dismiss();
                            Toast.makeText(this, "Imported " + total + " chapter(s).", Toast.LENGTH_SHORT).show();
                            scrollToTopAfterFetch = true;
                            loadLatestChapter();
                        }
                    });
                }
            } catch (Exception e) {
                loading.dismiss();
                e.printStackTrace();
                Toast.makeText(this, "Failed to import file.", Toast.LENGTH_SHORT).show();
            }
        }
    }

    // ---------------------------
    // Utilities
    // ---------------------------

    private String safeText(EditText et) {
        return et == null || et.getText() == null ? "" : et.getText().toString().trim();
    }
}
