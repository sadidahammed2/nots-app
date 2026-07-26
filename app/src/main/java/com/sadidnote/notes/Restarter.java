package com.sadidnote.notes;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

public class Restarter extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Log.d("Restarter", "System event detected. Checking services...");
        
        DatabaseHelper db = new DatabaseHelper(context);
        
        // Restart SOS Service if enabled
        if (db.isSOSEnabled()) {
            Intent sosIntent = new Intent(context, SOSService.class);
            startServiceProperly(context, sosIntent);
        }

        // The BackgroundVideoService restart is mainly handled via onTaskRemoved in the service itself using AlarmManager.
        // However, we can also trigger a check here if needed.
    }

    private void startServiceProperly(Context context, Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent);
        } else {
            context.startService(intent);
        }
    }
}
