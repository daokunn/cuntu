package com.example.pic_compress;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class ImageCompressor {

    private static final String TAG = "ImageCompressor";
    private static final int MAX_QUALITY = 100;
    private static final int MIN_QUALITY = 10;
    private static final int QUALITY_STEP = 5;

    /** 图片拼接方向 */
    public enum StitchDirection {
        VERTICAL,
        HORIZONTAL
    }

    /**
     * 压缩单张图片到指定大小以下（Uri版本）
     * @param context 上下文
     * @param imageUri 图片Uri
     * @param targetSizeKb 目标大小（KB）
     * @param initialQuality 初始压缩质量
     * @return 压缩后的图片文件
     * @throws IOException
     */
    public static File compressImage(Context context, Uri imageUri, int targetSizeKb, int initialQuality) throws IOException {
        // 获取图片输入流
        InputStream inputStream = context.getContentResolver().openInputStream(imageUri);
        if (inputStream == null) {
            throw new IOException("无法打开图片文件");
        }

        // 解码图片并处理旋转
        Bitmap bitmap = decodeAndRotateImage(context, imageUri);
        inputStream.close();

        return compressBitmap(bitmap, targetSizeKb, initialQuality);
    }

    /**
     * 压缩单张图片到指定大小以下（File版本）
     * @param context 上下文
     * @param imageFile 图片文件
     * @param targetSizeKb 目标大小（KB）
     * @param initialQuality 初始压缩质量
     * @return 压缩后的图片文件
     * @throws IOException
     */
    public static File compressImage(Context context, File imageFile, int targetSizeKb, int initialQuality) throws IOException {
        // 解码图片并处理旋转
        Bitmap bitmap = decodeAndRotateImage(imageFile);
        
        return compressBitmap(bitmap, targetSizeKb, initialQuality);
    }

    /**
     * 压缩Bitmap到指定大小以下
     * @param bitmap 原始Bitmap
     * @param targetSizeKb 目标大小（KB）
     * @param initialQuality 初始压缩质量
     * @return 压缩后的图片文件
     * @throws IOException
     */
    private static File compressBitmap(Bitmap bitmap, int targetSizeKb, int initialQuality) throws IOException {
        // 计算目标字节大小
        long targetSizeBytes = targetSizeKb * 1024L;
        
        // 创建临时文件
        File compressedFile = createTempFile();
        
        // 开始压缩
        int quality = initialQuality;
        boolean compressionSuccess = false;
        
        while (quality >= MIN_QUALITY) {
            // 压缩图片
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos);
            byte[] bytes = baos.toByteArray();
            
            // 检查压缩后的大小
            if (bytes.length <= targetSizeBytes) {
                // 保存压缩后的图片
                FileOutputStream fos = new FileOutputStream(compressedFile);
                fos.write(bytes);
                fos.flush();
                fos.close();
                compressionSuccess = true;
                break;
            }
            
            // 如果大小还不够小，降低质量继续压缩
            quality -= QUALITY_STEP;
        }
        
        // 如果通过质量压缩还不够，尝试缩小图片尺寸
        if (!compressionSuccess) {
            int maxDimension = calculateMaxDimension(bitmap, targetSizeBytes);
            Bitmap resizedBitmap = resizeBitmap(bitmap, maxDimension);
            
            // 再次尝试质量压缩
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            resizedBitmap.compress(Bitmap.CompressFormat.JPEG, MIN_QUALITY, baos);
            byte[] bytes = baos.toByteArray();
            
            FileOutputStream fos = new FileOutputStream(compressedFile);
            fos.write(bytes);
            fos.flush();
            fos.close();
            
            resizedBitmap.recycle();
        }
        
        // 释放资源
        bitmap.recycle();
        
        return compressedFile;
    }

    /**
     * 拼接图片（保持原有行为：垂直拼接）
     */
    public static File stitchImages(Context context, List<Uri> imageUris) throws IOException {
        return stitchImages(context, imageUris, StitchDirection.VERTICAL);
    }

    /**
     * 按指定方向拼接图片
     * @param direction 竖屏 / 横屏
     */
    public static File stitchImages(Context context, List<Uri> imageUris, StitchDirection direction) throws IOException {
        if (imageUris == null || imageUris.isEmpty()) {
            throw new IllegalArgumentException("图片列表不能为空");
        }
        if (direction == StitchDirection.HORIZONTAL) {
            return stitchImagesHorizontally(context, imageUris);
        }
        return stitchImagesVertically(context, imageUris);
    }

    /** 垂直拼接：宽度取最大值，高度累加，图片水平居中 */
    private static File stitchImagesVertically(Context context, List<Uri> imageUris) throws IOException {
        List<Bitmap> bitmaps = new ArrayList<>();
        int maxWidth = 0;
        int totalHeight = 0;
        final int MAX_STITCH_WIDTH = 2048;

        for (Uri uri : imageUris) {
            Bitmap originalBitmap = decodeAndRotateImage(context, uri, false);
            Bitmap bitmap;
            if (originalBitmap.getWidth() > MAX_STITCH_WIDTH) {
                float scaleFactor = (float) MAX_STITCH_WIDTH / originalBitmap.getWidth();
                int newHeight = (int) (originalBitmap.getHeight() * scaleFactor);
                bitmap = Bitmap.createScaledBitmap(originalBitmap, MAX_STITCH_WIDTH, newHeight, true);
                originalBitmap.recycle();
            } else {
                bitmap = originalBitmap;
            }

            bitmaps.add(bitmap);
            maxWidth = Math.max(maxWidth, bitmap.getWidth());
            totalHeight += bitmap.getHeight();
        }

        Bitmap stitchedBitmap = Bitmap.createBitmap(maxWidth, totalHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(stitchedBitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        int currentY = 0;
        for (Bitmap bitmap : bitmaps) {
            int x = (maxWidth - bitmap.getWidth()) / 2;
            canvas.drawBitmap(bitmap, x, currentY, paint);
            currentY += bitmap.getHeight();
        }

        for (Bitmap bitmap : bitmaps) {
            bitmap.recycle();
        }

        return saveStitchedBitmap(stitchedBitmap);
    }

    /** 横屏拼接：高度取最大值，宽度累加，图片垂直居中 */
    private static File stitchImagesHorizontally(Context context, List<Uri> imageUris) throws IOException {
        List<Bitmap> bitmaps = new ArrayList<>();
        int maxHeight = 0;
        int totalWidth = 0;
        final int MAX_STITCH_HEIGHT = 2048;

        for (Uri uri : imageUris) {
            Bitmap originalBitmap = decodeAndRotateImage(context, uri, false);
            Bitmap bitmap;
            if (originalBitmap.getHeight() > MAX_STITCH_HEIGHT) {
                float scaleFactor = (float) MAX_STITCH_HEIGHT / originalBitmap.getHeight();
                int newWidth = (int) (originalBitmap.getWidth() * scaleFactor);
                bitmap = Bitmap.createScaledBitmap(originalBitmap, newWidth, MAX_STITCH_HEIGHT, true);
                originalBitmap.recycle();
            } else {
                bitmap = originalBitmap;
            }

            bitmaps.add(bitmap);
            maxHeight = Math.max(maxHeight, bitmap.getHeight());
            totalWidth += bitmap.getWidth();
        }

        Bitmap stitchedBitmap = Bitmap.createBitmap(totalWidth, maxHeight, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(stitchedBitmap);
        // JPEG 不支持透明通道，先铺白底避免留白处变黑
        canvas.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        int currentX = 0;
        for (Bitmap bitmap : bitmaps) {
            int y = (maxHeight - bitmap.getHeight()) / 2;
            canvas.drawBitmap(bitmap, currentX, y, paint);
            currentX += bitmap.getWidth();
        }

        for (Bitmap bitmap : bitmaps) {
            bitmap.recycle();
        }

        return saveStitchedBitmap(stitchedBitmap);
    }

    private static File saveStitchedBitmap(Bitmap stitchedBitmap) throws IOException {
        File stitchedFile = createTempFile();
        FileOutputStream fos = new FileOutputStream(stitchedFile);
        // 与原有拼接逻辑一致：质量 90
        stitchedBitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos);
        fos.flush();
        fos.close();
        stitchedBitmap.recycle();
        return stitchedFile;
    }

    /**
     * 批量压缩图片
     * @param context 上下文
     * @param imageUris 图片Uri列表
     * @param targetSizeKb 目标大小（KB）
     * @param initialQuality 初始压缩质量
     * @param listener 进度监听器
     * @return 压缩后的图片文件列表
     */
    public static List<File> compressImages(Context context, List<Uri> imageUris, int targetSizeKb, 
                                           int initialQuality, CompressionListener listener) {
        List<File> compressedFiles = new ArrayList<>();
        int totalImages = imageUris.size();
        
        for (int i = 0; i < totalImages; i++) {
            try {
                File compressedFile = compressImage(context, imageUris.get(i), targetSizeKb, initialQuality);
                compressedFiles.add(compressedFile);
                
                // 通知进度
                if (listener != null) {
                    int progress = (i + 1) * 100 / totalImages;
                    listener.onProgress(i + 1, totalImages, progress);
                }
            } catch (IOException e) {
                Log.e(TAG, "压缩图片失败: " + e.getMessage());
                // 即使单个图片压缩失败，也继续处理其他图片
                if (listener != null) {
                    listener.onError(i, e.getMessage());
                }
            }
        }
        
        return compressedFiles;
    }

    /**
     * 解码图片并处理旋转（Uri版本）
     */
    private static Bitmap decodeAndRotateImage(Context context, Uri imageUri) throws IOException {
        return decodeAndRotateImage(context, imageUri, false);
    }

    /**
     * 解码图片并处理旋转（Uri版本，支持是否保持原始尺寸）
     */
    private static Bitmap decodeAndRotateImage(Context context, Uri imageUri, boolean keepOriginalSize) throws IOException {
        // 获取图片的方向信息
        int rotation = getImageRotation(context, imageUri);
        
        // 解码图片
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        
        InputStream inputStream = context.getContentResolver().openInputStream(imageUri);
        BitmapFactory.decodeStream(inputStream, null, options);
        inputStream.close();
        
        // 计算合适的采样率（如果不需要保持原始尺寸）
        if (!keepOriginalSize) {
            options.inSampleSize = calculateInSampleSize(options, 2048, 2048);
        } else {
            options.inSampleSize = 1; // 保持原始尺寸
        }
        options.inJustDecodeBounds = false;
        
        // 重新解码图片
        inputStream = context.getContentResolver().openInputStream(imageUri);
        Bitmap bitmap = BitmapFactory.decodeStream(inputStream, null, options);
        inputStream.close();
        
        // 处理旋转
        if (rotation != 0 && bitmap != null) {
            Matrix matrix = new Matrix();
            matrix.postRotate(rotation);
            Bitmap rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            bitmap.recycle();
            return rotatedBitmap;
        }
        
        return bitmap;
    }

    /**
     * 解码图片并处理旋转（File版本）
     */
    private static Bitmap decodeAndRotateImage(File imageFile) throws IOException {
        return decodeAndRotateImage(imageFile, false);
    }

    /**
     * 解码图片并处理旋转（File版本，支持是否保持原始尺寸）
     */
    private static Bitmap decodeAndRotateImage(File imageFile, boolean keepOriginalSize) throws IOException {
        // 获取图片的方向信息
        int rotation = getImageRotation(imageFile);
        
        // 解码图片
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        
        BitmapFactory.decodeFile(imageFile.getAbsolutePath(), options);
        
        // 计算合适的采样率（如果不需要保持原始尺寸）
        if (!keepOriginalSize) {
            options.inSampleSize = calculateInSampleSize(options, 2048, 2048);
        } else {
            options.inSampleSize = 1; // 保持原始尺寸
        }
        options.inJustDecodeBounds = false;
        
        // 重新解码图片
        Bitmap bitmap = BitmapFactory.decodeFile(imageFile.getAbsolutePath(), options);
        
        // 处理旋转
        if (rotation != 0 && bitmap != null) {
            Matrix matrix = new Matrix();
            matrix.postRotate(rotation);
            Bitmap rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.getWidth(), bitmap.getHeight(), matrix, true);
            bitmap.recycle();
            return rotatedBitmap;
        }
        
        return bitmap;
    }

    /**
     * 获取图片旋转角度
     */
    private static int getImageRotation(Context context, Uri imageUri) throws IOException {
        int rotation = 0;
        
        try {
            ExifInterface exifInterface;
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                exifInterface = new ExifInterface(context.getContentResolver().openInputStream(imageUri));
            } else {
                // 对于较低版本的Android，尝试直接使用路径
                String path = getPathFromUri(context, imageUri);
                if (path != null) {
                    exifInterface = new ExifInterface(path);
                } else {
                    return rotation;
                }
            }
            
            int orientation = exifInterface.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    rotation = 90;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    rotation = 180;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    rotation = 270;
                    break;
            }
        } catch (Exception e) {
            Log.w(TAG, "获取图片旋转信息失败: " + e.getMessage());
        }
        
        return rotation;
    }

    /**
     * 获取图片旋转角度（File版本）
     */
    private static int getImageRotation(File imageFile) throws IOException {
        int rotation = 0;
        try {
            ExifInterface exifInterface = new ExifInterface(imageFile.getAbsolutePath());
            int orientation = exifInterface.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            
            switch (orientation) {
                case ExifInterface.ORIENTATION_ROTATE_90:
                    rotation = 90;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_180:
                    rotation = 180;
                    break;
                case ExifInterface.ORIENTATION_ROTATE_270:
                    rotation = 270;
                    break;
            }
        } catch (IOException e) {
            Log.e(TAG, "获取图片旋转角度失败: " + e.getMessage());
        }
        return rotation;
    }

    /**
     * 从Uri获取文件路径
     */
    private static String getPathFromUri(Context context, Uri uri) {
        String path = null;
        try {
            // 对于文件Uri，直接获取路径
            if (uri.getScheme() != null && uri.getScheme().equals("file")) {
                path = uri.getPath();
                return path;
            }
            
            // 对于内容Uri，查询数据库
            String[] projection = {MediaStore.Images.Media.DATA};
            try (android.database.Cursor cursor = context.getContentResolver().query(
                    uri, projection, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int columnIndex = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATA);
                    path = cursor.getString(columnIndex);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "从Uri获取文件路径失败: " + e.getMessage());
        }
        return path;
    }

    /**
     * 计算采样率
     */
    private static int calculateInSampleSize(BitmapFactory.Options options, int reqWidth, int reqHeight) {
        final int height = options.outHeight;
        final int width = options.outWidth;
        int inSampleSize = 1;

        if (height > reqHeight || width > reqWidth) {
            final int halfHeight = height / 2;
            final int halfWidth = width / 2;

            while ((halfHeight / inSampleSize) >= reqHeight
                    && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2;
            }
        }

        return inSampleSize;
    }

    /**
     * 计算最大尺寸
     */
    private static int calculateMaxDimension(Bitmap bitmap, long targetSizeBytes) {
        // 优化尺寸计算，避免过度压缩
        int currentWidth = bitmap.getWidth();
        int currentHeight = bitmap.getHeight();
        
        // 计算当前图片的像素数
        long currentPixels = (long) currentWidth * currentHeight;
        
        // 更准确的JPEG文件大小估算：
        // JPEG压缩率通常在1:10到1:20之间，这里使用1:15作为平均估算
        // 这样可以确保在目标大小下保持更好的清晰度
        long targetPixels = targetSizeBytes * 15; // 更合理的估算
        
        if (currentPixels <= targetPixels) {
            return Math.max(currentWidth, currentHeight);
        }
        
        // 计算缩放比例
        double scaleFactor = Math.sqrt((double) targetPixels / currentPixels);
        
        // 计算最大尺寸（不额外缩小）
        int maxDimension = (int) (Math.max(currentWidth, currentHeight) * scaleFactor);
        
        // 确保最小尺寸为400像素，保证基本清晰度
        return Math.max(400, maxDimension);
    }

    /**
     * 调整图片尺寸
     */
    private static Bitmap resizeBitmap(Bitmap bitmap, int maxDimension) {
        int originalWidth = bitmap.getWidth();
        int originalHeight = bitmap.getHeight();
        
        if (originalWidth <= maxDimension && originalHeight <= maxDimension) {
            return bitmap; // 不需要调整大小
        }
        
        // 计算新的尺寸
        float aspectRatio = (float) originalWidth / originalHeight;
        int newWidth, newHeight;
        
        if (aspectRatio > 1) {
            newWidth = maxDimension;
            newHeight = Math.round(maxDimension / aspectRatio);
        } else {
            newHeight = maxDimension;
            newWidth = Math.round(maxDimension * aspectRatio);
        }
        
        // 创建新的Bitmap
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true);
    }

    /**
     * 创建临时文件
     */
    private static File createTempFile() throws IOException {
        String timeStamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(new Date());
        String imageFileName = "COMPRESSED_" + timeStamp + "_";
        File storageDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "PicCompress");
        
        if (!storageDir.exists() && !storageDir.mkdirs()) {
            throw new IOException("无法创建存储目录");
        }
        
        return File.createTempFile(imageFileName, ".jpg", storageDir);
    }

    /**
     * 压缩监听器接口
     */
    public interface CompressionListener {
        void onProgress(int current, int total, int percentage);
        void onError(int index, String message);
    }

    /**
     * 头像处理：将图片转换为358*441像素的jpg格式，大小不超过100KB
     * @param context 上下文
     * @param imageUri 图片Uri
     * @return 处理后的头像文件
     * @throws IOException
     */
    public static File processAvatar(Context context, Uri imageUri) throws IOException {
        // 头像目标尺寸
        final int TARGET_WIDTH = 358;
        final int TARGET_HEIGHT = 441;
        final int MAX_SIZE_KB = 100;
        
        // 获取图片输入流
        InputStream inputStream = context.getContentResolver().openInputStream(imageUri);
        if (inputStream == null) {
            throw new IOException("无法打开图片文件");
        }

        // 解码图片并处理旋转
        Bitmap bitmap = decodeAndRotateImage(context, imageUri);
        inputStream.close();

        // 裁剪并调整到目标尺寸
        Bitmap croppedBitmap = cropAndResize(bitmap, TARGET_WIDTH, TARGET_HEIGHT);
        bitmap.recycle();

        // 创建输出文件
        File outputFile = createTempFile();
        
        // 尝试不同质量压缩，确保大小在100KB以内
        int quality = 90;
        boolean success = false;
        
        while (quality >= 20) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            croppedBitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos);
            
            if (baos.size() <= MAX_SIZE_KB * 1024) {
                FileOutputStream fos = new FileOutputStream(outputFile);
                fos.write(baos.toByteArray());
                fos.flush();
                fos.close();
                success = true;
                break;
            }
            
            quality -= 5;
        }
        
        // 如果还是超过大小，强制保存
        if (!success) {
            FileOutputStream fos = new FileOutputStream(outputFile);
            croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 20, fos);
            fos.flush();
            fos.close();
        }
        
        croppedBitmap.recycle();
        return outputFile;
    }

    public static File processAvatar(Context context, Uri imageUri, int targetWidth, int targetHeight) throws IOException {
        final int MAX_SIZE_KB = 100;

        InputStream inputStream = context.getContentResolver().openInputStream(imageUri);
        if (inputStream == null) {
            throw new IOException("无法打开图片文件");
        }

        Bitmap bitmap = decodeAndRotateImage(context, imageUri);
        inputStream.close();

        Bitmap croppedBitmap = cropAndResize(bitmap, targetWidth, targetHeight);
        bitmap.recycle();

        File outputFile = createTempFile();

        int quality = 90;
        boolean success = false;

        while (quality >= 20) {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            croppedBitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos);

            if (baos.size() <= MAX_SIZE_KB * 1024) {
                FileOutputStream fos = new FileOutputStream(outputFile);
                fos.write(baos.toByteArray());
                fos.flush();
                fos.close();
                success = true;
                break;
            }

            quality -= 5;
        }

        if (!success) {
            FileOutputStream fos = new FileOutputStream(outputFile);
            croppedBitmap.compress(Bitmap.CompressFormat.JPEG, 20, fos);
            fos.flush();
            fos.close();
        }

        croppedBitmap.recycle();
        return outputFile;
    }

    /**
     * 裁剪并调整图片到指定尺寸
     * 保持中心裁剪，确保图片比例适配
     */
    private static Bitmap cropAndResize(Bitmap bitmap, int targetWidth, int targetHeight) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        
        // 计算裁剪区域
        float targetRatio = (float) targetWidth / targetHeight;
        float sourceRatio = (float) width / height;
        
        int cropWidth, cropHeight, cropX, cropY;
        
        if (sourceRatio > targetRatio) {
            // 图片较宽，按高度裁剪
            cropHeight = height;
            cropWidth = (int) (height * targetRatio);
            cropX = (width - cropWidth) / 2;
            cropY = 0;
        } else {
            // 图片较高，按宽度裁剪
            cropWidth = width;
            cropHeight = (int) (width / targetRatio);
            cropX = 0;
            cropY = (height - cropHeight) / 2;
        }
        
        // 裁剪图片
        Bitmap croppedBitmap = Bitmap.createBitmap(bitmap, cropX, cropY, cropWidth, cropHeight);
        
        // 调整到目标尺寸
        if (cropWidth != targetWidth || cropHeight != targetHeight) {
            Bitmap resizedBitmap = Bitmap.createScaledBitmap(croppedBitmap, targetWidth, targetHeight, true);
            croppedBitmap.recycle();
            return resizedBitmap;
        }
        
        return croppedBitmap;
    }

    /**
     * 批量处理头像图片
     * @param context 上下文
     * @param imageUris 图片Uri列表
     * @param listener 进度监听器
     * @return 处理后的头像文件列表
     */
    public static List<File> processAvatars(Context context, List<Uri> imageUris, CompressionListener listener) {
        List<File> processedFiles = new ArrayList<>();
        int totalImages = imageUris.size();
        
        for (int i = 0; i < totalImages; i++) {
            try {
                File processedFile = processAvatar(context, imageUris.get(i));
                processedFiles.add(processedFile);
                
                // 通知进度
                if (listener != null) {
                    int progress = (i + 1) * 100 / totalImages;
                    listener.onProgress(i + 1, totalImages, progress);
                }
            } catch (IOException e) {
                Log.e(TAG, "处理头像失败: " + e.getMessage());
                if (listener != null) {
                    listener.onError(i, e.getMessage());
                }
            }
        }
        
        return processedFiles;
    }
}