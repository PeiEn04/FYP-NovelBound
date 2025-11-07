package com.example.novelapp;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

public class SplashActivity extends AppCompatActivity {

    // Firebase auth
    private FirebaseAuth firebaseAuth;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_splash); // Ensure you have this layout file in place

        // Initialize Firebase auth
        firebaseAuth = FirebaseAuth.getInstance();

        // Apply window insets to handle system bars
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        // Start the main activity after a 2-second delay
        new Handler().postDelayed(new Runnable() {
            @Override
            public void run() {
                checkUser(); // Check if the user is logged in and redirect accordingly
            }
        }, 2000); // 2-second delay
    }

    private void checkUser() {
        // Get the current Firebase user
        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();

        if (firebaseUser == null) {
            // User not logged in, start MainActivity
            startActivity(new Intent(SplashActivity.this, MainActivity.class));
            finish(); // Finish the SplashActivity
        } else {
            // User is logged in, check their user type from Firebase Realtime Database
            DatabaseReference ref = FirebaseDatabase.getInstance().getReference("Users");
            ref.child(firebaseUser.getUid()).addListenerForSingleValueEvent(new ValueEventListener() {
                @Override
                public void onDataChange(DataSnapshot snapshot) {
                    if (snapshot.exists()) {
                        // Get user type from the database
                        String userType = snapshot.child("userType").getValue(String.class);

                        if (userType != null) {
                            if (userType.equals("user")) {
                                // If user is regular, go to NovelReadingActivity
                                startActivity(new Intent(SplashActivity.this, NovelReadingActivity.class));
                            }
                        } else {
                            Log.e("SplashActivity", "userType is null");
                            // If userType is null, fallback to MainActivity
                            startActivity(new Intent(SplashActivity.this, MainActivity.class));
                        }
                    } else {
                        Log.e("SplashActivity", "User data doesn't exist");
                        // Handle case where user data doesn't exist in the database
                        startActivity(new Intent(SplashActivity.this, MainActivity.class));
                    }

                    // Finish the SplashActivity
                    finish();
                }

                @Override
                public void onCancelled(DatabaseError error) {
                    Log.e("SplashActivity", "Database error: " + error.getMessage());
                    // Optionally, navigate to MainActivity on error
                    startActivity(new Intent(SplashActivity.this, MainActivity.class));
                    finish(); // Finish the SplashActivity
                }
            });
        }
    }
}
