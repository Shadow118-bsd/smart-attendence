package com.smartattendance.mobile.features.admin;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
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
import com.smartattendance.mobile.databinding.ActivityAdminRosterBinding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Quản lý Mẫu ca (6 loại ca + chính sách nghỉ) và Xếp ca hàng loạt cho nhân viên theo chi nhánh.
 */
public class AdminRosterActivity extends AppCompatActivity {

    private static final String[] PATTERN_CODES = {
        "FIXED", "MINI_SHIFT", "SPLIT_SHIFT", "ROTATING", "OPEN_SHIFT", "FLEXTIME"
    };
    private static final String[] PATTERN_LABELS = {
        "Ca cố định (Hành chính)",
        "Ca ngắn 4h–6h (Part-time)",
        "Ca gãy (Tách phân đoạn)",
        "Ca xoay (Sáng/Chiều/Đêm)",
        "Ca mở (Tự đăng ký)",
        "Giờ linh hoạt (Flextime)"
    };
    private static final String[] BREAK_CODES = {"NONE", "FLEXIBLE_DURATION", "FIXED_WINDOW"};
    private static final String[] BREAK_LABELS = {
        "Không nghỉ giữa ca", "Nghỉ linh hoạt (tối đa 15p)", "Nghỉ trưa cố định (12:00–13:30)"
    };

    private ActivityAdminRosterBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;
    private String actorRole;

    private final List<AdminPlatformApi.AdminBranchDto> branches = new ArrayList<>();
    private final List<AdminPlatformApi.ShiftTemplateDto> templates = new ArrayList<>();
    private final List<AdminPlatformApi.BranchWorkShiftDto> shifts = new ArrayList<>();
    private final List<AdminPlatformApi.ManagedUserDto> branchUsers = new ArrayList<>();

    private String selectedBranchId;
    private boolean showTemplatesTab = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminRosterBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        actorRole = sessionManager.getUserRole();
        adminApi = ApiClient.createAdminApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);

        binding.btnBackAdminRoster.setOnClickListener(v -> finish());
        binding.sectionRosterActions.setVisibility(
                AdminAccessPolicy.canManageRoster(actorRole) ? View.VISIBLE : View.GONE);
        binding.btnAssignSplitShift.setVisibility(
                AdminAccessPolicy.canManageRoster(actorRole) ? View.VISIBLE : View.GONE);

        binding.tabRosterShifts.setOnClickListener(
                v -> {
                    showTemplatesTab = false;
                    styleTabs();
                    renderContent();
                });
        binding.tabRosterTemplates.setOnClickListener(
                v -> {
                    showTemplatesTab = true;
                    styleTabs();
                    renderContent();
                });

        binding.btnCreateTemplate.setOnClickListener(v -> showCreateTemplateDialog());
        binding.btnAssignShift.setOnClickListener(v -> showAssignShiftDialog());
        binding.btnAssignSplitShift.setOnClickListener(v -> showAssignSplitShiftDialog());
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadBranches();
    }

    private void styleTabs() {
        binding.tabRosterShifts.setBackgroundResource(
                showTemplatesTab ? 0 : R.drawable.bg_segmented_active);
        binding.tabRosterShifts.setTextColor(
                ContextCompat.getColor(
                        this, showTemplatesTab ? R.color.text_secondary : R.color.text_primary));
        binding.tabRosterTemplates.setBackgroundResource(
                showTemplatesTab ? R.drawable.bg_segmented_active : 0);
        binding.tabRosterTemplates.setTextColor(
                ContextCompat.getColor(
                        this, showTemplatesTab ? R.color.text_primary : R.color.text_secondary));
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
                                                if (selectedBranchId == null) {
                                                    selectedBranchId = branches.get(0).id;
                                                }
                                                renderBranchStrip();
                                                loadBranchData();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void renderBranchStrip() {
        binding.rosterBranchStrip.removeAllViews();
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
                        loadBranchData();
                    });
            binding.rosterBranchStrip.addView(tv);
        }
    }

    private void loadBranchData() {
        if (selectedBranchId == null) return;

        adminApi.getShiftTemplates(selectedBranchId)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.ShiftTemplateDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ShiftTemplateDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.ShiftTemplateDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                templates.clear();
                                                templates.addAll(res.body().data);
                                                binding.tabRosterTemplates.setText(
                                                        "Mẫu ca (" + templates.size() + ")");
                                                if (showTemplatesTab) renderContent();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ShiftTemplateDto>>> call,
                                    @NonNull Throwable t) {}
                        });

        adminApi.getBranchShifts(selectedBranchId)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                shifts.clear();
                                                shifts.addAll(res.body().data);
                                                binding.tabRosterShifts.setText(
                                                        "Ca đã xếp (" + shifts.size() + ")");
                                                if (!showTemplatesTab) renderContent();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> call,
                                    @NonNull Throwable t) {}
                        });

        adminApi.getUsers(selectedBranchId)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> res) {
                                if (res.isSuccessful() && res.body() != null && res.body().data != null) {
                                    branchUsers.clear();
                                    branchUsers.addAll(res.body().data);
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void renderContent() {
        binding.containerRosterContent.removeAllViews();
        if (showTemplatesTab) {
            if (templates.isEmpty()) {
                addEmpty("Chi nhánh chưa có mẫu ca nào. Bấm '+ Tạo mẫu ca' để khởi tạo.");
                return;
            }
            for (AdminPlatformApi.ShiftTemplateDto t : templates) {
                LinearLayout card = makeCard();
                addTitle(card, t.name + "  (" + trimHm(t.startTime) + " – " + trimHm(t.endTime) + ")");
                addSub(
                        card,
                        AdminUxFormatter.formatShiftPattern(t.shiftPattern)
                                + "  •  "
                                + AdminUxFormatter.formatBreakPolicy(t.breakPolicy)
                                + (t.crossesMidnight ? "  •  Qua 00:00" : ""));
                binding.containerRosterContent.addView(card);
            }
        } else {
            if (shifts.isEmpty()) {
                addEmpty("Chưa có ca làm việc nào được xếp cho chi nhánh này.");
                return;
            }
            for (AdminPlatformApi.BranchWorkShiftDto s : shifts) {
                LinearLayout card = makeCard();
                String splitBadge = (s.splitGroupId != null && !s.splitGroupId.isEmpty()) ? " [Ca gãy]" : "";
                addTitle(
                        card,
                        (s.employeeName != null ? s.employeeName : "Nhân sự")
                                + "  •  "
                                + (s.title != null ? s.title : "Ca làm việc")
                                + splitBadge);
                addSub(
                        card,
                        AdminUxFormatter.formatIsoToShortVn(s.scheduledStartAt)
                                + "  →  "
                                + AdminUxFormatter.formatIsoToShortVn(s.scheduledEndAt)
                                + "  •  "
                                + AdminUxFormatter.formatBreakPolicy(s.breakPolicy));
                binding.containerRosterContent.addView(card);
            }
        }
    }

    private void showCreateTemplateDialog() {
        if (selectedBranchId == null) return;
        AdminPlatformApi.AdminBranchDto branch = findSelectedBranch();

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 28, 48, 12);

        EditText edtName = makeInput("Tên mẫu ca (VD: Ca Tối Cafe)", InputType.TYPE_CLASS_TEXT);
        EditText edtStart = makeInput("Giờ bắt đầu (HH:mm)", InputType.TYPE_CLASS_TEXT);
        edtStart.setText("14:00");
        EditText edtEnd = makeInput("Giờ kết thúc (HH:mm)", InputType.TYPE_CLASS_TEXT);
        edtEnd.setText("18:00");

        Spinner spnPattern = new Spinner(this);
        spnPattern.setAdapter(
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, PATTERN_LABELS));
        Spinner spnBreak = new Spinner(this);
        spnBreak.setAdapter(
                new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, BREAK_LABELS));

        CheckBox chkMidnight = new CheckBox(this);
        chkMidnight.setText("Ca đêm xuyên qua 00:00");

        form.addView(edtName);
        form.addView(edtStart);
        form.addView(edtEnd);
        form.addView(spnPattern);
        form.addView(spnBreak);
        form.addView(chkMidnight);

        new AlertDialog.Builder(this)
                .setTitle("Tạo mẫu ca mới")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Lưu mẫu ca",
                        (d, w) -> {
                            String name = edtName.getText().toString().trim();
                            String start = edtStart.getText().toString().trim();
                            String end = edtEnd.getText().toString().trim();
                            if (name.isEmpty() || start.length() < 5 || end.length() < 5) {
                                Toast.makeText(this, "Nhập tên mẫu ca và giờ theo dạng HH:mm.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            String pattern = PATTERN_CODES[spnPattern.getSelectedItemPosition()];
                            String breakPol = BREAK_CODES[spnBreak.getSelectedItemPosition()];
                            String bStart = "FIXED_WINDOW".equals(breakPol) ? "12:00" : null;
                            String bEnd = "FIXED_WINDOW".equals(breakPol) ? "13:30" : null;
                            Integer maxBreak = "FLEXIBLE_DURATION".equals(breakPol) ? 15 : null;

                            AdminPlatformApi.CreateShiftTemplateRequest req =
                                    new AdminPlatformApi.CreateShiftTemplateRequest(
                                            name,
                                            selectedBranchId,
                                            branch != null ? branch.branchType : "CAFE",
                                            pattern,
                                            480,
                                            start,
                                            end,
                                            chkMidnight.isChecked(),
                                            breakPol,
                                            bStart,
                                            bEnd,
                                            maxBreak,
                                            true,
                                            3);
                            adminApi.createShiftTemplate(req)
                                    .enqueue(
                                            new Callback<ApiEnvelope<AdminPlatformApi.ShiftTemplateDto>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.ShiftTemplateDto>> call,
                                                        @NonNull Response<ApiEnvelope<AdminPlatformApi.ShiftTemplateDto>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()) {
                                                                    Toast.makeText(
                                                                                    AdminRosterActivity.this,
                                                                                    "Đã tạo mẫu ca mới thành công.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show();
                                                                    loadBranchData();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminRosterActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res, "Không thể tạo mẫu ca."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.ShiftTemplateDto>> call,
                                                        @NonNull Throwable t) {
                                                    runOnUiThread(
                                                            () ->
                                                                    Toast.makeText(
                                                                                    AdminRosterActivity.this,
                                                                                    "Lỗi kết nối máy chủ.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show());
                                                }
                                            });
                        })
                .show();
    }

    private void showAssignShiftDialog() {
        if (selectedBranchId == null) return;
        if (branchUsers.isEmpty()) {
            Toast.makeText(this, "Chi nhánh chưa có nhân sự nào để xếp ca.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (templates.isEmpty()) {
            Toast.makeText(this, "Vui lòng tạo ít nhất 1 mẫu ca trước khi xếp ca.", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 28, 48, 12);

        List<String> userLabels = new ArrayList<>();
        for (AdminPlatformApi.ManagedUserDto u : branchUsers) {
            userLabels.add(u.fullName + " (" + u.employeeCode + ")");
        }
        Spinner spnUser = new Spinner(this);
        spnUser.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, userLabels));

        List<String> tplLabels = new ArrayList<>();
        for (AdminPlatformApi.ShiftTemplateDto t : templates) {
            tplLabels.add(t.name + " (" + trimHm(t.startTime) + "–" + trimHm(t.endTime) + ")");
        }
        Spinner spnTpl = new Spinner(this);
        spnTpl.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, tplLabels));

        EditText edtDate = makeInput("Ngày làm việc (YYYY-MM-DD)", InputType.TYPE_CLASS_TEXT);
        edtDate.setText(AdminUxFormatter.todayDateString());

        form.addView(spnUser);
        form.addView(spnTpl);
        form.addView(edtDate);

        new AlertDialog.Builder(this)
                .setTitle("Xếp ca làm việc")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Gán ca",
                        (d, w) -> {
                            AdminPlatformApi.ManagedUserDto u =
                                    branchUsers.get(spnUser.getSelectedItemPosition());
                            AdminPlatformApi.ShiftTemplateDto t =
                                    templates.get(spnTpl.getSelectedItemPosition());
                            String[] isoRange;
                            try {
                                isoRange =
                                        AdminUxFormatter.buildShiftIsoRange(
                                                edtDate.getText().toString(),
                                                t.startTime,
                                                t.endTime,
                                                t.crossesMidnight);
                            } catch (Exception ex) {
                                Toast.makeText(this, "Ngày làm việc cần đúng định dạng YYYY-MM-DD.", Toast.LENGTH_SHORT).show();
                                return;
                            }

                            AdminPlatformApi.RosterItemRequest item =
                                    new AdminPlatformApi.RosterItemRequest(
                                            u.id, selectedBranchId, t.id, isoRange[0], isoRange[1]);
                            adminApi.bulkAssignRoster(
                                            new AdminPlatformApi.BulkRosterRequest(
                                                    Collections.singletonList(item)))
                                    .enqueue(
                                            new Callback<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> call,
                                                        @NonNull Response<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()) {
                                                                    Toast.makeText(
                                                                                    AdminRosterActivity.this,
                                                                                    "Đã xếp ca thành công cho " + u.fullName + ".",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show();
                                                                    loadBranchData();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminRosterActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res, "Xung đột ca làm việc."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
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
                                                                                    AdminRosterActivity.this,
                                                                                    "Lỗi kết nối máy chủ.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show());
                                                }
                                            });
                        })
                .show();
    }

    private void showAssignSplitShiftDialog() {
        if (selectedBranchId == null) return;
        if (branchUsers.isEmpty()) {
            Toast.makeText(this, "Chi nhánh chưa có nhân sự nào để xếp ca gãy.", Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 24, 48, 12);

        List<String> userLabels = new ArrayList<>();
        for (AdminPlatformApi.ManagedUserDto u : branchUsers) {
            userLabels.add(
                    (u.displayNameWithTitle != null && !u.displayNameWithTitle.isEmpty())
                            ? u.displayNameWithTitle
                            : u.fullName);
        }
        Spinner spnUser = new Spinner(this);
        spnUser.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, userLabels));

        EditText edtDate = makeInput("Ngày làm việc (YYYY-MM-DD)", InputType.TYPE_CLASS_TEXT);
        edtDate.setText(AdminUxFormatter.todayDateString());
        EditText edtS1Start = makeInput("Khung 1 bắt đầu (VD: 07:00)", InputType.TYPE_CLASS_TEXT);
        edtS1Start.setText("07:00");
        EditText edtS1End = makeInput("Khung 1 kết thúc (VD: 11:00)", InputType.TYPE_CLASS_TEXT);
        edtS1End.setText("11:00");
        EditText edtS2Start = makeInput("Khung 2 bắt đầu (VD: 17:00)", InputType.TYPE_CLASS_TEXT);
        edtS2Start.setText("17:00");
        EditText edtS2End = makeInput("Khung 2 kết thúc (VD: 21:00)", InputType.TYPE_CLASS_TEXT);
        edtS2End.setText("21:00");

        form.addView(spnUser);
        form.addView(edtDate);
        form.addView(edtS1Start);
        form.addView(edtS1End);
        form.addView(edtS2Start);
        form.addView(edtS2End);

        new AlertDialog.Builder(this)
                .setTitle("Xếp Ca Gãy (2 khung giờ trong ngày)")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Lưu ca gãy",
                        (d, w) -> {
                            AdminPlatformApi.ManagedUserDto u = branchUsers.get(spnUser.getSelectedItemPosition());
                            String[] seg1;
                            String[] seg2;
                            try {
                                String dateStr = edtDate.getText().toString().trim();
                                seg1 = AdminUxFormatter.buildShiftIsoRange(
                                        dateStr, edtS1Start.getText().toString(), edtS1End.getText().toString(), false);
                                seg2 = AdminUxFormatter.buildShiftIsoRange(
                                        dateStr, edtS2Start.getText().toString(), edtS2End.getText().toString(), false);
                            } catch (Exception ex) {
                                Toast.makeText(this, "Vui lòng nhập ngày YYYY-MM-DD và giờ HH:mm hợp lệ.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            adminApi.assignSplitShift(
                                            new AdminPlatformApi.AssignSplitShiftRequest(
                                                    u.id, selectedBranchId, null, seg1[0], seg1[1], seg2[0], seg2[1]))
                                    .enqueue(
                                            new Callback<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> call,
                                                        @NonNull Response<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()) {
                                                                    Toast.makeText(
                                                                                    AdminRosterActivity.this,
                                                                                    "Đã xếp Ca Gãy (2 khung giờ) cho " + u.fullName + ".",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show();
                                                                    loadBranchData();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminRosterActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res, "Không thể xếp ca gãy."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<List<AdminPlatformApi.BranchWorkShiftDto>>> call,
                                                        @NonNull Throwable t) {
                                                    runOnUiThread(
                                                            () -> Toast.makeText(AdminRosterActivity.this, "Lỗi kết nối máy chủ.", Toast.LENGTH_SHORT).show());
                                                }
                                            });
                        })
                .show();
    }

    private AdminPlatformApi.AdminBranchDto findSelectedBranch() {
        for (AdminPlatformApi.AdminBranchDto b : branches) {
            if (b.id != null && b.id.equals(selectedBranchId)) return b;
        }
        return null;
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_zinc);
        card.setPadding(36, 28, 36, 28);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 20;
        card.setLayoutParams(lp);
        return card;
    }

    private void addTitle(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
        tv.setTextSize(14.5f);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        parent.addView(tv);
    }

    private void addSub(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_body));
        tv.setTextSize(12.5f);
        tv.setPadding(0, 8, 0, 0);
        parent.addView(tv);
    }

    private void addEmpty(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
        tv.setPadding(8, 20, 8, 20);
        binding.containerRosterContent.addView(tv);
    }

    private EditText makeInput(String hint, int inputType) {
        EditText edt = new EditText(this);
        edt.setHint(hint);
        edt.setInputType(inputType);
        edt.setTextSize(14f);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = 14;
        edt.setLayoutParams(lp);
        return edt;
    }

    private static String trimHm(String raw) {
        if (raw == null) return "08:00";
        return raw.length() >= 5 ? raw.substring(0, 5) : raw;
    }
}
