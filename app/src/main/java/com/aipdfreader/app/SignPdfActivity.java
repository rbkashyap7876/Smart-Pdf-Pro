package com.aipdfreader.app;

import android.app.AlertDialog;
import android.app.ProgressDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.canhub.cropper.CropImageContract;
import com.canhub.cropper.CropImageContractOptions;
import com.canhub.cropper.CropImageOptions;
import com.canhub.cropper.CropImageView;
import com.github.barteksc.pdfviewer.PDFView;
import com.itextpdf.io.image.ImageDataFactory;
import com.itextpdf.kernel.geom.Rectangle;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Image;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public class SignPdfActivity extends AppCompatActivity {

    private static final String TAG = "SignPdfActivity";
    private Uri pdfUri;
    private PDFView pdfView;
    private ImageView ivSignatureOverlay;
    private TextView tvTextSignatureOverlay;
    private View rlOverlayContainer;
    private ImageView ivResizer;
    private float dX, dY;
    private Bitmap currentSignatureBitmap;
    private int selectedColor = Color.BLACK;
    private boolean isBold = false;
    private View currentActiveOverlay;
    private float rotationAngle = 0f;

    private final ActivityResultLauncher<CropImageContractOptions> cropImageLauncher = registerForActivityResult(
            new CropImageContract(),
            result -> {
                if (result.isSuccessful() && result.getUriContent() != null) {
                    try {
                        Uri croppedImageUri = result.getUriContent();
                        InputStream is = getContentResolver().openInputStream(croppedImageUri);
                        currentSignatureBitmap = android.graphics.BitmapFactory.decodeStream(is);
                        ivSignatureOverlay.setImageBitmap(currentSignatureBitmap);
                        showOverlay(false);
                    } catch (Exception e) {
                        Toast.makeText(this, "Failed to load cropped image", Toast.LENGTH_SHORT).show();
                    }
                }
            }
    );

    private final ActivityResultLauncher<String[]> pickImageLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    startCrop(uri);
                }
            }
    );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_sign_pdf);

        String uriString = getIntent().getStringExtra("pdf_uri");
        String pdfName = getIntent().getStringExtra("pdf_name");
        if (uriString == null) {
            finish();
            return;
        }
        pdfUri = Uri.parse(uriString);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Sign: " + pdfName);
        }
        toolbar.setNavigationOnClickListener(v -> finish());

        pdfView = findViewById(R.id.pdfView);
        rlOverlayContainer = findViewById(R.id.rlOverlayContainer);
        ivSignatureOverlay = findViewById(R.id.ivSignatureOverlay);
        tvTextSignatureOverlay = findViewById(R.id.tvTextSignatureOverlay);
        ivResizer = findViewById(R.id.ivResizer);

        checkIfPdfIsPasswordProtected();

        findViewById(R.id.btnDrawSign).setOnClickListener(v -> showSignaturePad());
        findViewById(R.id.btnAddText).setOnClickListener(v -> showAddTextDialog());
        findViewById(R.id.btnAddImage).setOnClickListener(v -> pickImage());
        findViewById(R.id.btnRotate).setOnClickListener(v -> rotateActiveOverlay());
        findViewById(R.id.btnChangeColor).setOnClickListener(v -> showColorPickerDialog());
        findViewById(R.id.btnToggleBold).setOnClickListener(v -> toggleBold());
        findViewById(R.id.btnSaveSign).setOnClickListener(v -> saveSignedPdf());

        setupDraggableContainer();
        setupResizer();
    }

    private void checkIfPdfIsPasswordProtected() {
        new Thread(() -> {
            boolean isProtected = false;
            try (InputStream is = getContentResolver().openInputStream(pdfUri)) {
                PdfReader reader = new PdfReader(is);
                isProtected = reader.isEncrypted();
                reader.close();
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
                if (msg.contains("password") || msg.contains("encrypted") || msg.contains("bad user password")) {
                    isProtected = true;
                }
            }

            final boolean finalIsProtected = isProtected;
            runOnUiThread(() -> {
                if (finalIsProtected) {
                    showProtectedPdfDialog();
                } else {
                    loadPdf();
                }
            });
        }).start();
    }

    private void showProtectedPdfDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Password Protected")
                .setMessage("This PDF is password protected. Please remove the password first to sign it.")
                .setPositiveButton("OK", (dialog, which) -> finish())
                .setCancelable(false)
                .show();
    }

    private void loadPdf() {
        pdfView.fromUri(pdfUri)
                .enableSwipe(true)
                .swipeHorizontal(false)
                .enableDoubletap(true)
                .defaultPage(0)
                .load();
    }

    private void startCrop(Uri uri) {
        CropImageOptions cropImageOptions = new CropImageOptions();
        cropImageOptions.guidelines = CropImageView.Guidelines.ON;
        cropImageOptions.outputCompressFormat = Bitmap.CompressFormat.PNG;
        cropImageLauncher.launch(new CropImageContractOptions(uri, cropImageOptions));
    }

    private void rotateActiveOverlay() {
        if (rlOverlayContainer.getVisibility() == View.VISIBLE) {
            rotationAngle = (rotationAngle + 90) % 360;
            rlOverlayContainer.setRotation(rotationAngle);
        } else {
            Toast.makeText(this, "Add something to rotate", Toast.LENGTH_SHORT).show();
        }
    }

    private void showSignaturePad() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        View dialogView = getLayoutInflater().inflate(R.layout.dialog_signature_pad, null);
        SignatureView signatureView = dialogView.findViewById(R.id.signature_view);
        signatureView.setColor(selectedColor);
        signatureView.setStrokeWidth(isBold ? 12f : 5f);
        
        builder.setView(dialogView);
        builder.setPositiveButton("Done", (dialog, which) -> {
            currentSignatureBitmap = signatureView.getSignatureBitmap();
            if (currentSignatureBitmap != null) {
                ivSignatureOverlay.setImageBitmap(currentSignatureBitmap);
                showOverlay(false);
            }
        });
        builder.setNegativeButton("Cancel", (dialog, which) -> dialog.dismiss());

        AlertDialog dialog = builder.create();
        dialog.show();
        dialogView.findViewById(R.id.btnClear).setOnClickListener(v -> signatureView.clear());
    }

    private void showOverlay(boolean isText) {
        rlOverlayContainer.setVisibility(View.VISIBLE);
        rlOverlayContainer.setRotation(0);
        rotationAngle = 0;
        
        if (isText) {
            tvTextSignatureOverlay.setVisibility(View.VISIBLE);
            ivSignatureOverlay.setVisibility(View.GONE);
            currentActiveOverlay = tvTextSignatureOverlay;
        } else {
            tvTextSignatureOverlay.setVisibility(View.GONE);
            ivSignatureOverlay.setVisibility(View.VISIBLE);
            currentActiveOverlay = ivSignatureOverlay;
        }
        
        ViewGroup.LayoutParams params = currentActiveOverlay.getLayoutParams();
        params.width = ViewGroup.LayoutParams.WRAP_CONTENT;
        params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        currentActiveOverlay.setLayoutParams(params);

        // Update resizer rules to point to the active overlay
        RelativeLayout.LayoutParams resizerParams = (RelativeLayout.LayoutParams) ivResizer.getLayoutParams();
        resizerParams.addRule(RelativeLayout.ALIGN_BOTTOM, currentActiveOverlay.getId());
        resizerParams.addRule(RelativeLayout.ALIGN_END, currentActiveOverlay.getId());
        ivResizer.setLayoutParams(resizerParams);
    }

    private void showAddTextDialog() {
        AlertDialog.Builder builder = new AlertDialog.Builder(this);
        builder.setTitle("Enter Text Signature");
        final EditText input = new EditText(this);
        input.setHint("Type your name here...");
        builder.setView(input);

        builder.setPositiveButton("Add", (dialog, which) -> {
            String text = input.getText().toString();
            if (!text.isEmpty()) {
                tvTextSignatureOverlay.setText(text);
                tvTextSignatureOverlay.setTextColor(selectedColor);
                tvTextSignatureOverlay.setTypeface(null, isBold ? Typeface.BOLD : Typeface.NORMAL);
                showOverlay(true);
            }
        });
        builder.show();
    }

    private void showColorPickerDialog() {
        final int[] colors = {Color.BLACK, Color.BLUE, Color.RED, Color.GREEN};
        final String[] colorNames = {"Black", "Blue", "Red", "Green"};

        new AlertDialog.Builder(this)
                .setTitle("Pick Color")
                .setItems(colorNames, (dialog, which) -> {
                    selectedColor = colors[which];
                    if (tvTextSignatureOverlay.getVisibility() == View.VISIBLE) {
                        tvTextSignatureOverlay.setTextColor(selectedColor);
                    }
                })
                .show();
    }

    private void toggleBold() {
        isBold = !isBold;
        Toast.makeText(this, isBold ? "Bold On" : "Bold Off", Toast.LENGTH_SHORT).show();
        if (tvTextSignatureOverlay.getVisibility() == View.VISIBLE) {
            tvTextSignatureOverlay.setTypeface(null, isBold ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    private void pickImage() {
        pickImageLauncher.launch(new String[]{"image/*"});
    }

    private void setupDraggableContainer() {
        rlOverlayContainer.setOnTouchListener((v, event) -> {
            switch (event.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    dX = v.getX() - event.getRawX();
                    dY = v.getY() - event.getRawY();
                    break;
                case MotionEvent.ACTION_MOVE:
                    v.setX(event.getRawX() + dX);
                    v.setY(event.getRawY() + dY);
                    break;
            }
            return true;
        });
    }

    private void setupResizer() {
        ivResizer.setOnTouchListener(new View.OnTouchListener() {
            float initialX, initialY;
            int initialWidth, initialHeight;
            float aspectRatio;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = event.getRawX();
                        initialY = event.getRawY();
                        initialWidth = currentActiveOverlay.getWidth();
                        initialHeight = currentActiveOverlay.getHeight();
                        aspectRatio = (float) initialWidth / initialHeight;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float deltaX = event.getRawX() - initialX;
                        float deltaY = event.getRawY() - initialY;
                        
                        // Use the larger delta to maintain aspect ratio
                        int newWidth, newHeight;
                        if (Math.abs(deltaX) > Math.abs(deltaY)) {
                            newWidth = (int) (initialWidth + deltaX);
                            newHeight = (int) (newWidth / aspectRatio);
                        } else {
                            newHeight = (int) (initialHeight + deltaY);
                            newWidth = (int) (newHeight * aspectRatio);
                        }
                        
                        if (newWidth > 50 && newHeight > 30) {
                            ViewGroup.LayoutParams params = currentActiveOverlay.getLayoutParams();
                            params.width = newWidth;
                            params.height = newHeight;
                            currentActiveOverlay.setLayoutParams(params);
                            
                            if (currentActiveOverlay instanceof TextView) {
                                float textSize = newHeight * 0.6f; // Adjust factor as needed
                                ((TextView) currentActiveOverlay).setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize);
                            }
                        }
                        return true;
                }
                return false;
            }
        });
    }

    private void saveSignedPdf() {
        if (currentActiveOverlay == null || rlOverlayContainer.getVisibility() != View.VISIBLE) {
            Toast.makeText(this, "Please add a signature first", Toast.LENGTH_SHORT).show();
            return;
        }

        ProgressDialog progressDialog = new ProgressDialog(this);
        progressDialog.setMessage("Saving signed PDF...");
        progressDialog.setCancelable(false);
        progressDialog.show();

        new Thread(() -> {
            try {
                File docsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
                File outputDir = new File(docsDir, "SmartPdfPro");
                if (!outputDir.exists()) {
                    outputDir.mkdirs();
                }

                String fileName = "Signed_" + System.currentTimeMillis() + ".pdf";
                File outputFile = new File(outputDir, fileName);

                InputStream is = getContentResolver().openInputStream(pdfUri);
                PdfReader reader = new PdfReader(is);
                PdfDocument pdfDoc = new PdfDocument(reader, new PdfWriter(new FileOutputStream(outputFile)));
                Document doc = new Document(pdfDoc);

                int pageNum = pdfView.getCurrentPage() + 1;
                Rectangle pageSize = pdfDoc.getPage(pageNum).getPageSize();
                float pdfW = pageSize.getWidth();
                float pdfH = pageSize.getHeight();

                View container = findViewById(R.id.pdfContainer);
                float containerW = container.getWidth();
                float containerH = container.getHeight();

                float scale = Math.min(containerW / pdfW, containerH / pdfH);
                float renderedW = pdfW * scale;
                float renderedH = pdfH * scale;
                float offsetX = (containerW - renderedW) / 2f;
                float offsetY = (containerH - renderedH) / 2f;

                float overlayX = rlOverlayContainer.getX();
                float overlayY = rlOverlayContainer.getY();
                float overlayW = currentActiveOverlay.getWidth();
                float overlayH = currentActiveOverlay.getHeight();

                float pdfX = (overlayX - offsetX) * (pdfW / renderedW);
                float pdfY = pdfH - ((overlayY - offsetY + overlayH) * (pdfH / renderedH));
                float pdfSignWidth = overlayW * (pdfW / renderedW);
                float pdfSignHeight = overlayH * (pdfH / renderedH);

                Bitmap finalBitmap;
                if (currentActiveOverlay instanceof TextView) {
                    finalBitmap = createBitmapFromTextView((TextView) currentActiveOverlay);
                } else {
                    // Get current bitmap from ImageView to capture scaling and background border if any
                    finalBitmap = createBitmapFromView(ivSignatureOverlay);
                }

                if (rotationAngle != 0) {
                    Matrix matrix = new Matrix();
                    matrix.postRotate(rotationAngle);
                    finalBitmap = Bitmap.createBitmap(finalBitmap, 0, 0, finalBitmap.getWidth(), finalBitmap.getHeight(), matrix, true);
                }

                ByteArrayOutputStream stream = new ByteArrayOutputStream();
                finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream);
                Image img = new Image(ImageDataFactory.create(stream.toByteArray()));
                
                img.setFixedPosition(pageNum, pdfX, pdfY);
                img.setWidth(pdfSignWidth);
                img.setHeight(pdfSignHeight);
                
                doc.add(img);
                doc.close();
                pdfDoc.close();
                is.close();

                MediaScannerConnection.scanFile(this, new String[]{outputFile.getAbsolutePath()}, new String[]{"application/pdf"}, null);

                runOnUiThread(() -> {
                    progressDialog.dismiss();
                    Toast.makeText(this, "Signed PDF saved successfully!", Toast.LENGTH_LONG).show();
                    finish();
                });

            } catch (Exception e) {
                e.printStackTrace();
                runOnUiThread(() -> {
                    progressDialog.dismiss();
                    Toast.makeText(this, "Failed to save: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private Bitmap createBitmapFromTextView(TextView textView) {
        // Draw without the border background for the final PDF
        int color = textView.getCurrentTextColor();
        Typeface tf = textView.getTypeface();
        String text = textView.getText().toString();
        float textSize = textView.getTextSize();
        
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setTypeface(tf);
        paint.setTextSize(textSize);
        
        float baseline = -paint.ascent();
        int width = (int) (paint.measureText(text) + 0.5f);
        int height = (int) (baseline + paint.descent() + 0.5f);
        
        if (width <= 0) width = 1;
        if (height <= 0) height = 1;
        
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawText(text, 0, baseline, paint);
        return bitmap;
    }
    
    private Bitmap createBitmapFromView(View view) {
        // For drawn signature or image, we take the bitmap but ensure no border in PDF
        if (view instanceof ImageView && currentSignatureBitmap != null) {
            return currentSignatureBitmap;
        }
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), view.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        view.draw(canvas);
        return bitmap;
    }
}
