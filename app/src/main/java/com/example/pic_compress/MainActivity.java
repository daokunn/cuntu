package com.example.pic_compress;

import android.Manifest;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.cardview.widget.CardView;
import com.google.android.material.button.MaterialButtonToggleGroup;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;
import androidx.annotation.NonNull;

import android.view.Menu;
import android.view.MenuItem;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity implements ImageAdapter.OnImageRemovedListener {

    private static final String TAG = "MainActivity";
    private static final int REQUEST_READ_MEDIA_IMAGES = 101;
    private static final int REQUEST_STORAGE_PERMISSION = 102;
    private static final String PREFS_NAME = "pic_compress_prefs";
    private static final String PREF_USB_TREE_URI = "usb_tree_uri";

    public enum FunctionMode {
        NORMAL_COMPRESSION,
        STITCH_MODE,
        SOCIAL_SECURITY_MODE
    }

    private List<Uri> selectedImageUris = new ArrayList<>();
    private ImageAdapter imageAdapter;
    private FunctionMode currentMode = FunctionMode.NORMAL_COMPRESSION;

    private int socialSecurityWidth = 358;
    private int socialSecurityHeight = 441;

    private TextView selectedCountTextView;
    private RecyclerView imagePreviewRecyclerView;
    private Button compressButton;
    private EditText targetSizeEditText;
    private EditText qualityEditText;
    private CardView normalCompressionCard;
    private CardView stitchModeCard;
    private CardView socialSecurityCard;
    private TextView socialSecuritySizeText;
    private View progressDialog;
    private TextView progressText;
    private ProgressBar progressBar;
    private TextView progressPercentage;
    private View stitchDirectionCard;
    private MaterialButtonToggleGroup directionToggleGroup;
    private TextView usbStatusText;
    private Uri usbTreeUri;
    private StorageManager storageManager;
    private ImageCompressor.StitchDirection stitchDirection = ImageCompressor.StitchDirection.VERTICAL;

    /** 手动选择目录（兜底入口） */
    private final ActivityResultLauncher<Uri> usbTreeLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocumentTree(),
            uri -> {
                if (uri != null) {
                    setUsbTreeUri(uri);
                }
            });

    /** 请求访问某个可移动存储分区（SAF 授权），拿到根目录 tree Uri */
    private final ActivityResultLauncher<Intent> volumeAccessLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                Intent data = result.getData();
                if (result.getResultCode() == RESULT_OK && data != null && data.getData() != null) {
                    setUsbTreeUri(data.getData());
                }
            });

    private ExecutorService executorService;
    private Handler mainHandler;

    private final ActivityResultLauncher<Intent> imagePickerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    handleImagePickerResult(result.getData());
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_main);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        androidx.appcompat.widget.Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        initUI();
        storageManager = (StorageManager) getSystemService(STORAGE_SERVICE);
        loadSavedUsbDirectory();

        executorService = Executors.newSingleThreadExecutor();
        mainHandler = new Handler(Looper.getMainLooper());

        compressButton.setOnClickListener(v -> compressImages());
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_about) {
            showAboutDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showAboutDialog() {
        Intent intent = new Intent(this, AboutActivity.class);
        startActivity(intent);
    }

    private void initUI() {
        selectedCountTextView = findViewById(R.id.selectedCountTextView);
        imagePreviewRecyclerView = findViewById(R.id.imagePreviewRecyclerView);
        compressButton = findViewById(R.id.compressButton);
        targetSizeEditText = findViewById(R.id.targetSizeEditText);
        qualityEditText = findViewById(R.id.qualityEditText);
        normalCompressionCard = findViewById(R.id.normalCompressionCard);
        stitchModeCard = findViewById(R.id.stitchModeCard);
        socialSecurityCard = findViewById(R.id.socialSecurityCard);
        socialSecuritySizeText = findViewById(R.id.socialSecuritySizeText);
        progressDialog = findViewById(R.id.progressDialog);
        progressText = findViewById(R.id.progressText);
        progressBar = findViewById(R.id.progressBar);
        progressPercentage = findViewById(R.id.progressPercentage);
        stitchDirectionCard = findViewById(R.id.stitchDirectionCard);
        directionToggleGroup = findViewById(R.id.directionToggleGroup);
        usbStatusText = findViewById(R.id.usbStatusText);

        targetSizeEditText.setText("500");
        qualityEditText.setText("80");

        imageAdapter = new ImageAdapter(this, selectedImageUris, this);
        imagePreviewRecyclerView.setLayoutManager(new GridLayoutManager(this, 3));
        imagePreviewRecyclerView.setAdapter(imageAdapter);

        ItemTouchHelper itemTouchHelper = new ItemTouchHelper(new ItemTouchHelper.SimpleCallback(
                ItemTouchHelper.UP | ItemTouchHelper.DOWN | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT,
                0) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder,
                                  @NonNull RecyclerView.ViewHolder target) {
                int fromPosition = viewHolder.getAdapterPosition();
                int toPosition = target.getAdapterPosition();
                imageAdapter.moveItem(fromPosition, toPosition);
                return true;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
            }
        });
        itemTouchHelper.attachToRecyclerView(imagePreviewRecyclerView);

        normalCompressionCard.setOnClickListener(v -> setMode(FunctionMode.NORMAL_COMPRESSION));
        stitchModeCard.setOnClickListener(v -> setMode(FunctionMode.STITCH_MODE));
        socialSecurityCard.setOnClickListener(v -> setMode(FunctionMode.SOCIAL_SECURITY_MODE));

        View editSizeIcon = findViewById(R.id.editSizeIcon);
        editSizeIcon.setOnClickListener(v -> showEditSizeDialog());

        directionToggleGroup.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (!isChecked) {
                return;
            }
            stitchDirection = checkedId == R.id.horizontalDirectionButton
                    ? ImageCompressor.StitchDirection.HORIZONTAL
                    : ImageCompressor.StitchDirection.VERTICAL;
        });

        Button chooseUsbButton = findViewById(R.id.chooseUsbButton);
        chooseUsbButton.setOnClickListener(v -> chooseUsbPartition());

        updateSocialSecuritySizeText();
    }

    private void updateSocialSecuritySizeText() {
        socialSecuritySizeText.setText(socialSecurityWidth + " × " + socialSecurityHeight + " px");
    }

    private void setMode(FunctionMode mode) {
        currentMode = mode;
        stitchDirectionCard.setVisibility(mode == FunctionMode.STITCH_MODE ? View.VISIBLE : View.GONE);

        normalCompressionCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.colorSurfaceVariant));
        stitchModeCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.colorSurfaceVariant));
        socialSecurityCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.colorSurfaceVariant));

        TextView normalTitle = normalCompressionCard.findViewById(android.R.id.text1);
        TextView normalSub = normalCompressionCard.findViewWithTag("subtitle");
        TextView stitchTitle = stitchModeCard.findViewById(android.R.id.text1);
        TextView stitchSub = stitchModeCard.findViewWithTag("subtitle");
        TextView socialTitle = socialSecurityCard.findViewById(android.R.id.text1);

        if (normalTitle != null) normalTitle.setTextColor(ContextCompat.getColor(this, R.color.colorOnSurface));
        if (normalSub != null) normalSub.setTextColor(ContextCompat.getColor(this, R.color.colorOnSurfaceVariant));
        if (stitchTitle != null) stitchTitle.setTextColor(ContextCompat.getColor(this, R.color.colorOnSurface));
        if (stitchSub != null) stitchSub.setTextColor(ContextCompat.getColor(this, R.color.colorOnSurfaceVariant));
        if (socialTitle != null) socialTitle.setTextColor(ContextCompat.getColor(this, R.color.colorOnSurface));

        switch (mode) {
            case NORMAL_COMPRESSION:
                normalCompressionCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.colorPrimary));
                if (normalTitle != null) normalTitle.setTextColor(ContextCompat.getColor(this, R.color.colorOnPrimary));
                if (normalSub != null) normalSub.setTextColor(ContextCompat.getColor(this, R.color.colorOnPrimary));
                break;
            case STITCH_MODE:
                stitchModeCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.colorPrimary));
                if (stitchTitle != null) stitchTitle.setTextColor(ContextCompat.getColor(this, R.color.colorOnPrimary));
                if (stitchSub != null) stitchSub.setTextColor(ContextCompat.getColor(this, R.color.colorOnPrimary));
                break;
            case SOCIAL_SECURITY_MODE:
                socialSecurityCard.setCardBackgroundColor(ContextCompat.getColor(this, R.color.colorPrimary));
                if (socialTitle != null) socialTitle.setTextColor(ContextCompat.getColor(this, R.color.colorOnPrimary));
                break;
        }
    }

    private void showEditSizeDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle(getString(R.string.edit_size));

        View view = getLayoutInflater().inflate(R.layout.dialog_edit_size, null);
        EditText widthEditText = view.findViewById(R.id.widthEditText);
        EditText heightEditText = view.findViewById(R.id.heightEditText);

        widthEditText.setText(String.valueOf(socialSecurityWidth));
        heightEditText.setText(String.valueOf(socialSecurityHeight));

        builder.setView(view);

        builder.setPositiveButton(getString(R.string.ok), (dialog, which) -> {
            try {
                int width = Integer.parseInt(widthEditText.getText().toString());
                int height = Integer.parseInt(heightEditText.getText().toString());

                if (width > 0 && height > 0) {
                    socialSecurityWidth = width;
                    socialSecurityHeight = height;
                    updateSocialSecuritySizeText();
                } else {
                    Toast.makeText(MainActivity.this, "尺寸必须大于0", Toast.LENGTH_SHORT).show();
                }
            } catch (NumberFormatException e) {
                Toast.makeText(MainActivity.this, "请输入有效的数字", Toast.LENGTH_SHORT).show();
            }
        });

        builder.setNegativeButton(getString(R.string.cancel), (dialog, which) -> dialog.dismiss());

        builder.show();
    }

    public void selectImages(View view) {
        if (checkPermissions()) {
            openImagePicker();
        } else {
            requestPermissions();
        }
    }

    private boolean checkPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED;
        } else {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
        }
    }

    private void requestPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_MEDIA_IMAGES},
                    REQUEST_READ_MEDIA_IMAGES);
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQUEST_STORAGE_PERMISSION);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        boolean allGranted = true;
        for (int result : grantResults) {
            if (result != PackageManager.PERMISSION_GRANTED) {
                allGranted = false;
                break;
            }
        }

        if (allGranted) {
            openImagePicker();
        } else {
            Toast.makeText(this, getString(R.string.permission_denied), Toast.LENGTH_SHORT).show();
        }
    }

    private void openImagePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("image/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        imagePickerLauncher.launch(Intent.createChooser(intent, getString(R.string.select_images)));
    }

    private void handleImagePickerResult(Intent data) {
        try {
            selectedImageUris.clear();

            if (data.getClipData() != null) {
                int count = data.getClipData().getItemCount();
                for (int i = 0; i < count; i++) {
                    Uri imageUri = data.getClipData().getItemAt(i).getUri();
                    selectedImageUris.add(imageUri);
                }
            } else if (data.getData() != null) {
                selectedImageUris.add(data.getData());
            }

            updateSelectedImagesUI();
        } catch (Exception e) {
            Log.e(TAG, "处理图片选择结果失败: " + e.getMessage());
            Toast.makeText(this, getString(R.string.select_images_error), Toast.LENGTH_SHORT).show();
        }
    }

    private void updateSelectedImagesUI() {
        int count = selectedImageUris.size();

        if (count > 0) {
            selectedCountTextView.setText(String.format(getString(R.string.selected_count), count));
            imagePreviewRecyclerView.setVisibility(View.VISIBLE);
            compressButton.setEnabled(true);
        } else {
            selectedCountTextView.setText(getString(R.string.no_images_selected));
            imagePreviewRecyclerView.setVisibility(View.GONE);
            compressButton.setEnabled(false);
        }

        imageAdapter.notifyDataSetChanged();
    }

    @Override
    public void onImageRemoved(int position) {
        updateSelectedImagesUI();
    }

    private void compressImages() {
        if (selectedImageUris.isEmpty()) {
            Toast.makeText(this, getString(R.string.no_images_selected), Toast.LENGTH_SHORT).show();
            return;
        }

        if (currentMode == FunctionMode.STITCH_MODE && selectedImageUris.size() < 2) {
            Toast.makeText(this, "拼接模式至少需要选择2张图片", Toast.LENGTH_SHORT).show();
            return;
        }

        int targetSizeKb;
        int quality;

        try {
            targetSizeKb = Integer.parseInt(targetSizeEditText.getText().toString());
            quality = Integer.parseInt(qualityEditText.getText().toString());

            if (targetSizeKb <= 0) {
                Toast.makeText(this, "目标大小必须大于0", Toast.LENGTH_SHORT).show();
                return;
            }

            if (quality < 1 || quality > 100) {
                Toast.makeText(this, "压缩质量必须在1-100之间", Toast.LENGTH_SHORT).show();
                return;
            }
        } catch (NumberFormatException e) {
            Toast.makeText(this, "请输入有效的数字", Toast.LENGTH_SHORT).show();
            return;
        }

        showProgressDialog();

        executorService.execute(() -> {
            List<File> outputFiles = new ArrayList<>();

            try {
                switch (currentMode) {
                    case STITCH_MODE:
                        updateProgressUI(getString(R.string.stitch_progress), 0, 50);
                        File stitchedFile = ImageCompressor.stitchImages(this, selectedImageUris, stitchDirection);
                        updateProgressUI("正在压缩拼接后的图片...", 50, 50);
                        File compressedFile = ImageCompressor.compressImage(
                                this,
                                stitchedFile,
                                targetSizeKb,
                                quality
                        );
                        outputFiles.add(compressedFile);
                        stitchedFile.delete();
                        break;

                    case SOCIAL_SECURITY_MODE:
                        updateProgressUI("正在处理社保照片...", 0, 50);
                        for (Uri uri : selectedImageUris) {
                            File avatarFile = ImageCompressor.processAvatar(this, uri, socialSecurityWidth, socialSecurityHeight);
                            if (avatarFile != null) {
                                outputFiles.add(avatarFile);
                            }
                        }
                        updateProgressUI("处理完成", 100, 100);
                        break;

                    case NORMAL_COMPRESSION:
                    default:
                        outputFiles = ImageCompressor.compressImages(
                                this,
                                selectedImageUris,
                                targetSizeKb,
                                quality,
                                new ImageCompressor.CompressionListener() {
                                    @Override
                                    public void onProgress(int current, int total, int percentage) {
                                        updateProgress(current, total, percentage);
                                    }

                                    @Override
                                    public void onError(int index, String message) {
                                        Log.e(TAG, "压缩图片失败 (索引: " + index + "): " + message);
                                    }
                                }
                        );
                        break;
                }

                SaveResult result = saveOutputFiles(outputFiles);

                mainHandler.post(() -> {
                    hideProgressDialog();
                    if (result.galleryOk) {
                        Toast.makeText(MainActivity.this, getString(R.string.images_saved), Toast.LENGTH_LONG).show();
                    } else {
                        Toast.makeText(MainActivity.this, getString(R.string.save_error), Toast.LENGTH_SHORT).show();
                    }
                    if (result.usbSaved > 0) {
                        Toast.makeText(MainActivity.this,
                                getString(R.string.usb_saved, result.usbSaved), Toast.LENGTH_LONG).show();
                    } else if (result.usbFailed > 0) {
                        Toast.makeText(MainActivity.this, getString(R.string.usb_save_error), Toast.LENGTH_LONG).show();
                    }
                });
            } catch (IOException e) {
                Log.e(TAG, "处理图片失败: " + e.getMessage());
                mainHandler.post(() -> {
                    hideProgressDialog();
                    Toast.makeText(MainActivity.this, "处理图片失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    private void updateProgressUI(String progressText, int currentValue, int percentage) {
        mainHandler.post(() -> {
            this.progressText.setText(progressText);
            this.progressBar.setProgress(currentValue);
            this.progressPercentage.setText(percentage + "%");
        });
    }

    private void showProgressDialog() {
        progressDialog.setVisibility(View.VISIBLE);
        progressBar.setProgress(0);
        progressPercentage.setText("0%");
    }

    private void hideProgressDialog() {
        progressDialog.setVisibility(View.GONE);
    }

    private void updateProgress(int current, int total, int percentage) {
        mainHandler.post(() -> {
            progressText.setText(String.format(getString(R.string.compression_progress), current, total));
            progressBar.setProgress(percentage);
            progressPercentage.setText(percentage + "%");
        });
    }

    private static class SaveResult {
        boolean galleryOk = true;
        int usbSaved;
        int usbFailed;
    }

    /** 相册始终保存；若已授权 U 盘目录，则同时写入 U 盘 */
    private SaveResult saveOutputFiles(List<File> outputFiles) {
        SaveResult result = new SaveResult();

        for (File file : outputFiles) {
            // 相册与 U 盘使用同一个文件名，避免两边对不上
            final String fileName = generateFileName();

            try {
                saveImageToGallery(file, fileName);
            } catch (IOException e) {
                Log.e(TAG, "保存图片到相册失败: " + e.getMessage());
                result.galleryOk = false;
            }

            if (usbTreeUri != null) {
                try {
                    copyFileToUsb(file, fileName, "image/jpeg");
                    result.usbSaved++;
                } catch (Exception e) {
                    Log.e(TAG, "写入 U 盘失败: " + e.getMessage());
                    result.usbFailed++;
                }
            }

            if (!file.delete()) {
                Log.w(TAG, "临时文件删除失败: " + file.getAbsolutePath());
            }
        }

        return result;
    }

    /**
     * 可靠写入 U 盘（SAF）：
     * 1) 文件名保留 .jpg 后缀，确保 Windows / 麒麟等系统能按扩展名识别并打开；
     * 2) 完整写入后按「写入字节数 + 读回文件大小 + 图片能否解码」三重校验；
     * 3) 校验不通过立即删除目标文件，绝不把损坏文件留在 U 盘上。
     */
    private void copyFileToUsb(File file, String fileName, String mimeType) throws IOException {
        Uri rootUri = DocumentsContract.buildDocumentUriUsingTree(
                usbTreeUri, DocumentsContract.getTreeDocumentId(usbTreeUri));

        Uri destUri = DocumentsContract.createDocument(
                getContentResolver(), rootUri, mimeType, fileName);
        if (destUri == null) {
            throw new IOException("无法在 U 盘创建文件");
        }

        boolean verified = false;
        try {
            long sourceLength = file.length();
            // 完整写入
            try (InputStream inputStream = new FileInputStream(file);
                 OutputStream outputStream = getContentResolver().openOutputStream(destUri, "w")) {
                if (outputStream == null) {
                    throw new IOException("无法打开 U 盘输出流");
                }
                byte[] buffer = new byte[16384];
                int bytesRead;
                long written = 0;
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, bytesRead);
                    written += bytesRead;
                }
                outputStream.flush();
                if (written != sourceLength) {
                    throw new IOException("写入字节数不完整: " + written + "/" + sourceLength);
                }
            }

            // 写后校验：字节数 + 能否解码为图片
            verifyUsbFile(destUri, sourceLength);
            verified = true;
        } finally {
            if (!verified) {
                try {
                    DocumentsContract.deleteDocument(getContentResolver(), destUri);
                } catch (Exception ignore) {
                    Log.w(TAG, "清理 U 盘损坏文件失败: " + destUri);
                }
            }
        }
    }

    /** 读回 U 盘文件做完整性校验 */
    private void verifyUsbFile(Uri uri, long expectedLength) throws IOException {
        // 1) 校验文件大小
        Long size = null;
        try (Cursor cursor = getContentResolver().query(
                uri,
                new String[]{DocumentsContract.Document.COLUMN_SIZE},
                null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE);
                if (idx >= 0) {
                    size = cursor.getLong(idx);
                }
            }
        }
        if (size == null) {
            throw new IOException("无法读取 U 盘文件大小");
        }
        // 部分文件系统上报大小有偏差，允许少量误差；偏差过大视为写入失败
        if (size <= 0 || Math.abs(size - expectedLength) > Math.max(1024, expectedLength * 0.01)) {
            throw new IOException("U 盘文件大小校验失败: " + size + "/" + expectedLength);
        }

        // 2) 校验图片能否被解码（真正能打开）
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        try (InputStream check = getContentResolver().openInputStream(uri)) {
            if (check == null) {
                throw new IOException("无法读回 U 盘文件");
            }
            BitmapFactory.decodeStream(check, null, options);
        }
        if (options.outWidth <= 0 || options.outHeight <= 0) {
            throw new IOException("U 盘图片解码校验失败");
        }
    }

    private void loadSavedUsbDirectory() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        String saved = prefs.getString(PREF_USB_TREE_URI, null);
        if (saved != null) {
            Uri savedUri = Uri.parse(saved);
            for (UriPermission permission : getContentResolver().getPersistedUriPermissions()) {
                if (permission.getUri().equals(savedUri) && permission.isWritePermission()) {
                    usbTreeUri = savedUri;
                    break;
                }
            }
            if (usbTreeUri == null) {
                prefs.edit().remove(PREF_USB_TREE_URI).apply();
            }
        }
        updateUsbStatus();
    }

    /**
     * 选择 U 盘分区：
     * - 自动枚举已插入的可移动存储（U盘分区）
     * - 只有一个分区：直接发起授权并写入
     * - 多个分区：弹窗让用户选
     * - 检测不到：回退到系统目录选择器（手动兜底）
     */
    private void chooseUsbPartition() {
        List<StorageVolume> volumes = getRemovableVolumes();

        if (volumes.isEmpty()) {
            Toast.makeText(this, R.string.usb_no_partition_fallback, Toast.LENGTH_SHORT).show();
            usbTreeLauncher.launch(null);
            return;
        }

        if (volumes.size() == 1) {
            requestVolumeAccess(volumes.get(0));
            return;
        }

        // 多个分区：让用户选择
        CharSequence[] labels = new CharSequence[volumes.size()];
        for (int i = 0; i < volumes.size(); i++) {
            String desc = volumes.get(i).getDescription(this);
            labels[i] = (desc != null && !desc.isEmpty())
                    ? desc
                    : getString(R.string.usb_partition_generic, i + 1);
        }
        final List<StorageVolume> finalVolumes = volumes;
        new AlertDialog.Builder(this)
                .setTitle(R.string.usb_choose_partition_title)
                .setItems(labels, (dialog, which) -> requestVolumeAccess(finalVolumes.get(which)))
                .setNeutralButton(R.string.usb_choose_manual, (dialog, which) -> usbTreeLauncher.launch(null))
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    /** 获取已挂载的可移动存储卷（U盘各分区） */
    private List<StorageVolume> getRemovableVolumes() {
        List<StorageVolume> result = new ArrayList<>();
        if (storageManager == null) {
            return result;
        }
        try {
            List<StorageVolume> all = storageManager.getStorageVolumes();
            for (StorageVolume volume : all) {
                if (volume.isRemovable() && StorageVolume.STATE_MOUNTED.equals(volume.getState())) {
                    result.add(volume);
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "枚举存储分区失败: " + e.getMessage());
        }
        return result;
    }

    /** 向指定分区申请 SAF 根目录写权限 */
    private void requestVolumeAccess(StorageVolume volume) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent accessIntent = volume.createAccessIntent();
            if (accessIntent != null) {
                try {
                    volumeAccessLauncher.launch(accessIntent);
                    return;
                } catch (Exception e) {
                    Log.e(TAG, "申请分区访问失败: " + e.getMessage());
                }
            }
        }
        // 低版本或申请失败：回退手动选择
        Toast.makeText(this, R.string.usb_no_partition_fallback, Toast.LENGTH_SHORT).show();
        usbTreeLauncher.launch(null);
    }

    private void setUsbTreeUri(Uri uri) {
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            usbTreeUri = uri;
            getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                    .edit().putString(PREF_USB_TREE_URI, uri.toString()).apply();
            updateUsbStatus();
            Toast.makeText(this, "已设置 U 盘目录", Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Log.e(TAG, "获取 U 盘目录权限失败: " + e.getMessage());
            Toast.makeText(this, "无法获取该目录的写入权限", Toast.LENGTH_LONG).show();
        }
    }

    private void updateUsbStatus() {
        if (usbTreeUri == null) {
            usbStatusText.setText(R.string.usb_not_set);
        } else {
            String display = usbTreeUri.getLastPathSegment();
            if (display == null || display.isEmpty()) {
                display = DocumentsContract.getTreeDocumentId(usbTreeUri);
            }
            usbStatusText.setText(getString(R.string.usb_set, display));
        }
    }

    private void saveImageToGallery(File file, String fileName) throws IOException {
        ContentValues values = new ContentValues();
        values.put(MediaStore.Images.Media.DISPLAY_NAME, fileName);
        values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        values.put(MediaStore.Images.Media.DATE_ADDED, System.currentTimeMillis() / 1000);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PicCompress");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
        } else {
            values.put(MediaStore.Images.Media.DATA, file.getAbsolutePath());
        }

        Uri uri = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
        if (uri == null) {
            throw new IOException("无法创建媒体URI");
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try (InputStream inputStream = new FileInputStream(file);
                 OutputStream outputStream = getContentResolver().openOutputStream(uri)) {
                byte[] buffer = new byte[1024];
                int bytesRead;
                while ((bytesRead = inputStream.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, bytesRead);
                }
                outputStream.flush();
            }

            values.clear();
            values.put(MediaStore.Images.Media.IS_PENDING, 0);
            getContentResolver().update(uri, values, null, null);
        }

        sendBroadcast(new Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(file)));
    }

    private String generateFileName() {
        String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.getDefault()).format(new Date());
        return "COMPRESSED_" + timeStamp + ".jpg";
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (executorService != null && !executorService.isShutdown()) {
            executorService.shutdown();
        }
    }
}