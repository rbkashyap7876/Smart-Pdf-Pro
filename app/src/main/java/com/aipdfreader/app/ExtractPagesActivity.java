package com.aipdfreader.app;

import android.app.ProgressDialog;
import android.graphics.Bitmap;
import android.graphics.pdf.PdfRenderer;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfWriter;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ExtractPagesActivity extends AppCompatActivity {

    private Uri pdfUri;
    private String pdfName;
    private RecyclerView rvPages;
    private ExtendedFloatingActionButton fabExtract;
    private final List<Integer> selectedPages = new ArrayList<>();
    private PageAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_extract_pages);

        String uriString = getIntent().getStringExtra("pdf_uri");
        pdfName = getIntent().getStringExtra("pdf_name");
        if (uriString == null) {
            finish();
            return;
        }
        pdfUri = Uri.parse(uriString);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Select Pages to Extract");
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        rvPages = findViewById(R.id.rvPages);
        fabExtract = findViewById(R.id.fabExtract);

        loadPdfPages();

        fabExtract.setOnClickListener(v -> {
            if (selectedPages.isEmpty()) {
                Toast.makeText(this, "Please select at least one page", Toast.LENGTH_SHORT).show();
            } else {
                extractSelectedPages();
            }
        });
    }

    private void loadPdfPages() {
        ProgressDialog dialog = new ProgressDialog(this);
        dialog.setMessage("Loading pages...");
        dialog.setCancelable(false);
        dialog.show();

        new Thread(() -> {
            try {
                ParcelFileDescriptor pfd = getContentResolver().openFileDescriptor(pdfUri, "r");
                if (pfd != null) {
                    PdfRenderer renderer = new PdfRenderer(pfd);
                    int pageCount = renderer.getPageCount();
                    
                    runOnUiThread(() -> {
                        adapter = new PageAdapter(renderer, pageCount);
                        rvPages.setLayoutManager(new GridLayoutManager(this, 2));
                        rvPages.setAdapter(adapter);
                        dialog.dismiss();
                    });
                }
            } catch (Exception e) {
                e.printStackTrace();
                runOnUiThread(() -> {
                    dialog.dismiss();
                    Toast.makeText(this, "Error loading PDF: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private void extractSelectedPages() {
        ProgressDialog progressDialog = new ProgressDialog(this);
        progressDialog.setMessage("Extracting selected pages...");
        progressDialog.setCancelable(false);
        progressDialog.show();

        new Thread(() -> {
            try {
                File docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
                File outputDir = new File(docsDir, "SmartPdfPro");
                if (!outputDir.exists()) outputDir.mkdirs();

                String fileName = "Extracted_" + System.currentTimeMillis() + ".pdf";
                File outputFile = new File(outputDir, fileName);

                try (InputStream is = getContentResolver().openInputStream(pdfUri);
                     PdfDocument sourceDoc = new PdfDocument(new PdfReader(is));
                     PdfDocument destDoc = new PdfDocument(new PdfWriter(new FileOutputStream(outputFile)))) {

                    List<Integer> sortedSelected = new ArrayList<>(selectedPages);
                    Collections.sort(sortedSelected);
                    
                    sourceDoc.copyPagesTo(sortedSelected, destDoc);
                }

                MediaScannerConnection.scanFile(this, new String[]{outputFile.getAbsolutePath()}, new String[]{"application/pdf"}, null);

                runOnUiThread(() -> {
                    progressDialog.dismiss();
                    Toast.makeText(this, "Success! File saved in Documents/SmartPdfPro", Toast.LENGTH_LONG).show();
                    finish();
                });

            } catch (Exception e) {
                e.printStackTrace();
                runOnUiThread(() -> {
                    progressDialog.dismiss();
                    Toast.makeText(this, "Extraction failed: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private class PageAdapter extends RecyclerView.Adapter<PageAdapter.PageViewHolder> {
        private final PdfRenderer renderer;
        private final int totalPages;

        public PageAdapter(PdfRenderer renderer, int totalPages) {
            this.renderer = renderer;
            this.totalPages = totalPages;
        }

        @NonNull
        @Override
        public PageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_pdf_page, parent, false);
            return new PageViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull PageViewHolder holder, int position) {
            int pageNumber = position + 1;
            holder.tvPageNumber.setText(String.valueOf(pageNumber));
            
            // Handle visual state correctly during recycling
            if (selectedPages.contains(pageNumber)) {
                holder.checkBox.setChecked(true);
                holder.pageCard.setStrokeColor(getResources().getColor(android.R.color.holo_red_dark));
            } else {
                holder.checkBox.setChecked(false);
                holder.pageCard.setStrokeColor(getResources().getColor(android.R.color.transparent));
            }

            // Render thumbnail
            new Thread(() -> {
                try {
                    PdfRenderer.Page page = renderer.openPage(position);
                    Bitmap bitmap = Bitmap.createBitmap(page.getWidth() / 2, page.getHeight() / 2, Bitmap.Config.ARGB_8888);
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    page.close();
                    runOnUiThread(() -> holder.ivThumbnail.setImageBitmap(bitmap));
                } catch (Exception e) { 
                    // Silent fail for thumbnail
                }
            }).start();

            holder.itemView.setOnClickListener(v -> {
                if (selectedPages.contains(pageNumber)) {
                    selectedPages.remove(Integer.valueOf(pageNumber));
                    holder.checkBox.setChecked(false);
                    holder.pageCard.setStrokeColor(getResources().getColor(android.R.color.transparent));
                } else {
                    selectedPages.add(pageNumber);
                    holder.checkBox.setChecked(true);
                    holder.pageCard.setStrokeColor(getResources().getColor(android.R.color.holo_red_dark));
                }
                fabExtract.setText("Extract (" + selectedPages.size() + ")");
            });
        }

        @Override
        public int getItemCount() {
            return totalPages;
        }

        class PageViewHolder extends RecyclerView.ViewHolder {
            ImageView ivThumbnail;
            TextView tvPageNumber;
            CheckBox checkBox;
            com.google.android.material.card.MaterialCardView pageCard;

            public PageViewHolder(@NonNull View itemView) {
                super(itemView);
                ivThumbnail = itemView.findViewById(R.id.ivPageThumbnail);
                tvPageNumber = itemView.findViewById(R.id.tvPageNumber);
                checkBox = itemView.findViewById(R.id.cbSelect);
                pageCard = itemView.findViewById(R.id.pageCard);
            }
        }
    }
}
