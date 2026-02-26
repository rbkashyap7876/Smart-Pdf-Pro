package com.aipdfreader.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfDocument;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

public class HomeFragment extends Fragment implements PdfAdapter.OnPdfFileActionListener {

    private RecyclerView pdfRecyclerView;
    private PdfAdapter pdfAdapter;
    private ProgressBar progressBar;
    private TextView emptyView;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_home, container, false);

        pdfRecyclerView = view.findViewById(R.id.pdfRecyclerView);
        progressBar = view.findViewById(R.id.progressBar);
        emptyView = view.findViewById(R.id.emptyView);

        pdfRecyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        pdfAdapter = new PdfAdapter(new ArrayList<>(), this);
        pdfRecyclerView.setAdapter(pdfAdapter);

        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        loadPdfs();
    }

    public void loadPdfs() {
        if (progressBar == null) return;
        progressBar.setVisibility(View.VISIBLE);
        pdfRecyclerView.setVisibility(View.GONE);
        emptyView.setVisibility(View.GONE);

        new Thread(() -> {
            List<PdfFile> pdfs = new ArrayList<>();
            if (getContext() == null) return;

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                loadPdfsFromMediaStore(pdfs);
            } else {
                loadPdfsFromFileSystem(pdfs);
            }

            if (getActivity() != null) {
                getActivity().runOnUiThread(() -> {
                    progressBar.setVisibility(View.GONE);
                    if (pdfs.isEmpty()) {
                        pdfRecyclerView.setVisibility(View.GONE);
                        emptyView.setVisibility(View.VISIBLE);
                    } else {
                        pdfRecyclerView.setVisibility(View.VISIBLE);
                        emptyView.setVisibility(View.GONE);
                        pdfAdapter.updatePdfs(pdfs);
                    }
                });
            }
        }).start();
    }

    private void loadPdfsFromMediaStore(List<PdfFile> pdfs) {
        if (getContext() == null) return;
        ContentResolver contentResolver = getContext().getContentResolver();
        Uri collection;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL);
        } else {
            collection = MediaStore.Files.getContentUri("external");
        }

        String[] projection = {
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.MIME_TYPE
        };

        String selection = MediaStore.Files.FileColumns.MIME_TYPE + " = ? OR " +
                MediaStore.Files.FileColumns.DISPLAY_NAME + " LIKE ?";
        String[] selectionArgs = new String[]{"application/pdf", "%.pdf"};
        String sortOrder = MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC";

        try (Cursor cursor = contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)) {
            if (cursor != null && cursor.getCount() > 0) {
                int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID);
                int nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME);
                int sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE);
                int dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED);
                int dataColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA);

                while (cursor.moveToNext()) {
                    try {
                        long id = cursor.getLong(idColumn);
                        String name = cursor.getString(nameColumn);
                        long size = cursor.getLong(sizeColumn);
                        long lastModified = cursor.getLong(dateColumn);
                        String path = cursor.getString(dataColumn);

                        if (name != null && name.toLowerCase().endsWith(".pdf")) {
                            Uri fileUri = Uri.withAppendedPath(collection, String.valueOf(id));
                            pdfs.add(new PdfFile(fileUri, name, size, lastModified * 1000, path));
                        }
                    } catch (Exception e) {
                        e.printStackTrace();
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void loadPdfsFromFileSystem(List<PdfFile> pdfs) {
        List<File> dirsToScan = new ArrayList<>();
        File externalStorage = Environment.getExternalStorageDirectory();
        if (externalStorage != null && externalStorage.exists()) {
            dirsToScan.add(externalStorage);
            File downloads = new File(externalStorage, "Download");
            if (downloads.exists()) dirsToScan.add(downloads);
        }

        for (File dir : dirsToScan) {
            scanDirectoryForPdfs(dir, pdfs);
        }
    }

    private void scanDirectoryForPdfs(File directory, List<PdfFile> pdfs) {
        if (directory == null || !directory.exists() || !directory.canRead()) return;
        File[] files = directory.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory()) {
                    if (!file.getName().startsWith(".") && !file.getName().equalsIgnoreCase("Android")) {
                        scanDirectoryForPdfs(file, pdfs);
                    }
                } else if (file.isFile() && file.getName().toLowerCase().endsWith(".pdf")) {
                    pdfs.add(new PdfFile(Uri.fromFile(file), file.getName(), file.length(), file.lastModified(), file.getAbsolutePath()));
                }
            }
        }
    }

    @Override
    public void onPdfFileClick(PdfFile pdfFile) {
        Intent intent = new Intent(getContext(), PdfViewActivity.class);
        intent.setData(pdfFile.getUri());
        startActivity(intent);
    }

    @Override
    public void onPdfFileDelete(PdfFile pdfFile) {
        loadPdfs();
    }

    @Override
    public void onPdfFileRename(PdfFile pdfFile) {
        loadPdfs();
    }

    public void filter(String query) {
        if (pdfAdapter != null) {
            pdfAdapter.getFilter().filter(query);
        }
    }

    public void sort(MainActivity.SortOption option) {
        if (pdfAdapter != null) {
            pdfAdapter.sort(option);
        }
    }

    public void createPdfFromImages(String pdfName, List<Uri> imageUris) {
        if (getContext() == null) return;
        progressBar.setVisibility(View.VISIBLE);
        new Thread(() -> {
            try {
                PdfDocument document = new PdfDocument();
                for (Uri imageUri : imageUris) {
                    Bitmap bitmap = MediaStore.Images.Media.getBitmap(getContext().getContentResolver(), imageUri);
                    PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(bitmap.getWidth(), bitmap.getHeight(), 1).create();
                    PdfDocument.Page page = document.startPage(pageInfo);
                    page.getCanvas().drawBitmap(bitmap, 0, 0, null);
                    document.finishPage(page);
                    bitmap.recycle();
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentResolver resolver = getContext().getContentResolver();
                    ContentValues contentValues = new ContentValues();
                    contentValues.put(MediaStore.MediaColumns.DISPLAY_NAME, pdfName + ".pdf");
                    contentValues.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
                    contentValues.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + File.separator + "SmartPdfPro");
                    Uri pdfUri = resolver.insert(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), contentValues);
                    if (pdfUri != null) {
                        try (OutputStream fos = resolver.openOutputStream(pdfUri)) {
                            document.writeTo(fos);
                        }
                    }
                } else {
                    File appDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "SmartPdfPro");
                    if (!appDir.exists()) appDir.mkdirs();
                    File outputFile = new File(appDir, pdfName + ".pdf");
                    try (FileOutputStream fos = new FileOutputStream(outputFile)) {
                        document.writeTo(fos);
                        MediaScannerConnection.scanFile(getContext(), new String[]{outputFile.getAbsolutePath()}, new String[]{"application/pdf"}, null);
                    }
                }
                document.close();
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        progressBar.setVisibility(View.GONE);
                        Toast.makeText(getContext(), "PDF created successfully", Toast.LENGTH_SHORT).show();
                        loadPdfs();
                    });
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }).start();
    }
}
