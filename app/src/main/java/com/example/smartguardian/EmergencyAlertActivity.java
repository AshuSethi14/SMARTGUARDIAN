package com.example.smartguardian;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraManager;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Handler;
import android.os.Looper;
import android.os.Vibrator;
import android.telephony.SmsManager;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;
import com.google.firebase.analytics.FirebaseAnalytics;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class EmergencyAlertActivity extends AppCompatActivity {

    private static final String TAG = "EmergencyAlertActivity";
    private TextView tvCountdown, tvSeverity, tvStatusLocation, tvStatusSMS, tvStatusCall;
    private ProgressBar progressCountdown;
    private Button btnCancel;
    private View countdownContainer;
    private CountDownTimer countDownTimer;
    private MediaPlayer mediaPlayer;
    private Vibrator vibrator;
    private boolean isAlertActive = false;
    private final Handler flashHandler = new Handler(Looper.getMainLooper());
    private boolean isFlashOn = false;
    private String cameraId;
    private CameraManager cameraManager;
    private String severity;
    private DatabaseHelper dbHelper;
    private FusedLocationProviderClient fusedLocationClient;
    private FirebaseAnalytics mFirebaseAnalytics;
    
    private static final int TOTAL_COUNTDOWN_MS = 5000;
    private static final int COUNTDOWN_INTERVAL_MS = 100;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_emergency_alert);

        initViews();
        initManagers();
        
        severity = getIntent().getStringExtra("SEVERITY");
        if (severity == null) severity = "MANUAL";
        tvSeverity.setText("Severity: " + severity);

        if (!checkCriticalConditions()) {
            return;
        }

        startCountdown();
    }

    private void initViews() {
        tvCountdown = findViewById(R.id.tvCountdown);
        tvSeverity = findViewById(R.id.tvSeverity);
        tvStatusLocation = findViewById(R.id.tvStatusLocation);
        tvStatusSMS = findViewById(R.id.tvStatusSMS);
        tvStatusCall = findViewById(R.id.tvStatusCall);
        progressCountdown = findViewById(R.id.progressCountdown);
        btnCancel = findViewById(R.id.btnCancelAlert);
        countdownContainer = findViewById(R.id.countdownContainer);
    }

    private void initManagers() {
        dbHelper = new DatabaseHelper(this);
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        mFirebaseAnalytics = FirebaseAnalytics.getInstance(this);
    }

    private boolean checkCriticalConditions() {
        TelephonyManager telMgr = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
        if (telMgr != null && telMgr.getSimState() == TelephonyManager.SIM_STATE_ABSENT) {
            Toast.makeText(this, "No SIM card detected. Emergency SMS/Calls may fail.", Toast.LENGTH_LONG).show();
        }

        LocationManager locMgr = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (locMgr != null && !locMgr.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            showWarningDialog("GPS Disabled", "Please enable GPS for accurate location tracking during emergency.");
            return false;
        }

        return true;
    }

    private void showWarningDialog(String title, String message) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", (dialog, which) -> finish())
                .setCancelable(false)
                .show();
    }

    private void startCountdown() {
        countDownTimer = new CountDownTimer(TOTAL_COUNTDOWN_MS, COUNTDOWN_INTERVAL_MS) {
            @Override
            public void onTick(long millisUntilFinished) {
                int seconds = (int) (millisUntilFinished / 1000) + 1;
                tvCountdown.setText(String.valueOf(seconds));
                int progress = (int) ((millisUntilFinished * 100) / TOTAL_COUNTDOWN_MS);
                progressCountdown.setProgress(progress);
            }

            @Override
            public void onFinish() {
                progressCountdown.setProgress(0);
                tvCountdown.setText("SOS");
                confirmEmergency();
            }
        }.start();

        btnCancel.setOnClickListener(v -> {
            stopEverything();
            finish();
        });
    }

    private void confirmEmergency() {
        isAlertActive = true;
        activateEmergencyMode();
        logEmergencyToFirebase();
        fetchLocationAndTriggerAlerts();
        saveToHistory();
    }

    private void stopEverything() {
        isAlertActive = false;
        if (countDownTimer != null) countDownTimer.cancel();
        
        if (mediaPlayer != null) {
            try {
                if (mediaPlayer.isPlaying()) mediaPlayer.stop();
                mediaPlayer.release();
            } catch (Exception e) {}
            mediaPlayer = null;
        }
        
        if (vibrator != null) {
            vibrator.cancel();
        }
        
        try {
            if (cameraId != null && cameraManager != null) {
                cameraManager.setTorchMode(cameraId, false);
            }
        } catch (Exception e) {}
        flashHandler.removeCallbacksAndMessages(null);
    }

    private void fetchLocationAndTriggerAlerts() {
        updateStatus(tvStatusLocation, "Fetching Location...", Color.YELLOW);
        
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            updateStatus(tvStatusLocation, "Location Permission Denied ✘", Color.RED);
            triggerAlertsWithoutLocation();
            return;
        }

        CancellationTokenSource cts = new CancellationTokenSource();
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.getToken())
                .addOnSuccessListener(this, location -> {
                    if (location != null) {
                        updateStatus(tvStatusLocation, "Location Retrieved ✓", Color.GREEN);
                        triggerAlertsWithLocation(location);
                    } else {
                        updateStatus(tvStatusLocation, "Location Failed. Using last known...", Color.YELLOW);
                        tryLastKnownLocation();
                    }
                })
                .addOnFailureListener(e -> {
                    updateStatus(tvStatusLocation, "Location Error. Retrying...", Color.RED);
                    tryLastKnownLocation();
                });
    }

    private void tryLastKnownLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;

        fusedLocationClient.getLastLocation().addOnSuccessListener(this, location -> {
            if (location != null) {
                updateStatus(tvStatusLocation, "Last Location Used ✓", Color.GREEN);
                triggerAlertsWithLocation(location);
            } else {
                updateStatus(tvStatusLocation, "Location Unavailable ✘", Color.RED);
                triggerAlertsWithoutLocation();
            }
        });
    }

    private void triggerAlertsWithLocation(Location location) {
        String mapsLink = "https://www.google.com/maps/search/?api=1&query=" + location.getLatitude() + "," + location.getLongitude();
        sendEmergencySMS(mapsLink);
        initiateEmergencyCalls();
        startLiveTracking(mapsLink);
    }

    private void triggerAlertsWithoutLocation() {
        sendEmergencySMS("Location unavailable");
        initiateEmergencyCalls();
        startLiveTracking("Location Unavailable");
    }

    private void startLiveTracking(String initialLoc) {
        Intent intent = new Intent(this, LiveTrackingService.class);
        intent.putExtra("EMERGENCY_TYPE", severity);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    private void sendEmergencySMS(String locationLink) {
        SharedPreferences prefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
        String countryCode = prefs.getString("countryCode", "+91");
        String parentPhone = prefs.getString("parentPhone", "");
        String altPhone = prefs.getString("altPhone", "");
        String profileType = prefs.getString("profileType", "GENERAL");

        List<String> contacts = new ArrayList<>();
        addContactToList(contacts, parentPhone, countryCode);
        addContactToList(contacts, altPhone, countryCode);

        if (contacts.isEmpty()) {
            updateStatus(tvStatusSMS, "SMS Failed: No Contacts Saved ✘", Color.RED);
            return;
        }

        updateStatus(tvStatusSMS, "Sending SMS...", Color.YELLOW);

        String prefix = "FEMALE".equals(profileType) ? "[WOMEN SAFETY ALERT] " : "[EMERGENCY ALERT] ";
        String message = prefix + "I need help immediately! Type: " + severity + ". My location: " + locationLink;

        try {
            SmsManager sms;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                sms = getSystemService(SmsManager.class);
            } else {
                sms = SmsManager.getDefault();
            }
            
            ArrayList<String> parts = sms.divideMessage(message);
            for (String contact : contacts) {
                sms.sendMultipartTextMessage(contact, null, parts, null, null);
            }
            
            updateStatus(tvStatusSMS, "SMS Sent Successfully ✓", Color.GREEN);
        } catch (Exception e) {
            Log.e(TAG, "SMS failed", e);
            updateStatus(tvStatusSMS, "SMS Failed to Send ✘", Color.RED);
        }
    }

    private void addContactToList(List<String> list, String phone, String code) {
        if (phone == null || phone.isEmpty()) return;
        String formatted = phone.startsWith("+") ? phone : code + phone;
        if (!list.contains(formatted)) list.add(formatted);
    }

    private void initiateEmergencyCalls() {
        updateStatus(tvStatusCall, "Calling Emergency Services...", Color.YELLOW);
        
        SharedPreferences prefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
        String profileType = prefs.getString("profileType", "GENERAL");
        String countryCode = prefs.getString("countryCode", "+91");
        String parentPhone = prefs.getString("parentPhone", "");

        makeCall("112");
        
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if ("FEMALE".equals(profileType) || "SENIOR".equals(profileType)) {
                makeCall("181"); // Women/Senior Helpline
            }
            
            if (!parentPhone.isEmpty()) {
                String formatted = parentPhone.startsWith("+") ? parentPhone : countryCode + parentPhone;
                new Handler(Looper.getMainLooper()).postDelayed(() -> makeCall(formatted), 5000);
            }
            updateStatus(tvStatusCall, "Calls Initiated ✓", Color.GREEN);
        }, 5000);
    }

    private void makeCall(String number) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            Intent intent = new Intent(Intent.ACTION_CALL);
            intent.setData(Uri.parse("tel:" + number));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        }
    }

    private void updateStatus(TextView tv, String text, int color) {
        runOnUiThread(() -> {
            tv.setText("• " + text);
            tv.setTextColor(color);
        });
    }

    private void activateEmergencyMode() {
        try {
            Uri alert = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (alert == null) alert = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE);
            mediaPlayer = new MediaPlayer();
            mediaPlayer.setDataSource(this, alert);
            mediaPlayer.setAudioStreamType(AudioManager.STREAM_ALARM);
            mediaPlayer.setLooping(true);
            mediaPlayer.prepare();
            mediaPlayer.start();
        } catch (Exception e) {}

        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator != null) {
            long[] pattern = {0, 500, 200};
            vibrator.vibrate(pattern, 0);
        }

        setupFlashlight();
        startFlashlightBlink();
    }

    private void setupFlashlight() {
        cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        try {
            if (cameraManager != null && cameraManager.getCameraIdList().length > 0) {
                cameraId = cameraManager.getCameraIdList()[0];
            }
        } catch (CameraAccessException e) {}
    }

    private void startFlashlightBlink() {
        if (cameraId == null) return;
        flashHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (!isAlertActive) return;
                try {
                    isFlashOn = !isFlashOn;
                    cameraManager.setTorchMode(cameraId, isFlashOn);
                } catch (Exception e) {}
                flashHandler.postDelayed(this, 500);
            }
        }, 500);
    }

    private void logEmergencyToFirebase() {
        Bundle bundle = new Bundle();
        bundle.putString("severity", severity);
        bundle.putLong("timestamp", System.currentTimeMillis());
        mFirebaseAnalytics.logEvent("emergency_sos_triggered", bundle);
    }

    private void saveToHistory() {
        String currentTime = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        dbHelper.insertData(currentTime, "SOS Activated", severity);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopEverything();
    }
}