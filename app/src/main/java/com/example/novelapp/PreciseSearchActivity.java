package com.example.novelapp;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.IdRes;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;

import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;

/**
 * Advanced/Precise Search (抽屉版)
 * - 抽屉一次只展示一个分区；所有分区均支持多选
 * - 如果某组“选满或全不选”，在 Apply 时视为 All，并清勾选（回到 All）
 * - 点击行 -> 打开抽屉并显示对应组，同时更新抽屉标题 (sectionTitle)
 * - 行右侧摘要：多选显示 前2项 + "(+N)"；All 显示 "All"
 */
public class PreciseSearchActivity extends AppCompatActivity {

    // ===== Intent Keys =====
    public static final String EXTRA_PUB_TIMES     = "precise_pub_times";     // ArrayList<String>
    public static final String EXTRA_LAST_UPDATEDS = "precise_last_updateds"; // ArrayList<String>
    public static final String EXTRA_PROGRESS_SET  = "precise_progress_set";  // ArrayList<String>（Ongoing/Completed）
    public static final String EXTRA_LENGTHS       = "precise_lengths";       // ArrayList<String>
    public static final String EXTRA_CATEGORIES    = "precise_categories";    // ArrayList<String>
    // 已移除：EXTRA_TAGS

    // 顶部
    private androidx.drawerlayout.widget.DrawerLayout drawer;
    private ImageButton btnBack, btnCloseDrawer;
    private TextView btnSearch;

    // 行（include）
    private MaterialCardView rowPubTime, rowLastUpdated, rowProgress, rowLength, rowCategory;
    // 已移除：rowTags

    // 每行 Title/Summary（view_filter_row 内部）
    private TextView tvPubTitle, tvPubSummary;
    private TextView tvUpdTitle, tvUpdSummary;
    private TextView tvProTitle, tvProSummary;
    private TextView tvLenTitle, tvLenSummary;
    private TextView tvCatTitle, tvCatSummary;
    // 已移除：tvTagTitle, tvTagSummary
    private TextView btnClearAllTop;

    // 抽屉标题
    private TextView sectionTitle;

    // 5 组 chips（均多选；已移除 Tags）
    private ChipGroup cgPubTime, cgLastUpdated, cgProgress, cgLength, cgCategory;

    // 当前选择
    private final List<String> selPubTimes      = new ArrayList<>();
    private final List<String> selLastUpdateds  = new ArrayList<>();
    private final List<String> selProgressSet   = new ArrayList<>(); // Ongoing / Completed
    private final List<String> selLengths       = new ArrayList<>();
    private final List<String> selCategories    = new ArrayList<>();
    // 已移除：selTags

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_precise_search);

        bindViews();
        initRowHeadersFromHiddenHints();
        wireRowClicks();
        wireDrawerButtons();
        wireChipGroups();
        refreshAllSummaries();
    }

    private void bindViews() {
        drawer = findViewById(R.id.preciseDrawer);

        btnBack = findViewById(R.id.btnBack);
        btnSearch = findViewById(R.id.btnSearch);
        btnClearAllTop = findViewById(R.id.btnClearAllTop);

        rowPubTime     = findViewById(R.id.rowPubTime);
        rowLastUpdated = findViewById(R.id.rowLastUpdated);
        rowProgress    = findViewById(R.id.rowProgress);
        rowLength      = findViewById(R.id.rowLength);
        rowCategory    = findViewById(R.id.rowCategory);
        // 已移除：rowTags

        tvPubTitle   = rowPubTime.findViewById(R.id.tvRowTitle);
        tvPubSummary = rowPubTime.findViewById(R.id.tvRowSummary);
        tvUpdTitle   = rowLastUpdated.findViewById(R.id.tvRowTitle);
        tvUpdSummary = rowLastUpdated.findViewById(R.id.tvRowSummary);
        tvProTitle   = rowProgress.findViewById(R.id.tvRowTitle);
        tvProSummary = rowProgress.findViewById(R.id.tvRowSummary);
        tvLenTitle   = rowLength.findViewById(R.id.tvRowTitle);
        tvLenSummary = rowLength.findViewById(R.id.tvRowSummary);
        tvCatTitle   = rowCategory.findViewById(R.id.tvRowTitle);
        tvCatSummary = rowCategory.findViewById(R.id.tvRowSummary);
        // 已移除：tvTagTitle, tvTagSummary

        btnCloseDrawer = findViewById(R.id.btnCloseDrawer);
        sectionTitle   = findViewById(R.id.sectionTitle);

        cgPubTime     = findViewById(R.id.chipPubTime);
        cgLastUpdated = findViewById(R.id.chipLastUpdated);
        cgProgress    = findViewById(R.id.chipProgress);
        cgLength      = findViewById(R.id.chipLength);
        cgCategory    = findViewById(R.id.chipCategory);
        // 已移除：cgTags
    }

    /** 用隐藏的 hint 初始化每行标题 */
    private void initRowHeadersFromHiddenHints() {
        setTitleFromHiddenHint(tvPubTitle,  R.id.__hint_pubtime);
        setTitleFromHiddenHint(tvUpdTitle,  R.id.__hint_last);
        setTitleFromHiddenHint(tvProTitle,  R.id.__hint_progress);
        setTitleFromHiddenHint(tvLenTitle,  R.id.__hint_length);
        setTitleFromHiddenHint(tvCatTitle,  R.id.__hint_category);
        // 已移除：__hint_tags
    }

    private void setTitleFromHiddenHint(TextView target, @IdRes int hiddenId) {
        TextView hint = findViewById(hiddenId);
        if (hint != null && !TextUtils.isEmpty(hint.getText())) {
            target.setText(hint.getText());
        }
    }

    /** 点击行：打开抽屉并只显示对应 ChipGroup，同时更新 sectionTitle */
    private void wireRowClicks() {
        rowPubTime.setOnClickListener(v ->
                openDrawerFor(cgPubTime, tvPubTitle.getText().toString()));
        rowLastUpdated.setOnClickListener(v ->
                openDrawerFor(cgLastUpdated, tvUpdTitle.getText().toString()));
        rowProgress.setOnClickListener(v ->
                openDrawerFor(cgProgress, tvProTitle.getText().toString()));
        rowLength.setOnClickListener(v ->
                openDrawerFor(cgLength, tvLenTitle.getText().toString()));
        rowCategory.setOnClickListener(v ->
                openDrawerFor(cgCategory, tvCatTitle.getText().toString()));
        // 已移除：rowTags

        btnClearAllTop.setOnClickListener(v -> {
            clearAllSelections();
            refreshAllSummaries();
        });

        // 行右侧箭头联动
        linkChevron(rowPubTime);
        linkChevron(rowLastUpdated);
        linkChevron(rowProgress);
        linkChevron(rowLength);
        linkChevron(rowCategory);
        // 已移除：linkChevron(rowTags)
    }

    private void linkChevron(MaterialCardView row) {
        ImageView iv = row.findViewById(R.id.ivChevron);
        if (iv != null) iv.setOnClickListener(v -> row.performClick());
    }

    private void wireDrawerButtons() {
        btnBack.setOnClickListener(v -> finish());
        btnCloseDrawer.setOnClickListener(v -> drawer.closeDrawer(GravityCompat.END));

        btnSearch.setOnClickListener(v -> {
            Intent i = new Intent(this, SearchResultActivity.class);
            i.putStringArrayListExtra(EXTRA_PUB_TIMES,     new ArrayList<>(selPubTimes));
            i.putStringArrayListExtra(EXTRA_LAST_UPDATEDS, new ArrayList<>(selLastUpdateds));
            i.putStringArrayListExtra(EXTRA_PROGRESS_SET,  new ArrayList<>(selProgressSet));
            i.putStringArrayListExtra(EXTRA_LENGTHS,       new ArrayList<>(selLengths));
            i.putStringArrayListExtra(EXTRA_CATEGORIES,    new ArrayList<>(selCategories));
            startActivity(i);
        });

        TextView btnApply = findViewById(R.id.btnApplyDrawer);
        btnApply.setOnClickListener(v -> {
            normalizeAsAllIfNeeded(cgPubTime,     selPubTimes);
            normalizeAsAllIfNeeded(cgLastUpdated, selLastUpdateds);
            normalizeAsAllIfNeeded(cgProgress,    selProgressSet);
            normalizeAsAllIfNeeded(cgLength,      selLengths);
            normalizeAsAllIfNeeded(cgCategory,    selCategories);
            // 已移除：cgTags/selTags

            refreshAllSummaries();
            drawer.closeDrawer(GravityCompat.END);
        });
    }

    /** 绑定多选变化：把每组当前勾选文案同步到对应 List */
    private void wireChipGroups() {
        setMultiListener(cgPubTime, selPubTimes);
        setMultiListener(cgLastUpdated, selLastUpdateds);
        setMultiListener(cgProgress, selProgressSet);
        setMultiListener(cgLength, selLengths);
        setMultiListener(cgCategory, selCategories);
        // 已移除：cgTags/selTags
    }

    private void setMultiListener(ChipGroup group, List<String> target) {
        group.setOnCheckedStateChangeListener((g, checkedIds) -> {
            target.clear();
            for (Integer id : checkedIds) {
                Chip c = g.findViewById(id);
                if (c != null) target.add(String.valueOf(c.getText()));
            }
        });
    }

    /** 仅显示某组 chips，并更新抽屉标题 */
    private void openDrawerFor(ChipGroup groupToShow, String title) {
        sectionTitle.setText(title);

        // 隐藏所有（已去掉 Tags）
        cgPubTime.setVisibility(View.GONE);
        cgLastUpdated.setVisibility(View.GONE);
        cgProgress.setVisibility(View.GONE);
        cgLength.setVisibility(View.GONE);
        cgCategory.setVisibility(View.GONE);

        // 显示目标
        groupToShow.setVisibility(View.VISIBLE);

        drawer.openDrawer(GravityCompat.END);
    }

    /** 选满或 0 个 => 视为 All：清数据 & 清勾选（UI 回到 All） */
    private void normalizeAsAllIfNeeded(ChipGroup group, List<String> selected) {
        int total = group.getChildCount();
        int checked = group.getCheckedChipIds().size();
        if (checked == 0 || checked == total) {
            selected.clear();
            group.clearCheck();
        }
    }

    /** 刷新摘要（已去掉 Tags） */
    private void refreshAllSummaries() {
        tvPubSummary.setText(summarizeMulti(selPubTimes));
        tvUpdSummary.setText(summarizeMulti(selLastUpdateds));
        tvProSummary.setText(summarizeMulti(selProgressSet));
        tvLenSummary.setText(summarizeMulti(selLengths));
        tvCatSummary.setText(summarizeMulti(selCategories));
    }

    private void clearAllSelections() {
        cgPubTime.clearCheck();
        cgLastUpdated.clearCheck();
        cgProgress.clearCheck();
        cgLength.clearCheck();
        cgCategory.clearCheck();

        selPubTimes.clear();
        selLastUpdateds.clear();
        selProgressSet.clear();
        selLengths.clear();
        selCategories.clear();
    }

    /** 多选摘要：空=All；<=2 项显示全部；>2 显示 "A, B (+N)" */
    private static String summarizeMulti(List<String> list) {
        if (list == null || list.isEmpty()) return "All";
        if (list.size() <= 2) return TextUtils.join(", ", list);
        return list.get(0) + ", " + list.get(1) + " (+" + (list.size() - 2) + ")";
    }
}
