package com.example.smartguardian;

import android.content.Context;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;

import java.util.Locale;

public class HealthRiskActivity extends AppCompatActivity implements SensorEventListener {

    private static final String TAG = "HealthRiskActivity";
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private TextView tvLiveMotion, tvMotionDescription, tvRiskLevel, tvInactivityTime, tvEssScore;
    private View riskIndicator;
    
    private long lastMovementTime;
    private double maxImpact = 0;
    private final Handler statusHandler = new Handler(Looper.getMainLooper());
    private static final float MOVEMENT_THRESHOLD = 2.0f;
    private boolean isSosTriggered = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_health_risk);

        Toolbar toolbar = findViewById(R.id.healthToolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        tvLiveMotion = findViewById(R.id.tvLiveMotion);
        tvMotionDescription = findViewById(R.id.tvMotionDescription);
        tvRiskLevel = findViewById(R.id.tvRiskLevel);
        tvInactivityTime = findViewById(R.id.tvInactivityTime);
        tvEssScore = findViewById(R.id.tvEssScore);
        riskIndicator = findViewById(R.id.riskIndicator);

        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        }

        lastMovementTime = System.currentTimeMillis();
        startUpdateLoop();
    }

    private void startUpdateLoop() {
        statusHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                long inactivitySec = (System.currentTimeMillis() - lastMovementTime) / 1000;
                tvInactivityTime.setText(inactivitySec + "s");
                
                if (inactivitySec > 10) {
                    updateRiskUI("High Risk", R.color.accent);
                    tvMotionDescription.setText("Status: Prolonged Inactivity");
                    
                    if (!isSosTriggered) {
                        isSosTriggered = true;
                        launchAutoSOS();
                    }
                } else if (inactivitySec > 5) {
                    updateRiskUI("Warning", android.R.color.holo_orange_dark);
                    tvMotionDescription.setText("Status: Low Movement");
                } else {
                    updateRiskUI("Safe", R.color.status_active);
                    tvMotionDescription.setText("Status: Normal Activity");
                }
                
                statusHandler.postDelayed(this, 1000);
            }
        }, 1000);
    }

    private void launchAutoSOS() {
        Log.d(TAG, "Automatic SOS launch triggered due to prolonged inactivity.");
        Toast.makeText(this, "No motion detected! Triggering SOS...", Toast.LENGTH_LONG).show();
        
        Intent intent = new Intent(this, MainActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("TRIGGER_SOS", true);
        intent.putExtra("SOS_TYPE", "No Motion Detected");
        startActivity(intent);
        finish(); // Close activity after launching SOS
    }

    private void updateRiskUI(String level, int colorRes) {
        int color = ContextCompat.getColor(this, colorRes);
        tvRiskLevel.setText("Level: " + level);
        tvRiskLevel.setTextColor(color);
        riskIndicator.setBackgroundTintList(android.content.res.ColorStateList.valueOf(color));
    }

    @Override
    protected void onResume() {
        super.onResume();
        isSosTriggered = false; // Reset if user returns
        if (accelerometer != null) {
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_UI);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        sensorManager.unregisterListener(this);
        statusHandler.removeCallbacksAndMessages(null);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            float x = event.values[0];
            float y = event.values[1];
            float z = event.values[2];

            double magnitude = Math.sqrt(x * x + y * y + z * z);
            double gForce = magnitude / SensorManager.GRAVITY_EARTH;
            
            tvLiveMotion.setText(String.format(Locale.getDefault(), "Current G-Force: %.2fg", gForce));
            
            if (magnitude > maxImpact) {
                maxImpact = magnitude;
                tvEssScore.setText(String.format(Locale.getDefault(), "%.1f", maxImpact));
            }

            double delta = Math.abs(magnitude - SensorManager.GRAVITY_EARTH);
            if (delta > MOVEMENT_THRESHOLD) {
                lastMovementTime = System.currentTimeMillis();
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}