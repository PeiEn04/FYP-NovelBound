package com.example.novelapp;

import android.app.ProgressDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView; // Change to TextView for forgotTv
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

public class LoginActivity extends AppCompatActivity {
    // Declare the buttons and EditTexts
    private Button noAccountBtn, loginBtn;
    private TextView forgotTv; // Change to TextView
    private EditText emailEt, passwordEt;

    // Firebase auth
    private FirebaseAuth firebaseAuth;

    // Progress dialog
    private ProgressDialog progressDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);

        // Initialize Firebase auth
        firebaseAuth = FirebaseAuth.getInstance();

        // Setup progress dialog
        progressDialog = new ProgressDialog(this);
        progressDialog.setTitle("Please wait");
        progressDialog.setCanceledOnTouchOutside(false);

        // Initialize the Buttons and EditTexts
        noAccountBtn = findViewById(R.id.noAccountBtn);
        loginBtn = findViewById(R.id.loginBtn);
        emailEt = findViewById(R.id.emailEt);
        passwordEt = findViewById(R.id.passwordEt);

        // Initialize forgot password TextView
        forgotTv = findViewById(R.id.forgotTv); // Ensure this ID matches your XML layout

        // Handle click, go to register screen
        noAccountBtn.setOnClickListener(v -> {
            startActivity(new Intent(LoginActivity.this, RegisterActivity.class));
        });

        // Handle click, begin login
        loginBtn.setOnClickListener(v -> {
            validateData();
        });

        // Handle click, open forgot password activity
        forgotTv.setOnClickListener(view -> {
            startActivity(new Intent(LoginActivity.this, ForgotPasswordActivity.class));
        });
    }

    private String email = "", password = "";

    private void validateData() {
        // Get data
        email = emailEt.getText().toString().trim();
        password = passwordEt.getText().toString().trim();

        // Validate data
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailEt.setError("Invalid email pattern");
        } else if (TextUtils.isEmpty(password)) {
            passwordEt.setError("Enter password");
        } else {
            // Data is validated, begin login
            loginUser();
        }
    }

    private void loginUser() {
        // Show progress
        progressDialog.setMessage("Logging In...");
        progressDialog.show();

        // Login user
        firebaseAuth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(new OnSuccessListener<AuthResult>() {
                    @Override
                    public void onSuccess(AuthResult authResult) {
                        // Login success, check user type
                        checkUser();
                    }
                })
                .addOnFailureListener(new OnFailureListener() {
                    @Override
                    public void onFailure(@NonNull Exception e) {
                        // Login failed
                        progressDialog.dismiss();
                        Toast.makeText(LoginActivity.this, "" + e.getMessage(),
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void checkUser() {
        progressDialog.setMessage("Checking User...");

        FirebaseUser firebaseUser = firebaseAuth.getCurrentUser();
        if (firebaseUser == null) {
            progressDialog.dismiss();
            Toast.makeText(LoginActivity.this, "User not logged in.", Toast.LENGTH_SHORT).show();
            return;
        }

        DatabaseReference ref = FirebaseDatabase.getInstance()
                .getReference("Users")
                .child(firebaseUser.getUid());

        ref.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                progressDialog.dismiss();

                if (!snapshot.exists()) {
                    Toast.makeText(LoginActivity.this, "User profile missing.", Toast.LENGTH_SHORT).show();
                    return;
                }

                String userType = String.valueOf(snapshot.child("userType").getValue());
                Boolean onboardingDone = snapshot.child("onboardingDone").getValue(Boolean.class);
                boolean done = onboardingDone != null && onboardingDone;

                if ("user".equals(userType)) {
                    Intent next;
                    if (done) {
                        next = new Intent(LoginActivity.this, NovelReadingActivity.class);
                    } else {
                        next = new Intent(LoginActivity.this, PreferenceSelectionActivity.class);
                    }

                    next.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(next);
                    return;
                }

                Intent defaultNext = new Intent(LoginActivity.this, NovelReadingActivity.class);
                defaultNext.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                startActivity(defaultNext);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                progressDialog.dismiss();
                Toast.makeText(LoginActivity.this, "Database error: " + error.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }
}
