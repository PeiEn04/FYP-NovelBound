package com.example.novelapp.ui;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.Toast;

import com.example.novelapp.CategoryActivity;
import com.example.novelapp.DashboardUserActivity;
import com.example.novelapp.NovelReadingActivity;
import com.example.novelapp.ProfileActivity;
import com.example.novelapp.R;
import com.example.novelapp.util.AuthUtils;

public class BottomNavUtils {

    public enum Tab { FEATURE, CATEGORY, LIBRARY, ME }

    public static class Holder {
        public final LinearLayout feature, category, library, me;
        public Holder(Activity a) {
            feature  = a.findViewById(R.id.featureButton);
            category = a.findViewById(R.id.categoryButton);
            library  = a.findViewById(R.id.libraryButton);
            me       = a.findViewById(R.id.meButton);
        }
        public void select(Tab t) {
            feature.setSelected(t == Tab.FEATURE);
            category.setSelected(t == Tab.CATEGORY);
            library.setSelected(t == Tab.LIBRARY);
            me.setSelected(t == Tab.ME);
        }
    }

    public static void bind(Activity a, Tab current, Runnable onReselect) {
        Holder h = new Holder(a);
        h.select(current);

        h.feature.setOnClickListener(v -> {
            if (current == Tab.FEATURE) { if (onReselect != null) onReselect.run(); return; }
            navigate(a, Tab.FEATURE);
        });
        h.category.setOnClickListener(v -> {
            if (current == Tab.CATEGORY) { if (onReselect != null) onReselect.run(); return; }
            navigate(a, Tab.CATEGORY);
        });
        h.library.setOnClickListener(v -> {
            if (current == Tab.LIBRARY) { if (onReselect != null) onReselect.run(); return; }
            navigate(a, Tab.LIBRARY);
        });
        h.me.setOnClickListener(v -> {
            if (current == Tab.ME) { if (onReselect != null) onReselect.run(); return; }
            navigate(a, Tab.ME);
        });
    }

    private static void navigate(Activity a, Tab to) {
        if (to == Tab.LIBRARY && !AuthUtils.isLoggedIn()) {
            Toast.makeText(a, "Please log in to view your library.", Toast.LENGTH_SHORT).show();
            a.startActivity(new Intent(a, ProfileActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION));
            a.overridePendingTransition(0, 0);
            return;
        }

        Intent i;
        switch (to) {
            case FEATURE:  i = new Intent(a, NovelReadingActivity.class); break;
            case CATEGORY: i = new Intent(a, CategoryActivity.class);     break;
            case LIBRARY:  i = new Intent(a, DashboardUserActivity.class); break;
            case ME:
            default:       i = new Intent(a, ProfileActivity.class);      break;
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION);
        a.startActivity(i);
        a.overridePendingTransition(0, 0);
        a.finish();
    }
}
