package com.example.smartguardian;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.telephony.SmsManager;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class LiveTrackingService extends Service {
    private static final String CHANNEL_ID = "LiveTrackingChannel";
    private static final int NOTIFICATION_ID = 202;
    private static final long TRACKING_DURATION = 20 * 60 * 1000; // 20 minutes
    private static final long UPDATE_INTERVAL = 3 * 60 * 1000; // 3 minutes

    private FusedLocationProviderClient fusedLocationClient;
    private DatabaseReference mDatabase;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long startTime;
    private final List<String> familyContacts = new ArrayList<>();
    private String emergencyType = "SOS";

    private final Runnable trackingRunnable = new Runnable() {
        @Override
        public void run() {
            if (System.currentTimeMillis() - startTime < TRACKING_DURATION) {
                updateLocationAndNotify();
                handler.postDelayed(this, UPDATE_INTERVAL);
            } else {
                stopSelf();
            }
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        mDatabase = FirebaseDatabase.getInstance().getReference("LiveTracking");
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null) {
            emergencyType = intent.getStringExtra("EMERGENCY_TYPE");
            if (emergencyType == null) emergencyType = "SOS";
        }

        loadContacts();
        startTime = System.currentTimeMillis();
        startForeground(NOTIFICATION_ID, getNotification("Starting live tracking..."));
        
        handler.post(trackingRunnable);

        return START_NOT_STICKY;
    }

    private void loadContacts() {
        familyContacts.clear();
        SharedPreferences userPrefs = getSharedPreferences("UserPrefs", MODE_PRIVATE);
        String countryCode = userPrefs.getString("countryCode", "+91");
        
        // Use standard logic to avoid double country codes
        addContactToList(userPrefs.getString("parentPhone", ""), countryCode);
        addContactToList(userPrefs.getString("altPhone", ""), countryCode);

        SharedPreferences emergencyPrefs = getSharedPreferences("EmergencyPrefs", MODE_PRIVATE);
        addContactToList(emergencyPrefs.getString("EmergencyPhone", ""), countryCode);
    }

    private void addContactToList(String phone, String code) {
        if (phone == null || phone.isEmpty()) return;
        String formatted = phone.startsWith("+") ? phone : code + phone;
        if (!familyContacts.contains(formatted)) {
            familyContacts.add(formatted);
        }
    }

    private void updateLocationAndNotify() {
        try {
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
                .addOnSuccessListener(location -> {
                    if (location != null) {
                        String mapsLink = "https://www.google.com/maps/search/?api=1&query=" + 
                                          location.getLatitude() + "," + location.getLongitude();
                        
                        // Update Firebase
                        Map<String, Object> update = new HashMap<>();
                        update.put("lat", location.getLatitude());
                        update.put("lng", location.getLongitude());
                        update.put("timestamp", System.currentTimeMillis());
                        update.put("type", emergencyType);
                        mDatabase.child(getUserId()).setValue(update);

                        // Update Notification
                        updateNotification("Live Tracking: " + mapsLink);

                        // Send periodic SMS
                        sendUpdateSMS(mapsLink);
                    } else {
                        // Try last known if current location fails
                        fusedLocationClient.getLastLocation().addOnSuccessListener(loc -> {
                            if (loc != null) {
                                String mapsLink = "https://www.google.com/maps/search/?api=1&query=" + 
                                                  loc.getLatitude() + "," + loc.getLongitude();
                                sendUpdateSMS(mapsLink);
                            }
                        });
                    }
                });
        } catch (SecurityException e) {
            Log.e("LiveTracking", "Permission missing", e);
        }
    }

    private void sendUpdateSMS(String mapsLink) {
        if (familyContacts.isEmpty()) return;

        String message = "[LIVE TRACKING - " + emergencyType + "]\nI am here: " + mapsLink;
        
        SmsManager sms;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            sms = getSystemService(SmsManager.class);
        } else {
            sms = SmsManager.getDefault();
        }

        for (String contact : familyContacts) {
            try {
                ArrayList<String> parts = sms.divideMessage(message);
                sms.sendMultipartTextMessage(contact, null, parts, null, null);
                Log.d("LiveTracking", "SMS sent to " + contact);
            } catch (Exception e) {
                Log.e("LiveTracking", "SMS failed to " + contact, e);
            }
        }
    }

    private String getUserId() {
        return getSharedPreferences("UserPrefs", MODE_PRIVATE)
                .getString("userName", "User")
                .replaceAll("[^a-zA-Z0-9]", "");
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel serviceChannel = new NotificationChannel(
                    CHANNEL_ID,
                    "Live Tracking Service",
                    NotificationManager.IMPORTANCE_LOW
            );
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager != null) {
                manager.createNotificationChannel(serviceChannel);
            }
        }
    }

    private Notification getNotification(String content) {
        Intent notificationIntent = new Intent(this, MainActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(this, 0, notificationIntent,
                PendingIntent.FLAG_IMMUTABLE);

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Smart Guardian Live Tracking")
                .setContentText(content)
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
    }

    private void updateNotification(String content) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, getNotification(content));
        }
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(trackingRunnable);
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}