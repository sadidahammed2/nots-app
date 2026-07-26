package com.sadidnote.notes;

import static com.sadidnote.notes.NotesActivity.showRewardedAdAndOpenVault;

import android.Manifest;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.Camera;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.switchmaterial.SwitchMaterial;

public class MainActivity extends AppCompatActivity {

    private MaterialButton videoBtn, frontVideoBtn, viewVideosBtn, saveSosBtn, friendSosBtn;
    private EditText sosNumber, sosEmail;
    private SwitchMaterial sosToggle;
    private TextView statusLabel;
    private ImageView statusIcon;
    private DatabaseHelper db;
    private int volumeClickCount = 0;
    private long lastVolumeClickTime = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        db = new DatabaseHelper(this);
        videoBtn = findViewById(R.id.video);
        frontVideoBtn = findViewById(R.id.frontVideo);
        viewVideosBtn = findViewById(R.id.viewVideos);
        saveSosBtn = findViewById(R.id.saveSosBtn);
        friendSosBtn = findViewById(R.id.btnFriendSos);
        sosNumber = findViewById(R.id.sosNumber);
        sosEmail = findViewById(R.id.sosEmail);
        sosToggle = findViewById(R.id.sosToggle);
        statusLabel = findViewById(R.id.recordingStatusLabel);
        statusIcon = findViewById(R.id.statusIcon);

        if (db.isSOSEnabled()) startSOSService();

        String[] sosData = db.getSOS();
        if (sosData != null) {
            sosNumber.setText(sosData[0]);
            sosEmail.setText(sosData[1]);
        }
        sosToggle.setChecked(db.isSOSEnabled());

        saveSosBtn.setOnClickListener(v -> {
            String phone = sosNumber.getText().toString();
            String email = sosEmail.getText().toString();
            if (!phone.isEmpty() && !email.isEmpty()) {
                db.saveSOS(phone, email, sosToggle.isChecked());
                if (sosToggle.isChecked()) startSOSService();
                else stopService(new Intent(this, SOSService.class));
                Toast.makeText(this, "SOS Settings Saved!", Toast.LENGTH_SHORT).show();
            }
        });

        if (friendSosBtn != null) {
            friendSosBtn.setOnClickListener(v -> triggerSOS());
        }

        videoBtn.setOnClickListener(v -> {
            if (isServiceRunning(BackgroundVideoService.class)) stopRecording();
            else startRecording(Camera.CameraInfo.CAMERA_FACING_BACK);
        });

        frontVideoBtn.setOnClickListener(v -> {
            if (isServiceRunning(BackgroundVideoService.class)) stopRecording();
            else startRecording(Camera.CameraInfo.CAMERA_FACING_FRONT);
        });

        viewVideosBtn.setOnClickListener(v -> showRewardedAdAndOpenVault(MainActivity.this));

        checkPermissions();
        updateButtonStates();
    }

    public static void openVault(Context context) {
        if (context != null) {
            Intent intent = new Intent(context, VideoListActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
        }
    }

    private void startSOSService() {
        ContextCompat.startForegroundService(this, new Intent(this, SOSService.class));
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && db.isSOSEnabled()) {
            long now = System.currentTimeMillis();
            if (now - lastVolumeClickTime < 1500) volumeClickCount++;
            else volumeClickCount = 1;
            lastVolumeClickTime = now;
            if (volumeClickCount >= 2) { triggerSOS(); volumeClickCount = 0; }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    private void triggerSOS() {
        String[] sosData = db.getSOS();
        if (sosData == null) return;
        GoogleSignInAccount acct = GoogleSignIn.getLastSignedInAccount(this);
        if (acct == null) {
            Toast.makeText(this, "Please Login to Google in Vault first!", Toast.LENGTH_LONG).show();
            return;
        }

        LocationManager lm = (LocationManager) getSystemService(Context.LOCATION_SERVICE);
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            Location loc = lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER);
            if (loc == null) loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            String url = (loc != null) ? "https://www.google.com/maps?q=" + loc.getLatitude() + "," + loc.getLongitude() : "Unknown";

            EmailSender.sendGmail(this, sosData[1], "EMERGENCY SOS", "I am in danger! My location: " + url);
            Toast.makeText(this, "Emergency Alert Sent!", Toast.LENGTH_SHORT).show();

            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
                    startActivity(new Intent(Intent.ACTION_CALL, Uri.parse("tel:" + sosData[0])));
                }
            }, 2500);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateButtonStates();
    }

    private void updateButtonStates() {
        boolean running = isServiceRunning(BackgroundVideoService.class);
        videoBtn.setText(running ? "Stop Secure Capture" : "Initiate Back Capture");
        frontVideoBtn.setEnabled(!running);
        statusLabel.setText(running ? "Capture in Progress..." : "System Ready");
        statusLabel.setTextColor(running ? 0xFFEF4444 : 0xFFF8FAFC);
        statusIcon.setColorFilter(running ? 0xFFEF4444 : 0xFF3B82F6);
    }

    private boolean isServiceRunning(Class<?> sc) {
        ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) {
            for (ActivityManager.RunningServiceInfo s : am.getRunningServices(Integer.MAX_VALUE)) {
                if (sc.getName().equals(s.service.getClassName())) return true;
            }
        }
        return false;
    }

    private void startRecording(int id) {
        Intent si = new Intent(this, BackgroundVideoService.class);
        si.putExtra("CAMERA_ID", id);
        ContextCompat.startForegroundService(this, si);
        updateButtonStates();
    }

    private void stopRecording() {
        stopService(new Intent(this, BackgroundVideoService.class));
        updateButtonStates();
    }

    private void checkPermissions() {
        String[] ps = {Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.CALL_PHONE, Manifest.permission.POST_NOTIFICATIONS};
        ActivityCompat.requestPermissions(this, ps, 100);
    }
}
