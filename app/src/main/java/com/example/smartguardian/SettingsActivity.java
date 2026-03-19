package com.example.smartguardian;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.google.android.material.switchmaterial.SwitchMaterial;

public class SettingsActivity extends AppCompatActivity {

    private SwitchMaterial switchShakeSOS, switchFallDetection, switchInactivity, switchSleepMode, switchVolumeSOS, switchChargingMode;
    private static final String PREFS_NAME = "SafetySettings";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        Toolbar toolbar = findViewById(R.id.settingsToolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        switchShakeSOS = findViewById(R.id.switchShakeSOS);
        switchVolumeSOS = findViewById(R.id.switchVolumeSOS);
        switchFallDetection = findViewById(R.id.switchFallDetection);
        switchInactivity = findViewById(R.id.switchInactivity);
        switchChargingMode = findViewById(R.id.switchChargingMode);
        switchSleepMode = findViewById(R.id.switchSleepMode);
        Button btnSave = findViewById(R.id.btnSaveSettings);

        loadSettings();

        btnSave.setOnClickListener(v -> {
            saveSettings();
            Toast.makeText(this, "Settings Applied Successfully", Toast.LENGTH_SHORT).show();
            finish();
        });
    }

    private void loadSettings() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        switchShakeSOS.setChecked(prefs.getBoolean("shakeSOS", true));
        switchVolumeSOS.setChecked(prefs.getBoolean("volumeSOS", true));
        switchFallDetection.setChecked(prefs.getBoolean("fallDetection", true));
        switchInactivity.setChecked(prefs.getBoolean("inactivityDetection", true));
        switchChargingMode.setChecked(prefs.getBoolean("chargingMode", true));
        switchSleepMode.setChecked(prefs.getBoolean("sleepMode", true));
    }

    private void saveSettings() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        editor.putBoolean("shakeSOS", switchShakeSOS.isChecked());
        editor.putBoolean("volumeSOS", switchVolumeSOS.isChecked());
        editor.putBoolean("fallDetection", switchFallDetection.isChecked());
        editor.putBoolean("inactivityDetection", switchInactivity.isChecked());
        editor.putBoolean("chargingMode", switchChargingMode.isChecked());
        editor.putBoolean("sleepMode", switchSleepMode.isChecked());
        editor.apply();
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull android.view.MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}