package com.example.novelapp;

import android.app.ProgressDialog;
import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.gms.tasks.OnFailureListener;
import com.google.android.gms.tasks.OnSuccessListener;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

public class ForgotPasswordActivity extends AppCompatActivity {

    // Declare UI elements
    private EditText emailEt;
    private ImageButton backBtn; // ImageButton for back navigation
    private Button submitBtn; // Button to submit email for password reset

    // Firebase auth
    private FirebaseAuth firebaseAuth;

    // Progress dialog
    private ProgressDialog progressDialog;

    private String email = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_forgot_password); // Use your actual layout file name

        // Initialize UI elements
        emailEt = findViewById(R.id.emailEt); // Ensure this ID matches your layout
        backBtn = findViewById(R.id.backBtn); // Ensure this ID matches your layout
        submitBtn = findViewById(R.id.submitBtn); // Ensure this ID matches your layout

        // Initialize Firebase auth
        firebaseAuth = FirebaseAuth.getInstance();

        // Setup progress dialog
        progressDialog = new ProgressDialog(this);
        progressDialog.setTitle("Please wait");
        progressDialog.setCanceledOnTouchOutside(false);

        // Handle back button click to return to previous activity
        backBtn.setOnClickListener(v -> onBackPressed());

        // Handle submit button click
        submitBtn.setOnClickListener(v -> validateData());
    }

    // Validate user input
    private void validateData() {
        // Get data
        email = emailEt.getText().toString().trim();

        // Check for valid input
        if (email.isEmpty()) {
            Toast.makeText(this, "Enter email...", Toast.LENGTH_SHORT).show();
        }
        else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            Toast.makeText(this, "Invalid email format...", Toast.LENGTH_SHORT).show();
        }
        else {
            // All data is validated, begin password recovery
            recoverPassword();
        }
    }

    // Send password recovery email
    private void recoverPassword() {
        progressDialog.setMessage("Checking email...");
        progressDialog.show();

        // Check if the email exists in database
        DatabaseReference usersRef = FirebaseDatabase.getInstance().getReference("Users");
        usersRef.orderByChild("email").equalTo(email)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        if (!snapshot.exists()) {
                            progressDialog.dismiss();
                            Toast.makeText(ForgotPasswordActivity.this,
                                    "No account found with this email address.",
                                    Toast.LENGTH_SHORT).show();
                            return;
                        }

                        // Step 2: email exists → proceed to send reset email
                        progressDialog.setMessage("Sending password recovery instructions...");
                        firebaseAuth.sendPasswordResetEmail(email)
                                .addOnSuccessListener(unused -> {
                                    progressDialog.dismiss();
                                    Toast.makeText(ForgotPasswordActivity.this,
                                            "Reset instructions sent to " + email,
                                            Toast.LENGTH_SHORT).show();
                                })
                                .addOnFailureListener(e -> {
                                    progressDialog.dismiss();
                                    Toast.makeText(ForgotPasswordActivity.this,
                                            "Failed to send: " + e.getMessage(),
                                            Toast.LENGTH_SHORT).show();
                                });
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        progressDialog.dismiss();
                        Toast.makeText(ForgotPasswordActivity.this,
                                "Database error: " + error.getMessage(),
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }
}
