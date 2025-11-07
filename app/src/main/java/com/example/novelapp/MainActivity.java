package com.example.novelapp;


import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;

import androidx.appcompat.app.AppCompatActivity;

public class MainActivity extends AppCompatActivity {

    // Declare the buttons
    Button loginBtn, skipBtn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);  // Set the correct layout

        // Initialize the buttons
        loginBtn = findViewById(R.id.loginBtn);
        skipBtn = findViewById(R.id.skipBtn);

        // Handle login button click
        loginBtn.setOnClickListener(v -> {
            startActivity(new Intent(MainActivity.this,LoginActivity.class));

            // Optionally, start the login activity if it exists
        });

        // Handle skip button click
        skipBtn.setOnClickListener(v -> {
            Intent intent = new Intent(MainActivity.this, NovelReadingActivity.class);
            intent.putExtra("skipLogin", true);  // Add this flag
            startActivity(intent);
        });

    }
}
