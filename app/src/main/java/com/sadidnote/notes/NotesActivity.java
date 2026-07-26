package com.sadidnote.notes;

import static com.sadidnote.notes.MainActivity.openVault;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.work.Constraints;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;

import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.FullScreenContentCallback;
import com.google.android.gms.ads.MobileAds;
import com.google.android.gms.ads.rewarded.RewardedAd;
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback;
import com.google.android.material.navigation.NavigationView;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.util.List;

public class NotesActivity extends AppCompatActivity {

    private EditText noteTitle, noteBody, searchNote;
    private Button saveNote;
    private RecyclerView notesRecyclerView;
    private NotesAdapter adapter;
    private List<Object> noteAndAdList = new ArrayList<>();
    private DatabaseHelper db;
    private Note editingNote = null;
    private String savedPin = null;
    private DrawerLayout drawerLayout;
    private ImageView toolbarMenuIcon;
    private FirebaseAuth mAuth;
    private FrameLayout adContainerView;
    private AdView mAdView;

    private LinearLayout passwordSetupLayout;
    private EditText pin1, pin2, pin3, pin4;

    public static int adClickCount = 0;
    public static RewardedAd mRewardedAd;

    private static final String PREFS_NAME = "SecurePrefs";
    private static final String KEY_PIN = "master_pin";

    public static void showRewardedAdAndOpenVault(Context v) {
        if (adClickCount >= 2) { adClickCount = 0; openVault(v); return; }
        if (mRewardedAd != null) {
            mRewardedAd.setFullScreenContentCallback(new FullScreenContentCallback() {
                @Override public void onAdDismissedFullScreenContent() { mRewardedAd = null; loadRewardedAd(v); new Handler(Looper.getMainLooper()).postDelayed(() -> showRewardedAdAndOpenVault(v), 800); }
                @Override public void onAdFailedToShowFullScreenContent(@NonNull com.google.android.gms.ads.AdError adError) { mRewardedAd = null; loadRewardedAd(v); adClickCount = 0; openVault(v); }
            });
            if (v instanceof Activity) mRewardedAd.show((Activity) v, rewardItem -> adClickCount++);
            else openVault(v);
        } else { adClickCount = 0; loadRewardedAd(v); openVault(v); }
    }

    public static void loadRewardedAd(Context a) {
        if (AdConfig.rewardId == null || AdConfig.rewardId.isEmpty()) return;
        RewardedAd.load(a, AdConfig.rewardId, new AdRequest.Builder().build(), new RewardedAdLoadCallback() {
            @Override public void onAdFailedToLoad(@NonNull com.google.android.gms.ads.LoadAdError loadAdError) { mRewardedAd = null; }
            @Override public void onAdLoaded(@NonNull RewardedAd rewardedAd) { mRewardedAd = rewardedAd; }
        });
    }

    private final BroadcastReceiver syncReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { if ("ACTION_SYNC_COMPLETE".equals(intent.getAction())) { refreshNotes(); } }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_notes);

        MobileAds.initialize(this, status -> AdConfig.fetchAdConfig(this, () -> { loadRewardedAd(this); loadBanner(); refreshNotes(); }));

        mAuth = FirebaseAuth.getInstance();
        db = new DatabaseHelper(this);

        noteTitle = findViewById(R.id.noteTitle);
        noteBody = findViewById(R.id.noteBody);
        saveNote = findViewById(R.id.saveNote);
        notesRecyclerView = findViewById(R.id.notesRecyclerView);
        searchNote = findViewById(R.id.searchNote);
        drawerLayout = findViewById(R.id.drawer_layout);
        toolbarMenuIcon = findViewById(R.id.toolbar_menu_icon);
        adContainerView = findViewById(R.id.adViewContainer);

        passwordSetupLayout = findViewById(R.id.passwordSetupLayout);
        pin1 = findViewById(R.id.pin1);
        pin2 = findViewById(R.id.pin2);
        pin3 = findViewById(R.id.pin3);
        pin4 = findViewById(R.id.pin4);

        // --- নতুন যুক্ত করা অংশ: অটোমেটিক ফোকাস শিফট করার লজিক ---
        setupPinFocusLogic();

        NavigationView navigationView = findViewById(R.id.nav_view);
        toolbarMenuIcon.setOnClickListener(v -> drawerLayout.openDrawer(GravityCompat.START));
        navigationView.setNavigationItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_all_notes) refreshNotes();
            else if (id == R.id.nav_google_signin) startActivity(new Intent(this, LoginActivity.class));
            else if (id == R.id.nav_logout) logout();
            else if (id == R.id.nav_exit) finish();
            drawerLayout.closeDrawer(GravityCompat.START);
            return true;
        });

        adapter = new NotesAdapter(noteAndAdList);
        notesRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        notesRecyclerView.setAdapter(adapter);

        searchNote.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { filterNotes(s.toString()); }
            @Override public void afterTextChanged(Editable s) {}
        });

        noteTitle.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                String input = s.toString();
                if (savedPin != null && !savedPin.isEmpty() && input.equals(savedPin)) {
                    noteTitle.removeTextChangedListener(this); noteTitle.setText(""); noteTitle.addTextChangedListener(this);
                    startActivity(new Intent(NotesActivity.this, MainActivity.class));
                }
            }
        });

        saveNote.setOnClickListener(v -> {
            if (savedPin == null || savedPin.isEmpty()) {
                String p1 = pin1.getText().toString();
                String p2 = pin2.getText().toString();
                String p3 = pin3.getText().toString();
                String p4 = pin4.getText().toString();

                if (p1.isEmpty() || p2.isEmpty() || p3.isEmpty() || p4.isEmpty()) {
                    Toast.makeText(this, "Please enter all 4 digits", Toast.LENGTH_SHORT).show();
                    return;
                }

                String newPin = p1 + p2 + p3 + p4;
                db.setPin(newPin);
                savedPin = newPin;
                getSharedPreferences(PREFS_NAME, MODE_PRIVATE).edit().putString(KEY_PIN, newPin).apply();

                Toast.makeText(this, "Master PIN Set Successfully!", Toast.LENGTH_SHORT).show();
                setupUIMode(true);

            } else {
                String title = noteTitle.getText().toString();
                String body = noteBody.getText().toString();
                if (title.isEmpty() && body.isEmpty()) return;

                if (editingNote != null) {
                    db.updateNote(editingNote.id, title, body);
                    editingNote = null;
                    saveNote.setText("Save Note");
                } else {
                    db.insertNote(title, body);
                    checkBackupPermission();
                }

                noteTitle.setText("");
                noteBody.setText("");
                refreshNotes();
            }
        });

        updateNavHeader();
        loadPin();
    }

    // --- ৪টি বক্সের অটো-শিফট মেথড ---
    private void setupPinFocusLogic() {
        pin1.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (s.length() == 1) pin2.requestFocus();
            }
        });

        pin2.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (s.length() == 1) pin3.requestFocus();
                else if (s.length() == 0) pin1.requestFocus(); // ব্যাকস্পেস চাপলে আগের বক্সে যাবে
            }
        });

        pin3.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (s.length() == 1) pin4.requestFocus();
                else if (s.length() == 0) pin2.requestFocus();
            }
        });

        pin4.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (s.length() == 0) pin3.requestFocus();
            }
        });
    }

    private void setupUIMode(boolean hasPin) {
        if (hasPin) {
            if (passwordSetupLayout != null) passwordSetupLayout.setVisibility(View.GONE);
            if (noteTitle != null) noteTitle.setVisibility(View.VISIBLE);
            if (saveNote != null) saveNote.setText(editingNote != null ? "Update" : "Save Note");
        } else {
            if (passwordSetupLayout != null) passwordSetupLayout.setVisibility(View.VISIBLE);
            if (noteTitle != null) noteTitle.setVisibility(View.GONE);
            if (saveNote != null) saveNote.setText("Confirm Password");
        }
    }

    private void loadPin() {
        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        savedPin = prefs.getString(KEY_PIN, null);

        if (savedPin == null) {
            savedPin = db.getPin();
            if (savedPin != null) {
                prefs.edit().putString(KEY_PIN, savedPin).apply();
            }
        }
        // যদি কেউ ক্লিয়ার ডেটা করে দেয়, তবে SharedPreferences ও Database মুছে যাবে।
        // তখন savedPin null হবে এবং setupUIMode(false) কল হয়ে অটোমেটিক্যালি আপনার ওই ৪টা বক্সের ডিজাইন চলে আসবে।
        setupUIMode(savedPin != null && !savedPin.isEmpty());
    }

    private void checkBackupPermission() {
        SharedPreferences prefs = getSharedPreferences("SyncPrefs", MODE_PRIVATE);
        if (!prefs.contains("backup_enabled")) {
            new AlertDialog.Builder(this).setTitle("Cloud Backup").setMessage("Back up your notes safely to Google Drive?")
                    .setPositiveButton("Yes", (d, w) -> { prefs.edit().putBoolean("backup_enabled", true).apply(); scheduleBackup(); })
                    .setNegativeButton("No", (d, w) -> prefs.edit().putBoolean("backup_enabled", false).apply()).show();
        } else if (prefs.getBoolean("backup_enabled", false)) { scheduleBackup(); }
    }

    private void loadBanner() {
        if (AdConfig.bannerId == null || AdConfig.bannerId.isEmpty()) return;
        mAdView = new AdView(this); mAdView.setAdUnitId(AdConfig.bannerId);
        adContainerView.removeAllViews(); adContainerView.addView(mAdView);
        mAdView.setAdSize(getAdSize()); mAdView.loadAd(new AdRequest.Builder().build());
    }

    private AdSize getAdSize() {
        Display display = getWindowManager().getDefaultDisplay();
        DisplayMetrics outMetrics = new DisplayMetrics(); display.getMetrics(outMetrics);
        return AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this, (int) (outMetrics.widthPixels / outMetrics.density));
    }

    private void logout() {
        mAuth.signOut();
        com.google.android.gms.auth.api.signin.GoogleSignIn.getClient(this, new com.google.android.gms.auth.api.signin.GoogleSignInOptions.Builder(com.google.android.gms.auth.api.signin.GoogleSignInOptions.DEFAULT_SIGN_IN).build()).signOut()
                .addOnCompleteListener(task -> { Toast.makeText(this, "Logged out", Toast.LENGTH_SHORT).show(); getSharedPreferences("SyncPrefs", MODE_PRIVATE).edit().clear().apply(); updateNavHeader(); refreshNotes(); });
    }

    private void updateNavHeader() {
        NavigationView navigationView = findViewById(R.id.nav_view); View headerView = navigationView.getHeaderView(0);
        TextView userName = headerView.findViewById(R.id.nav_user_name); TextView userEmail = headerView.findViewById(R.id.nav_user_email);
        FirebaseUser user = mAuth.getCurrentUser();
        if (user != null) { userName.setText(user.getDisplayName()); userEmail.setText(user.getEmail()); navigationView.getMenu().findItem(R.id.nav_google_signin).setVisible(false); navigationView.getMenu().findItem(R.id.nav_logout).setVisible(true); }
        else { userName.setText("Notes App"); userEmail.setText("Backup and Security"); navigationView.getMenu().findItem(R.id.nav_google_signin).setVisible(true); navigationView.getMenu().findItem(R.id.nav_logout).setVisible(false); }
    }

    private void scheduleBackup() {
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(UploadWorker.class).setConstraints(new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build();
        WorkManager.getInstance(this).enqueue(request);
    }

    private void filterNotes(String text) {
        List<Note> allNotes = db.getAllNotes(); noteAndAdList.clear(); int count = 0;
        for (Note note : allNotes) {
            if (note.title.toLowerCase().contains(text.toLowerCase()) || note.body.toLowerCase().contains(text.toLowerCase())) {
                noteAndAdList.add(note); count++;
                if (count % 4 == 0) noteAndAdList.add(new AdPlaceholder());
            }
        }
        adapter.notifyDataSetChanged();
    }

    public void refreshNotes() {
        List<Note> allNotes = db.getAllNotes(); noteAndAdList.clear();
        for (int i = 0; i < allNotes.size(); i++) {
            noteAndAdList.add(allNotes.get(i));
            if ((i + 1) % 4 == 0) noteAndAdList.add(new AdPlaceholder());
        }
        adapter.notifyDataSetChanged();
    }

    @Override protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) registerReceiver(syncReceiver, new IntentFilter("ACTION_SYNC_COMPLETE"), Context.RECEIVER_EXPORTED);
        loadPin();
        refreshNotes();
        updateNavHeader();
    }

    @Override protected void onPause() { super.onPause(); unregisterReceiver(syncReceiver); }

    public static class Note { int id; String title, body; Note(int id, String title, String body) { this.id = id; this.title = title; this.body = body; } }
    public static class AdPlaceholder {}

    private class NotesAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<Object> items; private static final int TYPE_NOTE = 0, TYPE_AD = 1;
        NotesAdapter(List<Object> items) { this.items = items; }
        @Override public int getItemViewType(int position) { return (items.get(position) instanceof Note) ? TYPE_NOTE : TYPE_AD; }
        @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup p, int t) {
            if (t == TYPE_NOTE) return new NoteViewHolder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_note, p, false));
            else return new AdViewHolder(LayoutInflater.from(p.getContext()).inflate(R.layout.item_banner_ad, p, false));
        }
        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder h, int p) {
            if (h instanceof NoteViewHolder) {
                Note n = (Note) items.get(p); NoteViewHolder holder = (NoteViewHolder) h;
                holder.t.setText(n.title); holder.b.setText(n.body);
                holder.deleteBtn.setOnClickListener(v -> { db.deleteNote(n.id); refreshNotes(); });
                holder.itemView.setOnClickListener(v -> {
                    editingNote = n;
                    noteTitle.setText(n.title);
                    noteBody.setText(n.body);
                    setupUIMode(true);
                });
            } else if (h instanceof AdViewHolder) { loadBannerAdInList((AdViewHolder) h); }
        }
        private void loadBannerAdInList(AdViewHolder holder) {
            if (AdConfig.bannerId == null || AdConfig.bannerId.isEmpty()) return;
            AdView adView = new AdView(NotesActivity.this); adView.setAdUnitId(AdConfig.bannerId); adView.setAdSize(getAdSize());
            holder.adContainer.removeAllViews(); holder.adContainer.addView(adView); adView.loadAd(new AdRequest.Builder().build());
        }
        @Override public int getItemCount() { return items.size(); }
        class NoteViewHolder extends RecyclerView.ViewHolder { TextView t, b; ImageView deleteBtn; NoteViewHolder(View v) { super(v); t = v.findViewById(R.id.itemTitle); b = v.findViewById(R.id.itemBody); deleteBtn = v.findViewById(R.id.deleteNoteIcon); } }
        class AdViewHolder extends RecyclerView.ViewHolder { FrameLayout adContainer; AdViewHolder(View v) { super(v); adContainer = v.findViewById(R.id.banner_container); } }
    }
}