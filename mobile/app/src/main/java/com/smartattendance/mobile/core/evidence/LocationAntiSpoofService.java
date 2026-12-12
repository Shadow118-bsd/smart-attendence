package com.smartattendance.mobile.core.evidence;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.CancellationTokenSource;

/**
 * Thu thập GPS & Phát hiện Fake GPS 4 tầng (port & nâng cấp từ v1): - Level 1: Android SDK isMock()
 * / isFromMockProvider() - Level 2: Extras flag "mockLocation" - Level 3: Legacy System Settings
 * mock_location - Level 4: Teleportation Speed Anomaly (> 150 km/h & > 500m)
 */
public class LocationAntiSpoofService {
    private static final String TAG = "LocationAntiSpoofSvc";

    public static class LocationSnapshot {
        public final double latitude;
        public final double longitude;
        public final float accuracy;
        public final boolean isMock;

        public LocationSnapshot(double latitude, double longitude, float accuracy, boolean isMock) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.accuracy = accuracy;
            this.isMock = isMock;
        }
    }

    public interface LocationCallback {
        void onLocationRetrieved(LocationSnapshot snapshot);
    }

    private final Context context;
    private final FusedLocationProviderClient fusedLocationClient;
    private static Location lastLocation = null;
    private static long lastTimestampMs = 0L;

    public LocationAntiSpoofService(Context context) {
        this.context = context.getApplicationContext();
        this.fusedLocationClient = LocationServices.getFusedLocationProviderClient(this.context);
    }

    @SuppressLint("MissingPermission")
    public void getCurrentLocation(LocationCallback callback) {
        try {
            CancellationTokenSource cts = new CancellationTokenSource();
            fusedLocationClient
                    .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.getToken())
                    .addOnSuccessListener(
                            location -> {
                                if (location != null) {
                                    callback.onLocationRetrieved(buildSnapshot(location));
                                } else {
                                    fallbackToLastLocation(callback);
                                }
                            })
                    .addOnFailureListener(e -> fallbackToLastLocation(callback));
        } catch (Exception e) {
            Log.e(TAG, "Exception getting GPS: " + e.getMessage());
            callback.onLocationRetrieved(new LocationSnapshot(0.0, 0.0, 999f, false));
        }
    }

    @SuppressLint("MissingPermission")
    private void fallbackToLastLocation(LocationCallback callback) {
        try {
            fusedLocationClient
                    .getLastLocation()
                    .addOnSuccessListener(
                            location -> {
                                if (location != null
                                        && android.os.SystemClock.elapsedRealtimeNanos()
                                                        - location.getElapsedRealtimeNanos()
                                                < java.util.concurrent.TimeUnit.SECONDS.toNanos(
                                                        30)) {
                                    callback.onLocationRetrieved(buildSnapshot(location));
                                } else {
                                    callback.onLocationRetrieved(
                                            new LocationSnapshot(0.0, 0.0, 999f, false));
                                }
                            })
                    .addOnFailureListener(
                            e ->
                                    callback.onLocationRetrieved(
                                            new LocationSnapshot(0.0, 0.0, 999f, false)));
        } catch (Exception e) {
            callback.onLocationRetrieved(new LocationSnapshot(0.0, 0.0, 999f, false));
        }
    }

    private LocationSnapshot buildSnapshot(Location location) {
        boolean mock = detectMultiTierMock(location);
        return new LocationSnapshot(
                location.getLatitude(), location.getLongitude(), location.getAccuracy(), mock);
    }

    private boolean detectMultiTierMock(Location location) {
        if (location == null) return false;

        boolean sdkMock =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                        ? location.isMock()
                        : location.isFromMockProvider();
        if (sdkMock) return true;

        Bundle extras = location.getExtras();
        if (extras != null && extras.getBoolean("mockLocation", false)) return true;

        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                String mockSetting =
                        Settings.Secure.getString(context.getContentResolver(), "mock_location");
                if (!"0".equals(mockSetting)) return true;
            }
        } catch (Exception ignored) {
        }

        long now = System.currentTimeMillis();
        if (lastLocation != null && lastTimestampMs > 0) {
            long dtSec = (now - lastTimestampMs) / 1000L;
            if (dtSec > 0 && dtSec < 60) {
                double distMeters =
                        MultiBranchAttendanceVerifier.calculateHaversineMeters(
                                lastLocation.getLatitude(), lastLocation.getLongitude(),
                                location.getLatitude(), location.getLongitude());
                double speedKmh = (distMeters / dtSec) * 3.6;
                if (speedKmh > 150.0 && distMeters > 500.0) {
                    return true;
                }
            }
        }
        lastLocation = location;
        lastTimestampMs = now;
        return false;
    }
}
