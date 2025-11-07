package com.example.novelapp;

import android.app.ProgressDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.Toast;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;
import com.google.firebase.storage.UploadTask;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;

public class ProfileEditActivity extends AppCompatActivity {

    public static final String EXTRA_FROM_EDIT = "fromEditProfile";
    private static final String TAG = "PROFILE_EDIT_TAG";

    // Firebase
    private FirebaseAuth firebaseAuth;

    // UI
    private ImageView profileTv;
    private EditText nameEt;
    private ImageButton backBtn;

    // State
    private Uri imageUri = null;
    private String name = "";

    // Progress
    private ProgressDialog progressDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_profile_edit);

        profileTv = findViewById(R.id.profileTv);
        nameEt = findViewById(R.id.nameEt);
        backBtn = findViewById(R.id.backBtn);

        // “Change Preferences” -> PreferenceSelectionActivity (fromEdit=true)
        findViewById(R.id.changePreferenceBtn).setOnClickListener(v -> {
            Intent i = new Intent(ProfileEditActivity.this, PreferenceSelectionActivity.class);
            i.putExtra(EXTRA_FROM_EDIT, true);
            startActivity(i);
        });

        // Update profile
        findViewById(R.id.updateBtn).setOnClickListener(view -> validData());

        // Back
        backBtn.setOnClickListener(view -> onBackPressed());

        // Avatar click
        profileTv.setOnClickListener(view -> showAttachMenu());

        // Progress
        progressDialog = new ProgressDialog(this);
        progressDialog.setTitle("Please wait");
        progressDialog.setCanceledOnTouchOutside(false);

        // Firebase
        firebaseAuth = FirebaseAuth.getInstance();
        loadUserInfo();
    }

    private void loadUserInfo() {
        Log.d(TAG, "LoadUserInfo: Loading user info of user " + firebaseAuth.getUid());

        DatabaseReference reference = FirebaseDatabase.getInstance().getReference("Users");
        reference.child(firebaseAuth.getUid())
                .addValueEventListener(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String name = "" + snapshot.child("name").getValue();
                        String profileImage = "" + snapshot.child("profileImage").getValue();

                        nameEt.setText(name);

                        TextInputLayout nameTil = findViewById(R.id.nameTil);
                        nameTil.setHintEnabled(TextUtils.isEmpty(name));

                        if (!TextUtils.isEmpty(profileImage)) {
                            new LoadImageTask(profileTv).execute(profileImage);
                        } else {
                            profileTv.setImageResource(R.drawable.ic_person_gray);
                        }
                    }

                    @Override public void onCancelled(@NonNull DatabaseError error) {
                        Log.e(TAG, "onCancelled: " + error.getMessage());
                    }
                });
    }

    private void validData() {
        name = nameEt.getText().toString().trim();
        if (TextUtils.isEmpty(name)) {
            Toast.makeText(this, "Enter name...", Toast.LENGTH_SHORT).show();
            return;
        }
        if (imageUri == null) {
            updateProfile("");
        } else {
            uploadImage();
        }
    }

    private void uploadImage() {
        Log.d(TAG, "uploadImage: Uploading profile image");
        progressDialog.setMessage("Updating profile image");
        progressDialog.show();

        String filePathAndName = "ProfileImages/" + firebaseAuth.getUid();
        StorageReference reference = FirebaseStorage.getInstance().getReference(filePathAndName);
        reference.putFile(imageUri)
                .addOnSuccessListener(taskSnapshot ->
                        taskSnapshot.getStorage().getDownloadUrl()
                                .addOnSuccessListener(uri -> updateProfile(uri.toString()))
                )
                .addOnFailureListener(e -> {
                    progressDialog.dismiss();
                    Toast.makeText(ProfileEditActivity.this, "Failed to upload image", Toast.LENGTH_SHORT).show();
                });
    }

    private void updateProfile(String imageUrl) {
        Log.d(TAG, "updateProfile: Updating user profile");
        progressDialog.setMessage("Updating user profile...");
        progressDialog.show();

        HashMap<String, Object> hashMap = new HashMap<>();
        hashMap.put("name", name);
        if (imageUri != null && !TextUtils.isEmpty(imageUrl)) {
            hashMap.put("profileImage", imageUrl);
        }

        FirebaseDatabase.getInstance().getReference("Users")
                .child(firebaseAuth.getUid())
                .updateChildren(hashMap)
                .addOnSuccessListener(unused -> {
                    progressDialog.dismiss();
                    Toast.makeText(ProfileEditActivity.this, "Profile updated", Toast.LENGTH_SHORT).show();
                })
                .addOnFailureListener(e -> {
                    progressDialog.dismiss();
                    Toast.makeText(ProfileEditActivity.this, "Failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
    }

    private void showAttachMenu() {
        PopupMenu popupMenu = new PopupMenu(this, profileTv);
        popupMenu.getMenu().add(Menu.NONE, 0, 0, "Camera");
        popupMenu.getMenu().add(Menu.NONE, 1, 1, "Gallery");
        popupMenu.show();

        popupMenu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 0) pickImageCamera();
            else if (item.getItemId() == 1) pickImageGallery();
            return false;
        });
    }

    private void pickImageCamera() {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.TITLE, "New Picture");
        values.put(MediaStore.Images.Media.DESCRIPTION, "From Camera");
        imageUri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);

        Intent intent = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        intent.putExtra(MediaStore.EXTRA_OUTPUT, imageUri);
        cameraActivityResultLauncher.launch(intent);
    }

    private void pickImageGallery() {
        Intent intent = new Intent(Intent.ACTION_PICK);
        intent.setType("image/*");
        galleryActivityResultLauncher.launch(intent);
    }

    private final ActivityResultLauncher<Intent> cameraActivityResultLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK) {
                            profileTv.setImageURI(imageUri);
                        } else {
                            Toast.makeText(ProfileEditActivity.this, "Cancelled", Toast.LENGTH_SHORT).show();
                        }
                    });

    private final ActivityResultLauncher<Intent> galleryActivityResultLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK) {
                            imageUri = result.getData() != null ? result.getData().getData() : null;
                            if (imageUri != null) profileTv.setImageURI(imageUri);
                        } else {
                            Toast.makeText(ProfileEditActivity.this, "Cancelled", Toast.LENGTH_SHORT).show();
                        }
                    });

    private static class LoadImageTask extends AsyncTask<String, Void, Bitmap> {
        private final ImageView imageView;

        LoadImageTask(ImageView imageView) {
            this.imageView = imageView;
        }

        @Override protected Bitmap doInBackground(String... params) {
            try {
                URL imageUrl = new URL(params[0]);
                HttpURLConnection connection = (HttpURLConnection) imageUrl.openConnection();
                connection.connect();
                InputStream input = connection.getInputStream();
                return BitmapFactory.decodeStream(input);
            } catch (Exception e) {
                Log.e(TAG, "Error loading image: " + e.getMessage());
                return null;
            }
        }

        @Override protected void onPostExecute(Bitmap result) {
            if (result != null) imageView.setImageBitmap(result);
            else imageView.setImageResource(R.drawable.ic_person_gray);
        }
    }
}
