package com.smartattendance.mobile.features.admin;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.smartattendance.mobile.R;
import com.smartattendance.mobile.core.network.AdminPlatformApi;
import com.smartattendance.mobile.core.network.ApiClient;
import com.smartattendance.mobile.core.network.ApiEnvelope;
import com.smartattendance.mobile.core.security.SecureSessionManager;
import com.smartattendance.mobile.databinding.ActivityBranchWeeklyRosterBinding;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Màn hình Bảng lịch ca theo tuần (layout XepCaTuan):
 * - Vào thẳng từ "Mẫu ca & Xếp ca tuần" (cho OWNER/ADMIN/HR/MANAGER) và mở chế độ xem cho MỌI vai trò.
 * - Chạm 2 lần (double-tap) vào ô ca làm việc để mở khung chọn nhân viên xếp ca nhanh.
 * - Các ô cố định (Ca làm việc, Vị trí, Giờ/ca cố định, Thứ/Ngày, Tổng ca/giờ) không tương tác được.
 * - Các ô Giờ/ca của từng vị trí thuộc CA GÃY (Tùy chọn) có thể tự chỉnh thời gian 2 khung.
 * - Bấm vào khoảng ngày giữa 2 nút mũi tên để mở khung chọn nhanh ngày bắt đầu của các tuần.
 */
public class BranchWeeklyRosterActivity extends AppCompatActivity {

    public static final String EXTRA_BRANCH_ID = "extra_branch_id";

    private static final String PREF_ROSTER_SETTINGS = "smart_attendance_roster_settings";
    private static final int FIELD_NONE = 0;
    private static final int FIELD_USER = 1;
    private static final int FIELD_START_TIME = 2;
    private static final int FIELD_END_TIME = 3;

    private static final String[] DAY_HEADERS = {
        "Thứ 2", "Thứ 3", "Thứ 4", "Thứ 5", "Thứ 6", "Thứ 7", "Chủ Nhật"
    };
    private static final DateTimeFormatter DD_MM_YYYY =
            DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);
    private static final DateTimeFormatter DD_MM =
            DateTimeFormatter.ofPattern("dd/MM", Locale.ROOT);

    private static final int COLOR_HEADER_DARK = 0xFF2C1E16;
    private static final int COLOR_HEADER_SUB = 0xFF5C3D2E;
    private static final int COLOR_DATE_BAND = 0xFFE7DFD3;
    private static final int COLOR_ROW_CREAM = 0xFFF8F5F0;
    private static final int COLOR_ROW_WHITE = 0xFFFFFFFF;
    private static final int COLOR_SUMMARY_LIGHT = 0xFFEFE9E0;
    private static final int COLOR_GRID_LINE = 0xFFD9CFC3;
    private static final int COLOR_TEXT_DARK = 0xFF1F1712;
    private static final int COLOR_TEXT_MUTED = 0xFF786B61;

    private static final class SplitTimeConfig {
        String startTime = "09:00";
        String endTime = "13:00";

        double totalHours() {
            try {
                long m = Duration.between(LocalTime.parse(startTime), LocalTime.parse(endTime)).toMinutes();
                return m > 0 ? (m / 60.0) : 4.0;
            } catch (Exception e) {
                return 4.0;
            }
        }

        String timeRangeText() {
            return startTime + " - " + endTime;
        }
    }

    private ActivityBranchWeeklyRosterBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;
    private String actorRole;
    private boolean canManageRoster;

    private final List<AdminPlatformApi.AdminBranchDto> branches = new ArrayList<>();
    private final List<AdminPlatformApi.ShiftTemplateDto> templates = new ArrayList<>();
    private final List<AdminPlatformApi.BranchWorkShiftDto> shifts = new ArrayList<>();
    private final List<AdminPlatformApi.ManagedUserDto> assignableUsers = new ArrayList<>();
    private final Map<String, SplitTimeConfig> splitConfigsByPos = new HashMap<>();

    private String selectedBranchId;
    private LocalDate currentMonday;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityBranchWeeklyRosterBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        actorRole = sessionManager.getUserRole();
        canManageRoster = AdminAccessPolicy.canManageRoster(actorRole);
        adminApi = ApiClient.createAdminApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);
        selectedBranchId = getIntent().getStringExtra(EXTRA_BRANCH_ID);
        currentMonday = WeeklyRosterMatrixBuilder.mondayOf(LocalDate.now(AdminUxFormatter.VN_ZONE));

        binding.btnBackWeeklyMatrix.setOnClickListener(v -> finish());
        binding.btnRosterSettings.setVisibility(canManageRoster ? View.VISIBLE : View.GONE);
        binding.btnRosterSettings.setOnClickListener(v -> showRosterSettingsDialog());

        binding.tvWeeklyMatrixHint.setText(
                canManageRoster
                        ? "Chạm 2 lần vào ô ngày để xếp nhân viên • Chạm ô Giờ/ca ở CA GÃY để tự chỉnh giờ • Vuốt ngang T2 → CN"
                        : "Vuốt ngang xem đủ Thứ 2 → Chủ Nhật • Chạm vào ô có tên để xem chi tiết ca");

        binding.btnWeeklyPrev.setOnClickListener(
                v -> {
                    currentMonday = currentMonday.minusWeeks(1);
                    loadWeekShifts();
                });
        binding.btnWeeklyNext.setOnClickListener(
                v -> {
                    currentMonday = currentMonday.plusWeeks(1);
                    loadWeekShifts();
                });
        binding.containerWeeklyRangePicker.setOnClickListener(v -> showWeekStartPickerDialog());
        binding.btnWeeklyMatrixToday.setOnClickListener(
                v -> {
                    currentMonday =
                            WeeklyRosterMatrixBuilder.mondayOf(LocalDate.now(AdminUxFormatter.VN_ZONE));
                    loadWeekShifts();
                });

        updateWeekHeaderLabels();
        renderActiveRulesBadge();
    }

    private RosterConflictValidator.RosterSettings loadRosterSettings() {
        SharedPreferences prefs = getSharedPreferences(PREF_ROSTER_SETTINGS, MODE_PRIVATE);
        String keyPrefix = selectedBranchId != null ? selectedBranchId : "default";
        boolean allowMultiPos = prefs.getBoolean(keyPrefix + "_multi_pos", false);
        int maxPos = prefs.getInt(keyPrefix + "_max_pos", 2);
        boolean allowMultiShiftDay = prefs.getBoolean(keyPrefix + "_multi_shift_day", false);
        boolean allowMultiEmpPos = prefs.getBoolean(keyPrefix + "_multi_emp_pos", false);
        return new RosterConflictValidator.RosterSettings(
                allowMultiPos, maxPos, allowMultiShiftDay, allowMultiEmpPos);
    }

    private void saveRosterSettings(RosterConflictValidator.RosterSettings settings) {
        SharedPreferences prefs = getSharedPreferences(PREF_ROSTER_SETTINGS, MODE_PRIVATE);
        String keyPrefix = selectedBranchId != null ? selectedBranchId : "default";
        prefs.edit()
                .putBoolean(keyPrefix + "_multi_pos", settings.allowMultiPositionSameShift)
                .putInt(keyPrefix + "_max_pos", settings.maxPositionsPerShift)
                .putBoolean(keyPrefix + "_multi_shift_day", settings.allowMultiShiftPerDay)
                .putBoolean(keyPrefix + "_multi_emp_pos", settings.allowMultiEmployeeSamePosition)
                .apply();
        renderActiveRulesBadge();
    }

    private void renderActiveRulesBadge() {
        if (binding == null) return;
        if (!canManageRoster) {
            binding.tvRosterRulesBadge.setVisibility(View.GONE);
            return;
        }
        RosterConflictValidator.RosterSettings s = loadRosterSettings();
        List<String> active = new ArrayList<>();
        if (s.allowMultiPositionSameShift) {
            active.add("Nhiều vị trí/ca (tối đa " + s.maxPositionsPerShift + " vị trí)");
        }
        if (s.allowMultiShiftPerDay) {
            active.add("Nhiều ca/ngày (không trùng giờ)");
        }
        if (s.allowMultiEmployeeSamePosition) {
            active.add("Nhiều NV/vị trí");
        }
        if (active.isEmpty()) {
            binding.tvRosterRulesBadge.setVisibility(View.GONE);
        } else {
            binding.tvRosterRulesBadge.setVisibility(View.VISIBLE);
            binding.tvRosterRulesBadge.setText("Tùy chỉnh ca đang bật: " + String.join(" • ", active));
        }
    }

    /**
     * Dialog Tùy chỉnh ca & lịch:
     * a. 1 nhân viên làm nhiều vị trí 1 ca [checkbox] -> hiện dropdown chọn tối đa bao nhiêu vị trí (mặc định 2 vị trí)
     * b. 1 nhân viên làm nhiều ca 1 ngày [checkbox]
     * c. Nhiều nhân viên 1 vị trí [checkbox]
     */
    private void showRosterSettingsDialog() {
        RosterConflictValidator.RosterSettings current = loadRosterSettings();

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 24, 48, 12);

        // Option A: 1 nhân viên làm nhiều vị trí 1 ca
        CheckBox cbMultiPos = new CheckBox(this);
        cbMultiPos.setText("1 nhân viên làm nhiều vị trí 1 ca");
        cbMultiPos.setTextSize(14f);
        cbMultiPos.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        cbMultiPos.setTypeface(null, Typeface.BOLD);
        cbMultiPos.setChecked(current.allowMultiPositionSameShift);
        form.addView(cbMultiPos);

        // Conditional sub-row when Option A is checked
        LinearLayout maxPosContainer = new LinearLayout(this);
        maxPosContainer.setOrientation(LinearLayout.VERTICAL);
        maxPosContainer.setBackgroundResource(R.drawable.bg_card_zinc);
        maxPosContainer.setPadding(28, 18, 28, 18);
        LinearLayout.LayoutParams mpLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mpLp.topMargin = 10;
        mpLp.leftMargin = 20;
        maxPosContainer.setLayoutParams(mpLp);
        maxPosContainer.setVisibility(current.allowMultiPositionSameShift ? View.VISIBLE : View.GONE);

        TextView tvMaxPosLabel = new TextView(this);
        tvMaxPosLabel.setText("Cho phép làm tối đa bao nhiêu vị trí:");
        tvMaxPosLabel.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tvMaxPosLabel.setTextSize(12.5f);
        tvMaxPosLabel.setTypeface(null, Typeface.BOLD);
        maxPosContainer.addView(tvMaxPosLabel);

        final int[] maxPosValues = {2, 3};
        final String[] maxPosLabels = {"2 vị trí", "3 vị trí"};
        Spinner spnMaxPos = new Spinner(this);
        spnMaxPos.setBackgroundResource(R.drawable.bg_shadcn_input);
        spnMaxPos.setAdapter(
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, maxPosLabels));
        int initialIdx = 0;
        for (int i = 0; i < maxPosValues.length; i++) {
            if (maxPosValues[i] == current.maxPositionsPerShift) {
                initialIdx = i;
                break;
            }
        }
        spnMaxPos.setSelection(initialIdx);
        LinearLayout.LayoutParams spLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        spLp.topMargin = 10;
        spnMaxPos.setLayoutParams(spLp);
        maxPosContainer.addView(spnMaxPos);
        form.addView(maxPosContainer);

        cbMultiPos.setOnCheckedChangeListener(
                (btn, isChecked) ->
                        maxPosContainer.setVisibility(isChecked ? View.VISIBLE : View.GONE));

        // Divider
        View spacer = new View(this);
        spacer.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 18));
        form.addView(spacer);

        // Option B: 1 nhân viên làm nhiều ca 1 ngày
        CheckBox cbMultiShiftDay = new CheckBox(this);
        cbMultiShiftDay.setText("1 nhân viên làm nhiều ca 1 ngày");
        cbMultiShiftDay.setTextSize(14f);
        cbMultiShiftDay.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        cbMultiShiftDay.setTypeface(null, Typeface.BOLD);
        cbMultiShiftDay.setChecked(current.allowMultiShiftPerDay);
        form.addView(cbMultiShiftDay);

        View spacer2 = new View(this);
        spacer2.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 14));
        form.addView(spacer2);

        // Option C: Nhiều nhân viên 1 vị trí
        CheckBox cbMultiEmpPos = new CheckBox(this);
        cbMultiEmpPos.setText("Nhiều nhân viên 1 vị trí");
        cbMultiEmpPos.setTextSize(14f);
        cbMultiEmpPos.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        cbMultiEmpPos.setTypeface(null, Typeface.BOLD);
        cbMultiEmpPos.setChecked(current.allowMultiEmployeeSamePosition);
        form.addView(cbMultiEmpPos);

        // Strict time-overlap explanation note
        TextView tvNote = new TextView(this);
        tvNote.setText(
                "Lưu ý: Hệ thống luôn tự động chặn các ca bị trùng khung giờ (ví dụ Ca 1: 06:00–11:30 và Ca Gãy: 09:00–15:00) và focus ngay vào ô nhập sau bị lỗi.");
        tvNote.setTextColor(ContextCompat.getColor(this, R.color.primary_dark));
        tvNote.setTextSize(11.5f);
        tvNote.setBackgroundResource(R.drawable.bg_banner_teal);
        tvNote.setPadding(24, 16, 24, 16);
        LinearLayout.LayoutParams nLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nLp.topMargin = 22;
        tvNote.setLayoutParams(nLp);
        form.addView(tvNote);

        new AlertDialog.Builder(this)
                .setTitle("Tùy chỉnh ca & lịch")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Lưu tùy chỉnh",
                        (d, w) -> {
                            int chosenMax = maxPosValues[spnMaxPos.getSelectedItemPosition()];
                            saveRosterSettings(
                                    new RosterConflictValidator.RosterSettings(
                                            cbMultiPos.isChecked(),
                                            chosenMax,
                                            cbMultiShiftDay.isChecked(),
                                            cbMultiEmpPos.isChecked()));
                            Toast.makeText(this, "Đã lưu tùy chỉnh xếp ca.", Toast.LENGTH_SHORT).show();
                        })
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadBranches();
    }

    private void showWeekStartPickerDialog() {
        LocalDate todayMonday = WeeklyRosterMatrixBuilder.mondayOf(LocalDate.now(AdminUxFormatter.VN_ZONE));
        final List<LocalDate> weekMondays = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        int checkedIndex = 0;

        // Liệt kê từ 26 tuần trước đến 12 tuần tới (39 tuần) theo ngày bắt đầu Thứ 2
        for (int offset = 12; offset >= -26; offset--) {
            LocalDate mon = todayMonday.plusWeeks(offset);
            LocalDate sun = mon.plusDays(6);
            String tag = mon.equals(todayMonday) ? "  •  Tuần này" : "";
            labels.add("T2 " + DD_MM_YYYY.format(mon) + "  (" + DD_MM.format(mon) + " – " + DD_MM.format(sun) + ")" + tag);
            if (mon.equals(currentMonday)) {
                checkedIndex = weekMondays.size();
            }
            weekMondays.add(mon);
        }

        new AlertDialog.Builder(this)
                .setTitle("Chọn ngày bắt đầu tuần (Thứ 2)")
                .setSingleChoiceItems(
                        labels.toArray(new String[0]),
                        checkedIndex,
                        (dialog, which) -> {
                            currentMonday = weekMondays.get(which);
                            dialog.dismiss();
                            loadWeekShifts();
                        })
                .setNeutralButton(
                        "Chọn ngày xa hơn trên lịch...",
                        (dialog, which) -> openCalendarToJumpWeek())
                .setNegativeButton("Đóng", null)
                .show();
    }

    private void openCalendarToJumpWeek() {
        new DatePickerDialog(
                        this,
                        (view, y, m, d) -> {
                            currentMonday = WeeklyRosterMatrixBuilder.mondayOf(LocalDate.of(y, m + 1, d));
                            loadWeekShifts();
                        },
                        currentMonday.getYear(),
                        currentMonday.getMonthValue() - 1,
                        currentMonday.getDayOfMonth())
                .show();
    }

    private void loadBranches() {
        adminApi.getBranches()
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null
                                                    && !res.body().data.isEmpty()) {
                                                branches.clear();
                                                branches.addAll(res.body().data);
                                                if (selectedBranchId == null || findSelectedBranch() == null) {
                                                    selectedBranchId = branches.get(0).id;
                                                }
                                                renderBranchStrip();
                                                loadBranchContextAndShifts();
                                            } else {
                                                Toast.makeText(
                                                                BranchWeeklyRosterActivity.this,
                                                                "Chưa có chi nhánh nào để hiển thị lịch ca.",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                BranchWeeklyRosterActivity.this,
                                                                "Lỗi kết nối máy chủ.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
    }

    private void renderBranchStrip() {
        binding.weeklyMatrixBranchStrip.removeAllViews();
        for (AdminPlatformApi.AdminBranchDto b : branches) {
            boolean active = b.id != null && b.id.equals(selectedBranchId);
            TextView tv = new TextView(this);
            tv.setText(b.name);
            tv.setTextSize(12f);
            tv.setPadding(28, 12, 28, 12);
            tv.setBackgroundResource(active ? R.drawable.bg_pill_teal_solid : R.drawable.bg_pill_neutral);
            tv.setTextColor(ContextCompat.getColor(this, active ? R.color.white : R.color.text_body));
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = 12;
            tv.setLayoutParams(lp);
            tv.setOnClickListener(
                    v -> {
                        selectedBranchId = b.id;
                        renderBranchStrip();
                        renderActiveRulesBadge();
                        loadBranchContextAndShifts();
                    });
            binding.weeklyMatrixBranchStrip.addView(tv);
        }
        updateWeekHeaderLabels();
        renderActiveRulesBadge();
    }

    private void loadBranchContextAndShifts() {
        if (selectedBranchId == null) return;

        if (canManageRoster) {
            adminApi.getUsers(selectedBranchId)
                    .enqueue(
                            new Callback<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>>() {
                                @Override
                                public void onResponse(
                                        @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> call,
                                        @NonNull Response<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> res) {
                                    if (res.isSuccessful()
                                            && res.body() != null
                                            && res.body().data != null) {
                                        assignableUsers.clear();
                                        String myEmail = sessionManager.getUserEmail();
                                        for (AdminPlatformApi.ManagedUserDto u : res.body().data) {
                                            if (u != null
                                                    && u.active
                                                    && AdminAccessPolicy.canAssignShiftTo(
                                                            actorRole, myEmail, u.role, u.email)) {
                                                assignableUsers.add(u);
                                            }
                                        }
                                    }
                                }

                                @Override
                                public void onFailure(
                                        @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> call,
                                        @NonNull Throwable t) {}
                            });
        }

        adminApi.getShiftTemplates(selectedBranchId)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.ShiftTemplateDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ShiftTemplateDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.ShiftTemplateDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            templates.clear();
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                templates.addAll(res.body().data);
                                            }
                                            loadWeekShifts();
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ShiftTemplateDto>>> call,
                                    @NonNull Throwable t) {
                                loadWeekShifts();
                            }
                        });
    }

    private void loadWeekShifts() {
        if (selectedBranchId == null) return;
        updateWeekHeaderLabels();

        Instant from = currentMonday.atStartOfDay(AdminUxFormatter.VN_ZONE).toInstant();
        Instant to = currentMonday.plusDays(7).atStartOfDay(AdminUxFormatter.VN_ZONE).toInstant();

        adminApi.getBranchShiftsInRange(selectedBranchId, from.toString(), to.toString())
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            shifts.clear();
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                shifts.addAll(res.body().data);
                                            }
                                            renderMatrixTable();
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                BranchWeeklyRosterActivity.this,
                                                                "Không thể tải lịch ca tuần.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
    }

    private void updateWeekHeaderLabels() {
        LocalDate sunday = currentMonday.plusDays(6);
        binding.tvWeeklyRangeTitle.setText(
                DD_MM_YYYY.format(currentMonday) + " – " + DD_MM_YYYY.format(sunday) + " ▾");
        AdminPlatformApi.AdminBranchDto branch = findSelectedBranch();
        String bName = branch != null ? branch.name : "Chi nhánh";
        binding.tvWeeklyBranchMeta.setText(bName + " • Chạm chọn nhanh tuần khác");
        binding.tvWeeklyMatrixSubtitle.setText(
                bName + (canManageRoster ? " • Chạm 2 lần vào ô để xếp ca" : " • Xem lịch ca tuần (T2 → CN)"));
    }

    private Map<String, Double> buildCustomSplitHoursMap() {
        Map<String, Double> map = new HashMap<>();
        for (Map.Entry<String, SplitTimeConfig> e : splitConfigsByPos.entrySet()) {
            map.put(e.getKey(), e.getValue().totalHours());
        }
        return map;
    }

    private SplitTimeConfig getOrCreateSplitConfig(String position) {
        String key = position.toLowerCase(Locale.ROOT);
        SplitTimeConfig cfg = splitConfigsByPos.get(key);
        if (cfg == null) {
            cfg = new SplitTimeConfig();
            splitConfigsByPos.put(key, cfg);
        }
        return cfg;
    }

    private void renderMatrixTable() {
        WeeklyRosterMatrixBuilder.Matrix matrix =
                WeeklyRosterMatrixBuilder.build(
                        currentMonday, templates, shifts, buildCustomSplitHoursMap());

        binding.tvWeeklyTotalHours.setText(
                "Tổng giờ tuần: " + WeeklyRosterMatrixBuilder.formatHours(matrix.weeklyTotalHours));
        binding.tvWeeklyTotalShifts.setText(matrix.weeklyTotalShifts + " ca đã xếp");

        binding.containerWeeklyMatrixTable.removeAllViews();

        final int wShift = dp(104);
        final int wPos = dp(76);
        final int wHrs = dp(122);
        final int wDay = dp(112);
        final int rowH = dp(46);

        // 1. Header Row (FIXED — non-interactive)
        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.addView(makeStaticCell("Ca làm việc", wShift, dp(52), COLOR_HEADER_DARK, Color.WHITE, true, 12f));
        headerRow.addView(makeStaticCell("Vị trí", wPos, dp(52), COLOR_HEADER_SUB, Color.WHITE, true, 12f));
        headerRow.addView(makeStaticCell("Giờ/ca", wHrs, dp(52), COLOR_HEADER_SUB, Color.WHITE, true, 11.5f));

        for (int d = 0; d < 7; d++) {
            LocalDate dayDate = currentMonday.plusDays(d);
            LinearLayout dayHeader = new LinearLayout(this);
            dayHeader.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(wDay, dp(52));
            dlp.rightMargin = 1;
            dayHeader.setLayoutParams(dlp);
            dayHeader.setClickable(false);

            TextView tvDow = new TextView(this);
            tvDow.setLayoutParams(new LinearLayout.LayoutParams(wDay, dp(28)));
            tvDow.setBackgroundColor(COLOR_HEADER_DARK);
            tvDow.setTextColor(Color.WHITE);
            tvDow.setTextSize(12f);
            tvDow.setTypeface(null, Typeface.BOLD);
            tvDow.setGravity(Gravity.CENTER);
            tvDow.setText(DAY_HEADERS[d]);
            tvDow.setClickable(false);

            TextView tvDate = new TextView(this);
            tvDate.setLayoutParams(new LinearLayout.LayoutParams(wDay, dp(24)));
            tvDate.setBackgroundColor(COLOR_DATE_BAND);
            tvDate.setTextColor(COLOR_TEXT_DARK);
            tvDate.setTextSize(11f);
            tvDate.setTypeface(null, Typeface.BOLD);
            tvDate.setGravity(Gravity.CENTER);
            tvDate.setText(DD_MM.format(dayDate));
            tvDate.setClickable(false);

            dayHeader.addView(tvDow);
            dayHeader.addView(tvDate);
            headerRow.addView(dayHeader);
        }
        binding.containerWeeklyMatrixTable.addView(headerRow);
        addHorizontalDivider();

        // 2. Shift Blocks (CA SÁNG, CA CHIỀU, CA TỐI, CA ĐÊM, CA GÃY)
        for (WeeklyRosterMatrixBuilder.ShiftBlock block : matrix.blocks) {
            int numRows = block.rows.size();
            if (numRows == 0) continue;
            final boolean isSplitBlock = "SPLIT".equals(block.key);

            LinearLayout blockContainer = new LinearLayout(this);
            blockContainer.setOrientation(LinearLayout.HORIZONTAL);

            // Fixed vertically spanning Shift Block label cell (non-interactive)
            int blockHeight = numRows * rowH + (numRows - 1);
            TextView leftLabel =
                    makeStaticCell(
                            block.title + "\n(" + block.timeSubtitle + ")",
                            wShift,
                            blockHeight,
                            block.headerColor,
                            Color.WHITE,
                            true,
                            11f);
            blockContainer.addView(leftLabel);

            LinearLayout rowsStack = new LinearLayout(this);
            rowsStack.setOrientation(LinearLayout.VERTICAL);

            for (int rIdx = 0; rIdx < numRows; rIdx++) {
                WeeklyRosterMatrixBuilder.PositionRow pRow = block.rows.get(rIdx);
                int rowBg = (rIdx % 2 == 0) ? COLOR_ROW_CREAM : COLOR_ROW_WHITE;

                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.HORIZONTAL);

                // Fixed Position label cell (non-interactive)
                line.addView(makeStaticCell(pRow.position, wPos, rowH, rowBg, COLOR_TEXT_DARK, true, 11.5f));

                // Giờ/ca cell: FIXED for normal shifts; EDITABLE (Giờ/ca + Vào ca / Ra ca) per position for CA GÃY
                if (isSplitBlock) {
                    SplitTimeConfig splitCfg = getOrCreateSplitConfig(pRow.position);
                    LinearLayout splitHrsBox = new LinearLayout(this);
                    LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(wHrs, rowH);
                    shLp.rightMargin = 1;
                    splitHrsBox.setLayoutParams(shLp);
                    splitHrsBox.setOrientation(LinearLayout.HORIZONTAL);
                    splitHrsBox.setGravity(Gravity.CENTER);
                    splitHrsBox.setBackgroundColor(canManageRoster ? 0xFFE6F4F1 : rowBg);
                    splitHrsBox.setPadding(dp(4), dp(2), dp(4), dp(2));

                    TextView tvDur = new TextView(this);
                    tvDur.setText(WeeklyRosterMatrixBuilder.formatHours(splitCfg.totalHours()));
                    tvDur.setTextColor(
                            canManageRoster
                                    ? ContextCompat.getColor(this, R.color.primary_dark)
                                    : COLOR_TEXT_DARK);
                    tvDur.setTextSize(11f);
                    tvDur.setTypeface(null, Typeface.BOLD);

                    TextView tvSep = new TextView(this);
                    tvSep.setText(" | ");
                    tvSep.setTextColor(COLOR_TEXT_MUTED);
                    tvSep.setTextSize(10.5f);

                    TextView tvRange = new TextView(this);
                    tvRange.setText(splitCfg.startTime + "-" + splitCfg.endTime + (canManageRoster ? " ✎" : ""));
                    tvRange.setTextColor(
                            canManageRoster
                                    ? ContextCompat.getColor(this, R.color.primary)
                                    : COLOR_TEXT_MUTED);
                    tvRange.setTextSize(10f);
                    tvRange.setTypeface(null, canManageRoster ? Typeface.BOLD : Typeface.NORMAL);

                    splitHrsBox.addView(tvDur);
                    splitHrsBox.addView(tvSep);
                    splitHrsBox.addView(tvRange);

                    if (canManageRoster) {
                        splitHrsBox.setClickable(true);
                        final String posName = pRow.position;
                        splitHrsBox.setOnClickListener(v -> showEditSplitHoursDialog(posName));
                    } else {
                        splitHrsBox.setClickable(false);
                    }
                    line.addView(splitHrsBox);
                } else {
                    line.addView(
                            makeStaticCell(
                                    WeeklyRosterMatrixBuilder.formatHours(pRow.hoursPerShift),
                                    wHrs,
                                    rowH,
                                    rowBg,
                                    COLOR_TEXT_MUTED,
                                    false,
                                    11f));
                }

                // 7 Day Cells (Interactive: Single-tap shows detail; Double-tap assigns employee!)
                for (int d = 0; d < 7; d++) {
                    List<WeeklyRosterMatrixBuilder.CellEntry> entries = pRow.dayCells.get(d);
                    String cellText = formatCellText(entries);
                    boolean filled = !entries.isEmpty();
                    int cellBg = filled ? (rIdx % 2 == 0 ? 0xFFF0F9F8 : 0xFFE6F4F1) : rowBg;
                    TextView cell =
                            makeStaticCell(
                                    cellText,
                                    wDay,
                                    rowH,
                                    cellBg,
                                    filled ? COLOR_TEXT_DARK : COLOR_TEXT_MUTED,
                                    filled,
                                    entries.size() > 1 || (filled && entries.get(0).splitShift) ? 9.5f : 11f);

                    final LocalDate dayDate = currentMonday.plusDays(d);
                    final String dayLabel = DAY_HEADERS[d];
                    final WeeklyRosterMatrixBuilder.ShiftBlock targetBlock = block;
                    final String targetPosition = pRow.position;

                    if (canManageRoster) {
                        cell.setClickable(true);
                        GestureDetector detector =
                                new GestureDetector(
                                        this,
                                        new GestureDetector.SimpleOnGestureListener() {
                                            @Override
                                            public boolean onDown(@NonNull MotionEvent e) {
                                                return true;
                                            }

                                            @Override
                                            public boolean onSingleTapConfirmed(@NonNull MotionEvent e) {
                                                if (filled) {
                                                    showCellDetailDialog(
                                                            targetBlock.title, targetPosition, dayDate, entries);
                                                } else {
                                                    Toast.makeText(
                                                                    BranchWeeklyRosterActivity.this,
                                                                    "Chạm 2 lần vào ô để xếp nhân viên vào ca này.",
                                                                    Toast.LENGTH_SHORT)
                                                            .show();
                                                }
                                                return true;
                                            }

                                            @Override
                                            public boolean onDoubleTap(@NonNull MotionEvent e) {
                                                // Kiểm tra tùy chỉnh ca TRƯỚC rồi khóa thao tác nếu ô đã có nhân viên
                                                RosterConflictValidator.ValidationResult preCheck =
                                                        RosterConflictValidator.checkCellCanAcceptNewAssignment(
                                                                targetBlock.title,
                                                                targetPosition,
                                                                entries,
                                                                loadRosterSettings());
                                                if (!preCheck.valid) {
                                                    new AlertDialog.Builder(BranchWeeklyRosterActivity.this)
                                                            .setTitle("Đã có nhân viên trong ca")
                                                            .setMessage(preCheck.message)
                                                            .setNeutralButton(
                                                                    "Tùy chỉnh ca",
                                                                    (d, w) -> showRosterSettingsDialog())
                                                            .setPositiveButton("Đóng", null)
                                                            .show();
                                                    return true;
                                                }
                                                showQuickAssignCellDialog(
                                                        targetBlock, targetPosition, dayLabel, dayDate);
                                                return true;
                                            }
                                        });
                        cell.setOnTouchListener((v, event) -> detector.onTouchEvent(event));
                    } else if (filled) {
                        cell.setClickable(true);
                        cell.setOnClickListener(
                                v -> showCellDetailDialog(targetBlock.title, targetPosition, dayDate, entries));
                    }

                    line.addView(cell);
                }

                rowsStack.addView(line);
                if (rIdx < numRows - 1) {
                    View div = new View(this);
                    div.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
                    div.setBackgroundColor(COLOR_GRID_LINE);
                    rowsStack.addView(div);
                }
            }

            blockContainer.addView(rowsStack);
            binding.containerWeeklyMatrixTable.addView(blockContainer);
            addHorizontalDivider();
        }

        // 3. Footer Row 22: TỔNG CA TRONG NGÀY (FIXED — non-interactive)
        LinearLayout totalShiftsRow = new LinearLayout(this);
        totalShiftsRow.setOrientation(LinearLayout.HORIZONTAL);
        totalShiftsRow.addView(
                makeStaticCell("TỔNG CA TRONG NGÀY", wShift + wPos + 1, dp(38), COLOR_HEADER_SUB, Color.WHITE, true, 11f));
        totalShiftsRow.addView(
                makeStaticCell(matrix.weeklyTotalShifts + " ca", wHrs, dp(38), COLOR_SUMMARY_LIGHT, COLOR_TEXT_DARK, true, 10.5f));
        for (int d = 0; d < 7; d++) {
            totalShiftsRow.addView(
                    makeStaticCell(
                            matrix.dailyShiftCounts[d] + " ca",
                            wDay,
                            dp(38),
                            COLOR_SUMMARY_LIGHT,
                            COLOR_TEXT_DARK,
                            true,
                            11.5f));
        }
        binding.containerWeeklyMatrixTable.addView(totalShiftsRow);
        addHorizontalDivider();

        // 4. Footer Row 23: TỔNG GIỜ TRONG NGÀY (FIXED — non-interactive)
        LinearLayout totalHoursRow = new LinearLayout(this);
        totalHoursRow.setOrientation(LinearLayout.HORIZONTAL);
        totalHoursRow.addView(
                makeStaticCell("TỔNG GIỜ TRONG NGÀY", wShift + wPos + 1, dp(40), COLOR_HEADER_DARK, Color.WHITE, true, 11f));
        totalHoursRow.addView(
                makeStaticCell(
                        WeeklyRosterMatrixBuilder.formatHours(matrix.weeklyTotalHours),
                        wHrs,
                        dp(40),
                        COLOR_DATE_BAND,
                        COLOR_TEXT_DARK,
                        true,
                        10.5f));
        for (int d = 0; d < 7; d++) {
            totalHoursRow.addView(
                    makeStaticCell(
                            WeeklyRosterMatrixBuilder.formatHours(matrix.dailyHours[d]),
                            wDay,
                            dp(40),
                            COLOR_DATE_BAND,
                            COLOR_TEXT_DARK,
                            true,
                            11.5f));
        }
        binding.containerWeeklyMatrixTable.addView(totalHoursRow);
    }

    /**
     * Chỉnh thời gian tự do (1 khung: Vào ca / Ra ca) của Ca Gãy cho riêng từng vị trí.
     */
    private void showEditSplitHoursDialog(String position) {
        SplitTimeConfig cfg = getOrCreateSplitConfig(position);

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 24, 48, 12);

        TextView hint = new TextView(this);
        hint.setText("Tự chỉnh khung giờ Ca Gãy cho vị trí " + position + " (chạm vào ô giờ để chọn đồng hồ):");
        hint.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        hint.setTextSize(12f);
        form.addView(hint);

        EditText edtStart = makeTimeField(cfg.startTime);
        EditText edtEnd = makeTimeField(cfg.endTime);
        form.addView(makeTimePairRow("Giờ vào ca", edtStart, "Giờ ra ca", edtEnd));

        new AlertDialog.Builder(this)
                .setTitle("Chỉnh giờ Ca Gãy • " + position)
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Lưu giờ ca gãy",
                        (d, w) -> {
                            String startStr = edtStart.getText().toString().trim();
                            String endStr = edtEnd.getText().toString().trim();
                            try {
                                LocalTime ts = LocalTime.parse(startStr);
                                LocalTime te = LocalTime.parse(endStr);
                                if (!te.isAfter(ts)) {
                                    Toast.makeText(
                                                    this,
                                                    "Giờ ra ca phải sau giờ vào ca.",
                                                    Toast.LENGTH_LONG)
                                            .show();
                                    return;
                                }
                            } catch (Exception ex) {
                                Toast.makeText(this, "Nhập đúng định dạng giờ HH:mm.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            cfg.startTime = startStr;
                            cfg.endTime = endStr;
                            renderMatrixTable();
                            Toast.makeText(
                                            this,
                                            "Đã cập nhật Ca Gãy (" + position + "): "
                                                    + WeeklyRosterMatrixBuilder.formatHours(cfg.totalHours())
                                                    + " ("
                                                    + cfg.timeRangeText()
                                                    + ")",
                                            Toast.LENGTH_SHORT)
                                    .show();
                        })
                .show();
    }

    /**
     * Xếp ca nhanh bằng double-tap vào ô ca trên bảng:
     * - Kiểm tra trùng khung giờ & quy tắc Tùy chỉnh ca theo thời gian thực.
     * - Dù điền tên nhân viên trước rồi chỉnh giờ, hay chỉnh giờ trước rồi mới chọn tên nhân viên,
     *   khi phát hiện xung đột đều báo lỗi rõ ràng và focus trực tiếp vào ô được điền sau.
     */
    private void showQuickAssignCellDialog(
            WeeklyRosterMatrixBuilder.ShiftBlock block,
            String position,
            String dayLabel,
            LocalDate dayDate) {
        if (selectedBranchId == null) return;
        if (assignableUsers.isEmpty()) {
            Toast.makeText(this, "Chi nhánh chưa có nhân viên hợp lệ để xếp ca.", Toast.LENGTH_SHORT).show();
            return;
        }

        final boolean isSplit = "SPLIT".equals(block.key);
        final AdminPlatformApi.ShiftTemplateDto matchedTpl = findTemplateForBlock(block.key);
        final RosterConflictValidator.RosterSettings settings = loadRosterSettings();

        ScrollView scroll = new ScrollView(this);
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 24, 48, 12);
        scroll.addView(form);

        // Khung hiển thị cố định Ngày / Thứ / Ca / Vị trí
        LinearLayout infoBox = new LinearLayout(this);
        infoBox.setOrientation(LinearLayout.VERTICAL);
        infoBox.setBackgroundResource(R.drawable.bg_banner_teal);
        infoBox.setPadding(28, 20, 28, 20);

        TextView tvDayInfo = new TextView(this);
        tvDayInfo.setText(dayLabel + " • " + DD_MM_YYYY.format(dayDate));
        tvDayInfo.setTextColor(ContextCompat.getColor(this, R.color.primary_dark));
        tvDayInfo.setTextSize(14.5f);
        tvDayInfo.setTypeface(null, Typeface.BOLD);

        TextView tvShiftInfo = new TextView(this);
        tvShiftInfo.setText(block.title + " (" + block.timeSubtitle + ")  •  Vị trí: " + position);
        tvShiftInfo.setTextColor(ContextCompat.getColor(this, R.color.text_body));
        tvShiftInfo.setTextSize(12.5f);
        tvShiftInfo.setPadding(0, 6, 0, 0);

        infoBox.addView(tvDayInfo);
        infoBox.addView(tvShiftInfo);
        form.addView(infoBox);

        // Banner cảnh báo xung đột nổi bật ở đầu form
        TextView tvConflictBanner = new TextView(this);
        tvConflictBanner.setBackgroundResource(R.drawable.bg_banner_danger);
        tvConflictBanner.setTextColor(ContextCompat.getColor(this, R.color.danger_dark));
        tvConflictBanner.setTextSize(12f);
        tvConflictBanner.setTypeface(null, Typeface.BOLD);
        tvConflictBanner.setPadding(24, 16, 24, 16);
        LinearLayout.LayoutParams cbLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cbLp.topMargin = 14;
        tvConflictBanner.setLayoutParams(cbLp);
        tvConflictBanner.setVisibility(View.GONE);
        form.addView(tvConflictBanner);

        // Dropdown chọn nhân viên (vị trí 0 = placeholder để hỗ trợ cả 2 thứ tự: điền giờ trước hoặc chọn NV trước)
        TextView lblUser = new TextView(this);
        lblUser.setText("Chọn nhân viên xếp vào ca");
        lblUser.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        lblUser.setTextSize(12f);
        lblUser.setTypeface(null, Typeface.BOLD);
        lblUser.setPadding(0, 20, 0, 6);
        form.addView(lblUser);

        List<String> userLabels = new ArrayList<>();
        userLabels.add("-- Chọn nhân viên --");
        String myEmail = sessionManager.getUserEmail();
        for (int i = 0; i < assignableUsers.size(); i++) {
            AdminPlatformApi.ManagedUserDto u = assignableUsers.get(i);
            boolean isSelf = myEmail != null && u.email != null && myEmail.equalsIgnoreCase(u.email);
            userLabels.add(
                    u.fullName
                            + (isSelf
                                    ? " (Bản thân - Làm bù ca)"
                                    : (u.jobTitle != null && !u.jobTitle.isEmpty() ? " • " + u.jobTitle : "")));
        }

        LinearLayout userPickerBox = new LinearLayout(this);
        userPickerBox.setOrientation(LinearLayout.VERTICAL);
        userPickerBox.setBackgroundResource(R.drawable.bg_shadcn_input);
        userPickerBox.setFocusable(true);
        userPickerBox.setFocusableInTouchMode(true);
        userPickerBox.setPadding(8, 4, 8, 4);

        Spinner spnUser = new Spinner(this);
        spnUser.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, userLabels));
        spnUser.setSelection(0);
        userPickerBox.addView(spnUser);
        form.addView(userPickerBox);

        TextView tvUserFieldError = new TextView(this);
        tvUserFieldError.setTextColor(ContextCompat.getColor(this, R.color.danger));
        tvUserFieldError.setTextSize(11.5f);
        tvUserFieldError.setTypeface(null, Typeface.BOLD);
        tvUserFieldError.setPadding(4, 6, 4, 0);
        tvUserFieldError.setVisibility(View.GONE);
        form.addView(tvUserFieldError);

        // Nếu là CA GÃY: hiển thị 1 khung thời gian tự chỉnh (Giờ vào ca / Giờ ra ca) + nút đồng hồ
        EditText edtSplitStart = null;
        EditText edtSplitEnd = null;
        TextView tvTimeFieldError = null;
        if (isSplit) {
            SplitTimeConfig cfg = getOrCreateSplitConfig(position);
            TextView lblSplit = new TextView(this);
            lblSplit.setText("Thời gian Ca Gãy (nhập HH:mm hoặc chạm biểu tượng đồng hồ)");
            lblSplit.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            lblSplit.setTextSize(12f);
            lblSplit.setTypeface(null, Typeface.BOLD);
            lblSplit.setPadding(0, 20, 0, 4);
            form.addView(lblSplit);

            edtSplitStart = makeTimeField(cfg.startTime);
            edtSplitEnd = makeTimeField(cfg.endTime);
            form.addView(makeTimePairRow("Giờ vào ca", edtSplitStart, "Giờ ra ca", edtSplitEnd));

            tvTimeFieldError = new TextView(this);
            tvTimeFieldError.setTextColor(ContextCompat.getColor(this, R.color.danger));
            tvTimeFieldError.setTextSize(11.5f);
            tvTimeFieldError.setTypeface(null, Typeface.BOLD);
            tvTimeFieldError.setPadding(4, 6, 4, 0);
            tvTimeFieldError.setVisibility(View.GONE);
            form.addView(tvTimeFieldError);
        }

        final EditText fSplitStart = edtSplitStart;
        final EditText fSplitEnd = edtSplitEnd;
        final TextView fTimeFieldError = tvTimeFieldError;
        final int[] lastEditedField = {FIELD_NONE};
        final boolean[] spinnerReady = {false};
        final android.widget.Button[] saveBtnRef = {null};

        final java.util.function.Consumer<Boolean> setSaveEnabled =
                enabled -> {
                    if (saveBtnRef[0] != null) {
                        saveBtnRef[0].setEnabled(enabled);
                        saveBtnRef[0].setAlpha(enabled ? 1.0f : 0.4f);
                    }
                };

        // Helper kiểm tra xung đột, khóa nút "Xếp vào ca" & focus đúng ô nhập sau
        final java.util.function.BiFunction<Boolean, Boolean, Boolean> validateAndFocus =
                (isSubmit, applyFocus) -> {
                    tvConflictBanner.setVisibility(View.GONE);
                    userPickerBox.setBackgroundResource(R.drawable.bg_shadcn_input);
                    tvUserFieldError.setVisibility(View.GONE);
                    if (fSplitStart != null) {
                        fSplitStart.setBackgroundResource(R.drawable.bg_shadcn_input);
                        fSplitStart.setError(null);
                    }
                    if (fSplitEnd != null) {
                        fSplitEnd.setBackgroundResource(R.drawable.bg_shadcn_input);
                        fSplitEnd.setError(null);
                    }
                    if (fTimeFieldError != null) {
                        fTimeFieldError.setVisibility(View.GONE);
                    }

                    // 1. Parse candidate shift time
                    LocalTime candStart;
                    LocalTime candEnd;
                    boolean crossesMidnight;
                    if (isSplit) {
                        String sStart = fSplitStart.getText().toString().trim();
                        String sEnd = fSplitEnd.getText().toString().trim();
                        try {
                            candStart = LocalTime.parse(sStart);
                        } catch (Exception ex) {
                            setSaveEnabled.accept(false);
                            if (isSubmit || sStart.length() >= 5) {
                                String err = "Giờ vào ca chưa đúng định dạng HH:mm (ví dụ 09:00).";
                                tvConflictBanner.setText("⚠ " + err);
                                tvConflictBanner.setVisibility(View.VISIBLE);
                                fSplitStart.setBackgroundResource(R.drawable.bg_banner_danger);
                                fTimeFieldError.setText("⚠ " + err);
                                fTimeFieldError.setVisibility(View.VISIBLE);
                                if (applyFocus) {
                                    fSplitStart.requestFocus();
                                    fSplitStart.setSelection(fSplitStart.length());
                                }
                            }
                            return false;
                        }
                        try {
                            candEnd = LocalTime.parse(sEnd);
                        } catch (Exception ex) {
                            setSaveEnabled.accept(false);
                            if (isSubmit || sEnd.length() >= 5) {
                                String err = "Giờ ra ca chưa đúng định dạng HH:mm (ví dụ 15:00).";
                                tvConflictBanner.setText("⚠ " + err);
                                tvConflictBanner.setVisibility(View.VISIBLE);
                                fSplitEnd.setBackgroundResource(R.drawable.bg_banner_danger);
                                fTimeFieldError.setText("⚠ " + err);
                                fTimeFieldError.setVisibility(View.VISIBLE);
                                if (applyFocus) {
                                    fSplitEnd.requestFocus();
                                    fSplitEnd.setSelection(fSplitEnd.length());
                                }
                            }
                            return false;
                        }
                        if (!candEnd.isAfter(candStart)) {
                            setSaveEnabled.accept(false);
                            String err = "Giờ ra ca phải sau giờ vào ca.";
                            EditText targetField =
                                    lastEditedField[0] == FIELD_START_TIME ? fSplitStart : fSplitEnd;
                            tvConflictBanner.setText("⚠ " + err);
                            tvConflictBanner.setVisibility(View.VISIBLE);
                            targetField.setBackgroundResource(R.drawable.bg_banner_danger);
                            fTimeFieldError.setText("⚠ " + err);
                            fTimeFieldError.setVisibility(View.VISIBLE);
                            if (applyFocus) {
                                targetField.requestFocus();
                                targetField.setSelection(targetField.length());
                            }
                            return false;
                        }
                        crossesMidnight = false;
                    } else {
                        String startHm =
                                matchedTpl != null ? trimHm(matchedTpl.startTime) : defaultStartFor(block.key);
                        String endHm =
                                matchedTpl != null ? trimHm(matchedTpl.endTime) : defaultEndFor(block.key);
                        crossesMidnight =
                                matchedTpl != null ? matchedTpl.crossesMidnight : "NIGHT".equals(block.key);
                        try {
                            candStart = LocalTime.parse(startHm);
                            candEnd = LocalTime.parse(endHm);
                        } catch (Exception ex) {
                            setSaveEnabled.accept(false);
                            return false;
                        }
                    }

                    // 2. Check employee selection
                    int userIdx = spnUser.getSelectedItemPosition();
                    if (userIdx <= 0) {
                        setSaveEnabled.accept(false);
                        if (isSubmit) {
                            String err = "Vui lòng chọn nhân viên để xếp vào ca.";
                            tvConflictBanner.setText("⚠ " + err);
                            tvConflictBanner.setVisibility(View.VISIBLE);
                            userPickerBox.setBackgroundResource(R.drawable.bg_banner_danger);
                            tvUserFieldError.setText("⚠ " + err);
                            tvUserFieldError.setVisibility(View.VISIBLE);
                            if (applyFocus) {
                                userPickerBox.requestFocus();
                            }
                        }
                        return false;
                    }

                    AdminPlatformApi.ManagedUserDto selectedUser = assignableUsers.get(userIdx - 1);

                    // 3. Validate against weekShifts + RosterSettings
                    RosterConflictValidator.ValidationResult vr =
                            RosterConflictValidator.validate(
                                    selectedUser.id,
                                    selectedUser.fullName,
                                    dayDate,
                                    candStart,
                                    candEnd,
                                    crossesMidnight,
                                    position,
                                    shifts,
                                    settings);

                    if (!vr.valid) {
                        setSaveEnabled.accept(false);
                        tvConflictBanner.setText("⚠ " + vr.message);
                        tvConflictBanner.setVisibility(View.VISIBLE);

                        // Focus & báo lỗi ĐÚNG vào ô được điền sau (tên nhân viên hoặc khung giờ)
                        if (isSplit && lastEditedField[0] == FIELD_START_TIME) {
                            fSplitStart.setBackgroundResource(R.drawable.bg_banner_danger);
                            fTimeFieldError.setText("⚠ Lỗi tại ô Giờ vào ca: " + vr.message);
                            fTimeFieldError.setVisibility(View.VISIBLE);
                            if (applyFocus) {
                                fSplitStart.requestFocus();
                                fSplitStart.setSelection(fSplitStart.length());
                                scroll.post(() -> scroll.smoothScrollTo(0, fSplitStart.getTop()));
                            }
                        } else if (isSplit && lastEditedField[0] == FIELD_END_TIME) {
                            fSplitEnd.setBackgroundResource(R.drawable.bg_banner_danger);
                            fTimeFieldError.setText("⚠ Lỗi tại ô Giờ ra ca: " + vr.message);
                            fTimeFieldError.setVisibility(View.VISIBLE);
                            if (applyFocus) {
                                fSplitEnd.requestFocus();
                                fSplitEnd.setSelection(fSplitEnd.length());
                                scroll.post(() -> scroll.smoothScrollTo(0, fSplitEnd.getTop()));
                            }
                        } else {
                            userPickerBox.setBackgroundResource(R.drawable.bg_banner_danger);
                            tvUserFieldError.setText("⚠ Lỗi tại ô Nhân viên: " + vr.message);
                            tvUserFieldError.setVisibility(View.VISIBLE);
                            if (applyFocus) {
                                userPickerBox.requestFocus();
                                scroll.post(() -> scroll.smoothScrollTo(0, userPickerBox.getTop()));
                            }
                        }
                        return false;
                    }
                    setSaveEnabled.accept(true);
                    return true;
                };

        // Listener 1: Chọn nhân viên -> đánh dấu FIELD_USER là ô điền sau & kiểm tra ngay
        spnUser.setOnItemSelectedListener(
                new AdapterView.OnItemSelectedListener() {
                    @Override
                    public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                        if (!spinnerReady[0]) {
                            spinnerReady[0] = true;
                            return;
                        }
                        if (pos > 0) {
                            lastEditedField[0] = FIELD_USER;
                            validateAndFocus.apply(false, true);
                        } else {
                            setSaveEnabled.accept(false);
                            tvConflictBanner.setVisibility(View.GONE);
                            userPickerBox.setBackgroundResource(R.drawable.bg_shadcn_input);
                            tvUserFieldError.setVisibility(View.GONE);
                        }
                    }

                    @Override
                    public void onNothingSelected(AdapterView<?> parent) {}
                });

        // Listener 2: Sửa giờ vào ca / giờ ra ca -> đánh dấu ô giờ tương ứng là ô điền sau & kiểm tra ngay
        if (isSplit) {
            fSplitStart.addTextChangedListener(
                    new TextWatcher() {
                        @Override
                        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                        @Override
                        public void onTextChanged(CharSequence s, int start, int before, int count) {}

                        @Override
                        public void afterTextChanged(Editable s) {
                            lastEditedField[0] = FIELD_START_TIME;
                            validateAndFocus.apply(false, true);
                        }
                    });
            fSplitEnd.addTextChangedListener(
                    new TextWatcher() {
                        @Override
                        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

                        @Override
                        public void onTextChanged(CharSequence s, int start, int before, int count) {}

                        @Override
                        public void afterTextChanged(Editable s) {
                            lastEditedField[0] = FIELD_END_TIME;
                            validateAndFocus.apply(false, true);
                        }
                    });
        }

        AlertDialog dialog =
                new AlertDialog.Builder(this)
                        .setTitle("Xếp ca nhanh")
                        .setView(scroll)
                        .setNegativeButton("Hủy", null)
                        .setPositiveButton("Xếp vào ca", null)
                        .create();
        dialog.show();

        // Khóa nút "Xếp vào ca" cho tới khi chọn nhân viên hợp lệ (không vi phạm tùy chỉnh ca)
        saveBtnRef[0] = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        setSaveEnabled.accept(false);

        // Override positive button so conflicts keep the dialog open & focused on the last-edited field
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            if (!validateAndFocus.apply(true, true)) {
                                return;
                            }
                            AdminPlatformApi.ManagedUserDto selectedUser =
                                    assignableUsers.get(spnUser.getSelectedItemPosition() - 1);
                            String dateIso = dayDate.toString();

                            String[] isoRange;
                            if (isSplit) {
                                String sStart = fSplitStart.getText().toString().trim();
                                String sEnd = fSplitEnd.getText().toString().trim();
                                try {
                                    isoRange = AdminUxFormatter.buildShiftIsoRange(dateIso, sStart, sEnd, false);
                                } catch (Exception ex) {
                                    tvConflictBanner.setText("⚠ Vui lòng nhập giờ HH:mm hợp lệ.");
                                    tvConflictBanner.setVisibility(View.VISIBLE);
                                    return;
                                }
                                SplitTimeConfig cfg = getOrCreateSplitConfig(position);
                                cfg.startTime = sStart;
                                cfg.endTime = sEnd;
                            } else {
                                String startHm =
                                        matchedTpl != null ? trimHm(matchedTpl.startTime) : defaultStartFor(block.key);
                                String endHm =
                                        matchedTpl != null ? trimHm(matchedTpl.endTime) : defaultEndFor(block.key);
                                boolean midnight =
                                        matchedTpl != null ? matchedTpl.crossesMidnight : "NIGHT".equals(block.key);
                                try {
                                    isoRange = AdminUxFormatter.buildShiftIsoRange(dateIso, startHm, endHm, midnight);
                                } catch (Exception ex) {
                                    tvConflictBanner.setText("⚠ Không thể tính khung giờ cho ca này.");
                                    tvConflictBanner.setVisibility(View.VISIBLE);
                                    return;
                                }
                            }

                            AdminPlatformApi.RosterItemRequest item =
                                    new AdminPlatformApi.RosterItemRequest(
                                            selectedUser.id,
                                            selectedBranchId,
                                            matchedTpl != null ? matchedTpl.id : null,
                                            isoRange[0],
                                            isoRange[1],
                                            position,
                                            settings.allowMultiPositionSameShift,
                                            settings.maxPositionsPerShift,
                                            settings.allowMultiEmployeeSamePosition);
                            adminApi.bulkAssignRoster(
                                            new AdminPlatformApi.BulkRosterRequest(
                                                    Collections.singletonList(item)))
                                    .enqueue(
                                            assignCallback(
                                                    selectedUser.fullName,
                                                    position,
                                                    dialog,
                                                    tvConflictBanner,
                                                    isSplit,
                                                    lastEditedField[0],
                                                    userPickerBox,
                                                    tvUserFieldError,
                                                    fSplitStart,
                                                    fSplitEnd,
                                                    fTimeFieldError));
                        });
    }

    private Callback<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> assignCallback(
            String empName,
            String position,
            AlertDialog dialog,
            TextView tvConflictBanner,
            boolean isSplit,
            int lastField,
            LinearLayout userPickerBox,
            TextView tvUserFieldError,
            EditText edtSplitStart,
            EditText edtSplitEnd,
            TextView tvTimeFieldError) {
        return new Callback<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>>() {
            @Override
            public void onResponse(
                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> call,
                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> res) {
                runOnUiThread(
                        () -> {
                            if (res.isSuccessful()) {
                                if (dialog != null && dialog.isShowing()) {
                                    dialog.dismiss();
                                }
                                Toast.makeText(
                                                BranchWeeklyRosterActivity.this,
                                                "Đã xếp " + empName + " vào vị trí " + position + ".",
                                                Toast.LENGTH_SHORT)
                                        .show();
                                loadWeekShifts();
                            } else {
                                String msg =
                                        AdminApiErrorParser.extractMessage(
                                                res, "Không thể xếp ca (kiểm tra trùng ca).");
                                if (dialog != null && dialog.isShowing() && tvConflictBanner != null) {
                                    tvConflictBanner.setText("⚠ " + msg);
                                    tvConflictBanner.setVisibility(View.VISIBLE);
                                    if (isSplit && lastField == FIELD_START_TIME && edtSplitStart != null) {
                                        edtSplitStart.setBackgroundResource(R.drawable.bg_banner_danger);
                                        edtSplitStart.requestFocus();
                                        if (tvTimeFieldError != null) {
                                            tvTimeFieldError.setText("⚠ Lỗi tại ô Giờ vào ca: " + msg);
                                            tvTimeFieldError.setVisibility(View.VISIBLE);
                                        }
                                    } else if (isSplit && lastField == FIELD_END_TIME && edtSplitEnd != null) {
                                        edtSplitEnd.setBackgroundResource(R.drawable.bg_banner_danger);
                                        edtSplitEnd.requestFocus();
                                        if (tvTimeFieldError != null) {
                                            tvTimeFieldError.setText("⚠ Lỗi tại ô Giờ ra ca: " + msg);
                                            tvTimeFieldError.setVisibility(View.VISIBLE);
                                        }
                                    } else if (userPickerBox != null) {
                                        userPickerBox.setBackgroundResource(R.drawable.bg_banner_danger);
                                        userPickerBox.requestFocus();
                                        if (tvUserFieldError != null) {
                                            tvUserFieldError.setText("⚠ " + msg);
                                            tvUserFieldError.setVisibility(View.VISIBLE);
                                        }
                                    }
                                } else {
                                    Toast.makeText(BranchWeeklyRosterActivity.this, msg, Toast.LENGTH_LONG).show();
                                }
                            }
                        });
            }

            @Override
            public void onFailure(
                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> call,
                    @NonNull Throwable t) {
                runOnUiThread(
                        () ->
                                Toast.makeText(
                                                BranchWeeklyRosterActivity.this,
                                                "Lỗi kết nối máy chủ.",
                                                Toast.LENGTH_SHORT)
                                        .show());
            }
        };
    }

    private AdminPlatformApi.ShiftTemplateDto findTemplateForBlock(String blockKey) {
        for (AdminPlatformApi.ShiftTemplateDto t : templates) {
            if (t == null) continue;
            int startHr = 8;
            if (t.startTime != null && t.startTime.length() >= 2) {
                try {
                    startHr = Integer.parseInt(t.startTime.substring(0, 2));
                } catch (Exception ignored) {}
            }
            String key = WeeklyRosterMatrixBuilder.classifyBlockKey(t.name, t.shiftPattern, t.crossesMidnight, startHr);
            if (blockKey.equals(key)) return t;
        }
        return null;
    }

    private static String defaultStartFor(String blockKey) {
        if ("AFTERNOON".equals(blockKey)) return "11:30";
        if ("EVENING".equals(blockKey)) return "17:00";
        if ("NIGHT".equals(blockKey)) return "22:00";
        return "06:00";
    }

    private static String defaultEndFor(String blockKey) {
        if ("AFTERNOON".equals(blockKey)) return "17:00";
        if ("EVENING".equals(blockKey)) return "22:00";
        if ("NIGHT".equals(blockKey)) return "06:00";
        return "11:30";
    }

    private static String trimHm(String raw) {
        if (raw == null) return "08:00";
        return raw.length() >= 5 ? raw.substring(0, 5) : raw;
    }

    private EditText makeTimeField(String defaultVal) {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT);
        et.setBackgroundResource(R.drawable.bg_shadcn_input);
        et.setPadding(20, 14, 20, 14);
        et.setText(defaultVal);
        et.setTextSize(14f);
        et.setSingleLine(true);
        return et;
    }

    private LinearLayout makeTimePairRow(String label1, EditText edt1, String label2, EditText edt2) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 10, 0, 4);

        row.addView(makeTimeColumn(label1, edt1, true));
        row.addView(makeTimeColumn(label2, edt2, false));
        return row;
    }

    private LinearLayout makeTimeColumn(String label, EditText edt, boolean addRightMargin) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams colLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (addRightMargin) colLp.rightMargin = 14;
        col.setLayoutParams(colLp);

        TextView lbl = new TextView(this);
        lbl.setText(label);
        lbl.setTextSize(11f);
        lbl.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        lbl.setPadding(0, 0, 0, 4);
        col.addView(lbl);

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);

        edt.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        inputRow.addView(edt);

        TextView btnClock = new TextView(this);
        btnClock.setText("🕒");
        btnClock.setTextSize(15f);
        btnClock.setGravity(Gravity.CENTER);
        btnClock.setBackgroundResource(R.drawable.bg_pill_neutral);
        btnClock.setPadding(16, 12, 16, 12);
        LinearLayout.LayoutParams clkLp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clkLp.leftMargin = 6;
        btnClock.setLayoutParams(clkLp);
        btnClock.setOnClickListener(v -> openTimePickerFor(edt));
        inputRow.addView(btnClock);

        col.addView(inputRow);
        return col;
    }

    private void openTimePickerFor(EditText target) {
        int hour = 8;
        int minute = 0;
        try {
            String[] parts = target.getText().toString().trim().split(":");
            hour = Integer.parseInt(parts[0]);
            minute = Integer.parseInt(parts[1]);
        } catch (Exception ignored) {}
        new TimePickerDialog(
                        this,
                        (view, h, m) -> target.setText(String.format(Locale.ROOT, "%02d:%02d", h, m)),
                        hour,
                        minute,
                        true)
                .show();
    }

    private String formatCellText(List<WeeklyRosterMatrixBuilder.CellEntry> entries) {
        if (entries == null || entries.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < entries.size(); i++) {
            WeeklyRosterMatrixBuilder.CellEntry e = entries.get(i);
            if (i > 0) sb.append("\n");
            sb.append(e.employeeName);
            if (e.splitShift && e.timeRange != null && !e.timeRange.isEmpty()) {
                sb.append("\n(").append(e.timeRange).append(")");
            }
        }
        return sb.toString();
    }

    private void showCellDetailDialog(
            String blockTitle,
            String position,
            LocalDate dayDate,
            List<WeeklyRosterMatrixBuilder.CellEntry> entries) {
        ScrollView scroll = new ScrollView(this);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(44, 24, 44, 12);
        scroll.addView(container);

        final AlertDialog[] dialogRef = new AlertDialog[1];
        boolean singleEntryCanDelete =
                canManageRoster
                        && entries.size() == 1
                        && entries.get(0).shiftId != null
                        && !entries.get(0).shiftId.trim().isEmpty();

        for (int i = 0; i < entries.size(); i++) {
            WeeklyRosterMatrixBuilder.CellEntry e = entries.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setGravity(Gravity.CENTER_VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card_zinc);
            card.setPadding(28, 22, 28, 22);
            LinearLayout.LayoutParams cLp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) cLp.topMargin = 16;
            card.setLayoutParams(cLp);

            LinearLayout infoCol = new LinearLayout(this);
            infoCol.setOrientation(LinearLayout.VERTICAL);
            infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvName = new TextView(this);
            tvName.setText(e.employeeName);
            tvName.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            tvName.setTextSize(15f);
            tvName.setTypeface(null, Typeface.BOLD);
            infoCol.addView(tvName);

            TextView tvMeta = new TextView(this);
            tvMeta.setText(
                    "• Vị trí: " + e.position
                            + "\n• Ca: " + e.shiftTitle
                            + "\n• Khung giờ: " + e.timeRange
                            + "\n• Thời lượng: " + WeeklyRosterMatrixBuilder.formatHours(e.hours));
            tvMeta.setTextColor(ContextCompat.getColor(this, R.color.text_body));
            tvMeta.setTextSize(13f);
            tvMeta.setPadding(0, 8, 0, 0);
            infoCol.addView(tvMeta);
            card.addView(infoCol);

            // Khi có nhiều nhân viên trong 1 ô: mỗi nhân viên có nút "Xóa" màu đỏ nằm bên phải
            if (canManageRoster
                    && entries.size() > 1
                    && e.shiftId != null
                    && !e.shiftId.trim().isEmpty()) {
                TextView btnRowDelete = new TextView(this);
                btnRowDelete.setText("Xóa");
                btnRowDelete.setTextColor(ContextCompat.getColor(this, R.color.danger_dark));
                btnRowDelete.setTextSize(13f);
                btnRowDelete.setTypeface(null, Typeface.BOLD);
                btnRowDelete.setBackgroundResource(R.drawable.bg_banner_danger);
                btnRowDelete.setPadding(28, 16, 28, 16);
                LinearLayout.LayoutParams dLp =
                        new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                dLp.leftMargin = 16;
                btnRowDelete.setLayoutParams(dLp);
                btnRowDelete.setOnClickListener(v -> deleteShiftFromRoster(e, dialogRef[0]));
                card.addView(btnRowDelete);
            }

            container.addView(card);
        }

        AlertDialog.Builder builder =
                new AlertDialog.Builder(this)
                        .setTitle(blockTitle + " • " + position + " (" + DD_MM_YYYY.format(dayDate) + ")")
                        .setView(scroll);

        if (singleEntryCanDelete) {
            WeeklyRosterMatrixBuilder.CellEntry only = entries.get(0);
            builder.setNegativeButton("Đóng", null);
            builder.setPositiveButton("Xóa", (d, w) -> deleteShiftFromRoster(only, null));
        } else {
            builder.setPositiveButton("Đóng", null);
        }

        AlertDialog dialog = builder.create();
        dialogRef[0] = dialog;
        dialog.show();

        if (singleEntryCanDelete) {
            android.widget.Button btnDel = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (btnDel != null) {
                btnDel.setTextColor(ContextCompat.getColor(this, R.color.danger));
                btnDel.setTypeface(null, Typeface.BOLD);
            }
        }
    }

    private void deleteShiftFromRoster(
            WeeklyRosterMatrixBuilder.CellEntry entry, AlertDialog dialogToClose) {
        if (entry == null || entry.shiftId == null || entry.shiftId.trim().isEmpty()) return;
        adminApi.cancelShift(entry.shiftId)
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.BranchWorkShiftDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.BranchWorkShiftDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.BranchWorkShiftDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()) {
                                                if (dialogToClose != null && dialogToClose.isShowing()) {
                                                    dialogToClose.dismiss();
                                                }
                                                Toast.makeText(
                                                                BranchWeeklyRosterActivity.this,
                                                                "Đã xóa " + entry.employeeName + " khỏi ca.",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                                loadWeekShifts();
                                            } else {
                                                Toast.makeText(
                                                                BranchWeeklyRosterActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        res, "Không thể xóa nhân viên khỏi ca này."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.BranchWorkShiftDto>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                BranchWeeklyRosterActivity.this,
                                                                "Lỗi kết nối máy chủ.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
    }

    private TextView makeStaticCell(
            String text, int widthPx, int heightPx, int bgColor, int textColor, boolean bold, float sp) {
        TextView tv = new TextView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(widthPx, heightPx);
        lp.rightMargin = 1;
        tv.setLayoutParams(lp);
        tv.setBackgroundColor(bgColor);
        tv.setTextColor(textColor);
        tv.setTextSize(sp);
        if (bold) tv.setTypeface(null, Typeface.BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(4), dp(2), dp(4), dp(2));
        tv.setMaxLines(3);
        tv.setText(text);
        tv.setClickable(false);
        return tv;
    }

    private void addHorizontalDivider() {
        View div = new View(this);
        div.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 1));
        div.setBackgroundColor(COLOR_GRID_LINE);
        binding.containerWeeklyMatrixTable.addView(div);
    }

    private AdminPlatformApi.AdminBranchDto findSelectedBranch() {
        if (selectedBranchId == null) return null;
        for (AdminPlatformApi.AdminBranchDto b : branches) {
            if (selectedBranchId.equals(b.id)) return b;
        }
        return null;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
