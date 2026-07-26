package com.sadidnote.notes;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Vibrator;
import android.os.VibrationEffect;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.ActivityCompat;
import androidx.core.app.NotificationCompat;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class SOSService extends Service {
    private static final String CHANNEL_ID = "SOSServiceChannel";
    private int screenToggleCount = 0;
    private long lastToggleTime = 0;
    private LocationManager locationManager;
    private String trackingId;
    private boolean isEmailSent = false;
    private DatabaseReference dbRef;

    private final BroadcastReceiver screenReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            DatabaseHelper db = new DatabaseHelper(context);
            if (!db.isSOSEnabled()) return;

            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction()) || Intent.ACTION_SCREEN_ON.equals(intent.getAction())) {
                long currentTime = System.currentTimeMillis();
                if (currentTime - lastToggleTime < 1500) screenToggleCount++;
                else screenToggleCount = 1;
                lastToggleTime = currentTime;

                if (screenToggleCount >= 3) { // ৩ বার প্রেস করলে ট্রিগার হবে (নিরাপদ)
                    vibrate();
                    startSOSSequence();
                    screenToggleCount = 0;
                }
            }
        }
    };

    private void vibrate() {
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (v != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(500, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(500);
            }
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        locationManager = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        dbRef = FirebaseDatabase.getInstance().getReference("LiveTracking");
        
        showForegroundNotification();
        
        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(screenReceiver, filter);
        }
    }

    private void showForegroundNotification() {
        createNotificationChannel();
        Intent intent = new Intent(this, MainActivity.class);
        PendingIntent pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE);

        Notification notification = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("SOS Protection Active")
                .setContentText("System is monitoring for emergency signals")
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setOngoing(true)
                .build();
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(2, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(2, notification);
        }
    }

    private void startSOSSequence() {
        DatabaseHelper db = new DatabaseHelper(this);
        String[] sosData = db.getSOS();
        if (sosData == null) return;

        trackingId = UUID.randomUUID().toString().substring(0, 8);
        isEmailSent = false;
        startLiveTracking(sosData);
    }

    private void startLiveTracking(String[] sosData) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;

        LocationListener listener = new LocationListener() {
            @Override
            public void onLocationChanged(@NonNull Location loc) {
                if (trackingId == null) return;

                Map<String, Object> updates = new HashMap<>();
                updates.put("lat", loc.getLatitude());
                updates.put("lng", loc.getLongitude());
                updates.put("time", System.currentTimeMillis());
                dbRef.child(trackingId).setValue(updates);

                if (!isEmailSent) {
                    sendSOSAlert(sosData, loc.getLatitude(), loc.getLongitude());
                    isEmailSent = true;
                }
            }
            @Override public void onProviderEnabled(@NonNull String provider) {}
            @Override public void onProviderDisabled(@NonNull String provider) {}
        };

        // GPS এবং Network উভয় মাধ্যমেই লোকেশন খোঁজা হবে
        if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            locationManager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 10000, 10, listener);
        }
        if (locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
            locationManager.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10000, 10, listener);
        }
    }

    private void sendSOSAlert(String[] sosData, double lat, double lng) {
        String mapsUrl = "https://www.google.com/maps?q=" + lat + "," + lng;
        String body = "EMERGENCY! I need help. My current location: " + mapsUrl + 
                      "\nTracking ID: " + trackingId;

        GoogleSignInAccount account = GoogleSignIn.getLastSignedInAccount(this);
        if (account != null) {
            EmailSender.sendGmail(this, sosData[1], "URGENT SOS - Emergency Alert", body);
        }

        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                Intent call = new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + sosData[0]));
                call.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(call);
            } catch (Exception ignored) {}
        }, 3000);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override
    public void onDestroy() {
        try { unregisterReceiver(screenReceiver); } catch (Exception ignored) {}
        super.onDestroy();
    }

    @Nullable @Override
    public IBinder onBind(Intent intent) { return null; }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Safety", NotificationManager.IMPORTANCE_HIGH);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.createNotificationChannel(ch);
        }
    }
}
