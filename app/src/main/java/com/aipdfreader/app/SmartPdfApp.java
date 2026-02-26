package com.aipdfreader.app;

import android.app.Application;
import androidx.appcompat.app.AppCompatDelegate;

public class SmartPdfApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        // Force dark theme globally
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
    }
}
