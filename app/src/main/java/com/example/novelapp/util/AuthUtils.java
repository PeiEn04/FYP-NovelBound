package com.example.novelapp.util;

import androidx.annotation.Nullable;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

public final class AuthUtils {
    private AuthUtils() {}
    public static @Nullable String safeUid() {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        return (u != null) ? u.getUid() : null;
    }
    public static boolean isLoggedIn() {
        return safeUid() != null;
    }
}
