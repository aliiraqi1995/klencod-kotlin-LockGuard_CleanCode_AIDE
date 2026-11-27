package com.lockguard.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class CapturesAdapter extends RecyclerView.Adapter<CapturesAdapter.CaptureViewHolder> {

    public interface OnCaptureClickListener {
        void onDeleteCapture(CaptureRecord record, int position);
    }

    private final List<CaptureRecord> records;
    private final OnCaptureClickListener listener;

    public CapturesAdapter(List<CaptureRecord> records, OnCaptureClickListener listener) {
        this.records = records;
        this.listener = listener;
    }

    @NonNull
    @Override
    public CaptureViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_capture_record, parent, false);
        return new CaptureViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull CaptureViewHolder holder, int position) {
        CaptureRecord record = records.get(position);
        holder.txtMeta.setText(record.timestamp + " • محاولة #" + record.attemptNumber);

        File file = new File(record.filePath);
        if (file.exists()) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = 4;
            Bitmap bmp = BitmapFactory.decodeFile(file.getAbsolutePath(), opts);
            holder.imgPreview.setImageBitmap(bmp);
        }

        holder.btnDelete.setOnClickListener(v -> {
            if (listener != null) {
                listener.onDeleteCapture(record, holder.getAdapterPosition());
            }
        });
    }

    @Override
    public int getItemCount() {
        return records.size();
    }

    static class CaptureViewHolder extends RecyclerView.ViewHolder {
        ImageView imgPreview;
        TextView txtMeta;
        View btnDelete;

        CaptureViewHolder(@NonNull View itemView) {
            super(itemView);
            imgPreview = itemView.findViewById(R.id.img_capture_thumb);
            txtMeta = itemView.findViewById(R.id.txt_capture_meta);
            btnDelete = itemView.findViewById(R.id.btn_delete_capture);
        }
    }

    public static String formatFileTimestamp(File file) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date(file.lastModified()));
    }
}
