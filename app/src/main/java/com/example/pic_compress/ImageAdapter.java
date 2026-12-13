package com.example.pic_compress;

import android.content.Context;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.RequestOptions;

import java.util.List;

public class ImageAdapter extends RecyclerView.Adapter<ImageAdapter.ImageViewHolder> {

    private Context context;
    private List<Uri> imageUris;
    private OnImageRemovedListener listener;

    public interface OnImageRemovedListener {
        void onImageRemoved(int position);
    }

    public ImageAdapter(Context context, List<Uri> imageUris, OnImageRemovedListener listener) {
        this.context = context;
        this.imageUris = imageUris;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ImageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(context).inflate(R.layout.image_preview_item, parent, false);
        return new ImageViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ImageViewHolder holder, int position) {
        Uri imageUri = imageUris.get(position);
        
        // 使用Glide加载图片，设置适当的缩放
        Glide.with(context)
                .load(imageUri)
                .apply(new RequestOptions()
                        .centerCrop()
                        .override(300, 300))
                .into(holder.imageView);

        // 设置移除按钮的点击事件
        holder.removeButton.setOnClickListener(v -> {
            int adapterPosition = holder.getAdapterPosition();
            if (adapterPosition != RecyclerView.NO_POSITION) {
                listener.onImageRemoved(adapterPosition);
                imageUris.remove(adapterPosition);
                notifyItemRemoved(adapterPosition);
                notifyItemRangeChanged(adapterPosition, getItemCount());
            }
        });

        // 设置图片点击事件（可选：可以用来预览大图）
        holder.imageView.setOnClickListener(v -> {
            // 这里可以实现图片预览功能
            Toast.makeText(context, "查看图片", Toast.LENGTH_SHORT).show();
        });
    }

    @Override
    public int getItemCount() {
        return imageUris != null ? imageUris.size() : 0;
    }

    /**
     * 移动项目位置，用于拖拽排序
     */
    public void moveItem(int fromPosition, int toPosition) {
        Uri movedItem = imageUris.remove(fromPosition);
        imageUris.add(toPosition, movedItem);
        notifyItemMoved(fromPosition, toPosition);
    }

    public static class ImageViewHolder extends RecyclerView.ViewHolder {
        ImageView imageView;
        ImageView removeButton;

        public ImageViewHolder(@NonNull View itemView) {
            super(itemView);
            imageView = itemView.findViewById(R.id.preview_image);
            removeButton = itemView.findViewById(R.id.remove_image_button);
        }
    }
}