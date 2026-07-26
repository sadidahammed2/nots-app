package com.sadidnote.notes;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import com.google.android.gms.auth.api.signin.GoogleSignIn;
import com.google.android.gms.auth.api.signin.GoogleSignInAccount;
import com.google.api.client.extensions.android.http.AndroidHttp;
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential;
import com.google.api.client.http.FileContent;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.drive.Drive;
import com.google.api.services.drive.DriveScopes;
import com.google.api.services.drive.model.File;
import com.google.api.services.drive.model.FileList;

import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;

public class UploadWorker extends Worker {
    private static final String TAG = "UploadWorker";
    private static final String DB_NAME_IN_DRIVE = "SecureNotes_Backup.db";
    private static final String PREFS_NAME = "SyncPrefs";
    private static final String KEY_RESTORE_DONE = "restore_done_final";

    public UploadWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
        super(context, workerParams);
    }

    @NonNull
    @Override
    public Result doWork() {
        Context context = getApplicationContext();
        
        // চেক করা হচ্ছে ব্যাকআপ পারমিশন আছে কি না
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("backup_enabled", false)) {
            return Result.success();
        }

        GoogleSignInAccount account = GoogleSignIn.getLastSignedInAccount(context);
        if (account == null) return Result.success();

        GoogleAccountCredential credential = GoogleAccountCredential.usingOAuth2(
                context, Collections.singleton(DriveScopes.DRIVE_FILE));
        credential.setSelectedAccount(account.getAccount());

        Drive driveService = new Drive.Builder(
                AndroidHttp.newCompatibleTransport(),
                new GsonFactory(),
                credential)
                .setApplicationName("Notes App")
                .build();

        boolean restoreDone = prefs.getBoolean(KEY_RESTORE_DONE, false);

        // ১. যদি রিস্টোর না হয়ে থাকে তবে ড্রাইভ থেকে নামানো
        if (!restoreDone) {
            if (restoreDatabase(context, driveService)) {
                prefs.edit().putBoolean(KEY_RESTORE_DONE, true).apply();
            }
        }

        // ২. ডাটাবেস ব্যাকআপ (ভিডিও আপলোড ম্যানুয়াল করা হয়েছে, তাই এখান থেকে সরানো হলো)
        uploadDatabase(context, driveService);

        return Result.success();
    }

    private boolean restoreDatabase(Context context, Drive driveService) {
        java.io.File dbFile = context.getDatabasePath("SecureNotesV2.db");
        try {
            FileList result = driveService.files().list()
                    .setQ("name = '" + DB_NAME_IN_DRIVE + "' and trashed = false")
                    .execute();
            
            if (result.getFiles() != null && !result.getFiles().isEmpty()) {
                File remoteFile = result.getFiles().get(0);
                FileOutputStream fos = new FileOutputStream(dbFile);
                driveService.files().get(remoteFile.getId()).executeMediaAndDownloadTo(fos);
                fos.close();
                
                Intent intent = new Intent("ACTION_SYNC_COMPLETE");
                intent.setPackage(context.getPackageName());
                context.sendBroadcast(intent);
                return true;
            }
        } catch (IOException e) {
            Log.e(TAG, "Restore Failed: " + e.getMessage());
        }
        return false;
    }

    private void uploadDatabase(Context context, Drive driveService) {
        java.io.File dbFile = context.getDatabasePath("SecureNotesV2.db");
        if (!dbFile.exists()) return;

        try {
            FileList result = driveService.files().list()
                    .setQ("name = '" + DB_NAME_IN_DRIVE + "' and trashed = false")
                    .execute();

            File fileMetadata = new File();
            fileMetadata.setName(DB_NAME_IN_DRIVE);
            FileContent mediaContent = new FileContent("application/x-sqlite3", dbFile);

            if (result.getFiles() != null && !result.getFiles().isEmpty()) {
                String fileId = result.getFiles().get(0).getId();
                driveService.files().update(fileId, null, mediaContent).execute();
            } else {
                driveService.files().create(fileMetadata, mediaContent).execute();
            }
        } catch (IOException e) {
            Log.e(TAG, "Backup Failed: " + e.getMessage());
        }
    }
}
