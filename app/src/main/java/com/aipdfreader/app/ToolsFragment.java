package com.aipdfreader.app;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.pdf.EncryptionConstants;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.kernel.pdf.WriterProperties;
import com.itextpdf.kernel.utils.PdfMerger;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Image;

import com.shockwave.pdfium.PdfiumCore;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class ToolsFragment extends Fragment {

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_tools, container, false);

        view.findViewById(R.id.merge_pdf_card).setOnClickListener(v -> showPdfSelectionDialog("merge"));
        view.findViewById(R.id.compress_pdf_card).setOnClickListener(v -> showPdfSelectionDialog("compress"));
        view.findViewById(R.id.lock_pdf_card).setOnClickListener(v -> showPdfSelectionDialog("lock"));
        view.findViewById(R.id.unlock_pdf_card).setOnClickListener(v -> showPdfSelectionDialog("unlock"));
        view.findViewById(R.id.extract_pages_card).setOnClickListener(v -> showPdfSelectionDialog("extract"));
        view.findViewById(R.id.delete_pages_card).setOnClickListener(v -> showPdfSelectionDialog("delete"));
        view.findViewById(R.id.sign_pdf_card).setOnClickListener(v -> showPdfSelectionDialog("sign"));

        view.findViewById(R.id.tvTermsLicense).setOnClickListener(v -> {
            Intent intent = new Intent(getContext(), TermsLicenseActivity.class);
            startActivity(intent);
        });

        return view;
    }

    private void showPdfSelectionDialog(String type) {
        if (getContext() == null) return;
        ProgressDialog loadingDialog = new ProgressDialog(getContext());
        loadingDialog.setMessage("Loading PDFs...");
        loadingDialog.setCancelable(false);
        loadingDialog.show();

        new Thread(() -> {
            List<PdfFile> allPdfs = getAllPdfs();
            if (getActivity() != null) {
                getActivity().runOnUiThread(() -> {
                    loadingDialog.dismiss();
                    if (allPdfs.isEmpty()) {
                        Toast.makeText(getContext(), "No PDF files found on device", Toast.LENGTH_SHORT).show();
                        return;
                    }

                    View dialogView = getLayoutInflater().inflate(R.layout.dialog_select_pdfs, null);
                    RecyclerView recyclerView = dialogView.findViewById(R.id.selectPdfsRecyclerView);
                    Button actionBtn = dialogView.findViewById(R.id.btnMergeSelected);
                    
                    String btnText = "Select PDF";
                    if (type.equals("merge")) btnText = "Merge Selected";
                    else if (type.equals("compress")) btnText = "Enhance Selected";
                    else if (type.equals("lock")) btnText = "Lock Selected";
                    else if (type.equals("unlock")) btnText = "Unlock Selected";
                    else if (type.equals("extract")) btnText = "Extract From Selected";
                    else if (type.equals("delete")) btnText = "Edit Selected";
                    else if (type.equals("sign")) btnText = "Sign Selected";
                    actionBtn.setText(btnText);

                    SelectPdfAdapter adapter = new SelectPdfAdapter(allPdfs);
                    recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
                    recyclerView.setAdapter(adapter);

                    AlertDialog dialog = new AlertDialog.Builder(getContext())
                            .setView(dialogView)
                            .create();

                    actionBtn.setOnClickListener(v -> {
                        List<PdfFile> selected = adapter.getSelectedPdfs();
                        if (type.equals("merge")) {
                            if (selected.size() < 2) {
                                Toast.makeText(this.getContext(), "Select at least 2 PDFs", Toast.LENGTH_SHORT).show();
                            } else {
                                dialog.dismiss();
                                mergePdfs(selected);
                            }
                        } else {
                            if (selected.isEmpty()) {
                                Toast.makeText(this.getContext(), "Select a PDF", Toast.LENGTH_SHORT).show();
                            } else if (selected.size() > 1) {
                                Toast.makeText(this.getContext(), "Select only 1 PDF", Toast.LENGTH_SHORT).show();
                            } else {
                                dialog.dismiss();
                                PdfFile pdf = selected.get(0);
                                if (type.equals("compress")) compressPdfRealRaster(pdf);
                                else if (type.equals("lock")) showPasswordDialog(pdf, true);
                                else if (type.equals("unlock")) showPasswordDialog(pdf, false);
                                else if (type.equals("extract")) {
                                    Intent intent = new Intent(getContext(), ExtractPagesActivity.class);
                                    intent.putExtra("pdf_uri", pdf.getUri().toString());
                                    intent.putExtra("pdf_name", pdf.getName());
                                    startActivity(intent);
                                } else if (type.equals("delete")) {
                                    Intent intent = new Intent(getContext(), DeletePagesActivity.class);
                                    intent.putExtra("pdf_uri", pdf.getUri().toString());
                                    intent.putExtra("pdf_name", pdf.getName());
                                    startActivity(intent);
                                } else if (type.equals("sign")) {
                                    Intent intent = new Intent(getContext(), SignPdfActivity.class);
                                    intent.putExtra("pdf_uri", pdf.getUri().toString());
                                    intent.putExtra("pdf_name", pdf.getName());
                                    startActivity(intent);
                                }
                            }
                        }
                    });

                    dialog.show();
                });
            }
        }).start();
    }

    private void compressPdfRealRaster(PdfFile selectedPdf) {
        if (getContext() == null) return;
        ProgressDialog progressDialog = new ProgressDialog(getContext());
        progressDialog.setMessage("Enhancing PDF (Rasterizing pages)...");
        progressDialog.setCancelable(false);
        progressDialog.show();

        new Thread(() -> {
            try {
                File docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
                File outputDir = new File(docsDir, "SmartPdfPro");
                if (!outputDir.exists()) outputDir.mkdirs();

                String fileName = "Enhanced_" + System.currentTimeMillis() + "_" + selectedPdf.getName();
                File outputFile = new File(outputDir, fileName);

                PdfiumCore pdfiumCore = new PdfiumCore(getContext());
                ParcelFileDescriptor pfd = getContext().getContentResolver().openFileDescriptor(selectedPdf.getUri(), "r");
                if (pfd == null) throw new Exception("Could not open file descriptor");
                
                com.shockwave.pdfium.PdfDocument pdfDoc = pdfiumCore.newDocument(pfd);

                PdfWriter writer = new PdfWriter(new FileOutputStream(outputFile));
                com.itextpdf.kernel.pdf.PdfDocument resultPdf = new com.itextpdf.kernel.pdf.PdfDocument(writer);
                Document doc = new Document(resultPdf);

                int pageCount = pdfiumCore.getPageCount(pdfDoc);
                for (int i = 0; i < pageCount; i++) {
                    pdfiumCore.openPage(pdfDoc, i);
                    int width = pdfiumCore.getPageWidthPoint(pdfDoc, i);
                    int height = pdfiumCore.getPageHeightPoint(pdfDoc, i);

                    float scale = 1.5f;
                    Bitmap bitmap = Bitmap.createBitmap((int)(width * scale), (int)(height * scale), Bitmap.Config.ARGB_8888);
                    pdfiumCore.renderPageBitmap(pdfDoc, bitmap, i, 0, 0, (int)(width * scale), (int)(height * scale));

                    ByteArrayOutputStream stream = new ByteArrayOutputStream();
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 60, stream);
                    byte[] byteArray = stream.toByteArray();
                    bitmap.recycle();

                    Image img = new Image(ImageDataFactory.create(byteArray));
                    img.setWidth(width);
                    img.setHeight(height);
                    doc.add(img);
                }

                doc.close();
                pdfiumCore.closeDocument(pdfDoc);
                pfd.close();

                MediaScannerConnection.scanFile(getContext(), new String[]{outputFile.getAbsolutePath()}, new String[]{"application/pdf"}, null);

                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        progressDialog.dismiss();
                        Toast.makeText(getContext(), "PDF Enhanced successfully!", Toast.LENGTH_LONG).show();
                    });
                }

            } catch (Exception e) {
                e.printStackTrace();
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        progressDialog.dismiss();
                        Toast.makeText(getContext(), "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    });
                }
            }
        }).start();
    }

    private void showPasswordDialog(PdfFile pdfFile, boolean isLock) {
        if (getContext() == null) return;
        AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
        builder.setTitle(isLock ? "Set PDF Password" : "Enter PDF Password to Unlock");

        final EditText input = new EditText(getContext());
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("Password");
        builder.setView(input);

        builder.setPositiveButton(isLock ? "Lock" : "Unlock", (dialog, which) -> {
            String password = input.getText().toString();
            if (password.isEmpty()) {
                Toast.makeText(this.getContext(), "Password cannot be empty", Toast.LENGTH_SHORT).show();
            } else {
                if (isLock) lockPdf(pdfFile, password);
                else unlockPdf(pdfFile, password);
            }
        });
        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.cancel());

        builder.show();
    }

    private List<PdfFile> getAllPdfs() {
        List<PdfFile> pdfs = new ArrayList<>();
        if (getContext() == null) return pdfs;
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
                MediaStore.Files.FileColumns.DATA
        };

        String selection = MediaStore.Files.FileColumns.MIME_TYPE + " = ?";
        String[] selectionArgs = new String[]{"application/pdf"};

        try (Cursor cursor = contentResolver.query(collection, projection, selection, selectionArgs, null)) {
            if (cursor != null) {
                int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID);
                int nameColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME);
                int sizeColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE);
                int dateColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED);
                int dataColumn = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATA);

                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idColumn);
                    String name = cursor.getString(nameColumn);
                    long size = cursor.getLong(sizeColumn);
                    long date = cursor.getLong(dateColumn);
                    String path = cursor.getString(dataColumn);
                    Uri contentUri = Uri.withAppendedPath(collection, String.valueOf(id));
                    pdfs.add(new PdfFile(contentUri, name, size, date * 1000, path));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return pdfs;
    }

    private void mergePdfs(List<PdfFile> selectedPdfs) {
        if (getContext() == null) return;
        ProgressDialog progressDialog = new ProgressDialog(getContext());
        progressDialog.setMessage("Merging PDFs...");
        progressDialog.setCancelable(false);
        progressDialog.show();

        new Thread(() -> {
            try {
                File docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
                File outputDir = new File(docsDir, "SmartPdfPro");
                if (!outputDir.exists()) outputDir.mkdirs();

                String fileName = "Merged_" + System.currentTimeMillis() + ".pdf";
                File outputFile = new File(outputDir, fileName);

                PdfWriter writer = new PdfWriter(new FileOutputStream(outputFile));
                PdfDocument mergedDoc = new PdfDocument(writer);
                PdfMerger merger = new PdfMerger(mergedDoc);

                for (PdfFile pdf : selectedPdfs) {
                    InputStream is = getContext().getContentResolver().openInputStream(pdf.getUri());
                    if (is != null) {
                        PdfReader reader = new PdfReader(is);
                        PdfDocument sourceDoc = new PdfDocument(reader);
                        merger.merge(sourceDoc, 1, sourceDoc.getNumberOfPages());
                        sourceDoc.close();
                        is.close();
                    }
                }

                mergedDoc.close();

                MediaScannerConnection.scanFile(getContext(), new String[]{outputFile.getAbsolutePath()}, new String[]{"application/pdf"}, null);

                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        progressDialog.dismiss();
                        Toast.makeText(getContext(), "Merged successfully! Saved in Documents/SmartPdfPro", Toast.LENGTH_LONG).show();
                    });
                }

            } catch (Exception e) {
                e.printStackTrace();
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        progressDialog.dismiss();
                        Toast.makeText(getContext(), "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    });
                }
            }
        }).start();
    }

    private void lockPdf(PdfFile selectedPdf, String password) {
        if (getContext() == null) return;
        ProgressDialog progressDialog = new ProgressDialog(getContext());
        progressDialog.setMessage("Locking PDF...");
        progressDialog.setCancelable(false);
        progressDialog.show();

        new Thread(() -> {
            try {
                File docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
                File outputDir = new File(docsDir, "SmartPdfPro");
                if (!outputDir.exists()) outputDir.mkdirs();

                String fileName = "Locked_" + selectedPdf.getName();
                File outputFile = new File(outputDir, fileName);

                InputStream is = getContext().getContentResolver().openInputStream(selectedPdf.getUri());
                if (is != null) {
                    PdfReader reader = new PdfReader(is);
                    
                    WriterProperties props = new WriterProperties()
                            .setStandardEncryption(
                                    password.getBytes(), 
                                    password.getBytes(), 
                                    EncryptionConstants.ALLOW_PRINTING, 
                                    EncryptionConstants.ENCRYPTION_AES_256
                            );

                    PdfWriter writer = new PdfWriter(new FileOutputStream(outputFile), props);
                    PdfDocument pdfDoc = new PdfDocument(reader, writer);
                    pdfDoc.close();
                    is.close();

                    MediaScannerConnection.scanFile(getContext(), new String[]{outputFile.getAbsolutePath()}, new String[]{"application/pdf"}, null);

                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            progressDialog.dismiss();
                            Toast.makeText(getContext(), "PDF locked successfully! Saved in Documents/SmartPdfPro", Toast.LENGTH_LONG).show();
                        });
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        progressDialog.dismiss();
                        Toast.makeText(getContext(), "Error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    });
                }
            }
        }).start();
    }

    private void unlockPdf(PdfFile selectedPdf, String password) {
        if (getContext() == null) return;
        ProgressDialog progressDialog = new ProgressDialog(getContext());
        progressDialog.setMessage("Unlocking PDF...");
        progressDialog.setCancelable(false);
        progressDialog.show();

        new Thread(() -> {
            try {
                File docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
                File outputDir = new File(docsDir, "SmartPdfPro");
                if (!outputDir.exists()) outputDir.mkdirs();

                String fileName = "Unlocked_" + selectedPdf.getName();
                File outputFile = new File(outputDir, fileName);

                InputStream is = getContext().getContentResolver().openInputStream(selectedPdf.getUri());
                if (is != null) {
                    PdfReader reader = new PdfReader(is, new com.itextpdf.kernel.pdf.ReaderProperties().setPassword(password.getBytes()));
                    PdfWriter writer = new PdfWriter(new FileOutputStream(outputFile));
                    PdfDocument pdfDoc = new PdfDocument(reader, writer);
                    pdfDoc.close();
                    is.close();

                    MediaScannerConnection.scanFile(getContext(), new String[]{outputFile.getAbsolutePath()}, new String[]{"application/pdf"}, null);

                    if (getActivity() != null) {
                        getActivity().runOnUiThread(() -> {
                            progressDialog.dismiss();
                            Toast.makeText(getContext(), "PDF unlocked successfully! Saved in Documents/SmartPdfPro", Toast.LENGTH_LONG).show();
                        });
                    }
                }
            } catch (Exception e) {
                e.printStackTrace();
                if (getActivity() != null) {
                    getActivity().runOnUiThread(() -> {
                        progressDialog.dismiss();
                        Toast.makeText(getContext(), "Error: Incorrect password or corrupted file", Toast.LENGTH_SHORT).show();
                    });
                }
            }
        }).start();
    }
}
