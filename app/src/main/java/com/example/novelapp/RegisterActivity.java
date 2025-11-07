package com.example.novelapp;

import android.app.ProgressDialog;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Patterns;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.firebase.auth.AuthResult;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.util.HashMap;

public class RegisterActivity extends AppCompatActivity {

    // Declare UI elements
    private EditText nameEt, emailEt, passwordEt, cPasswordEt;

    // Firebase auth
    private FirebaseAuth firebaseAuth;

    // Progress dialog
    private ProgressDialog progressDialog;

    private String name = "", email = "", password = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);

        // Initialize UI elements
        nameEt = findViewById(R.id.nameEt);
        emailEt = findViewById(R.id.emailEt);
        passwordEt = findViewById(R.id.passwordEt);
        cPasswordEt = findViewById(R.id.cPasswordEt);
        ImageButton backBtn = findViewById(R.id.backBtn);
        Button registerBtn = findViewById(R.id.registerBtn);

        // Initialize Firebase auth
        firebaseAuth = FirebaseAuth.getInstance();

        // Setup progress dialog
        progressDialog = new ProgressDialog(this);
        progressDialog.setTitle("Please wait");
        progressDialog.setCanceledOnTouchOutside(false);

        // Handle back button click to return to LoginActivity
        backBtn.setOnClickListener(v -> onBackPressed());

        // Handle register button click
        registerBtn.setOnClickListener(v -> validateData());
    }

    // Validate user input
    private void validateData() {
        // Get data
        name = nameEt.getText().toString().trim();
        email = emailEt.getText().toString().trim();
        password = passwordEt.getText().toString().trim();
        String cPassword = cPasswordEt.getText().toString().trim();

        // Check for valid input
        if (TextUtils.isEmpty(name)) {
            nameEt.setError("Enter your name");
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            emailEt.setError("Invalid email pattern");
        } else if (TextUtils.isEmpty(password)) {
            passwordEt.setError("Enter password");
        } else if (password.length() < 6) {
            passwordEt.setError("Password must be at least 6 characters");
        } else if (TextUtils.isEmpty(cPassword)) {
            cPasswordEt.setError("Enter confirm password");
        } else if (!password.equals(cPassword)) {
            cPasswordEt.setError("Passwords don't match");
        } else {
            // All data is validated, begin creating account
            createUserAccount();
        }
    }

    // Create a new user account with Firebase
    private void createUserAccount() {
        // Show progress
        progressDialog.setMessage("Creating account...");
        progressDialog.show();

        // Create user with Firebase Authentication
        firebaseAuth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(new OnSuccessListener<AuthResult>() {
                    @Override
                    public void onSuccess(AuthResult authResult) {
                        // Account created successfully
                        updateUserInfo();
                    }
                })
                .addOnFailureListener(new OnFailureListener() {
                    @Override
                    public void onFailure(Exception e) {
                        // Account creation failed
                        progressDialog.dismiss();
                        Toast.makeText(RegisterActivity.this, "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
    }

    // Save user info to Firebase Database
    private void updateUserInfo() {
        // Update progress message
        progressDialog.setMessage("Saving user info...");

        // Get timestamp
        long timestamp = System.currentTimeMillis();

        // Get current user UID
        String uid = firebaseAuth.getUid();

        // Setup data to add to database
        HashMap<String, Object> hashMap = new HashMap<>();
        hashMap.put("uid", uid);
        hashMap.put("email", email);
        hashMap.put("name", name);
        hashMap.put("profileImage", ""); // Empty for now
        hashMap.put("userType", "user"); // User type is 'user'
        hashMap.put("timestamp", timestamp);
        hashMap.put("onboardingDone", false);

        // Set data to database
        DatabaseReference ref = FirebaseDatabase.getInstance().getReference("Users");
        ref.child(uid)
                .setValue(hashMap)
                .addOnSuccessListener(new OnSuccessListener<Void>() {
                    @Override
                    public void onSuccess(Void unused) {
                        // Data added to database
                        progressDialog.dismiss();
                        Toast.makeText(RegisterActivity.this, "Account created successfully", Toast.LENGTH_SHORT).show();

                        Intent intent = new Intent(RegisterActivity.this, PreferenceSelectionActivity.class);
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                        startActivity(intent);
                    }
                })
                .addOnFailureListener(e -> {
                    // Data failed to add to database
                    progressDialog.dismiss();
                    Toast.makeText(RegisterActivity.this, "Failed to save data: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }
}
