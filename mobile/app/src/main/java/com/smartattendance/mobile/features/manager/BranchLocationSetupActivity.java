package com.smartattendance.mobile.features.manager;

import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.evidence.LocationAntiSpoofService;
import com.smartattendance.mobile.core.evidence.WifiBssidService;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityBranchLocationSetupBinding;

import java.util.Collections;
import java.util.Locale;

/**
 * Màn hình 24 / Workplace GPS & Wi-Fi Setup (Địa điểm & Wi-Fi chuẩn — RBAC Quản lý).
 */
public class BranchLocationSetupActivity extends AppCompatActivity {
    private ActivityBranchLocationSetupBinding binding;
    private double selectedLat = 10.7769;
    private double selectedLon = 106.7009;
    private int selectedRadius = 500;
    private String selectedBssid = "00:1A:2B:3C:4D:5E";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityBranchLocationSetupBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackBranchSetup.setOnClickListener(v -> finish());

        SecureSessionManager sm = new SecureSessionManager(this);
        if (!sm.isManagerOrOwner()) {
            Toast.makeText(this, "Không có quyền truy cập.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        Slice1Api.BranchDto branch = sm.resolveBranch(null);
        String branchId = branch != null ? branch.id : "br-cafe-q1";
        if (branch != null) {
            selectedLat = branch.latitude;
            selectedLon = branch.longitude;
            selectedRadius = branch.geofenceRadiusMeters > 0 ? branch.geofenceRadiusMeters : 500;
            binding.tvBranchNameBox.setText(branch.name);
            binding.tvBranchLat.setText(String.format(Locale.US, "%.4f", selectedLat));
            binding.tvBranchLon.setText(String.format(Locale.US, "%.4f", selectedLon));
            if (branch.approvedBssids != null && !branch.approvedBssids.isEmpty()) {
                selectedBssid = branch.approvedBssids.get(0);
                binding.tvWifiBssidSaved.setText("Đang hoạt động • " + selectedBssid);
            }
        }

        selectRadius(selectedRadius);
        binding.chipRadius100.setOnClickListener(v -> selectRadius(100));
        binding.chipRadius300.setOnClickListener(v -> selectRadius(300));
        binding.chipRadius500.setOnClickListener(v -> selectRadius(500));
        binding.chipRadius1000.setOnClickListener(v -> selectRadius(1000));

        BranchLocationRepository repo = new BranchLocationRepository(ApiClient.createSlice1Api(this, sm, ApiClient.DEFAULT_BASE_URL), sm);
        LocationAntiSpoofService locService = new LocationAntiSpoofService(this);
        WifiBssidService wifiService = new WifiBssidService(this);

        binding.btnFetchCurrentGps.setOnClickListener(v -> locService.getCurrentLocation(loc -> runOnUiThread(() -> {
            if (loc.latitude != 0.0 || loc.longitude != 0.0) {
                selectedLat = loc.latitude;
                selectedLon = loc.longitude;
                binding.tvBranchLat.setText(String.format(Locale.US, "%.4f", selectedLat));
                binding.tvBranchLon.setText(String.format(Locale.US, "%.4f", selectedLon));
                Toast.makeText(this, "Đã lấy tọa độ GPS hiện tại.", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Không lấy được GPS lúc này, giữ tọa độ hiện có.", Toast.LENGTH_SHORT).show();
            }
        })));

        binding.btnAddCurrentWifi.setOnClickListener(v -> {
            WifiBssidService.WifiSnapshot wifi = wifiService.collectWifiSnapshot();
            if (wifi.connected) {
                selectedBssid = wifi.bssid;
                binding.tvWifiSsidSaved.setText(wifi.ssid);
                binding.tvWifiBssidSaved.setText("Đang hoạt động • " + wifi.bssid);
                Toast.makeText(this, "Đã thêm Wi-Fi: " + wifi.ssid, Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Vui lòng kết nối Wi-Fi chi nhánh trước.", Toast.LENGTH_SHORT).show();
            }
        });

        binding.btnPinLocationWifi.setOnClickListener(v -> repo.pinBranchLocationWifi(
                branchId,
                selectedLat,
                selectedLon,
                selectedRadius,
                Collections.singletonList(selectedBssid),
                new BranchLocationRepository.PinCallback() {
                    @Override
                    public void onPinned(Slice1Api.BranchDto updatedBranch) {
                        runOnUiThread(() -> {
                            Toast.makeText(BranchLocationSetupActivity.this, "Đã lưu cấu hình GPS & Wi-Fi chi nhánh!", Toast.LENGTH_LONG).show();
                            finish();
                        });
                    }

                    @Override
                    public void onError(String message) {
                        runOnUiThread(() -> Toast.makeText(BranchLocationSetupActivity.this, message, Toast.LENGTH_LONG).show());
                    }
                }
        ));
    }

    private void selectRadius(int radius) {
        selectedRadius = radius;
        styleRadiusChip(binding.chipRadius100, radius == 100);
        styleRadiusChip(binding.chipRadius300, radius == 300);
        styleRadiusChip(binding.chipRadius500, radius == 500);
        styleRadiusChip(binding.chipRadius1000, radius == 1000);
    }

    private void styleRadiusChip(TextView chip, boolean active) {
        chip.setBackgroundResource(active ? R.drawable.bg_pill_teal : R.drawable.bg_pill_neutral);
        chip.setTextColor(ContextCompat.getColor(this, active ? R.color.primary : R.color.text_body));
    }
}
