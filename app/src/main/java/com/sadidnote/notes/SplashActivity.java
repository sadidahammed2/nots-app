package com.sadidnote.notes;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

public class SplashActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);

        ImageView logo = findViewById(R.id.splashLogo);
        TextView name = findViewById(R.id.splashAppName);

        // ১.৫ সেকেন্ডের সাধারণ অ্যানিমেশনের বদলে ৩ সেকেন্ডের কাস্টম অ্যানিমেশন
        // লোগো এবং টেক্সট ধীরে ধীরে বড় হবে এবং ফুটে উঠবে (Zoom + Fade In)
        logo.setAlpha(0f);
        logo.setScaleX(0.8f);
        logo.setScaleY(0.8f);

        name.setAlpha(0f);

        // ৩ সেকেন্ডের স্মুথ অ্যানিমেশন
        logo.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(1000).start();
        name.animate().alpha(1f).setDuration(1000).start();

        // ৩ সেকেন্ড অ্যানিমেশন শেষ হওয়ার পর একটু অপেক্ষা করে পরবর্তী পেজে যাওয়া
        new Handler().postDelayed(() -> {
            Intent intent = new Intent(SplashActivity.this, NotesActivity.class);
            startActivity(intent);
            finish();
        }, 1500); // ৩.৫ সেকেন্ড পর ট্রানজিশন হবে
    }
}