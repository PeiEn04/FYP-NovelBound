package com.example.novelapp;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

public class CreateCoverActivity extends AppCompatActivity {

    private ImageView coverBackground;
    private TextView coverTitle;
    private int currentTemplate = 0;
    private int[] templates = {
            R.drawable.cover_template1,
            R.drawable.cover_template2,
            R.drawable.cover_template3,
            R.drawable.cover_template4,
            R.drawable.cover_template5
    };

    private boolean isTextWhite = true;
    private Typeface[] fonts;
    private int selectedFontIndex = 0;

    private static final String PREFS_NAME = "CoverPrefs";
    private static final String KEY_FONT_INDEX = "LastFontIndex";

    private Uri customBackgroundUri = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_create_cover);

        coverBackground = findViewById(R.id.coverBackground);
        coverTitle = findViewById(R.id.coverTitle);
        Button changeBgButton = findViewById(R.id.btnChangeBg);
        Button toggleColorButton = findViewById(R.id.btnToggleColor);
        Button saveButton = findViewById(R.id.btnSaveCover);
        Spinner fontSpinner = findViewById(R.id.fontSpinner);

        // 初始化字体数组
        fonts = new Typeface[]{
                Typeface.SANS_SERIF,
                Typeface.SERIF,
                Typeface.MONOSPACE,
                Typeface.create("cursive", Typeface.NORMAL)
        };

        // 载入上次使用的字体索引
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        selectedFontIndex = prefs.getInt(KEY_FONT_INDEX, 0);

        // 初始化 Spinner
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(
                this, R.array.font_names, android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        fontSpinner.setAdapter(adapter);
        fontSpinner.setSelection(selectedFontIndex);

        // 字体选择监听（保持加粗）
        fontSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedFontIndex = position;
                Typeface boldTypeface = Typeface.create(fonts[position], Typeface.BOLD);
                coverTitle.setTypeface(boldTypeface);
                prefs.edit().putInt(KEY_FONT_INDEX, position).apply();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        // 获取并显示书名
        String title = getIntent().getStringExtra("bookTitle");
        if (title != null && !title.isEmpty()) {
            coverTitle.setText(title);
        } else {
            coverTitle.setText("Book Title");
        }

        // 强制字体加粗（初始化）
        coverTitle.setTypeface(Typeface.create(fonts[selectedFontIndex], Typeface.BOLD));

        // 默认背景
        coverBackground.setImageResource(templates[currentTemplate]);

        // 切换背景按钮
        changeBgButton.setOnClickListener(v -> showBackgroundChoiceDialog());

        // 切换字体颜色（黑白）
        toggleColorButton.setOnClickListener(v -> {
            if (isTextWhite) {
                coverTitle.setTextColor(getResources().getColor(android.R.color.black));
            } else {
                coverTitle.setTextColor(getResources().getColor(android.R.color.white));
            }
            isTextWhite = !isTextWhite;
        });

        // 保存封面（只截取 coverContainer 区域）
        saveButton.setOnClickListener(v -> {
            // 确保字体加粗后再生成图片
            coverTitle.setTypeface(Typeface.create(fonts[selectedFontIndex], Typeface.BOLD));

            View coverView = findViewById(R.id.coverContainer);
            Bitmap bitmap = createBitmapFromView(coverView);
            Uri uri = saveBitmapAndGetUri(bitmap);
            if (uri != null) {
                Intent resultIntent = new Intent();
                resultIntent.setData(uri);
                setResult(Activity.RESULT_OK, resultIntent);
                finish();
            } else {
                Toast.makeText(this, "Failed to save cover", Toast.LENGTH_SHORT).show();
            }
        });
    }

    /** 弹出背景选择对话框 */
    private void showBackgroundChoiceDialog() {
        String[] options = {"Use Template", "Upload from Gallery"};
        new AlertDialog.Builder(this)
                .setTitle("Change Background")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        // 循环切换模板
                        customBackgroundUri = null;
                        currentTemplate = (currentTemplate + 1) % templates.length;
                        coverBackground.setImageResource(templates[currentTemplate]);
                    } else {
                        openGalleryForBackground();
                    }
                })
                .show();
    }

    /** 打开图库上传自定义背景 */
    private void openGalleryForBackground() {
        Intent intent = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
        galleryLauncher.launch(intent);
    }

    private final ActivityResultLauncher<Intent> galleryLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    customBackgroundUri = result.getData().getData();
                    coverBackground.setImageURI(customBackgroundUri);
                    Toast.makeText(this, "Custom background applied", Toast.LENGTH_SHORT).show();
                }
            });

    /** 按 3:4 比例生成位图 */
    private Bitmap createBitmapFromView(View view) {
        int width = view.getWidth();
        int height = (int) (width * 4f / 3f);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        view.layout(0, 0, width, height);
        view.draw(canvas);
        return bitmap;
    }

    /** 保存生成的图片并返回 URI */
    private Uri saveBitmapAndGetUri(Bitmap bitmap) {
        try {
            File file = new File(getCacheDir(), "cover_" + System.currentTimeMillis() + ".png");
            FileOutputStream out = new FileOutputStream(file);
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            out.close();
            return Uri.fromFile(file);
        } catch (IOException e) {
            e.printStackTrace();
            return null;
        }
    }
}
