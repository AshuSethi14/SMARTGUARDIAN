package com.example.smartguardian;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

public class BackgroundVolumeService extends AccessibilityService {

    private static final String TAG = "BackgroundVolumeSOS";
    private long lastVolumeUpTime = 0;
    private long lastVolumeDownTime = 0;
    private static final long KEY_COMBINATION_WINDOW = 500;

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        // Check if the feature is enabled in app settings
        SharedPreferences safetyPrefs = getSharedPreferences("SafetySettings", MODE_PRIVATE);
        boolean isVolumeSOSEnabled = safetyPrefs.getBoolean("volumeSOS", true);
        
        if (!isVolumeSOSEnabled) return super.onKeyEvent(event);

        int keyCode = event.getKeyCode();
        int action = event.getAction();

        if (action == KeyEvent.ACTION_DOWN) {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
                lastVolumeUpTime = System.currentTimeMillis();
                checkCombination();
            } else if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
                lastVolumeDownTime = System.currentTimeMillis();
                checkCombination();
            }
        }
        return super.onKeyEvent(event);
    }

    private void checkCombination() {
        if (Math.abs(lastVolumeUpTime - lastVolumeDownTime) < KEY_COMBINATION_WINDOW) {
            lastVolumeUpTime = 0;
            lastVolumeDownTime = 0;
            
            Log.d(TAG, "Volume Button SOS combination detected in background!");
            
            // Launch MainActivity to trigger SOS logic
            // Using Silent SOS as type since physical buttons are often used discreetly
            Intent intent = new Intent(this, MainActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            intent.putExtra("TRIGGER_SOS", true);
            intent.putExtra("SOS_TYPE", "Volume Button SOS");
            startActivity(intent);
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override
    public void onInterrupt() {}
}