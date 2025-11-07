package com.example.novelapp;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class PreferenceSelectionActivity extends AppCompatActivity {

    public static final String EXTRA_FROM_EDIT = "fromEditProfile"; // 与 ProfileEditActivity 共用

    private ChipGroup chipGroup;
    private Button btnContinue, btnSkip; // 用 Button 或 AppCompatButton，避免与 XML 不一致
    private TextView titleTv, subtitleTv;

    private boolean fromEdit = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_preference_selection);

        chipGroup   = findViewById(R.id.chipGroup);
        btnContinue = findViewById(R.id.btnContinue);
        btnSkip     = findViewById(R.id.btnSkip);
        titleTv     = findViewById(R.id.titleTv);
        subtitleTv  = findViewById(R.id.subtitleTv);

        // 入口来源（未传入时默认 false，= 注册/首次进入）
        fromEdit = getIntent().getBooleanExtra(EXTRA_FROM_EDIT, false);

        if (fromEdit) {
            // 编辑入口：隐藏 Skip、按钮文案改成“Save”、副标题更换、预勾选用户历史
            btnSkip.setVisibility(View.GONE);
            btnContinue.setText("Save");
            subtitleTv.setText("Update your interests. Your recommendations will refresh after you save.");
            prefillUserSelections();
        } else {
            // 注册/首次入口：让 Skip 显示（XML 里是 gone）
            btnSkip.setVisibility(View.VISIBLE);
            // 保留你在 XML 里原有的标题/副标题文案
        }

        btnContinue.setOnClickListener(v -> save());
        btnSkip.setOnClickListener(v -> skip());
    }

    /** 读取用户之前保存的 preferences，并在你 XML 的 Chip 上预勾选 */
    private void prefillUserSelections() {
        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) return;

        FirebaseDatabase.getInstance()
                .getReference("Users")
                .child(uid)
                .child("preferences")
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        List<String> previous = new ArrayList<>();
                        for (DataSnapshot ds : snapshot.getChildren()) {
                            String v = String.valueOf(ds.getValue());
                            if (!TextUtils.isEmpty(v)) previous.add(v);
                        }
                        // 遍历你 XML 中已经写好的 Chip，按文本匹配勾选
                        for (int i = 0; i < chipGroup.getChildCount(); i++) {
                            View child = chipGroup.getChildAt(i);
                            if (child instanceof Chip) {
                                Chip c = (Chip) child;
                                c.setChecked(previous.contains(c.getText().toString()));
                            }
                        }
                    }

                    @Override public void onCancelled(@NonNull DatabaseError error) {
                        // 可忽略或加个 toast
                    }
                });
    }

    /** 保存偏好（编辑入口：finish 返回；首次入口：进主界面） */
    private void save() {
        List<String> selections = collectSelections();

        String uid = FirebaseAuth.getInstance().getUid();
        if (uid == null) {
            Toast.makeText(this, "Please login again.", Toast.LENGTH_SHORT).show();
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        HashMap<String, Object> map = new HashMap<>();
        map.put("preferences", selections);
        if (!fromEdit) {
            map.put("onboardingDone", true);
        }

        FirebaseDatabase.getInstance()
                .getReference("Users")
                .child(uid)
                .updateChildren(map)
                .addOnSuccessListener(unused -> {
                    Toast.makeText(this, "Preferences saved", Toast.LENGTH_SHORT).show();
                    if (fromEdit) {
                        finish();
                    } else {
                        goToMain();
                    }
                })
                .addOnFailureListener(e ->
                        Toast.makeText(this, "Failed to save: " + e.getMessage(), Toast.LENGTH_SHORT).show()
                );
    }

    /** 收集所有已勾选 Chip 的文本 */
    private List<String> collectSelections() {
        List<String> selections = new ArrayList<>();
        for (int i = 0; i < chipGroup.getChildCount(); i++) {
            View child = chipGroup.getChildAt(i);
            if (child instanceof Chip) {
                Chip chip = (Chip) child;
                if (chip.isChecked()) selections.add(chip.getText().toString());
            }
        }
        return selections;
    }

    private void skip() {
        // 仅首次/onboarding 时可见
        goToMain();
    }

    private void goToMain() {
        startActivity(new Intent(this, NovelReadingActivity.class));
        finish();
    }
}
