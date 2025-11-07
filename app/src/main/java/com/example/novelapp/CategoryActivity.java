// CategoryActivity.java
package com.example.novelapp;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import androidx.appcompat.app.AppCompatActivity;
import com.example.novelapp.ui.BottomNavUtils;
import com.example.novelapp.ui.BottomNavUtils.Tab;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

public class CategoryActivity extends AppCompatActivity {
    public static final String EXTRA_CATEGORY = "category";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_category);

        BottomNavUtils.bind(this, Tab.CATEGORY, null);

        ChipGroup chipGroup = findViewById(R.id.chipGroup);
        for (int i = 0; i < chipGroup.getChildCount(); i++) {
            View v = chipGroup.getChildAt(i);
            if (v instanceof Chip) {
                Chip chip = (Chip) v;
                chip.setOnClickListener(view -> {
                    String category = chip.getText().toString();
                    Intent intent = new Intent(CategoryActivity.this, CategoryPageActivity.class);
                    intent.putExtra(EXTRA_CATEGORY, category);
                    startActivity(intent);
                });
            }
        }
    }
}
