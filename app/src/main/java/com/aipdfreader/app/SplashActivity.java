package com.aipdfreader.app;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;

public class SplashActivity extends AppCompatActivity {

    private static final int SPLASH_DELAY = 2000;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Force Dark Mode
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        // Logo (simple fade / scale already in XML or anim if you want)
        ImageView splashIcon = findViewById(R.id.splash_icon);
        Animation logoAnimation = AnimationUtils.loadAnimation(this, R.anim.logo_animation);
        splashIcon.startAnimation(logoAnimation);

        // App name styling
        TextView appName = findViewById(R.id.app_name);
        SpannableString spannableString = new SpannableString("PDF Mate");

        spannableString.setSpan(new StyleSpan(Typeface.BOLD),
                0, 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        spannableString.setSpan(
                new ForegroundColorSpan(ContextCompat.getColor(this, R.color.redpdf)),
                0, 3, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        spannableString.setSpan(
                new ForegroundColorSpan(Color.BLACK),
                4, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        appName.setText(spannableString);

        // 🔥 One-line sequential animated text
        TextView t1 = findViewById(R.id.t1);
        TextView d1 = findViewById(R.id.d1);
        TextView t2 = findViewById(R.id.t2);
        TextView d2 = findViewById(R.id.d2);
        TextView t3 = findViewById(R.id.t3);

        animateIn(t1, 0);
        animateIn(d1, 400);
        animateIn(t2, 800);
        animateIn(d2, 1200);
        animateIn(t3, 1600);

        // Splash delay
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            startActivity(new Intent(SplashActivity.this, MainActivity.class));
            finish();
        }, SPLASH_DELAY);
    }

    /**
     * Simple fade + slide animation
     * No R.anim, no XML, no error
     */
    private void animateIn(TextView view, long delay) {
        view.setAlpha(0f);
        view.setTranslationX(-20f);
        view.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(400)
                .setStartDelay(delay)
                .start();
    }
}
