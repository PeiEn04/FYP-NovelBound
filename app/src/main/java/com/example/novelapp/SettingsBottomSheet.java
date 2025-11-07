package com.example.novelapp;

import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.NumberPicker;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class SettingsBottomSheet extends BottomSheetDialogFragment {

    public interface OnSettingsChanged {
        void onChanged(int colorIndex, float textSize);
    }

    private static final String PREF = "reader_prefs";
    private static final String KEY_FONT = "font_size";
    private static final String KEY_BG   = "bg_index";

    private OnSettingsChanged listener;
    private float currentFontSize = 21f;

    public SettingsBottomSheet(OnSettingsChanged listener) {
        this.listener = listener;
    }

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        View v = inflater.inflate(R.layout.dialog_settings, container, false);

        // 读取已保存的字体大小/背景
        SharedPreferences sp = requireContext().getSharedPreferences(PREF, 0);
        currentFontSize = sp.getFloat(KEY_FONT, 21f);
        int savedBgIdx = sp.getInt(KEY_BG, 2);

        ImageButton btnDec = v.findViewById(R.id.btnDecreaseFont);
        ImageButton btnInc = v.findViewById(R.id.btnIncreaseFont);
        TextView tvSize    = v.findViewById(R.id.textFontSize);

        View c1 = v.findViewById(R.id.bgColor1);
        View c2 = v.findViewById(R.id.bgColor2);
        View c3 = v.findViewById(R.id.bgColor3);
        View c4 = v.findViewById(R.id.bgColor4);
        View c5 = v.findViewById(R.id.bgColor5);

        // 显示当前字号
        tvSize.setText(String.valueOf(Math.round(currentFontSize)));

        // 给五个圆圈填色（避免 tint 成白色）
        setCircleColor(c1, R.color.white);
        setCircleColor(c2, R.color.brown04);
        setCircleColor(c3, R.color.gray03);
        setCircleColor(c4, R.color.yellow);
        setCircleColor(c5, R.color.gray06);

        // 预选中的圈加个描边高亮（可选）
        highlightSelected(c1, savedBgIdx == 1);
        highlightSelected(c2, savedBgIdx == 2);
        highlightSelected(c3, savedBgIdx == 3);
        highlightSelected(c4, savedBgIdx == 4);
        highlightSelected(c5, savedBgIdx == 5);

        View.OnClickListener pick = vv -> {
            int idx = (vv.getId() == R.id.bgColor1) ? 1 :
                    (vv.getId() == R.id.bgColor2) ? 2 :
                            (vv.getId() == R.id.bgColor3) ? 3 :
                                    (vv.getId() == R.id.bgColor4) ? 4 : 5;
            sp.edit().putInt(KEY_BG, idx).apply();
            if (listener != null) listener.onChanged(idx, currentFontSize);

            highlightSelected(c1, idx == 1);
            highlightSelected(c2, idx == 2);
            highlightSelected(c3, idx == 3);
            highlightSelected(c4, idx == 4);
            highlightSelected(c5, idx == 5);
        };
        c1.setOnClickListener(pick); c2.setOnClickListener(pick);
        c3.setOnClickListener(pick); c4.setOnClickListener(pick); c5.setOnClickListener(pick);

        // 字号 + / -
        btnInc.setOnClickListener(v2 -> {
            currentFontSize = Math.min(35f, currentFontSize + 1f);
            tvSize.setText(String.valueOf(Math.round(currentFontSize)));
            sp.edit().putFloat(KEY_FONT, currentFontSize).apply();
            if (listener != null) listener.onChanged(sp.getInt(KEY_BG, 2), currentFontSize);
        });
        btnDec.setOnClickListener(v2 -> {
            currentFontSize = Math.max(16f, currentFontSize - 1f);
            tvSize.setText(String.valueOf(Math.round(currentFontSize)));
            sp.edit().putFloat(KEY_FONT, currentFontSize).apply();
            if (listener != null) listener.onChanged(sp.getInt(KEY_BG, 2), currentFontSize);
        });

        // 点击“字号数字” -> NumberPicker（16~35）
        tvSize.setOnClickListener(v12 -> {
            NumberPicker np = new NumberPicker(requireContext());
            np.setMinValue(16);
            np.setMaxValue(35);
            np.setValue(Math.round(currentFontSize));

            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle("Font Size")
                    .setView(np)
                    .setPositiveButton("OK", (d, w) -> {
                        currentFontSize = np.getValue();
                        tvSize.setText(String.valueOf(np.getValue()));
                        sp.edit().putFloat(KEY_FONT, currentFontSize).apply();
                        if (listener != null) listener.onChanged(sp.getInt(KEY_BG, 2), currentFontSize);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        return v;
    }

    private void setCircleColor(View v, int colorRes) {
        int color = requireContext().getResources().getColor(colorRes);
        if (v.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) v.getBackground()).setColor(color);
            // 清掉 tint 避免被覆盖
            v.setBackgroundTintList(null);
        } else {
            v.setBackgroundTintList(ColorStateList.valueOf(color));
        }
    }

    private void highlightSelected(View v, boolean selected) {
        if (!(v.getBackground() instanceof GradientDrawable)) return;
        GradientDrawable gd = (GradientDrawable) v.getBackground();
        if (selected) {
            gd.setStroke(4, requireContext().getResources().getColor(R.color.black));
        } else {
            gd.setStroke(0, 0);
        }
    }
}
