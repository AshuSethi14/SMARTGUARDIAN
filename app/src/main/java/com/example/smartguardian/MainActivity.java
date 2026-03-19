package com.example.smartguardian;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Handler;
import android.os.Looper;
import android.telephony.PhoneStateListener;
import android.telephony.SmsManager;
import android.telephony.TelephonyCallback;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.material.button.MaterialButton;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity implements SensorEventListener {

    private static final String TAG = "SmartGuardian_Main";
    private SensorManager sensorManager;
    private Sensor accelerometer;
    private boolean isMonitoring = false;
    private boolean isFallDetected = false;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private TextView tvStatus, tvUserName;
    private View viewStatusDot;
    private MaterialButton btnManualSOS;

    private float fallThreshold = 25.0f; 
    private long inactivityDelay = 10000; 
    private static final float MOVEMENT_THRESHOLD = 2.0f;
    private static final int PERMISSION_REQUEST_CODE = 100;
    private static final float SEVERE_FALL_THRESHOLD = 45.0f;
    private static final float SHAKE_THRESHOLD = 15.0f;

    private long lastShakeTime;
    private String userType, gender;
    private boolean isShakeEnabled = true;
    private boolean isVolumeSOSEnabled = true;
    private final List<String> familyContacts = new ArrayList<>();
    private FusedLocationProviderClient fusedLocationClient;
    private DatabaseReference mDatabase;
    private DatabaseHelper localDb;
    private CountDownTimer sosTimer;
    private boolean isTimerRunning = false;

    private final List<String> emergencyNumbers = new ArrayList<>();
    private int currentCallIndex = 0;
    private boolean isEscalationInProgress = false;
    private boolean isCallCurrentlyActive = false;
    private boolean waitingForEmergencyReturn = false;

    private long lastVolumeUpTime = 0;
    private long lastVolumeDownTime = 0;
    private static final long KEY_COMBINATION_WINDOW = 500;

    private Ringtone currentRingtone;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }

        setContentView(R.layout.activity_main);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);

        loadUserData();
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        mDatabase = FirebaseDatabase.getInstance().getReference("EmergencyEvents");
        localDb = new DatabaseHelper(this);

        tvUserName = findViewById(R.id.tvUserName);
        tvStatus = findViewById(R.id.tvStatus);
        viewStatusDot = findViewById(R.id.viewStatusDot);
        btnManualSOS = findViewById(R.id.btnManualSOS);

        // Load saved monitoring state
        isMonitoring = getSharedPreferences("AppPrefs", MODE_PRIVATE).getBoolean("isMonitoring", false);
        updateMonitoringUI();
        
        // Ensure service is running if monitoring was active
        if (isMonitoring) {
            startHealthService();
        }

        updateProfileUI();
        handler.postDelayed(this::initSensors, 1500);

        requestPermissions();
        setupCallStateListener();

        btnManualSOS.setOnClickListener(v -> triggerSOS("Manual SOS"));
        findViewById(R.id.cardMonitoring).setOnClickListener(v -> toggleMonitoring());
        // Corrected: Always go to SafetyTimerActivity
        findViewById(R.id.cardTimer).setOnClickListener(v -> startActivity(new Intent(this, SafetyTimerActivity.class)));
        findViewById(R.id.cardHistory).setOnClickListener(v -> startActivity(new Intent(this, EmergencyHistoryActivity.class)));
        findViewById(R.id.cardHealth).setOnClickListener(v -> startActivity(new Intent(this, HealthRiskActivity.class)));

        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent != null && intent.getBooleanExtra("TRIGGER_SOS", false)) {
            String type = intent.getStringExtra("SOS_TYPE");
            if (type == null) type = "Background Trigger";
            triggerSOS(type);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadUserData();
        
        // Safety net: If we were waiting for a return from call/dialer and call never reached OFFHOOK
        if (isEscalationInProgress && waitingForEmergencyReturn && !isCallCurrentlyActive) {
            waitingForEmergencyReturn = false;
            Log.d(TAG, "Proceeding to next step in escalation sequence from onResume.");
            currentCallIndex++;
            handler.postDelayed(this::makeNextEmergencyCall, 2000);
        }

        // Re-register listener in onResume for UI-level shake detection
        if (sensorManager != null && accelerometer != null) {
            sensorManager.unregisterListener(this);
            sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Unregister activity listener to avoid duplicates. Background detection handled by Service.
        if (sensorManager != null) {
            sensorManager.unregisterListener(this);
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_settings) {
            startActivity(new Intent(MainActivity.this, SettingsActivity.class));
            return true;
        } else if (id == R.id.action_profile) {
            startActivity(new Intent(MainActivity.this, ProfileActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (!isVolumeSOSEnabled) return super.onKeyDown(keyCode, event);
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            lastVolumeUpTime = System.currentTimeMillis();
            if (checkVolumeKeyCombination()) return true;
        } else if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            lastVolumeDownTime = System.currentTimeMillis();
            if (checkVolumeKeyCombination()) return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private boolean checkVolumeKeyCombination() {
        if (Math.abs(lastVolumeUpTime - lastVolumeDownTime) < KEY_COMBINATION_WINDOW) {
            lastVolumeUpTime = 0; lastVolumeDownTime = 0;
            triggerSOS("Volume Button SOS");
            return true;
        }
        return false;
    }

    private void initSensors() {
        sensorManager = (SensorManager) getSystemService(Context.SENSOR_SERVICE);
        if (sensorManager != null) {
            accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
            if (accelerometer != null) {
                sensorManager.registerListener(this, accelerometer, SensorManager.SENSOR_DELAY_NORMAL);
            }
        }
    }

    private void loadUserData() {
        SharedPreferences userPrefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
        userType = userPrefs.getString("profileType", "GENERAL");
        gender = userPrefs.getString("gender", "NOT_SPECIFIED");
        
        SharedPreferences safetyPrefs = getSharedPreferences("SafetySettings", MODE_PRIVATE);
        isShakeEnabled = safetyPrefs.getBoolean("shakeSOS", true);
        isVolumeSOSEnabled = safetyPrefs.getBoolean("volumeSOS", true);

        familyContacts.clear();
        String countryCode = userPrefs.getString("countryCode", "+91");
        String pPhone = userPrefs.getString("parentPhone", "");
        String aPhone = userPrefs.getString("altPhone", "");
        
        addContactToList(pPhone, countryCode);
        addContactToList(aPhone, countryCode);

        if ("SENIOR".equalsIgnoreCase(userType)) {
            fallThreshold = 30.0f; inactivityDelay = 8000;
        } else {
            fallThreshold = 25.0f; inactivityDelay = 10000;
        }
    }

    private void addContactToList(String phone, String code) {
        if (phone == null || phone.isEmpty()) return;
        if (phone.startsWith("+")) familyContacts.add(phone);
        else familyContacts.add(code + phone);
    }

    private void triggerSOS(String type) {
        if (type.equals("Silent SOS") || type.contains("Background") || type.contains("No Activity") || type.contains("Volume") || type.contains("Fall")) {
            executeEmergencyActions(type);
        } else {
            if (isTimerRunning) return;
            startUniversalSOS(type);
        }
    }

    private void startEscalation(String type) {
        Log.d(TAG, "Starting escalation for: " + type);
        
        fetchLocationAndSendSMS(type);
        saveEmergencyToLocalHistory(type);
        startLiveTracking(type);

        if (isEscalationInProgress) return;
        isEscalationInProgress = true;
        currentCallIndex = 0;
        emergencyNumbers.clear();

        // Critical Priority: Ambulance (108) comes FIRST for Severe Falls/ESS Spikes
        if (type.contains("Severe Fall") || type.contains("ESS Spike") || type.contains("Sudden Fall")) {
            Log.d(TAG, "Prioritizing Ambulance due to Severe Fall.");
            emergencyNumbers.add("108");
        }

        // Add family contacts
        for (String contact : familyContacts) {
            if (!emergencyNumbers.contains(contact)) {
                emergencyNumbers.add(contact);
            }
        }

        // Add standard professional services
        if ("SENIOR".equalsIgnoreCase(userType)) {
            if (!emergencyNumbers.contains("108")) emergencyNumbers.add("108");
            if (!emergencyNumbers.contains("112")) emergencyNumbers.add("112");
            if (!emergencyNumbers.contains("181")) emergencyNumbers.add("181");
        } else if ("FEMALE".equalsIgnoreCase(userType) || "FEMALE".equalsIgnoreCase(gender)) {
            if (!emergencyNumbers.contains("112")) emergencyNumbers.add("112");
            if (!emergencyNumbers.contains("181")) emergencyNumbers.add("181");
        } else {
            if (!emergencyNumbers.contains("112")) emergencyNumbers.add("112");
        }

        Log.d(TAG, "Emergency call list: " + emergencyNumbers.toString());
        makeNextEmergencyCall();
    }

    private void startLiveTracking(String type) {
        Intent intent = new Intent(this, LiveTrackingService.class);
        intent.putExtra("EMERGENCY_TYPE", type);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent);
        } else {
            startService(intent);
        }
    }

    private void saveEmergencyToLocalHistory(String type) {
        String time = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date());
        localDb.insertData(time, type, "Active");
    }

    private void makeNextEmergencyCall() {
        if (!isEscalationInProgress) return;
        
        if (currentCallIndex < emergencyNumbers.size()) {
            String number = emergencyNumbers.get(currentCallIndex);
            Log.d(TAG, "Initiating call step " + (currentCallIndex + 1) + ": " + number);
            callNumber(number);
        } else {
            isEscalationInProgress = false;
            isCallCurrentlyActive = false;
            waitingForEmergencyReturn = false;
            Log.d(TAG, "Full escalation sequence finished.");
            Toast.makeText(this, "SOS Escalation Complete", Toast.LENGTH_LONG).show();
        }
    }

    private void setupCallStateListener() {
        TelephonyManager tm = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
        if (tm == null) return;

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            registerModernCallListener(tm);
        } else {
            tm.listen(new PhoneStateListener() {
                @Override
                public void onCallStateChanged(int state, String phoneNumber) {
                    handleCallStateChange(state);
                }
            }, PhoneStateListener.LISTEN_CALL_STATE);
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private void registerModernCallListener(TelephonyManager tm) {
        tm.registerTelephonyCallback(getMainExecutor(), new CallStateListenerImpl());
    }

    @RequiresApi(api = Build.VERSION_CODES.S)
    private class CallStateListenerImpl extends TelephonyCallback implements TelephonyCallback.CallStateListener {
        @Override
        public void onCallStateChanged(int state) {
            handleCallStateChange(state);
        }
    }

    private void handleCallStateChange(int state) {
        if (!isEscalationInProgress) return;
        
        if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
            isCallCurrentlyActive = true;
            waitingForEmergencyReturn = false; 
            Log.d(TAG, "Call off-hook (started).");
        } else if (state == TelephonyManager.CALL_STATE_IDLE) {
            if (isCallCurrentlyActive) {
                isCallCurrentlyActive = false;
                waitingForEmergencyReturn = false;
                Log.d(TAG, "Call returned to idle. Moving to next.");
                currentCallIndex++;
                handler.postDelayed(this::makeNextEmergencyCall, 2000);
            }
        }
    }

    private void startUniversalSOS(String type) {
        isTimerRunning = true;
        btnManualSOS.setText("CANCEL SOS");
        btnManualSOS.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, android.R.color.darker_gray)));

        sosTimer = new CountDownTimer(5000, 1000) {
            @Override
            public void onTick(long l) { 
                tvStatus.setText(getString(R.string.sos_triggering_in, (int)(l/1000 + 1)));
            }
            @Override
            public void onFinish() { 
                executeEmergencyActions(type); 
                resetSOSTimer(); 
            }
        }.start();

        btnManualSOS.setOnClickListener(v -> cancelSOS());
    }

    private void cancelSOS() {
        if (sosTimer != null) sosTimer.cancel();
        resetSOSTimer();
        Toast.makeText(this, "SOS Cancelled", Toast.LENGTH_SHORT).show();
    }

    private void executeEmergencyActions(String type) {
        if (!type.equals("Silent SOS") && !type.contains("Silent")) triggerAlarm();
        startEscalation(type);
    }

    private void resetSOSTimer() {
        isTimerRunning = false;
        btnManualSOS.setText("SOS");
        btnManualSOS.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, android.R.color.holo_red_dark)));
        tvStatus.setText(getString(R.string.status_ready));
        btnManualSOS.setOnClickListener(v -> triggerSOS("Manual SOS"));
    }

    private void fetchLocationAndSendSMS(String type) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            sendStructuredSMSToAll("Location permission missing", type);
            return;
        }
        
        fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener(this, location -> {
                if (location != null) {
                    String link = "https://www.google.com/maps/search/?api=1&query=" + location.getLatitude() + "," + location.getLongitude();
                    sendStructuredSMSToAll(link, type);
                    logEmergencyToFirebase(location, type);
                } else {
                    fusedLocationClient.getLastLocation().addOnSuccessListener(loc -> {
                        String link = (loc != null) ? "https://www.google.com/maps/search/?api=1&query=" + loc.getLatitude() + "," + loc.getLongitude() : "Location Unknown";
                        sendStructuredSMSToAll(link, type);
                        logEmergencyToFirebase(loc, type);
                    });
                }
            })
            .addOnFailureListener(this, e -> {
                sendStructuredSMSToAll("Location Error", type);
            });
    }

    private void sendStructuredSMSToAll(String link, String type) {
        loadUserData(); 
        if (familyContacts.isEmpty()) {
            Toast.makeText(this, "No family contact saved!", Toast.LENGTH_LONG).show();
            return;
        }
        
        int battery = getBatteryPercentage();
        String msg = "[SMART GUARDIAN EMERGENCY]\nType: " + type + "\nLoc: " + link + "\nBatt: " + battery + "%\nHelp needed!";
        
        SmsManager sms;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            sms = getSystemService(SmsManager.class);
        } else {
            sms = SmsManager.getDefault();
        }

        for (String c : familyContacts) {
            try {
                sms.sendMultipartTextMessage(c, null, sms.divideMessage(msg), null, null);
            } catch (Exception e) {
                Log.e(TAG, "SMS error", e);
            }
        }
        Toast.makeText(this, "Emergency SMS Sent to Family", Toast.LENGTH_SHORT).show();
    }

    private void callNumber(String num) {
        if (num == null || num.isEmpty()) return;
        
        boolean isEmergency = isEmergencyNumber(num);
        Intent intent = new Intent(isEmergency ? Intent.ACTION_DIAL : Intent.ACTION_CALL);
        intent.setData(Uri.parse("tel:" + num));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        
        // Prepare flags for escalation logic
        waitingForEmergencyReturn = true; 
        isCallCurrentlyActive = false; // Will be set to true in handleCallStateChange (OFFHOOK)

        if (isEmergency) {
            Log.d(TAG, "Opening dialpad for emergency: " + num);
            startActivity(intent);
        } else {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                try {
                    startActivity(intent);
                } catch (Exception e) {
                    Log.e(TAG, "Direct call failed, using dialer", e);
                    Intent dial = new Intent(Intent.ACTION_DIAL);
                    dial.setData(Uri.parse("tel:" + num));
                    dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(dial);
                }
            } else {
                Intent dial = new Intent(Intent.ACTION_DIAL);
                dial.setData(Uri.parse("tel:" + num));
                dial.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(dial);
            }
        }
    }

    private boolean isEmergencyNumber(String num) {
        return "112".equals(num) || "108".equals(num) || "181".equals(num);
    }

    private void logEmergencyToFirebase(Location loc, String type) {
        Map<String, Object> event = new HashMap<>();
        event.put("timestamp", System.currentTimeMillis());
        event.put("type", type);
        event.put("battery", getBatteryPercentage());
        if (loc != null) { event.put("lat", loc.getLatitude()); event.put("lng", loc.getLongitude()); }
        mDatabase.push().setValue(event);
    }

    private int getBatteryPercentage() {
        IntentFilter ifilter = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        Intent status = registerReceiver(null, ifilter);
        return status != null ? status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
    }

    private void triggerAlarm() {
        try {
            Uri notification = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
            if (currentRingtone != null && currentRingtone.isPlaying()) {
                currentRingtone.stop();
            }
            currentRingtone = RingtoneManager.getRingtone(getApplicationContext(), notification);
            if (currentRingtone != null) {
                currentRingtone.play();
                // SOS alarm sound will stop after 7 seconds of working
                handler.postDelayed(() -> {
                    if (currentRingtone != null && currentRingtone.isPlaying()) {
                        currentRingtone.stop();
                    }
                }, 7000);
            }
        } catch (Exception e) { Log.e(TAG, "Alarm failed", e); }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            float x = event.values[0], y = event.values[1], z = event.values[2];
            double magnitude = Math.sqrt(x * x + y * y + z * z);
            
            // Check if shake is enabled in settings
            if (isShakeEnabled) {
                // Formula to detect shake more reliably
                double gForce = magnitude / SensorManager.GRAVITY_EARTH;
                
                if (gForce > 2.5) { // Roughly 2.5g impact
                    long now = System.currentTimeMillis();
                    if (now - lastShakeTime > 2000) { // 2 second debounce
                        lastShakeTime = now;
                        Log.d(TAG, "Shake Detected in Foreground! G-Force: " + gForce);
                        triggerSOS("Shake SOS");
                    }
                }
            }
            
            if (isMonitoring) {
                if ("SENIOR".equalsIgnoreCase(userType) && magnitude > SEVERE_FALL_THRESHOLD) {
                    triggerSOS("Severe Fall"); 
                    return;
                }
                if (!isFallDetected && magnitude > fallThreshold) {
                    isFallDetected = true;
                    handler.postDelayed(() -> { 
                        if (isFallDetected) triggerSOS("Fall Detected"); 
                        isFallDetected = false; 
                    }, inactivityDelay);
                } else if (isFallDetected && Math.abs(magnitude - SensorManager.GRAVITY_EARTH) > MOVEMENT_THRESHOLD) {
                    isFallDetected = false;
                }
            }
        }
    }

    private void toggleMonitoring() {
        isMonitoring = !isMonitoring;
        getSharedPreferences("AppPrefs", MODE_PRIVATE).edit().putBoolean("isMonitoring", isMonitoring).apply();
        updateMonitoringUI();
        
        Toast.makeText(this, "Monitoring " + (isMonitoring ? "Started" : "Stopped"), Toast.LENGTH_SHORT).show();
        
        if (isMonitoring) {
            startHealthService();
        } else {
            stopService(new Intent(this, HealthMonitoringService.class));
        }
    }

    private void startHealthService() {
        Intent serviceIntent = new Intent(this, HealthMonitoringService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent);
        } else {
            startService(serviceIntent);
        }
    }

    private void updateMonitoringUI() {
        String statusText = getString(R.string.status_prefix) + (isMonitoring ? getString(R.string.on) : getString(R.string.off));
        tvStatus.setText(statusText);
        viewStatusDot.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(this, isMonitoring ? R.color.status_active : R.color.status_inactive)));
    }

    private void requestPermissions() {
        List<String> permissions = new ArrayList<>();
        permissions.add(Manifest.permission.SEND_SMS);
        permissions.add(Manifest.permission.CALL_PHONE);
        permissions.add(Manifest.permission.READ_PHONE_STATE);
        permissions.add(Manifest.permission.ACCESS_FINE_LOCATION);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permissions.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        ActivityCompat.requestPermissions(this, permissions.toArray(new String[0]), PERMISSION_REQUEST_CODE);
    }

    private void updateProfileUI() {
        String name = getSharedPreferences("UserPrefs", MODE_PRIVATE).getString("userName", "User");
        tvUserName.setText(getString(R.string.hello_user, name));
    }

    @Override public void onAccuracyChanged(Sensor sensor, int i) {}
}