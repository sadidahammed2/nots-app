package com.sadidnote.notes;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.gms.ads.AdLoader;
import com.google.android.gms.ads.AdRequest;
import com.google.android.gms.ads.AdSize;
import com.google.android.gms.ads.AdView;
import com.google.android.gms.ads.nativead.NativeAd;
import com.google.android.gms.ads.nativead.NativeAdView;
import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.api.client.extensions.android.http.AndroidHttp;
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential;
import com.google.api.client.googleapis.media.MediaHttpUploader;
import com.google.api.client.http.FileContent;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.drive.Drive;
import com.google.api.services.drive.DriveScopes;
import com.google.api.services.drive.model.File;
import com.google.api.services.drive.model.FileList;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VideoListActivity extends AppCompatActivity {

    private RecyclerView recyclerView;
    private VideoCombinedAdapter adapter;
    private final List<Object> itemList = new ArrayList<>();
    private FirebaseAuth mAuth;
    private Drive driveService;
    private final ExecutorService executorService = Executors.newFixedThreadPool(4);
    private ProgressBar mainProgressBar;
    private TextView userNameDisplay;
    private SwipeRefreshLayout swipeRefreshLayout;
    private final Map<String, Integer> uploadProgressMap = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_video_list);

        mAuth = FirebaseAuth.getInstance();
        recyclerView = findViewById(R.id.recyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        mainProgressBar = findViewById(R.id.mainProgressBar);
        swipeRefreshLayout = findViewById(R.id.swipeRefreshLayoutActual);
        userNameDisplay = findViewById(R.id.userNameDisplay);

        swipeRefreshLayout.setOnRefreshListener(() -> {
            if (isNetworkAvailable()) loadAllVideos();
            else { swipeRefreshLayout.setRefreshing(false); showNoInternetDialog(); }
        });

        checkPreviousSignIn();
        loadAllVideos();
    }

    private boolean isNetworkAvailable() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo activeNetwork = cm.getActiveNetworkInfo();
        return activeNetwork != null && activeNetwork.isConnectedOrConnecting();
    }

    private void showNoInternetDialog() {
        new AlertDialog.Builder(this).setTitle("No Connection").setMessage("Please enable internet connection.")
                .setPositiveButton("Settings", (dialog, which) -> startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS)))
                .setNegativeButton("Cancel", null).show();
    }

    private void checkPreviousSignIn() {
        FirebaseUser currentUser = mAuth.getCurrentUser();
        GoogleSignInAccount account = GoogleSignIn.getLastSignedInAccount(this);
        if (currentUser != null && account != null) {
            initializeDriveService(account);
            userNameDisplay.setText("Signed in as: " + currentUser.getDisplayName());
        } else {
            userNameDisplay.setText("Cloud features disabled. Please sign in.");
        }
    }

    private void loadAllVideos() {
        if (!swipeRefreshLayout.isRefreshing()) mainProgressBar.setVisibility(View.VISIBLE);
        executorService.execute(() -> {
            List<VideoItem> videos = new ArrayList<>();
            java.io.File directory = getExternalFilesDir(null);
            if (directory != null) {
                java.io.File[] files = directory.listFiles((dir, name) -> name.endsWith(".mp4"));
                if (files != null) {
                    Arrays.sort(files, (f1, f2) -> f2.lastModified() - f1.lastModified() > 0 ? 1 : -1);
                    for (int i = 0; i < files.length; i++) {
                        videos.add(new VideoItem("Local Video " + (i + 1), files[i].getAbsolutePath(), false, files[i].getName(), null));
                    }
                }
            }

            if (driveService != null && isNetworkAvailable()) {
                try {
                    FileList result = driveService.files().list()
                            .setQ("mimeType = 'video/mp4' and trashed = false")
                            .setFields("files(id, name, webViewLink)").execute();
                    if (result.getFiles() != null) {
                        for (File file : result.getFiles()) {
                            videos.add(new VideoItem("Cloud: " + file.getName(), "In Drive", true, file.getName(), file.getWebViewLink()));
                        }
                    }
                } catch (IOException e) { e.printStackTrace(); }
            }

            runOnUiThread(() -> {
                itemList.clear();
                int videoCount = 0;
                for (VideoItem video : videos) {
                    itemList.add(video);
                    videoCount++;
                    if (videoCount % 10 == 0) {
                        itemList.add(new NativeAdPlaceholder());
                    } else if (videoCount % 2 == 0) {
                        itemList.add(new BannerAdPlaceholder());
                    }
                }
                mainProgressBar.setVisibility(View.GONE);
                swipeRefreshLayout.setRefreshing(false);
                if (adapter == null) {
                    adapter = new VideoCombinedAdapter(itemList);
                    recyclerView.setAdapter(adapter);
                } else {
                    adapter.notifyDataSetChanged();
                }
            });
        });
    }

    private void initializeDriveService(GoogleSignInAccount account) {
        GoogleAccountCredential credential = GoogleAccountCredential.usingOAuth2(this, Collections.singleton(DriveScopes.DRIVE_FILE));
        credential.setSelectedAccount(account.getAccount());
        driveService = new Drive.Builder(AndroidHttp.newCompatibleTransport(), new GsonFactory(), credential)
                .setApplicationName("Notes App").build();
    }

    private void performManualUpload(java.io.File localFile) {
        if (driveService == null) {
            Toast.makeText(this, "Please sign in to Google first!", Toast.LENGTH_SHORT).show();
            return;
        }
        uploadProgressMap.put(localFile.getName(), 0);
        if (adapter != null) adapter.notifyDataSetChanged();
        
        executorService.execute(() -> {
            try {
                File fileMetadata = new File();
                fileMetadata.setName(localFile.getName());
                FileContent mediaContent = new FileContent("video/mp4", localFile);
                Drive.Files.Create insert = driveService.files().create(fileMetadata, mediaContent);
                
                MediaHttpUploader uploader = insert.getMediaHttpUploader();
                uploader.setDirectUploadEnabled(false);
                uploader.setProgressListener(u -> {
                    int progress = (int) (u.getProgress() * 100);
                    uploadProgressMap.put(localFile.getName(), progress);
                    runOnUiThread(() -> { if (adapter != null) adapter.notifyDataSetChanged(); });
                });
                
                insert.execute();
                runOnUiThread(() -> {
                    uploadProgressMap.remove(localFile.getName());
                    if (localFile.delete()) loadAllVideos();
                    Toast.makeText(this, "Backup Successful!", Toast.LENGTH_SHORT).show();
                });
            } catch (IOException e) {
                e.printStackTrace();
                runOnUiThread(() -> {
                    uploadProgressMap.remove(localFile.getName());
                    Toast.makeText(this, "Upload Failed", Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    static class VideoItem {
        String displayName, path, realName, driveLink;
        boolean isRemote;
        VideoItem(String dn, String p, boolean r, String rn, String dl) {
            displayName = dn; path = p; isRemote = r; realName = rn; driveLink = dl;
        }
    }

    static class BannerAdPlaceholder {}
    static class NativeAdPlaceholder {}

    private class VideoCombinedAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<Object> items;
        private static final int TYPE_VIDEO = 0, TYPE_BANNER = 1, TYPE_NATIVE = 2;

        VideoCombinedAdapter(List<Object> items) { this.items = items; }

        @Override
        public int getItemViewType(int position) {
            Object item = items.get(position);
            if (item instanceof VideoItem) return TYPE_VIDEO;
            if (item instanceof BannerAdPlaceholder) return TYPE_BANNER;
            return TYPE_NATIVE;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == TYPE_VIDEO) return new VideoViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_video, parent, false));
            if (viewType == TYPE_BANNER) return new BannerAdViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_banner_ad, parent, false));
            return new NativeAdViewHolder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_native_ad, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof VideoViewHolder) {
                VideoItem item = (VideoItem) items.get(position);
                VideoViewHolder vh = (VideoViewHolder) holder;
                vh.nameText.setText(item.displayName);
                
                if (item.isRemote) {
                    vh.pathText.setText("☁ Cloud Backup");
                    vh.statusIndicator.setBackgroundColor(0xFF4CAF50);
                    vh.backupBtn.setVisibility(View.GONE);
                    vh.deleteIcon.setVisibility(View.GONE);
                } else {
                    Integer progress = uploadProgressMap.get(item.realName);
                    vh.pathText.setText(progress != null ? "Uploading: " + progress + "%" : "Local Storage");
                    vh.statusIndicator.setBackgroundColor(0xFFFFC107);
                    vh.backupBtn.setVisibility(View.VISIBLE);
                    vh.deleteIcon.setVisibility(View.VISIBLE);
                }

                vh.backupBtn.setOnClickListener(v -> {
                    SharedPreferences prefs = getSharedPreferences("SyncPrefs", MODE_PRIVATE);
                    if (!prefs.getBoolean("video_backup_perm", false)) {
                        new AlertDialog.Builder(VideoListActivity.this)
                                .setTitle("Google Drive Backup")
                                .setMessage("Do you want to backup this video to your Drive?")
                                .setPositiveButton("Yes", (d, w) -> {
                                    prefs.edit().putBoolean("video_backup_perm", true).apply();
                                    performManualUpload(new java.io.File(item.path));
                                })
                                .setNegativeButton("No", null).show();
                    } else {
                        performManualUpload(new java.io.File(item.path));
                    }
                });

                vh.deleteIcon.setOnClickListener(v -> {
                    new AlertDialog.Builder(VideoListActivity.this)
                            .setTitle("Delete Video")
                            .setMessage("Delete this video permanently?")
                            .setPositiveButton("Delete", (dialog, which) -> {
                                if (new java.io.File(item.path).delete()) loadAllVideos();
                            }).setNegativeButton("Cancel", null).show();
                });

                vh.itemView.setOnClickListener(v -> {
                    if (item.isRemote) {
                        if (item.driveLink != null) startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(item.driveLink)));
                    } else {
                        java.io.File file = new java.io.File(item.path);
                        if (file.exists()) {
                            Uri videoUri = FileProvider.getUriForFile(VideoListActivity.this, getPackageName() + ".provider", file);
                            Intent intent = new Intent(Intent.ACTION_VIEW);
                            intent.setDataAndType(videoUri, "video/mp4");
                            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                            startActivity(intent);
                        }
                    }
                });
            } else if (holder instanceof BannerAdViewHolder) {
                loadBannerAd((BannerAdViewHolder) holder);
            } else if (holder instanceof NativeAdViewHolder) {
                loadNativeAd((NativeAdViewHolder) holder);
            }
        }

        private void loadBannerAd(BannerAdViewHolder holder) {
            if (AdConfig.bannerId == null || AdConfig.bannerId.isEmpty()) return;
            AdView adView = new AdView(VideoListActivity.this);
            adView.setAdUnitId(AdConfig.bannerId);
            adView.setAdSize(getAdaptiveAdSize());
            holder.adContainer.removeAllViews();
            holder.adContainer.addView(adView);
            adView.loadAd(new AdRequest.Builder().build());
        }

        private void loadNativeAd(NativeAdViewHolder holder) {
            if (AdConfig.nativeId == null || AdConfig.nativeId.isEmpty()) return;
            new AdLoader.Builder(VideoListActivity.this, AdConfig.nativeId)
                    .forNativeAd(nativeAd -> populateNativeAdView(nativeAd, (NativeAdView) holder.itemView)).build()
                    .loadAd(new AdRequest.Builder().build());
        }

        private void populateNativeAdView(NativeAd nativeAd, NativeAdView adView) {
            adView.setHeadlineView(adView.findViewById(R.id.ad_headline));
            adView.setBodyView(adView.findViewById(R.id.ad_body));
            adView.setCallToActionView(adView.findViewById(R.id.ad_call_to_action));
            adView.setIconView(adView.findViewById(R.id.ad_app_icon));
            adView.setAdvertiserView(adView.findViewById(R.id.ad_advertiser));
            adView.setMediaView(adView.findViewById(R.id.ad_media));

            ((TextView) adView.getHeadlineView()).setText(nativeAd.getHeadline());
            if (nativeAd.getBody() == null) adView.getBodyView().setVisibility(View.INVISIBLE);
            else { adView.getBodyView().setVisibility(View.VISIBLE); ((TextView) adView.getBodyView()).setText(nativeAd.getBody()); }

            if (nativeAd.getCallToAction() == null) adView.getCallToActionView().setVisibility(View.INVISIBLE);
            else { adView.getCallToActionView().setVisibility(View.VISIBLE); ((Button) adView.getCallToActionView()).setText(nativeAd.getCallToAction()); }

            if (nativeAd.getIcon() == null) adView.getIconView().setVisibility(View.GONE);
            else { ((ImageView) adView.getIconView()).setImageDrawable(nativeAd.getIcon().getDrawable()); adView.getIconView().setVisibility(View.VISIBLE); }
            
            adView.setNativeAd(nativeAd);
        }

        private AdSize getAdaptiveAdSize() {
            DisplayMetrics outMetrics = new DisplayMetrics();
            getWindowManager().getDefaultDisplay().getMetrics(outMetrics);
            return AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(VideoListActivity.this, (int) (outMetrics.widthPixels / outMetrics.density));
        }

        @Override public int getItemCount() { return items.size(); }

        class VideoViewHolder extends RecyclerView.ViewHolder {
            TextView nameText, pathText; View statusIndicator; View backupBtn; ImageView deleteIcon;
            VideoViewHolder(View v) {
                super(v);
                nameText = v.findViewById(R.id.videoName);
                pathText = v.findViewById(R.id.videoPath);
                statusIndicator = v.findViewById(R.id.statusIndicator);
                backupBtn = v.findViewById(R.id.btnUpload);
                deleteIcon = v.findViewById(R.id.deleteIcon);
            }
        }
        class BannerAdViewHolder extends RecyclerView.ViewHolder {
            FrameLayout adContainer;
            BannerAdViewHolder(View v) { super(v); adContainer = v.findViewById(R.id.banner_container); }
        }
        class NativeAdViewHolder extends RecyclerView.ViewHolder {
            NativeAdViewHolder(View v) { super(v); }
        }
    }
}
