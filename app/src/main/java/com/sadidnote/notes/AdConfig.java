package com.sadidnote.notes;

import android.content.Context;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.JsonObjectRequest;
import com.android.volley.toolbox.Volley;
import org.json.JSONException;
import org.json.JSONObject;

public class AdConfig {
    // হার্ডকোডেড আইডিগুলো মুছে ফেলা হয়েছে, এখন এগুলো লিঙ্ক থেকে লোড হবে
    public static String bannerId = ""; 
    public static String rewardId = "";
    public static String nativeId = "";

    private static final String JSON_URL = "https://withnomam.com/ads.json";

    public interface ConfigListener {
        void onConfigLoaded();
    }

    public static void fetchAdConfig(Context context, ConfigListener listener) {
        RequestQueue queue = Volley.newRequestQueue(context);
        JsonObjectRequest request = new JsonObjectRequest(Request.Method.GET, JSON_URL, null,
                response -> {
                    try {
                        // JSON থেকে আইডিগুলো রিড করা হচ্ছে
                        bannerId = response.getString("banner_ad_id");
                        rewardId = response.getString("reward_ad_id");
                        nativeId = response.getString("native_ad_id");
                    } catch (JSONException e) {
                        e.printStackTrace();
                    }
                    if (listener != null) listener.onConfigLoaded();
                },
                error -> {
                    // এরর হলেও লিসেনারকে জানানো হচ্ছে যাতে অ্যাপ আটকে না থাকে
                    if (listener != null) listener.onConfigLoaded();
                });
        queue.add(request);
    }
}
