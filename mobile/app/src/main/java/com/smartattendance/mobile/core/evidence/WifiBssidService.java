package com.smartattendance.mobile.core.evidence;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.util.Log;

/**
 * Thu thập Wi-Fi SSID / BSSID và kiểm tra kết nối mạng thực tế cho Multi-Branch & Offline-First.
 */
public class WifiBssidService {
    private static final String TAG = "WifiBssidService";

    public static class WifiSnapshot {
        public final boolean connected;
        public final String ssid;
        public final String bssid;

        public WifiSnapshot(boolean connected, String ssid, String bssid) {
            this.connected = connected;
            this.ssid = ssid;
            this.bssid = bssid;
        }
    }

    private final Context context;

    public WifiBssidService(Context context) {
        this.context = context.getApplicationContext();
    }

    public WifiSnapshot collectWifiSnapshot() {
        boolean isWifi = false;
        String ssid = "UNKNOWN";
        String bssid = "UNKNOWN";

        try {
            ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm != null) {
                Network active = cm.getActiveNetwork();
                if (active != null) {
                    NetworkCapabilities nc = cm.getNetworkCapabilities(active);
                    isWifi = nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
                }
            }

            WifiManager wm = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
            if (wm != null && isWifi) {
                WifiInfo info = wm.getConnectionInfo();
                if (info != null) {
                    ssid = info.getSSID();
                    if (ssid != null && ssid.startsWith("\"") && ssid.endsWith("\"")) {
                        ssid = ssid.substring(1, ssid.length() - 1);
                    }
                    if (info.getBSSID() != null) {
                        bssid = info.getBSSID();
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error reading Wi-Fi info: " + e.getMessage());
        }

        return new WifiSnapshot(isWifi, ssid, bssid);
    }

    public boolean isInternetReachable() {
        ConnectivityManager cm = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return false;
        Network active = cm.getActiveNetwork();
        if (active == null) return false;
        NetworkCapabilities nc = cm.getNetworkCapabilities(active);
        return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }
}
