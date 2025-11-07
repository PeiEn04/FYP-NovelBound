package com.example.novelapp;

import android.app.ProgressDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.storage.FirebaseStorage;
import com.google.firebase.storage.StorageReference;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;

public class AddBookActivity extends AppCompatActivity {

    private Uri imageUri = null;
    private ImageView bookCoverImageView;
    private EditText bookTitleEditText, bookDescriptionEditText;
    private ProgressDialog progressDialog;
    private String bookId;

    private ArrayList<String> tagsList = new ArrayList<>();
    private String selectedCategory = "";

    private Button addCategoryButton, addTagsButton;
    private LinearLayout tagsContainer;

    private FirebaseAuth firebaseAuth;
    private DatabaseReference booksRef;

    private boolean isEditing = false;

    // === Activity result launchers ===
    private final ActivityResultLauncher<Intent> galleryActivityResultLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                            imageUri = result.getData().getData();
                            bookCoverImageView.setImageURI(imageUri);
                        }
                    });

    private final ActivityResultLauncher<Intent> createCoverLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                            imageUri = result.getData().getData();
                            bookCoverImageView.setImageURI(imageUri);
                            Toast.makeText(this, "Cover created successfully", Toast.LENGTH_SHORT).show();
                        }
                    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_add_book);

        firebaseAuth = FirebaseAuth.getInstance();
        booksRef = FirebaseDatabase.getInstance().getReference("Books");

        if (firebaseAuth.getCurrentUser() == null) {
            Toast.makeText(this, "Guests cannot add books. Please log in.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        bookCoverImageView = findViewById(R.id.bookCoverImageView);
        bookTitleEditText = findViewById(R.id.bookTitleEditText);
        bookDescriptionEditText = findViewById(R.id.bookDescriptionEditText);
        addCategoryButton = findViewById(R.id.addCategoryButton);
        addTagsButton = findViewById(R.id.addTagsButton);
        tagsContainer = findViewById(R.id.tagsContainer);

        progressDialog = new ProgressDialog(this);
        progressDialog.setTitle("Please wait");
        progressDialog.setCanceledOnTouchOutside(false);

        findViewById(R.id.backArrow).setOnClickListener(v -> onBackPressed());
        bookCoverImageView.setOnClickListener(v -> showCoverSourceDialog());
        addCategoryButton.setOnClickListener(v -> showCategoryDialog());
        addTagsButton.setOnClickListener(v -> showTagsDialog());

        Button uploadButton = findViewById(R.id.uploadButton);

        Intent intent = getIntent();
        isEditing = intent.getBooleanExtra("isEditing", false);

        if (isEditing) {
            bookId = intent.getStringExtra("bookId");
            bookTitleEditText.setText(intent.getStringExtra("bookTitle"));
            bookDescriptionEditText.setText(intent.getStringExtra("bookDescription"));
            String coverUrl = intent.getStringExtra("bookCoverUrl");
            selectedCategory = intent.getStringExtra("bookCategory");
            tagsList = intent.getStringArrayListExtra("bookTags");

            uploadButton.setText("Update");

            if (coverUrl != null) new LoadImageTask(bookCoverImageView).execute(coverUrl);

            if (selectedCategory != null && !selectedCategory.isEmpty()) {
                addCategoryButton.setText("Category: " + selectedCategory);
                addTagsButton.setVisibility(View.VISIBLE);
                tagsContainer.setVisibility(View.VISIBLE);
            }

            if (tagsList != null && !tagsList.isEmpty()) {
                updateTagsContainer();
            }
        }

        uploadButton.setOnClickListener(v -> {
            if (isEditing) updateBook();
            else uploadBook();
        });
    }

    /** 封面选择对话框 */
    private void showCoverSourceDialog() {
        String[] options = {"From Gallery", "Create Cover"};
        new AlertDialog.Builder(this)
                .setTitle("Select Cover Source")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        // 从图库选择封面
                        Intent intent = new Intent(Intent.ACTION_PICK);
                        intent.setType("image/*");
                        galleryActivityResultLauncher.launch(intent);
                    } else {
                        // 创建封面前检查书名
                        String title = bookTitleEditText.getText().toString().trim();
                        if (title.isEmpty()) {
                            Toast.makeText(this, "Please enter a book title before creating a cover.", Toast.LENGTH_SHORT).show();
                        } else {
                            Intent intent = new Intent(this, CreateCoverActivity.class);
                            intent.putExtra("bookTitle", title);
                            createCoverLauncher.launch(intent);
                        }
                    }
                })
                .show();
    }

    /** Category 选择 */
    private void showCategoryDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_category, null);
        builder.setView(dialogView);
        ChipGroup chipGroup = dialogView.findViewById(R.id.chipGroup);

        if (!TextUtils.isEmpty(selectedCategory)) {
            for (int i = 0; i < chipGroup.getChildCount(); i++) {
                Chip chip = (Chip) chipGroup.getChildAt(i);
                if (chip.getText().toString().equals(selectedCategory)) {
                    chip.setChecked(true);
                    break;
                }
            }
        }

        builder.setNegativeButton("Cancel", (d, w) -> d.dismiss());
        builder.setPositiveButton("OK", (d, w) -> {
            for (int i = 0; i < chipGroup.getChildCount(); i++) {
                Chip chip = (Chip) chipGroup.getChildAt(i);
                if (chip.isChecked()) {
                    selectedCategory = chip.getText().toString();
                    break;
                }
            }

            if (!selectedCategory.isEmpty()) {
                addCategoryButton.setText("Category: " + selectedCategory);
                addTagsButton.setVisibility(View.VISIBLE);
                tagsContainer.setVisibility(View.VISIBLE);
            } else {
                Toast.makeText(this, "Please select a category", Toast.LENGTH_SHORT).show();
            }
        });

        builder.show();
    }

    /** Tags Dialog（保留原逻辑） */
    private void showTagsDialog() {
        if (selectedCategory == null || selectedCategory.isEmpty()) {
            Toast.makeText(this, "Please select a category first.", Toast.LENGTH_SHORT).show();
            return;
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_tags, null);
        builder.setView(dialogView);

        ChipGroup systemGroup = dialogView.findViewById(R.id.chipGroupSystem);
        ChipGroup popularGroup = dialogView.findViewById(R.id.chipGroupPopular);
        ChipGroup customGroup = dialogView.findViewById(R.id.chipGroupCustom);
        TextView popularTitle = dialogView.findViewById(R.id.popularTitle);
        EditText tagInput = dialogView.findViewById(R.id.customTagInput);
        Button addTagButton = dialogView.findViewById(R.id.btnAddTag);

        String[] presetTags = getPresetTagsForCategory(selectedCategory);
        for (String tag : presetTags) {
            addChipToGroup(systemGroup, tag);
        }

        loadPopularTags(popularGroup, popularTitle);

        addTagButton.setOnClickListener(v -> {
            String customTag = tagInput.getText().toString().trim();
            if (customTag.isEmpty()) {
                Toast.makeText(this, "Please enter a tag.", Toast.LENGTH_SHORT).show();
                return;
            }

            if (getTotalSelectedTags(systemGroup, popularGroup, customGroup) >= 4) {
                Toast.makeText(this, "You can select up to 4 tags only.", Toast.LENGTH_SHORT).show();
                return;
            }

            addChipToGroup(customGroup, customTag);
            tagInput.setText("");
        });

        builder.setPositiveButton("Confirm", (dialog, which) -> {
            tagsList.clear();
            collectSelectedTags(systemGroup);
            collectSelectedTags(popularGroup);
            collectSelectedTags(customGroup);
            updateTagsContainer();
        });

        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.dismiss());
        builder.show();
    }

    private void addChipToGroup(ChipGroup group, String tagText) {
        Chip chip = new Chip(this);
        chip.setText(tagText);
        chip.setCheckable(true);
        chip.setLayoutParams(new ChipGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));
        chip.setOnCheckedChangeListener((button, isChecked) -> {
            if (isChecked && getTotalSelectedTags(group) > 4) {
                button.setChecked(false);
                Toast.makeText(this, "You can select up to 4 tags only.", Toast.LENGTH_SHORT).show();
            }
        });
        group.addView(chip);
    }

    private int getTotalSelectedTags(ChipGroup... groups) {
        int total = 0;
        for (ChipGroup group : groups) {
            for (int i = 0; i < group.getChildCount(); i++) {
                Chip chip = (Chip) group.getChildAt(i);
                if (chip.isChecked()) total++;
            }
        }
        return total;
    }

    private void collectSelectedTags(ChipGroup group) {
        for (int i = 0; i < group.getChildCount(); i++) {
            Chip chip = (Chip) group.getChildAt(i);
            if (chip.isChecked()) tagsList.add(chip.getText().toString());
        }
    }

    private void loadPopularTags(ChipGroup group, TextView titleView) {
        DatabaseReference tagStatsRef = FirebaseDatabase.getInstance().getReference("TagStats");
        tagStatsRef.orderByChild("count").limitToLast(10).get()
                .addOnSuccessListener(snapshot -> {
                    if (!snapshot.exists()) {
                        titleView.setVisibility(View.GONE);
                        group.setVisibility(View.GONE);
                        return;
                    }

                    ArrayList<String> popularTags = new ArrayList<>();
                    for (DataSnapshot tagSnap : snapshot.getChildren()) {
                        popularTags.add(tagSnap.getKey());
                    }

                    Collections.reverse(popularTags);
                    for (String tag : popularTags) {
                        addChipToGroup(group, tag);
                    }

                    titleView.setVisibility(View.VISIBLE);
                    group.setVisibility(View.VISIBLE);
                })
                .addOnFailureListener(e -> {
                    titleView.setVisibility(View.GONE);
                    group.setVisibility(View.GONE);
                });
    }

    private void updateTagsContainer() {
        tagsContainer.removeAllViews();
        for (String tag : tagsList) {
            TextView tagView = new TextView(this);
            tagView.setText("#" + tag);
            tagView.setPadding(10, 6, 10, 6);
            tagView.setTextColor(getResources().getColor(R.color.black));
            tagView.setBackgroundColor(getResources().getColor(R.color.orange05));
            tagView.setTextSize(14);
            tagsContainer.addView(tagView);
        }
    }

    private String[] getPresetTagsForCategory(String category) {
        switch (category) {
            case "Romance": return new String[]{"Love", "Campus", "Marriage", "CEO"};
            case "Fantasy": return new String[]{"Magic", "Dragons", "Rebirth", "Adventure"};
            case "Horror": return new String[]{"Ghost", "Haunted", "Dark", "Mystery"};
            case "Mystery": return new String[]{"Detective", "Crime", "Puzzle", "Investigation"};
            case "Sci-Fi": return new String[]{"Future", "Space", "AI", "Cyberpunk"};
            case "Historical": return new String[]{"Empire", "War", "Royalty", "Ancient"};
            default: return new String[]{"Drama", "Emotional", "Friendship"};
        }
    }

    private void uploadBook() {
        String title = bookTitleEditText.getText().toString().trim();
        String description = bookDescriptionEditText.getText().toString().trim();

        if (title.isEmpty() || description.isEmpty() || imageUri == null ||
                selectedCategory.isEmpty() || tagsList.isEmpty()) {
            Toast.makeText(this, "Please complete all fields", Toast.LENGTH_SHORT).show();
            return;
        }

        progressDialog.setMessage("Uploading book...");
        progressDialog.show();

        StorageReference storageRef = FirebaseStorage.getInstance().getReference()
                .child("bookCovers/" + System.currentTimeMillis() + ".jpg");

        storageRef.putFile(imageUri)
                .addOnSuccessListener(taskSnapshot ->
                        storageRef.getDownloadUrl().addOnSuccessListener(uri -> {
                            String imageUrl = uri.toString();
                            String bookId = booksRef.push().getKey();
                            String uid = firebaseAuth.getUid();
                            if (bookId == null || uid == null) {
                                progressDialog.dismiss();
                                Toast.makeText(this, "Unexpected error: null id", Toast.LENGTH_SHORT).show();
                                return;
                            }

                            HashMap<String, Object> bookData = new HashMap<>();
                            bookData.put("title", title);
                            bookData.put("description", description);
                            bookData.put("coverUrl", imageUrl);
                            bookData.put("category", selectedCategory);
                            bookData.put("tags", new ArrayList<>(tagsList));
                            bookData.put("authorUid", uid);

                            bookData.put("completed", false);
                            bookData.put("wordCount", 0L);
                            bookData.put("createdAt", ServerValue.TIMESTAMP);

                            booksRef.child(bookId).setValue(bookData)
                                    .addOnSuccessListener(aVoid -> {
                                        progressDialog.dismiss();
                                        Toast.makeText(this, "Book uploaded!", Toast.LENGTH_SHORT).show();
                                        finish();
                                    })
                                    .addOnFailureListener(e -> {
                                        progressDialog.dismiss();
                                        Toast.makeText(this, "Upload failed", Toast.LENGTH_SHORT).show();
                                    });
                        })
                )
                .addOnFailureListener(e -> {
                    progressDialog.dismiss();
                    Toast.makeText(this, "Image upload failed", Toast.LENGTH_SHORT).show();
                });
    }

    private void updateBook() {
        String title = bookTitleEditText.getText().toString();
        String description = bookDescriptionEditText.getText().toString();

        if (title.isEmpty() || description.isEmpty() || selectedCategory.isEmpty() || tagsList.isEmpty()) {
            Toast.makeText(this, "Please complete all fields before updating", Toast.LENGTH_SHORT).show();
            return;
        }

        progressDialog.setMessage("Updating book...");
        progressDialog.show();

        if (imageUri != null) {
            StorageReference storageRef = FirebaseStorage.getInstance().getReference()
                    .child("bookCovers/" + System.currentTimeMillis() + ".jpg");

            storageRef.putFile(imageUri).addOnSuccessListener(taskSnapshot ->
                    storageRef.getDownloadUrl().addOnSuccessListener(uri -> {
                        String imageUrl = uri.toString();
                        updateBookInDatabase(title, description, imageUrl);
                    })
            ).addOnFailureListener(e -> {
                progressDialog.dismiss();
                Toast.makeText(this, "Failed to upload image", Toast.LENGTH_SHORT).show();
            });
        } else {
            String existingCoverUrl = getIntent().getStringExtra("bookCoverUrl");
            updateBookInDatabase(title, description, existingCoverUrl);
        }
    }

    private void updateBookInDatabase(String title, String description, String coverUrl) {
        if (bookId == null) {
            Toast.makeText(this, "Book ID missing", Toast.LENGTH_SHORT).show();
            progressDialog.dismiss();
            return;
        }

        String uid = firebaseAuth.getUid();
        HashMap<String, Object> bookData = new HashMap<>();
        bookData.put("title", title);
        bookData.put("description", description);
        bookData.put("coverUrl", coverUrl);
        bookData.put("category", selectedCategory);
        bookData.put("tags", new ArrayList<>(tagsList));
        bookData.put("authorUid", uid);

        booksRef.child(bookId)
                .updateChildren(bookData)
                .addOnSuccessListener(aVoid -> {
                    progressDialog.dismiss();
                    Toast.makeText(this, "Book updated successfully", Toast.LENGTH_SHORT).show();
                    finish();
                })
                .addOnFailureListener(e -> {
                    progressDialog.dismiss();
                    Toast.makeText(this, "Update failed", Toast.LENGTH_SHORT).show();
                });
    }

    /** 异步加载封面 **/
    private static class LoadImageTask extends AsyncTask<String, Void, Bitmap> {
        private final ImageView imageView;
        public LoadImageTask(ImageView imageView) { this.imageView = imageView; }

        @Override
        protected Bitmap doInBackground(String... urls) {
            try {
                URL url = new URL(urls[0]);
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.connect();
                InputStream input = connection.getInputStream();
                return BitmapFactory.decodeStream(input);
            } catch (Exception e) {
                e.printStackTrace();
                return null;
            }
        }

        @Override
        protected void onPostExecute(Bitmap bitmap) {
            if (bitmap != null) imageView.setImageBitmap(bitmap);
        }
    }
}
