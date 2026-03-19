package com.example.smartguardian;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.telephony.SmsManager;
import android.util.Log;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.analytics.FirebaseAnalytics;

import java.util.ArrayList;
import java.util.List;

public class WomenSafetyActivity extends AppCompatActivity {

    private static final String TAG = "WomenSafetyActivity";
    private MaterialButton btnSOS, btnCancelSOS, btnSafeReached;
    private TextView tvCountdown;
    private CountDownTimer countdownTimer;
    private FusedLocationProviderClient fusedLocationClient;
    private FirebaseAnalytics mFirebaseAnalytics;
    private MediaPlayer mediaPlayer;
    private boolean isCountingDown = false;

    private static final int PERMISSION_REQUEST_CODE = 200;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_women_safety);

        Toolbar toolbar = findViewById(R.id.safetyToolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        btnSOS = findViewById(R.id.btnSOS);
        btnCancelSOS = findViewById(R.id.btnCancelSOS);
        btnSafeReached = findViewById(R.id.btnSafeReached);
        tvCountdown = findViewById(R.id.tvCountdown);

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        mFirebaseAnalytics = FirebaseAnalytics.getInstance(this);

        btnSOS.setOnClickListener(v -> startSOSProcess());
        btnCancelSOS.setOnClickListener(v -> cancelSOS());
        btnSafeReached.setOnClickListener(v -> sendSafeReachedSMS());

        checkPermissions();
    }

    private void startSOSProcess() {
        if (isCountingDown) return;

        isCountingDown = true;
        btnSOS.setEnabled(false);
        btnCancelSOS.setVisibility(View.VISIBLE);
        tvCountdown.setVisibility(View.VISIBLE);

        countdownTimer = new CountDownTimer(5000, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                tvCountdown.setText(String.valueOf(millisUntilFinished / 1000 + 1));
            }

            @Override
            public void onFinish() {
                triggerEmergency();
            }
        }.start();
    }

    private void cancelSOS() {
        if (countdownTimer != null) {
            countdownTimer.cancel();
        }
        resetUI();
        stopLiveTracking();
        Toast.makeText(this, "SOS Cancelled", Toast.LENGTH_SHORT).show();
    }

    private void resetUI() {
        isCountingDown = false;
        btnSOS.setEnabled(true);
        btnCancelSOS.setVisibility(View.GONE);
        tvCountdown.setVisibility(View.GONE);
        if (mediaPlayer != null && mediaPlayer.isPlaying()) {
            mediaPlayer.stop();
            mediaPlayer.release();
            mediaPlayer = null;
        }
    }

    private void triggerEmergency() {
        resetUI();
        logEmergencyToFirebase();
        playAlarm();
        fetchLocationAndExecuteAlerts();
        makeEmergencyCall("112");
        makeEmergencyCall("181");
    }

    private void logEmergencyToFirebase() {
        Bundle bundle = new Bundle();
        bundle.putString(FirebaseAnalytics.Param.CONTENT_TYPE, "EmergencySOS");
        mFirebaseAnalytics.logEvent("sos_triggered", bundle);
    }

    private void playAlarm() {
        AudioManager audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (audioManager != null && audioManager.getRingerMode() != AudioManager.RINGER_MODE_SILENT) {
            try {
                Uri alert = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
                if (alert == null) alert = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
                mediaPlayer = new MediaPlayer();
                mediaPlayer.setDataSource(this, alert);
                mediaPlayer.setAudioStreamType(AudioManager.STREAM_ALARM);
                mediaPlayer.setLooping(true);
                mediaPlayer.prepare();
                mediaPlayer.start();
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private void fetchLocationAndExecuteAlerts() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            sendSMSToAll(null);
            startLiveTracking();
            return;
        }

        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener(this, location -> {
                sendSMSToAll(location);
                startLiveTracking();
            })
            .addOnFailureListener(this, e -> {
                sendSMSToAll(null);
                startLiveTracking();
            });
    }

    private void startLiveTracking() {
        Intent intent = new Intent(this, LiveTrackingService.class);
        intent.putExtra("EMERGENCY_TYPE", "Women Safety SOS");
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    private void stopLiveTracking() {
        stopService(new Intent(this, LiveTrackingService.class));
    }

    private void sendSMSToAll(Location location) {
        SharedPreferences prefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
        String countryCode = prefs.getString("countryCode", "+91");
        String parentPhone = prefs.getString("parentPhone", "");
        String altPhone = prefs.getString("altPhone", "");

        List<String> contacts = new ArrayList<>();
        addContactToList(contacts, parentPhone, countryCode);
        addContactToList(contacts, altPhone, countryCode);

        String mapsLink = (location != null) ? 
            "https://www.google.com/maps?q=" + location.getLatitude() + "," + location.getLongitude() : 
            "Location not available.";

        String message = "[WOMEN SAFETY ALERT] I am in danger! Please help me immediately. My location: " + mapsLink;

        for (String contact : contacts) {
            sendSMS(contact, message);
        }
    }

    private void addContactToList(List<String> list, String phone, String code) {
        if (phone == null || phone.isEmpty()) return;
        String formatted = phone.startsWith("+") ? phone : code + phone;
        if (!list.contains(formatted)) list.add(formatted);
    }

    private void sendSafeReachedSMS() {
        SharedPreferences prefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
        String countryCode = prefs.getString("countryCode", "+91");
        String parentPhone = prefs.getString("parentPhone", "");
        
        if (!parentPhone.isEmpty()) {
            String formatted = parentPhone.startsWith("+") ? parentPhone : countryCode + parentPhone;
            sendSMS(formatted, "[SAFE] I have reached my destination safely. Thank you.");
            Toast.makeText(this, "Safe confirmation sent", Toast.LENGTH_SHORT).show();
        }
        stopLiveTracking();
    }

    private void sendSMS(String phoneNumber, String message) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED) {
            try {
                SmsManager sms;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    sms = getSystemService(SmsManager.class);
                } else {
                    sms = SmsManager.getDefault();
                }
                ArrayList<String> parts = sms.divideMessage(message);
                sms.sendMultipartTextMessage(phoneNumber, null, parts, null, null);
            } catch (Exception e) {
                Log.e(TAG, "SMS failed", e);
            }
        }
    }

    private void makeEmergencyCall(String number) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            Intent intent = new Intent(Intent.ACTION_CALL);
            intent.setData(Uri.parse("tel:" + number));
            startActivity(intent);
        }
    }

    private void checkPermissions() {
        String[] permissions = {
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.SEND_SMS,
            Manifest.permission.CALL_PHONE
        };

        List<String> listPermissionsNeeded = new ArrayList<>();
        for (String p : permissions) {
            if (ContextCompat.checkSelfPermission(this, p) != PackageManager.PERMISSION_GRANTED) {
                listPermissionsNeeded.add(p);
            }
        }

        if (!listPermissionsNeeded.isEmpty()) {
            ActivityCompat.requestPermissions(this, listPermissionsNeeded.toArray(new String[0]), PERMISSION_REQUEST_CODE);
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        onBackPressed();
        return true;
    }
}