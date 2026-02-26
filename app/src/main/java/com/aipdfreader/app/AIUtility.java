package com.aipdfreader.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.concurrent.ExecutionException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.ArrayList;
import java.util.List;

public class AIUtility {

    private final TextRecognizer recognizer;
    private final Pattern spacePattern = Pattern.compile("\\s+");

    public AIUtility(Context context) {
        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);
    }

    public Bitmap cleanupScan(Bitmap bitmap) {
        Bitmap bmOut = Bitmap.createBitmap(bitmap.getWidth(), bitmap.getHeight(), bitmap.getConfig());
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int A, R, G, B;
        int pixel;
        int threshold = 120; // Adjusted threshold

        for (int x = 0; x < width; ++x) {
            for (int y = 0; y < height; ++y) {
                pixel = bitmap.getPixel(x, y);
                A = Color.alpha(pixel);
                R = Color.red(pixel);
                G = Color.green(pixel);
                B = Color.blue(pixel);
                int gray = (int) (0.2989 * R + 0.5870 * G + 0.1140 * B);

                bmOut.setPixel(x, y, gray > threshold ? Color.WHITE : Color.BLACK);
            }
        }
        return bmOut;
    }

    public String performOCR(Bitmap bitmap) {
        try {
            InputImage image = InputImage.fromBitmap(bitmap, 0);
            Text result = Tasks.await(recognizer.process(image));
            return result.getText();
        } catch (ExecutionException | InterruptedException e) {
            Log.e("AIUtility", "OCR Failed", e);
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return "";
        }
    }

    public String getDetailsFromText(String text) {
        if (text == null || text.trim().isEmpty()) {
            return "I couldn't find any text in this document to analyze. The page might be blank or the image quality too low for OCR.";
        }

        String normalizedText = spacePattern.matcher(text).replaceAll(" ").toLowerCase();
        String docType = findDocType(normalizedText);

        StringBuilder details = new StringBuilder("Based on my AI analysis, this document appears to be a " + docType + ".\n\nHere are the specific details I extracted:\n");
        boolean detailsFound = false;

        switch (docType) {
            case "Aadhaar Card":
                detailsFound = parseAadhaar(text, details);
                break;
            case "PAN Card":
                detailsFound = parsePanCard(text, details);
                break;
            case "Invoice/Bill":
            case "Receipt":
                detailsFound = parseInvoice(text, details);
                break;
            case "Resident Certificate":
                detailsFound = parseResidentCertificate(text, details);
                break;
            default:
                detailsFound = parseGeneralDoc(text, details);
                break;
        }

        if (!detailsFound) {
            return "I've identified this as a " + docType + ", but I was unable to extract any specific details. The document format might be non-standard or the text quality could be low.";
        }

        return details.toString();
    }

    private String findDocType(String normalizedText) {
        if (normalizedText.contains("income tax department") || normalizedText.contains("permanent account number")) {
            return "PAN Card";
        }
        if (normalizedText.contains("aadhaar") || normalizedText.contains("unique identification authority of india")) {
            return "Aadhaar Card";
        }
        if (normalizedText.contains("invoice") || normalizedText.contains("bill to") || normalizedText.contains("gstin")) {
            return "Invoice/Bill";
        }
        if (normalizedText.contains("receipt")) {
            return "Receipt";
        }
        if (normalizedText.contains("resident certificate")) {
            return "Resident Certificate";
        }
        return "General Document";
    }

    private boolean parseAadhaar(String text, StringBuilder details) {
        boolean found = false;
        found |= findAndAppend(details, "Aadhaar No.", text, "(\\d{4}[\\s-]?\\d{4}[\\s-]?\\d{4})");
        found |= findAndAppend(details, "Name", text, "(?:Name|To)[:\\s]+([A-Za-z. ]+?)(?:\n|Address|Enrolment|Father|Husband)");
        found |= findAndAppend(details, "Date of Birth", text, "(?:DOB|Birth|Date of Birth)[:\\s]+(\\d{2}[-/]\\d{2}[-/]\\d{4})");
        found |= findAndAppend(details, "Gender", text, "\\b(Male|Female|Transgender)\\b");
        return found;
    }

    private boolean parsePanCard(String text, StringBuilder details) {
        boolean found = false;
        found |= findAndAppend(details, "PAN Number", text, "\\b([A-Z]{5}[0-9]{4}[A-Z])\\b");
        found |= findAndAppend(details, "Name", text, "Name\\s*[:\\n]+\\s*([A-Z. ]+)");
        found |= findAndAppend(details, "Father's Name", text, "Father's Name\\s*[:\\n]+\\s*([A-Z. ]+)");
        found |= findAndAppend(details, "Date of Birth", text, "Date of Birth\\s*[:\\n]+\\s*(\\d{2}/\\d{2}/\\d{4})");
        return found;
    }

    private boolean parseInvoice(String text, StringBuilder details) {
        boolean found = false;
        found |= findAndAppend(details, "Billed To", text, "(?:Bill To|Billed To)[:\\s]+([^\\n]+)");
        found |= findAndAppend(details, "Shipped To", text, "(?:Ship To|Shipped To)[:\\s]+([^\\n]+)");
        found |= findAndAppend(details, "Invoice No.", text, "(?:Invoice No|Receipt No|Order No)\\.?[:\\s]+(#?[A-Z0-9-]+)");
        found |= findAndAppend(details, "Date", text, "(?i)(?:Date|Billed on)[:\\s]+([A-Za-z0-9,.\\s-/]+)");
        found |= findAndAppend(details, "GSTIN", text, "(?i)GSTIN\\s*:\\s*([A-Z0-9]{15})");

        details.append("\n--- Items ---\n");
        Pattern itemPattern = Pattern.compile("(?m)^(.+?)\\s+([\\d,]+\\.\\d{2})$");
        Matcher itemMatcher = itemPattern.matcher(text);
        boolean itemsFound = false;
        while (itemMatcher.find()) {
             String line = itemMatcher.group(0);
             if (line.toLowerCase().matches(".*(total|subtotal|tax|gst|amount).*")) continue;
            itemsFound = true;
            String description = itemMatcher.group(1).trim();
            String price = itemMatcher.group(2).trim();
            details.append(String.format("- Item: %s, Price: %s\n", description, price));
        }
        if (!itemsFound) {
            details.append("Couldn't find an itemized list.\n");
        }
        details.append("\n--- Totals ---\n");

        found |= findAndAppend(details, "Subtotal", text, "(Subtotal|Sub-total)[:\\s]+([\\$€₹]?[\\d,]+\\.\\d{2})");
        found |= findAndAppend(details, "Tax", text, "(Tax|GST|VAT|CGST|SGST)[:\\s]+([\\$€₹]?[\\d,]+\\.\\d{2})");
        found |= findAndAppend(details, "Total", text, "(?:Total|Amount Due|Grand Total)[:\\s]+([\\$€₹]?[\\d,]+\\.\\d{2})");
        return found || itemsFound;
    }

     private boolean parseResidentCertificate(String text, StringBuilder details) {
        boolean found = false;
        found |= findAndAppend(details, "Name", text, "Certified that (?:Mr|Ms|Mrs)\\.? ([A-Z\\s]+?) (?:s/o|w/o|d/o)");
        found |= findAndAppend(details, "Address", text, "resident of ([^\\n]+?)(?:Pin|was born|$)");
        found |= findAndAppend(details, "Certificate No.", text, "No\\.\\s*:\\s*([A-Z0-9/]+)");
        found |= findAndAppend(details, "Date of Issue", text, "Date[:\\s]+(\\d{2}/\\d{2}/\\d{4})");
        return found;
    }

    private boolean parseGeneralDoc(String text, StringBuilder details) {
        boolean found = false;
        found |= findAndAppend(details, "Title", text, "^([^\\n]{5,50})$");
        found |= findAndAppend(details, "Date", text, "(?i)(?:Date|Dated)[:\\s]+(\\d{1,2}[-/]\\w{3,}[-/]\\d{2,4}|\\d{1,2}[-/]\\d{1,2}[-/]\\d{2,4})");
        found |= findAndAppend(details, "Name", text, "(?:Name|To)[:\\s]+([A-Z][a-zA-Z. ]+)");
        return found;
    }

    private boolean findAndAppend(StringBuilder builder, String detailName, String text, String patternString) {
        Pattern pattern = Pattern.compile(patternString, Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);
        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            String value;
            if (matcher.groupCount() > 0) {
                 value = matcher.group(1).trim();
            } else {
                 value = matcher.group(0).trim();
            }
            value = spacePattern.matcher(value).replaceAll(" ");
            if (!value.isEmpty()) {
                builder.append("• ").append(detailName).append(": ").append(value).append("\n");
                return true;
            }
        }
        return false;
    }

    public String generateSummary(String text) {
        if (text == null || text.trim().isEmpty()) return "No text available to generate a summary.";

        String[] sentences = text.split("[.!?]");
        StringBuilder summary = new StringBuilder();
        int sentenceCount = 0;
        for (String sentence : sentences) {
            String trimmed = sentence.trim();
            if (!trimmed.isEmpty()) {
                summary.append(trimmed).append(". ");
                sentenceCount++;
                if (sentenceCount >= 3) { // Limit to first 3 sentences
                    break;
                }
            }
        }

        if (summary.length() == 0) {
            return "Could not generate a summary. The document may not contain enough text.";
        }
        return "Here is a brief summary of the document:\n\n" + summary.toString();
    }

    public String smartSearch(String text, String query) {
        if (text == null || query == null || text.trim().isEmpty() || query.trim().isEmpty()) {
            return "Invalid search query or document text.";
        }
        StringBuilder results = new StringBuilder();
        Pattern pattern = Pattern.compile("([^\n.!?]*" + Pattern.quote(query) + "[^\n.!?]*)", Pattern.CASE_INSENSITIVE);
        Matcher matcher = pattern.matcher(text);
        int count = 0;
        while (matcher.find() && count < 5) { // Find up to 5 occurrences
            results.append("- \"...").append(matcher.group(1).trim()).append("...\"\n");
            count++;
        }
        if (results.length() == 0) {
            return "No results found for '" + query + "'.";
        }
        return "Found " + count + " results for '" + query + "':\n" + results.toString();
    }

    public String translateText(String text, String lang) {
         if (text == null || text.trim().isEmpty()) {
            return "There is no text to translate.";
        }
        return String.format("--- MOCK TRANSLATION to %s ---\n\n%s", lang, text);
    }
}
