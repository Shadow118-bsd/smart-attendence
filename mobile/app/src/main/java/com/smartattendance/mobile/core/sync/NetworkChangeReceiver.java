package com.smartattendance.mobile.core.sync;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

import androidx.annotation.NonNull;

/**
 * Lắng nghe trạng thái có mạng trở lại để kích hoạt SyncWorker đẩy dữ liệu Offline.
 */
public class NetworkChangeReceiver {
    private static boolean registered = false;

    public static void register(Context context) {
        if (registered) return;
        ConnectivityManager cm = (ConnectivityManager) context.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return;

        NetworkRequest request = new NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();

        cm.registerNetworkCallback(request, new ConnectivityManager.NetworkCallback() {
            @Override
            public void onAvailable(@NonNull Network network) {
                SyncWorker.enqueueNow(context.getApplicationContext());
            }
        });
        registered = true;
    }
}
