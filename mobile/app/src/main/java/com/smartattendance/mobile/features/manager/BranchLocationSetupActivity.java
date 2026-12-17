package com.smartattendance.mobile.features.manager;

import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.evidence.LocationAntiSpoofService;
import com.smartattendance.mobile.core.evidence.WifiBssidService;
import com.smartattendance.mobile.core.network.AdminPlatformApi;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.network.Slice1Api;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityBranchLocationSetupBinding;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Màn hình 24 / Workplace GPS & Wi-Fi Setup (Địa điểm & Wi-Fi chuẩn — RBAC Quản lý).
 * Implements: FR-001.
 */
public class BranchLocationSetupActivity extends AppCompatActivity {
    private ActivityBranchLocationSetupBinding binding;
    private SecureSessionManager sm;
    private final List<Slice1Api.BranchDto> branches = new ArrayList<>();
    private Slice1Api.BranchDto selectedBranch;

    private double selectedLat = 0.0;
    private double selectedLon = 0.0;
    private boolean hasCoordinates = false;
    private int selectedRadius = 200;
    private String selectedBssid;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityBranchLocationSetupBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnBackBranchSetup.setOnClickListener(v -> finish());

        sm = new SecureSessionManager(this);
        if (!sm.isManagerOrOwner()) {
            Toast.makeText(this, "Không có quyền truy cập.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        selectRadius(selectedRadius);
        binding.chipRadius100.setOnClickListener(v -> selectRadius(100));
        binding.chipRadius300.setOnClickListener(v -> selectRadius(300));
        binding.chipRadius500.setOnClickListener(v -> selectRadius(500));
        binding.chipRadius1000.setOnClickListener(v -> selectRadius(1000));

        BranchLocationRepository repo =
                new BranchLocationRepository(
                        ApiClient.createSlice1Api(this, sm, ApiClient.DEFAULT_BASE_URL), sm);
        LocationAntiSpoofService locService = new LocationAntiSpoofService(this);
        WifiBssidService wifiService = new WifiBssidService(this);

        binding.btnFetchCurrentGps.setOnClickListener(
                v ->
                        locService.getCurrentLocation(
                                loc ->
                                        runOnUiThread(
                                                () -> {
                                                    if (loc != null
                                                            && !loc.isMock
                                                            && (loc.latitude != 0.0
                                                                    || loc.longitude != 0.0)) {
                                                        selectedLat = loc.latitude;
                                                        selectedLon = loc.longitude;
                                                        hasCoordinates = true;
                                                        binding.tvBranchLat.setText(
                                                                String.format(
                                                                        Locale.US,
                                                                        "%.5f",
                                                                        selectedLat));
                                                        binding.tvBranchLon.setText(
                                                                String.format(
                                                                        Locale.US,
                                                                        "%.5f",
                                                                        selectedLon));
                                                        Toast.makeText(
                                                                        this,
                                                                        "Đã lấy tọa độ GPS hiện tại.",
                                                                        Toast.LENGTH_SHORT)
                                                                .show();
                                                    } else {
                                                        Toast.makeText(
                                                                        this,
                                                                        "Không lấy được GPS hợp lệ lúc này.",
                                                                        Toast.LENGTH_SHORT)
                                                                .show();
                                                    }
                                                })));

        binding.btnAddCurrentWifi.setOnClickListener(
                v -> {
                    WifiBssidService.WifiSnapshot wifi = wifiService.collectWifiSnapshot();
                    if (wifi.connected && wifi.bssid != null && !wifi.bssid.trim().isEmpty()) {
                        selectedBssid = wifi.bssid.trim();
                        binding.tvWifiSsidSaved.setText(
                                wifi.ssid != null && !wifi.ssid.isEmpty()
                                        ? wifi.ssid
                                        : "Wi-Fi chi nhánh");
                        binding.tvWifiBssidSaved.setText("BSSID: " + selectedBssid);
                        binding.tvWifiSavedPill.setText("Chờ lưu");
                        binding.tvWifiSavedPill.setBackgroundResource(R.drawable.bg_pill_warning);
                        binding.tvWifiSavedPill.setTextColor(
                                ContextCompat.getColor(this, R.color.warning_dark));
                        Toast.makeText(this, "Đã lấy Wi-Fi: " + wifi.ssid, Toast.LENGTH_SHORT)
                                .show();
                    } else {
                        Toast.makeText(
                                        this,
                                        "Vui lòng kết nối Wi-Fi chi nhánh và bật Vị trí trước.",
                                        Toast.LENGTH_SHORT)
                                .show();
                    }
                });

        binding.btnPinLocationWifi.setOnClickListener(
                v -> {
                    if (selectedBranch == null
                            || selectedBranch.id == null
                            || selectedBranch.id.trim().isEmpty()) {
                        Toast.makeText(this, "Chưa có chi nhánh hợp lệ để cấu hình.", Toast.LENGTH_LONG)
                                .show();
                        return;
                    }
                    if (!hasCoordinates) {
                        Toast.makeText(
                                        this,
                                        "Vui lòng bấm lấy tọa độ GPS hiện tại trước khi lưu.",
                                        Toast.LENGTH_LONG)
                                .show();
                        return;
                    }
                    List<String> bssids =
                            (selectedBssid != null && !selectedBssid.trim().isEmpty())
                                    ? Collections.singletonList(selectedBssid.trim())
                                    : Collections.emptyList();
                    repo.pinBranchLocationWifi(
                            selectedBranch.id,
                            selectedLat,
                            selectedLon,
                            selectedRadius,
                            bssids,
                            new BranchLocationRepository.PinCallback() {
                                @Override
                                public void onPinned(Slice1Api.BranchDto updatedBranch) {
                                    runOnUiThread(
                                            () -> {
                                                Toast.makeText(
                                                                BranchLocationSetupActivity.this,
                                                                "Đã lưu cấu hình GPS & Wi-Fi chi nhánh!",
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                                finish();
                                            });
                                }

                                @Override
                                public void onError(String message) {
                                    runOnUiThread(
                                            () ->
                                                    Toast.makeText(
                                                                    BranchLocationSetupActivity
                                                                            .this,
                                                                    message,
                                                                    Toast.LENGTH_LONG)
                                                            .show());
                                }
                            });
                });

        loadBranches();
    }

    private void loadBranches() {
        List<Slice1Api.BranchDto> cached = sm.getAssignedBranches();
        if (cached != null && !cached.isEmpty()) {
            bindBranchList(cached);
        }

        AdminPlatformApi adminApi =
                ApiClient.createAdminApi(this, sm, ApiClient.DEFAULT_BASE_URL);
        adminApi.getBranches()
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull
                                            Response<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>>
                                                    response) {
                                if (response.isSuccessful()
                                        && response.body() != null
                                        && response.body().data != null
                                        && !response.body().data.isEmpty()) {
                                    List<Slice1Api.BranchDto> converted = new ArrayList<>();
                                    for (AdminPlatformApi.AdminBranchDto b : response.body().data) {
                                        Slice1Api.BranchDto dto = new Slice1Api.BranchDto();
                                        dto.id = b.id;
                                        dto.name = b.name;
                                        dto.address = b.address;
                                        dto.latitude = b.latitude;
                                        dto.longitude = b.longitude;
                                        dto.geofenceRadiusMeters = b.geofenceRadiusMeters;
                                        dto.approvedBssids = b.approvedBssids;
                                        dto.branchType = b.branchType;
                                        converted.add(dto);
                                    }
                                    runOnUiThread(() -> bindBranchList(converted));
                                } else if (branches.isEmpty()) {
                                    runOnUiThread(
                                            () ->
                                                    binding.tvBranchNameBox.setText(
                                                            "Chưa có chi nhánh nào được phân công."));
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Throwable t) {
                                if (branches.isEmpty()) {
                                    runOnUiThread(
                                            () ->
                                                    binding.tvBranchNameBox.setText(
                                                            "Không tải được danh sách chi nhánh."));
                                }
                            }
                        });
    }

    private void bindBranchList(List<Slice1Api.BranchDto> list) {
        branches.clear();
        branches.addAll(list);
        List<String> names = new ArrayList<>();
        for (Slice1Api.BranchDto b : branches) {
            names.add(b.name != null ? b.name : b.id);
        }
        binding.spBranchSelector.setAdapter(
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, names));
        binding.spBranchSelector.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(
                            AdapterView<?> parent, View view, int position, long id) {
                        if (position >= 0 && position < branches.size()) {
                            applyBranch(branches.get(position));
                        }
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {}
                });
        if (!branches.isEmpty()) {
            applyBranch(branches.get(0));
        }
    }

    private void applyBranch(Slice1Api.BranchDto branch) {
        selectedBranch = branch;
        binding.tvBranchNameBox.setText(branch.name != null ? branch.name : branch.id);
        hasCoordinates = branch.latitude != 0.0 || branch.longitude != 0.0;
        if (hasCoordinates) {
            selectedLat = branch.latitude;
            selectedLon = branch.longitude;
            binding.tvBranchLat.setText(String.format(Locale.US, "%.5f", selectedLat));
            binding.tvBranchLon.setText(String.format(Locale.US, "%.5f", selectedLon));
        } else {
            selectedLat = 0.0;
            selectedLon = 0.0;
            binding.tvBranchLat.setText("--");
            binding.tvBranchLon.setText("--");
        }
        selectRadius(branch.geofenceRadiusMeters > 0 ? branch.geofenceRadiusMeters : 200);
        if (branch.approvedBssids != null && !branch.approvedBssids.isEmpty()) {
            selectedBssid = branch.approvedBssids.get(0);
            binding.tvWifiSsidSaved.setText("Wi-Fi đã đăng ký (" + branch.approvedBssids.size() + ")");
            binding.tvWifiBssidSaved.setText("Đang hoạt động • " + selectedBssid);
            binding.tvWifiSavedPill.setText("Đã lưu");
            binding.tvWifiSavedPill.setBackgroundResource(R.drawable.bg_pill_success);
            binding.tvWifiSavedPill.setTextColor(ContextCompat.getColor(this, R.color.success_dark));
        } else {
            selectedBssid = null;
            binding.tvWifiSsidSaved.setText("Chưa cấu hình Wi-Fi");
            binding.tvWifiBssidSaved.setText("Bấm nút bên dưới để lấy BSSID Wi-Fi hiện tại");
            binding.tvWifiSavedPill.setText("Chưa lưu");
            binding.tvWifiSavedPill.setBackgroundResource(R.drawable.bg_pill_neutral);
            binding.tvWifiSavedPill.setTextColor(ContextCompat.getColor(this, R.color.text_body));
        }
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
