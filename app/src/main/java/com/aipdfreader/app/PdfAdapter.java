package com.aipdfreader.app;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.provider.MediaStore;
import android.text.format.Formatter;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.ImageButton;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.view.ContextThemeWrapper;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class PdfAdapter extends RecyclerView.Adapter<PdfAdapter.PdfViewHolder> implements Filterable {

    private List<PdfFile> pdfFiles;
    private final List<PdfFile> pdfFilesFull;
    private final OnPdfFileActionListener listener;

    public PdfAdapter(List<PdfFile> pdfFiles, OnPdfFileActionListener listener) {
        this.pdfFiles = pdfFiles;
        this.pdfFilesFull = new ArrayList<>(pdfFiles);
        this.listener = listener;
    }

    @NonNull
    @Override
    public PdfViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.list_item_pdf, parent, false);
        return new PdfViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull PdfViewHolder holder, int position) {
        holder.bind(pdfFiles.get(position), listener);
    }

    @Override
    public int getItemCount() {
        return pdfFiles.size();
    }

    public void updatePdfs(List<PdfFile> pdfs) {
        pdfFiles.clear();
        pdfFiles.addAll(pdfs);
        pdfFilesFull.clear();
        pdfFilesFull.addAll(pdfs);
        notifyDataSetChanged();
    }

    public void sort(MainActivity.SortOption sortOption) {
        Comparator<PdfFile> comparator;
        switch (sortOption) {
            case NAME_ASC:
                comparator = Comparator.comparing(PdfFile::getName, String.CASE_INSENSITIVE_ORDER);
                break;
            case NAME_DESC:
                comparator = Comparator.comparing(PdfFile::getName, String.CASE_INSENSITIVE_ORDER).reversed();
                break;
            case DATE_DESC:
                comparator = Comparator.comparingLong(PdfFile::getLastModified).reversed();
                break;
            case DATE_ASC:
                comparator = Comparator.comparingLong(PdfFile::getLastModified);
                break;
            case SIZE_DESC:
                comparator = Comparator.comparingLong(PdfFile::getSize).reversed();
                break;
            case SIZE_ASC:
                comparator = Comparator.comparingLong(PdfFile::getSize);
                break;
            default:
                return;
        }
        Collections.sort(pdfFiles, comparator);
        Collections.sort(pdfFilesFull, comparator);
        notifyDataSetChanged();
    }

    @Override
    public Filter getFilter() {
        return pdfFilter;
    }

    private final Filter pdfFilter = new Filter() {
        @Override
        protected FilterResults performFiltering(CharSequence constraint) {
            List<PdfFile> filteredList = new ArrayList<>();

            if (constraint == null || constraint.length() == 0) {
                filteredList.addAll(pdfFilesFull);
            } else {
                String filterPattern = constraint.toString().toLowerCase().trim();
                for (PdfFile item : pdfFilesFull) {
                    if (item.getName().toLowerCase().contains(filterPattern)) {
                        filteredList.add(item);
                    }
                }
            }

            FilterResults results = new FilterResults();
            results.values = filteredList;
            return results;
        }

        @Override
        protected void publishResults(CharSequence constraint, FilterResults results) {
            pdfFiles.clear();
            pdfFiles.addAll((List) results.values);
            notifyDataSetChanged();
        }
    };

    static class PdfViewHolder extends RecyclerView.ViewHolder {
        private final TextView pdfName;
        private final TextView pdfSize;
        private final TextView pdfLastModified;
        private final ImageButton menuButton;

        public PdfViewHolder(@NonNull View itemView) {
            super(itemView);
            pdfName = itemView.findViewById(R.id.pdfName);
            pdfSize = itemView.findViewById(R.id.pdfSize);
            pdfLastModified = itemView.findViewById(R.id.pdfLastModified);
            menuButton = itemView.findViewById(R.id.menuButton);
        }

        public void bind(final PdfFile pdfFile, final OnPdfFileActionListener listener) {
            pdfName.setText(pdfFile.getName());
            pdfSize.setText(Formatter.formatShortFileSize(itemView.getContext(), pdfFile.getSize()));
            pdfLastModified.setText(new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(new Date(pdfFile.getLastModified())));

            itemView.setOnClickListener(v -> listener.onPdfFileClick(pdfFile));

            menuButton.setOnClickListener(v -> showPopupMenu(v, pdfFile, listener));
        }

        private void showPopupMenu(View view, PdfFile pdfFile, OnPdfFileActionListener listener) {
            Context wrapper = new ContextThemeWrapper(view.getContext(), R.style.AppTheme_PopupMenu);
            PopupMenu popupMenu = new PopupMenu(wrapper, view);
            popupMenu.getMenuInflater().inflate(R.menu.pdf_item_menu, popupMenu.getMenu());
            popupMenu.setOnMenuItemClickListener(item -> {
                int itemId = item.getItemId();
                if (itemId == R.id.action_rename) {
                    showRenameDialog(view.getContext(), pdfFile, listener);
                    return true;
                } else if (itemId == R.id.action_delete) {
                    showDeleteConfirmationDialog(view.getContext(), pdfFile, listener);
                    return true;
                } else if (itemId == R.id.action_share) {
                    shareFile(view.getContext(), pdfFile);
                    return true;
                }
                return false;
            });
            popupMenu.show();
        }

        private void shareFile(Context context, PdfFile pdfFile) {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/pdf");
            intent.putExtra(Intent.EXTRA_STREAM, pdfFile.getUri());
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try {
                context.startActivity(Intent.createChooser(intent, "Share PDF"));
            } catch (ActivityNotFoundException e) {
                Toast.makeText(context, "No app found to share PDF", Toast.LENGTH_SHORT).show();
            }
        }

        private void showRenameDialog(Context context, PdfFile pdfFile, OnPdfFileActionListener listener) {
            AlertDialog.Builder builder = new AlertDialog.Builder(context);
            builder.setTitle("Rename PDF");
            final EditText input = new EditText(context);
            input.setText(pdfFile.getName());
            builder.setView(input);
            builder.setPositiveButton("Rename", (dialog, which) -> {
                String newName = input.getText().toString().trim();
                if (!newName.isEmpty()) {
                    renameFile(context, pdfFile, newName, listener);
                }
            });
            builder.setNegativeButton("Cancel", null);
            builder.show();
        }

        private void renameFile(Context context, PdfFile pdfFile, String newName, OnPdfFileActionListener listener) {
            try {
                ContentResolver contentResolver = context.getContentResolver();
                ContentValues contentValues = new ContentValues();
                contentValues.put(MediaStore.Files.FileColumns.DISPLAY_NAME, newName);
                contentResolver.update(pdfFile.getUri(), contentValues, null, null);
                Toast.makeText(context, "File renamed successfully", Toast.LENGTH_SHORT).show();
                listener.onPdfFileRename(pdfFile);
            } catch (Exception e) {
                Toast.makeText(context, "Failed to rename file", Toast.LENGTH_SHORT).show();
            }
        }

        private void showDeleteConfirmationDialog(Context context, PdfFile pdfFile, OnPdfFileActionListener listener) {
            new AlertDialog.Builder(context)
                    .setTitle("Delete PDF")
                    .setMessage("Are you sure you want to delete this PDF file?")
                    .setPositiveButton("Delete", (dialog, which) -> deleteFile(context, pdfFile, listener))
                    .setNegativeButton("Cancel", null)
                    .show();
        }

        private void deleteFile(Context context, PdfFile pdfFile, OnPdfFileActionListener listener) {
            try {
                boolean deleted = false;
                
                // 1. Try deleting via File API first if we have a path
                if (pdfFile.getPath() != null) {
                    File file = new File(pdfFile.getPath());
                    if (file.exists()) {
                        deleted = file.delete();
                    }
                }
                
                // 2. Try deleting via ContentResolver (important for MediaStore)
                ContentResolver contentResolver = context.getContentResolver();
                int rowsDeleted = contentResolver.delete(pdfFile.getUri(), null, null);
                if (rowsDeleted > 0) {
                    deleted = true;
                }
                
                // 3. Scan file to refresh MediaStore if we had a path
                if (pdfFile.getPath() != null) {
                    MediaScannerConnection.scanFile(context, new String[]{pdfFile.getPath()}, null, (path, uri) -> {
                        // Scan complete
                    });
                }

                if (deleted) {
                    Toast.makeText(context, "File deleted successfully", Toast.LENGTH_SHORT).show();
                    listener.onPdfFileDelete(pdfFile);
                } else {
                    Toast.makeText(context, "Failed to delete file", Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Toast.makeText(context, "Error deleting file: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    public interface OnPdfFileActionListener {
        void onPdfFileClick(PdfFile pdfFile);
        void onPdfFileDelete(PdfFile pdfFile);
        void onPdfFileRename(PdfFile pdfFile);
    }
}
