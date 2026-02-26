package com.aipdfreader.app;

import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.PopupMenu;
import com.github.barteksc.pdfviewer.PDFView;
import com.github.barteksc.pdfviewer.listener.OnLoadCompleteListener;
import com.github.barteksc.pdfviewer.listener.OnPageChangeListener;
import com.github.barteksc.pdfviewer.listener.OnPageErrorListener;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.shockwave.pdfium.PdfDocument;
import com.shockwave.pdfium.PdfiumCore;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Locale;

public class PdfViewActivity extends AppCompatActivity implements OnPageChangeListener, OnLoadCompleteListener, OnPageErrorListener {

    private static final float OCR_RENDERING_SCALE = 2.0f;

    private PDFView pdfView;
    private FloatingActionButton fabMenu;
    private ProgressBar progressBar;

    private Uri pdfUri;
    private String pdfPassword = null;
    private PdfiumCore pdfiumCore;
    private PdfDocument pdfDocument;

    private TextToSpeech tts;
    private AIUtility aiUtility;
    private boolean isReading = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_pdf_view);

        goFullscreen();
        initializeViews();
        initializeAI();
        setupListeners();

        Intent intent = getIntent();
        if (intent != null && intent.getData() != null) {
            pdfUri = intent.getData();
            launchPdf(pdfUri, null);
        }
    }

    private void initializeViews() {
        pdfView = findViewById(R.id.pdfView);
        fabMenu = findViewById(R.id.fabMenu);
        progressBar = findViewById(R.id.progressBar);
    }

    private void initializeAI() {
        aiUtility = new AIUtility(this);
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.US);
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override
                    public void onStart(String utteranceId) { }

                    @Override
                    public void onDone(String utteranceId) {
                        isReading = false;
                    }

                    @Override
                    public void onError(String utteranceId) {
                        isReading = false;
                    }
                });
            }
        });
    }

    private void setupListeners() {
        fabMenu.setOnClickListener(this::showAiFeaturesMenu);
    }
    
    private void goFullscreen() {
        View decorView = getWindow().getDecorView();
        decorView.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private void showAiFeaturesMenu(View anchor) {
        PopupMenu popup = new PopupMenu(this, anchor);
        popup.getMenuInflater().inflate(R.menu.ai_features_menu, popup.getMenu());

        popup.setOnMenuItemClickListener(item -> {
            int itemId = item.getItemId();
            if (itemId == R.id.menu_summary) {
                generateSummary();
                return true;
            } else if (itemId == R.id.menu_ocr) {
                extractText();
                return true;
            } else if (itemId == R.id.menu_search) {
                smartSearch();
                return true;
            } else if (itemId == R.id.menu_read_aloud) {
                toggleReadAloud();
                return true;
            } else if (itemId == R.id.menu_translate) {
                translateText();
                return true;
            } else if (itemId == R.id.menu_get_details) {
                getPdfDetails();
                return true;
            }
            return false;
        });

        popup.show();
    }

    private void toggleReadAloud() {
        if (isReading) {
            tts.stop();
            isReading = false;
            showMessage("Reading stopped");
        } else {
            readDocumentAloud();
        }
    }

    private void readDocumentAloud() {
        if (pdfDocument == null) return;
        showProgress(true);
        new Thread(() -> {
            StringBuilder fullText = new StringBuilder();
            int pageCount = pdfiumCore.getPageCount(pdfDocument);
            
            for (int i = 0; i < pageCount; i++) {
                pdfiumCore.openPage(pdfDocument, i);
                int width = Math.round(pdfiumCore.getPageWidthPoint(pdfDocument, i) * OCR_RENDERING_SCALE);
                int height = Math.round(pdfiumCore.getPageHeightPoint(pdfDocument, i) * OCR_RENDERING_SCALE);
                Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                pdfiumCore.renderPageBitmap(pdfDocument, bitmap, i, 0, 0, width, height, true);
                
                String pageText = aiUtility.performOCR(bitmap);
                if (pageText != null && !pageText.trim().isEmpty()) {
                    // Replace newlines with spaces to ensure it reads horizontally (left to right) across lines correctly
                    String cleanText = pageText.replaceAll("\\r?\\n", " ");
                    fullText.append(cleanText).append(" ");
                }
                bitmap.recycle();
            }

            final String finalReadText = fullText.toString().trim();
            runOnUiThread(() -> {
                showProgress(false);
                if (!finalReadText.isEmpty()) {
                    isReading = true;
                    // Split by sentences for natural pauses while reading horizontally
                    String[] sentences = finalReadText.split("(?<=[.!?])\\s+");
                    for (int i = 0; i < sentences.length; i++) {
                        if (!sentences[i].trim().isEmpty()) {
                            if (i == 0) {
                                tts.speak(sentences[i], TextToSpeech.QUEUE_FLUSH, null, "utterance_" + i);
                            } else {
                                tts.speak(sentences[i], TextToSpeech.QUEUE_ADD, null, "utterance_" + i);
                            }
                        }
                    }
                    showMessage("Reading document aloud...");
                } else {
                    showMessage("No text found to read.");
                }
            });
        }).start();
    }

    private void launchPdf(Uri uri, String password) {
        this.pdfUri = uri;
        this.pdfPassword = password;
        pdfView.fromUri(uri)
                .password(password)
                .spacing(12)
                .enableDoubletap(true)
                .onPageChange(this)
                .onLoad(this)
                .onError(t -> {
            if (t.getMessage() != null && t.getMessage().toLowerCase().contains("password")) {
                promptForPassword();
            } else {
                Toast.makeText(this, "Error: " + t.getMessage(), Toast.LENGTH_LONG).show();
            }
        }).load();
        
        pdfView.setMaxZoom(10f);
        pdfView.setMidZoom(5f);
    }
    
    private void promptForPassword() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setHint("Password");

        new AlertDialog.Builder(this).setTitle("Password Required").setView(input).setPositiveButton("Open", (dialog, which) -> {
            String password = input.getText().toString();
            launchPdf(pdfUri, password);
        }).setNegativeButton("Cancel", (d, w) -> d.cancel()).show();
    }

    @Override
    public void onPageChanged(int page, int pageCount) { }

    @Override
    public void loadComplete(int nbPages) {
        try {
            pdfiumCore = new PdfiumCore(this);
            if (pdfUri != null) {
                ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(pdfUri, "r");
                pdfDocument = pdfiumCore.newDocument(fd, pdfPassword);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @Override
    public void onPageError(int page, Throwable t) {
        Toast.makeText(this, "Error on page " + page + ": " + t.getMessage(), Toast.LENGTH_LONG).show();
    }

    private String extractAllText(boolean clean) {
        if (pdfDocument == null) return "";
        StringBuilder fullText = new StringBuilder();
        int pageCount = pdfiumCore.getPageCount(pdfDocument);

        for (int i = 0; i < pageCount; i++) {
            pdfiumCore.openPage(pdfDocument, i);
            int width = Math.round(pdfiumCore.getPageWidthPoint(pdfDocument, i) * OCR_RENDERING_SCALE);
            int height = Math.round(pdfiumCore.getPageHeightPoint(pdfDocument, i) * OCR_RENDERING_SCALE);
            Bitmap renderedBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            pdfiumCore.renderPageBitmap(pdfDocument, renderedBitmap, i, 0, 0, width, height, true);

            Bitmap finalBitmap;
            if (clean) {
                finalBitmap = aiUtility.cleanupScan(renderedBitmap);
                renderedBitmap.recycle();
            } else {
                finalBitmap = renderedBitmap;
            }

            String text = aiUtility.performOCR(finalBitmap);
            fullText.append(text).append(System.lineSeparator());
            finalBitmap.recycle();
        }
        return fullText.toString();
    }

    private void generateSummary() {
        if (pdfDocument == null) return;
        showProgress(true);
        new Thread(() -> {
            String extractedText = extractAllText(true);
            String summary = aiUtility.generateSummary(extractedText);
            runOnUiThread(() -> {
                showProgress(false);
                showResultDialog("AI Summary", summary);
            });
        }).start();
    }
    
    private void extractText() {
        if (pdfDocument == null) return;
        showProgress(true);
        new Thread(() -> {
            Bitmap originalBitmap = getCurrentPageBitmap();
            Bitmap cleanedBitmap = aiUtility.cleanupScan(originalBitmap);
            originalBitmap.recycle();

            final String text = aiUtility.performOCR(cleanedBitmap);
            cleanedBitmap.recycle();
            
            runOnUiThread(() -> {
                showProgress(false);
                showResultDialog("Extracted Text", text);
            });
        }).start();
    }

    private void smartSearch() {
        if (pdfDocument == null) return;
        EditText input = new EditText(this);
        input.setHint("Enter search query");
        new AlertDialog.Builder(this).setTitle("AI Smart Search").setView(input).setPositiveButton("Search", (dialog, which) -> {
            performSmartSearch(input.getText().toString());
        }).setNegativeButton("Cancel", null).show();
    }

    private void performSmartSearch(String query) {
        showProgress(true);
        new Thread(() -> {
            String fullText = extractAllText(true);
            String result = aiUtility.smartSearch(fullText, query);
            runOnUiThread(() -> {
                showProgress(false);
                showResultDialog("Search Results", result);
            });
        }).start();
    }

    private void translateText() {
        if (pdfDocument == null) return;
        final String[] languages = {"Spanish", "French", "German", "Hindi", "Chinese", "Japanese"};
        new AlertDialog.Builder(this).setTitle("Select Target Language").setItems(languages, (dialog, which) -> {
            performTranslation(languages[which]);
        }).show();
    }

    private void performTranslation(String targetLang) {
        showProgress(true);
        new Thread(() -> {
            Bitmap originalBitmap = getCurrentPageBitmap();
            Bitmap cleanedBitmap = aiUtility.cleanupScan(originalBitmap);
            originalBitmap.recycle();

            String text = aiUtility.performOCR(cleanedBitmap);
            cleanedBitmap.recycle();

            String translated = aiUtility.translateText(text, targetLang);
            runOnUiThread(() -> {
                showProgress(false);
                showResultDialog("Translation (" + targetLang + ")", translated);
            });
        }).start();
    }
    
    private void getPdfDetails() {
        if (pdfDocument == null) return;
        showProgress(true);
        new Thread(() -> {
            String extractedText = extractAllText(true);
            String details = aiUtility.getDetailsFromText(extractedText);
            runOnUiThread(() -> {
                showProgress(false);
                showResultDialog("PDF Details", details);
                tts.speak(details, TextToSpeech.QUEUE_FLUSH, null, null);
            });
        }).start();
    }

    private Bitmap getCurrentPageBitmap() {
        if (pdfDocument == null) return null;
        int pageNum = pdfView.getCurrentPage();
        pdfiumCore.openPage(pdfDocument, pageNum);
        int width = Math.round(pdfiumCore.getPageWidthPoint(pdfDocument, pageNum) * OCR_RENDERING_SCALE);
        int height = Math.round(pdfiumCore.getPageHeightPoint(pdfDocument, pageNum) * OCR_RENDERING_SCALE);
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        pdfiumCore.renderPageBitmap(pdfDocument, bitmap, pageNum, 0, 0, width, height);
        return bitmap;
    }

    private void showProgress(boolean show) { progressBar.setVisibility(show ? View.VISIBLE : View.GONE); }
    private void showMessage(String msg) { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); }

    private void showResultDialog(String title, String content) {
        BottomSheetDialog dialog = new BottomSheetDialog(this);
        View view = getLayoutInflater().inflate(R.layout.dialog_result, null);
        TextView titleView = view.findViewById(R.id.dialogTitle);
        TextView contentView = view.findViewById(R.id.dialogContent);
        Button closeBtn = view.findViewById(R.id.closeBtn);
        Button saveBtn = view.findViewById(R.id.saveBtn);

        titleView.setText(title);
        contentView.setText(content);
        
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        saveBtn.setOnClickListener(v -> {
            saveExtractedText(content);
            dialog.dismiss();
        });

        dialog.setContentView(view);
        dialog.show();
    }

    private void saveExtractedText(String content) {
        String pdfName = getFileName(pdfUri);
        if (pdfName == null) pdfName = "ExtractedText";
        if (pdfName.toLowerCase().endsWith(".pdf")) {
            pdfName = pdfName.substring(0, pdfName.length() - 4);
        }
        String fileName = pdfName + ".txt";

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/plain");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/SmartPdfPro");

            Uri uri = getContentResolver().insert(MediaStore.Files.getContentUri("external"), values);
            if (uri != null) {
                try (OutputStream outputStream = getContentResolver().openOutputStream(uri)) {
                    outputStream.write(content.getBytes());
                    showMessage("Saved to Documents/SmartPdfPro/" + fileName);
                } catch (IOException e) {
                    showMessage("Error saving file: " + e.getMessage());
                }
            }
        } else {
            Toast.makeText(this, "Save feature not supported on this version", Toast.LENGTH_SHORT).show();
        }
    }

    private String getFileName(Uri uri) {
        String result = null;
        if (uri.getScheme().equals("content")) {
            try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (index != -1) result = cursor.getString(index);
                }
            }
        }
        if (result == null) {
            result = uri.getPath();
            int cut = result.lastIndexOf('/');
            if (cut != -1) result = result.substring(cut + 1);
        }
        return result;
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (pdfiumCore != null && pdfDocument != null) {
            pdfiumCore.closeDocument(pdfDocument);
        }
        super.onDestroy();
    }
}
