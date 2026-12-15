package com.smartattendance.mobile.features.admin;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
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
import com.smartattendance.mobile.databinding.ActivityAdminUsersBinding;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

/**
 * Quản lý nhân sự, phân quyền RBAC/ABAC, Mã mời chi nhánh 1h, duyệt gia nhập,
 * hủy liên kết chi nhánh & duyệt Reset thiết bị 1:1 trên Android.
 */
public class AdminUsersActivity extends AppCompatActivity {

    private static final String[] FILTER_CODES = {"ALL", "EMPLOYEE", "MANAGER", "ACCOUNTANT", "HR", "OWNER"};
    private static final String[] FILTER_LABELS = {"Tất cả", "Nhân viên", "Quản lý", "Kế toán", "Nhân sự", "Chủ hệ thống"};

    private static final String[] EMP_TYPE_CODES = {"HOURLY_SHIFT", "MONTHLY_FIXED"};
    private static final String[] EMP_TYPE_LABELS = {"Lương giờ / Theo ca (Part-time)", "Lương tháng cố định (Full-time)"};

    private ActivityAdminUsersBinding binding;
    private SecureSessionManager sessionManager;
    private AdminPlatformApi adminApi;
    private String actorRole;
    private String selectedRoleFilter = "ALL";

    private final List<AdminPlatformApi.ManagedUserDto> allUsers = new ArrayList<>();
    private final List<AdminPlatformApi.AdminBranchDto> branches = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityAdminUsersBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SecureSessionManager(this);
        actorRole = sessionManager.getUserRole();
        adminApi = ApiClient.createAdminApi(this, sessionManager, ApiClient.DEFAULT_BASE_URL);

        binding.btnBackAdminUsers.setOnClickListener(v -> finish());

        boolean canCreate = AdminAccessPolicy.canCreateOrEditUsers(actorRole);
        boolean canInvite = AdminAccessPolicy.canManageBranchInvites(actorRole);
        binding.btnAddUser.setVisibility(canCreate ? View.VISIBLE : View.GONE);
        binding.sectionBranchInvites.setVisibility(canInvite ? View.VISIBLE : View.GONE);
        if (!canCreate) {
            binding.tvUsersRoleHint.setText(
                    canInvite
                            ? "Quản lý chi nhánh: tạo mã mời 1h, duyệt gia nhập & reset máy"
                            : "Chế độ chỉ xem danh sách nhân sự");
        }

        binding.btnAddUser.setOnClickListener(v -> showCreateUserDialog());
        binding.btnGenerateInviteCode.setOnClickListener(v -> showCreateInviteDialog());
        binding.btnViewJoinRequests.setOnClickListener(v -> showPendingJoinRequestsDialog());
        renderFilterChips();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadBranchesAndUsers();
    }

    private void renderFilterChips() {
        binding.userRoleFilterStrip.removeAllViews();
        for (int i = 0; i < FILTER_CODES.length; i++) {
            final String code = FILTER_CODES[i];
            boolean active = code.equals(selectedRoleFilter);
            TextView tv = new TextView(this);
            tv.setText(FILTER_LABELS[i]);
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
                        selectedRoleFilter = code;
                        renderFilterChips();
                        renderUsers();
                    });
            binding.userRoleFilterStrip.addView(tv);
        }
    }

    private void loadBranchesAndUsers() {
        adminApi.getBranches()
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> res) {
                                if (res.isSuccessful() && res.body() != null && res.body().data != null) {
                                    branches.clear();
                                    branches.addAll(res.body().data);
                                }
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.AdminBranchDto>>> call,
                                    @NonNull Throwable t) {}
                        });

        adminApi.getUsers(null)
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()
                                                    && res.body() != null
                                                    && res.body().data != null) {
                                                allUsers.clear();
                                                allUsers.addAll(res.body().data);
                                                renderUsers();
                                            } else {
                                                Toast.makeText(
                                                                AdminUsersActivity.this,
                                                                AdminApiErrorParser.extractMessage(
                                                                        res, "Không thể tải danh sách nhân sự."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.ManagedUserDto>>> call,
                                    @NonNull Throwable t) {
                                runOnUiThread(
                                        () ->
                                                Toast.makeText(
                                                                AdminUsersActivity.this,
                                                                "Lỗi kết nối máy chủ.",
                                                                Toast.LENGTH_SHORT)
                                                        .show());
                            }
                        });
    }

    private void renderUsers() {
        binding.containerUsersList.removeAllViews();
        int shown = 0;
        boolean canEdit = AdminAccessPolicy.canCreateOrEditUsers(actorRole);
        boolean canReset = AdminAccessPolicy.canApproveDeviceReset(actorRole);
        boolean canUnlink = AdminAccessPolicy.canManageBranchInvites(actorRole);

        for (AdminPlatformApi.ManagedUserDto u : allUsers) {
            if (!"ALL".equals(selectedRoleFilter)
                    && (u.role == null || !u.role.equalsIgnoreCase(selectedRoleFilter))) {
                continue;
            }
            shown++;

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card_zinc);
            card.setPadding(36, 30, 36, 30);
            LinearLayout.LayoutParams lp =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = 22;
            card.setLayoutParams(lp);

            String titleText =
                    (u.displayNameWithTitle != null && !u.displayNameWithTitle.isEmpty())
                            ? u.displayNameWithTitle
                            : u.fullName;
            TextView name = new TextView(this);
            name.setText(titleText + " (" + (u.employeeCode != null ? u.employeeCode : "NV") + ")");
            name.setTextColor(ContextCompat.getColor(this, R.color.text_primary));
            name.setTextSize(15f);
            name.setTypeface(null, android.graphics.Typeface.BOLD);
            card.addView(name);

            String rateLine =
                    u.hourlyRate != null
                            ? "  •  " + AdminUxFormatter.formatHourlyRate(u.hourlyRate)
                            : "";
            String lockBadge = u.branchLocked ? "  •  Khóa 1 chi nhánh" : "";
            TextView meta = new TextView(this);
            meta.setText(
                    u.email
                            + "\n"
                            + AdminUxFormatter.formatRole(u.role)
                            + "  •  "
                            + AdminUxFormatter.formatEmploymentType(u.employmentType)
                            + rateLine
                            + "\nChi nhánh: "
                            + (u.defaultBranchName != null && !u.defaultBranchName.isEmpty()
                                    ? u.defaultBranchName
                                    : "Chưa gán")
                            + lockBadge);
            meta.setTextColor(ContextCompat.getColor(this, R.color.text_body));
            meta.setTextSize(12.5f);
            meta.setPadding(0, 8, 0, 0);
            card.addView(meta);

            if (canEdit || canReset || (canUnlink && u.defaultBranchId != null && !u.defaultBranchId.isEmpty())) {
                LinearLayout actions = new LinearLayout(this);
                actions.setOrientation(LinearLayout.HORIZONTAL);
                actions.setPadding(0, 18, 0, 0);

                boolean hasPrev = false;
                if (canEdit) {
                    actions.addView(makeActionChip("Sửa quyền/Lương", R.drawable.bg_pill_teal, R.color.primary, false, v -> showEditUserDialog(u)));
                    hasPrev = true;
                }
                if (canReset) {
                    actions.addView(makeActionChip("Reset máy", R.drawable.bg_pill_warning, R.color.warning_dark, hasPrev, v -> confirmResetDevice(u)));
                    hasPrev = true;
                }
                if (canUnlink && u.defaultBranchId != null && !u.defaultBranchId.isEmpty() && !"OWNER".equalsIgnoreCase(u.role)) {
                    actions.addView(makeActionChip("Hủy chi nhánh", R.drawable.bg_pill_neutral, R.color.text_body, hasPrev, v -> showUnlinkBranchDialog(u)));
                }
                card.addView(actions);
            }

            binding.containerUsersList.addView(card);
        }

        binding.tvUsersCount.setText("Danh sách tài khoản (" + shown + ")");
        if (shown == 0) {
            TextView empty = new TextView(this);
            empty.setText("Không có tài khoản nào phù hợp bộ lọc hiện tại.");
            empty.setTextColor(ContextCompat.getColor(this, R.color.text_secondary));
            empty.setPadding(8, 16, 8, 16);
            binding.containerUsersList.addView(empty);
        }
    }

    private TextView makeActionChip(
            String text, int bgRes, int colorRes, boolean leftMargin, View.OnClickListener listener) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setBackgroundResource(bgRes);
        tv.setTextColor(ContextCompat.getColor(this, colorRes));
        tv.setTextSize(11.5f);
        tv.setTypeface(null, android.graphics.Typeface.BOLD);
        tv.setPadding(20, 10, 20, 10);
        LinearLayout.LayoutParams rlp =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (leftMargin) rlp.leftMargin = 12;
        tv.setLayoutParams(rlp);
        tv.setOnClickListener(listener);
        return tv;
    }

    private void showCreateInviteDialog() {
        if (branches.isEmpty()) {
            Toast.makeText(this, "Chưa có chi nhánh nào để tạo mã mời.", Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 28, 48, 12);

        List<String> branchNames = new ArrayList<>();
        for (AdminPlatformApi.AdminBranchDto b : branches) branchNames.add(b.name);
        Spinner spnBranch = new Spinner(this);
        spnBranch.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, branchNames));

        CheckBox chkApproval = new CheckBox(this);
        chkApproval.setChecked(true);
        chkApproval.setText("Yêu cầu Quản lý / Chủ duyệt trước khi vào chi nhánh");

        form.addView(spnBranch);
        form.addView(chkApproval);

        new AlertDialog.Builder(this)
                .setTitle("Tạo mã mời chi nhánh (Hiệu lực 1 giờ)")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Tạo mã ngay",
                        (d, w) -> {
                            String branchId = branches.get(spnBranch.getSelectedItemPosition()).id;
                            adminApi.createBranchInvite(
                                            branchId,
                                            new AdminPlatformApi.CreateBranchInviteRequest(chkApproval.isChecked()))
                                    .enqueue(
                                            new Callback<ApiEnvelope<AdminPlatformApi.BranchInviteDto>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.BranchInviteDto>> call,
                                                        @NonNull Response<ApiEnvelope<AdminPlatformApi.BranchInviteDto>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()
                                                                        && res.body() != null
                                                                        && res.body().data != null) {
                                                                    AdminPlatformApi.BranchInviteDto inv = res.body().data;
                                                                    copyToClipboard(inv.code);
                                                                    new AlertDialog.Builder(AdminUsersActivity.this)
                                                                            .setTitle("Mã mời chi nhánh (60 phút)")
                                                                            .setMessage(
                                                                                    "Chi nhánh: "
                                                                                            + inv.branchName
                                                                                            + "\nMã mời: "
                                                                                            + inv.code
                                                                                            + "\nHết hạn lúc: "
                                                                                            + AdminUxFormatter.formatIsoToShortVn(inv.expiresAt)
                                                                                            + "\n\n(Đã tự động sao chép mã vào bộ nhớ tạm để gửi cho nhân viên)")
                                                                            .setPositiveButton("Đóng", null)
                                                                            .show();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminUsersActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res, "Không thể tạo mã mời."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.BranchInviteDto>> call,
                                                        @NonNull Throwable t) {}
                                            });
                        })
                .show();
    }

    private void showPendingJoinRequestsDialog() {
        adminApi.getJoinRequests(null, "PENDING")
                .enqueue(
                        new Callback<ApiEnvelope<List<AdminPlatformApi.MemberJoinLogDto>>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.MemberJoinLogDto>>> call,
                                    @NonNull Response<ApiEnvelope<List<AdminPlatformApi.MemberJoinLogDto>>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (!res.isSuccessful() || res.body() == null || res.body().data == null) {
                                                Toast.makeText(AdminUsersActivity.this, "Không tải được danh sách chờ duyệt.", Toast.LENGTH_SHORT).show();
                                                return;
                                            }
                                            List<AdminPlatformApi.MemberJoinLogDto> list = res.body().data;
                                            if (list.isEmpty()) {
                                                Toast.makeText(AdminUsersActivity.this, "Hiện không có nhân viên nào chờ duyệt gia nhập.", Toast.LENGTH_SHORT).show();
                                                return;
                                            }
                                            String[] items = new String[list.size()];
                                            for (int i = 0; i < list.size(); i++) {
                                                AdminPlatformApi.MemberJoinLogDto r = list.get(i);
                                                items[i] = r.displayNameWithTitle + " • " + r.branchName + " (" + r.inviteCode + ")";
                                            }
                                            new AlertDialog.Builder(AdminUsersActivity.this)
                                                    .setTitle("Yêu cầu gia nhập chờ duyệt (" + list.size() + ")")
                                                    .setItems(items, (d, idx) -> showDecideJoinDialog(list.get(idx)))
                                                    .setNegativeButton("Đóng", null)
                                                    .show();
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<List<AdminPlatformApi.MemberJoinLogDto>>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void showDecideJoinDialog(AdminPlatformApi.MemberJoinLogDto req) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 24, 48, 12);

        EditText edtRate = makeInput("Đơn giá lương giờ (VD: 20000 hoặc 25000)", InputType.TYPE_CLASS_NUMBER);
        edtRate.setText("20000");
        EditText edtTitle = makeInput("Chức danh (VD: Barista / Thu ngân)", InputType.TYPE_CLASS_TEXT);
        if (req.jobTitle != null) edtTitle.setText(req.jobTitle);
        EditText edtReason = makeInput("Ghi chú duyệt / từ chối", InputType.TYPE_CLASS_TEXT);

        form.addView(edtRate);
        form.addView(edtTitle);
        form.addView(edtReason);

        new AlertDialog.Builder(this)
                .setTitle("Duyệt gia nhập • " + req.fullName)
                .setMessage("Chi nhánh: " + req.branchName + "\nEmail: " + req.email + "\nMã mời: " + req.inviteCode)
                .setView(form)
                .setNeutralButton("Hủy", null)
                .setNegativeButton(
                        "Từ chối",
                        (d, w) -> submitJoinDecision(req.id, "REJECT", null, null, edtReason.getText().toString().trim()))
                .setPositiveButton(
                        "Phê duyệt vào quán",
                        (d, w) -> {
                            BigDecimal rate = parseOptionalDecimal(edtRate.getText().toString().trim());
                            submitJoinDecision(req.id, "APPROVE", rate, edtTitle.getText().toString().trim(), edtReason.getText().toString().trim());
                        })
                .show();
    }

    private void submitJoinDecision(String joinLogId, String decision, BigDecimal rate, String title, String reason) {
        adminApi.decideJoinRequest(
                        joinLogId,
                        new AdminPlatformApi.DecideJoinRequest(
                                decision, reason, rate, title == null || title.isEmpty() ? null : title))
                .enqueue(
                        new Callback<ApiEnvelope<AdminPlatformApi.MemberJoinLogDto>>() {
                            @Override
                            public void onResponse(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.MemberJoinLogDto>> call,
                                    @NonNull Response<ApiEnvelope<AdminPlatformApi.MemberJoinLogDto>> res) {
                                runOnUiThread(
                                        () -> {
                                            if (res.isSuccessful()) {
                                                Toast.makeText(
                                                                AdminUsersActivity.this,
                                                                "APPROVE".equals(decision)
                                                                        ? "Đã duyệt nhân viên vào chi nhánh."
                                                                        : "Đã từ chối yêu cầu gia nhập.",
                                                                Toast.LENGTH_SHORT)
                                                        .show();
                                                loadBranchesAndUsers();
                                            } else {
                                                Toast.makeText(
                                                                AdminUsersActivity.this,
                                                                AdminApiErrorParser.extractMessage(res, "Không thể xử lý yêu cầu."),
                                                                Toast.LENGTH_LONG)
                                                        .show();
                                            }
                                        });
                            }

                            @Override
                            public void onFailure(
                                    @NonNull Call<ApiEnvelope<AdminPlatformApi.MemberJoinLogDto>> call,
                                    @NonNull Throwable t) {}
                        });
    }

    private void showUnlinkBranchDialog(AdminPlatformApi.ManagedUserDto user) {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 24, 48, 12);

        EditText edtReason = makeInput("Lý do hủy liên kết chi nhánh (BẮT BUỘC)", InputType.TYPE_CLASS_TEXT);
        CheckBox chkDeactivate = new CheckBox(this);
        chkDeactivate.setText("Khóa luôn tài khoản đăng nhập (nhân viên nghỉ việc)");

        form.addView(edtReason);
        form.addView(chkDeactivate);

        new AlertDialog.Builder(this)
                .setTitle("Hủy liên kết chi nhánh • " + user.fullName)
                .setMessage("Nhân viên sẽ được mở khóa khỏi " + user.defaultBranchName + " và có thể tham gia chi nhánh khác.")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Xác nhận hủy liên kết",
                        (d, w) -> {
                            String reason = edtReason.getText().toString().trim();
                            if (reason.isEmpty()) {
                                Toast.makeText(this, "Vui lòng nhập lý do hủy liên kết.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            adminApi.unlinkBranchMember(
                                            user.id,
                                            new AdminPlatformApi.UnlinkBranchRequest(reason, chkDeactivate.isChecked()))
                                    .enqueue(
                                            new Callback<ApiEnvelope<AdminPlatformApi.MemberJoinLogDto>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.MemberJoinLogDto>> call,
                                                        @NonNull Response<ApiEnvelope<AdminPlatformApi.MemberJoinLogDto>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()) {
                                                                    Toast.makeText(AdminUsersActivity.this, "Đã hủy liên kết chi nhánh.", Toast.LENGTH_SHORT).show();
                                                                    loadBranchesAndUsers();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminUsersActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(res, "Không thể hủy liên kết."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.MemberJoinLogDto>> call,
                                                        @NonNull Throwable t) {}
                                            });
                        })
                .show();
    }

    private void showCreateUserDialog() {
        List<String> assignableRoles = AdminAccessPolicy.assignableRolesFor(actorRole);
        if (assignableRoles.isEmpty()) return;

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 28, 48, 12);

        EditText edtName = makeInput("Họ và tên", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PERSON_NAME);
        EditText edtJobTitle = makeInput("Chức danh (VD: Barista / Thu ngân)", InputType.TYPE_CLASS_TEXT);
        EditText edtHourlyRate = makeInput("Lương giờ VNĐ/h (tùy chọn, VD: 25000)", InputType.TYPE_CLASS_NUMBER);
        EditText edtEmail = makeInput("Email đăng nhập", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText edtPass = makeInput("Mật khẩu (tối thiểu 6 ký tự)", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        edtPass.setText("123456");

        List<String> roleLabels = new ArrayList<>();
        for (String r : assignableRoles) roleLabels.add(AdminUxFormatter.formatRole(r));
        Spinner spnRole = new Spinner(this);
        spnRole.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, roleLabels));

        Spinner spnEmpType = new Spinner(this);
        spnEmpType.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, EMP_TYPE_LABELS));

        List<String> branchNames = new ArrayList<>();
        for (AdminPlatformApi.AdminBranchDto b : branches) branchNames.add(b.name);
        if (branchNames.isEmpty()) branchNames.add("Chi nhánh mặc định");
        Spinner spnBranch = new Spinner(this);
        spnBranch.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, branchNames));

        form.addView(edtName);
        form.addView(edtJobTitle);
        form.addView(edtHourlyRate);
        form.addView(edtEmail);
        form.addView(edtPass);
        form.addView(spnRole);
        form.addView(spnEmpType);
        form.addView(spnBranch);

        new AlertDialog.Builder(this)
                .setTitle("Cấp tài khoản nhân sự mới")
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Tạo tài khoản",
                        (d, w) -> {
                            String name = edtName.getText().toString().trim();
                            String email = edtEmail.getText().toString().trim();
                            String pass = edtPass.getText().toString();
                            if (name.isEmpty() || email.isEmpty() || pass.length() < 6) {
                                Toast.makeText(this, "Nhập đủ họ tên, email và mật khẩu từ 6 ký tự.", Toast.LENGTH_SHORT).show();
                                return;
                            }
                            String targetRole = assignableRoles.get(spnRole.getSelectedItemPosition());
                            String empType = EMP_TYPE_CODES[spnEmpType.getSelectedItemPosition()];
                            String branchId =
                                    branches.isEmpty()
                                            ? null
                                            : branches.get(spnBranch.getSelectedItemPosition()).id;
                            BigDecimal rate = parseOptionalDecimal(edtHourlyRate.getText().toString().trim());
                            String jobTitle = edtJobTitle.getText().toString().trim();

                            adminApi.createUser(
                                            new AdminPlatformApi.CreateUserRequest(
                                                    name, email, pass, targetRole, empType, branchId,
                                                    rate, jobTitle.isEmpty() ? null : jobTitle, null))
                                    .enqueue(
                                            new Callback<ApiEnvelope<AdminPlatformApi.ManagedUserDto>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.ManagedUserDto>> call,
                                                        @NonNull Response<ApiEnvelope<AdminPlatformApi.ManagedUserDto>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()) {
                                                                    Toast.makeText(
                                                                                    AdminUsersActivity.this,
                                                                                    "Đã tạo tài khoản thành công.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show();
                                                                    loadBranchesAndUsers();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminUsersActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res, "Không thể tạo tài khoản."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.ManagedUserDto>> call,
                                                        @NonNull Throwable t) {
                                                    runOnUiThread(
                                                            () ->
                                                                    Toast.makeText(
                                                                                    AdminUsersActivity.this,
                                                                                    "Lỗi kết nối máy chủ.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show());
                                                }
                                            });
                        })
                .show();
    }

    private void showEditUserDialog(AdminPlatformApi.ManagedUserDto user) {
        List<String> assignableRoles = AdminAccessPolicy.assignableRolesFor(actorRole);
        if (assignableRoles.isEmpty()) return;

        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(48, 28, 48, 12);

        List<String> roleLabels = new ArrayList<>();
        int selectedRoleIdx = 0;
        for (int i = 0; i < assignableRoles.size(); i++) {
            roleLabels.add(AdminUxFormatter.formatRole(assignableRoles.get(i)));
            if (assignableRoles.get(i).equalsIgnoreCase(user.role)) selectedRoleIdx = i;
        }
        Spinner spnRole = new Spinner(this);
        spnRole.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, roleLabels));
        spnRole.setSelection(selectedRoleIdx);

        Spinner spnEmpType = new Spinner(this);
        spnEmpType.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, EMP_TYPE_LABELS));
        spnEmpType.setSelection("HOURLY_SHIFT".equalsIgnoreCase(user.employmentType) ? 0 : 1);

        List<String> branchNames = new ArrayList<>();
        int selectedBranchIdx = 0;
        for (int i = 0; i < branches.size(); i++) {
            branchNames.add(branches.get(i).name);
            if (branches.get(i).id != null && branches.get(i).id.equals(user.defaultBranchId)) {
                selectedBranchIdx = i;
            }
        }
        if (branchNames.isEmpty()) branchNames.add("Chi nhánh hiện tại");
        Spinner spnBranch = new Spinner(this);
        spnBranch.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, branchNames));
        spnBranch.setSelection(selectedBranchIdx);

        EditText edtJobTitle = makeInput("Chức danh (VD: Barista)", InputType.TYPE_CLASS_TEXT);
        if (user.jobTitle != null) edtJobTitle.setText(user.jobTitle);
        EditText edtHourlyRate = makeInput("Lương giờ VNĐ/h (VD: 25000)", InputType.TYPE_CLASS_NUMBER);
        if (user.hourlyRate != null) edtHourlyRate.setText(user.hourlyRate.toBigInteger().toString());

        form.addView(spnRole);
        form.addView(spnEmpType);
        form.addView(spnBranch);
        form.addView(edtJobTitle);
        form.addView(edtHourlyRate);

        new AlertDialog.Builder(this)
                .setTitle("Cập nhật quyền & lương • " + user.fullName)
                .setView(form)
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Lưu thay đổi",
                        (d, w) -> {
                            String newRole = assignableRoles.get(spnRole.getSelectedItemPosition());
                            String newEmpType = EMP_TYPE_CODES[spnEmpType.getSelectedItemPosition()];
                            String newBranchId =
                                    branches.isEmpty()
                                            ? user.defaultBranchId
                                            : branches.get(spnBranch.getSelectedItemPosition()).id;
                            BigDecimal rate = parseOptionalDecimal(edtHourlyRate.getText().toString().trim());
                            String title = edtJobTitle.getText().toString().trim();

                            adminApi.updateUserAccess(
                                            user.id,
                                            new AdminPlatformApi.UpdateUserAccessRequest(
                                                    newRole, newEmpType, newBranchId, true,
                                                    null, rate, title))
                                    .enqueue(
                                            new Callback<ApiEnvelope<AdminPlatformApi.ManagedUserDto>>() {
                                                @Override
                                                public void onResponse(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.ManagedUserDto>> call,
                                                        @NonNull Response<ApiEnvelope<AdminPlatformApi.ManagedUserDto>> res) {
                                                    runOnUiThread(
                                                            () -> {
                                                                if (res.isSuccessful()) {
                                                                    Toast.makeText(
                                                                                    AdminUsersActivity.this,
                                                                                    "Đã cập nhật phân quyền thành công.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show();
                                                                    loadBranchesAndUsers();
                                                                } else {
                                                                    Toast.makeText(
                                                                                    AdminUsersActivity.this,
                                                                                    AdminApiErrorParser.extractMessage(
                                                                                            res, "Không thể cập nhật quyền."),
                                                                                    Toast.LENGTH_LONG)
                                                                            .show();
                                                                }
                                                            });
                                                }

                                                @Override
                                                public void onFailure(
                                                        @NonNull Call<ApiEnvelope<AdminPlatformApi.ManagedUserDto>> call,
                                                        @NonNull Throwable t) {
                                                    runOnUiThread(
                                                            () ->
                                                                    Toast.makeText(
                                                                                    AdminUsersActivity.this,
                                                                                    "Lỗi kết nối máy chủ.",
                                                                                    Toast.LENGTH_SHORT)
                                                                            .show());
                                                }
                                            });
                        })
                .show();
    }

    private void confirmResetDevice(AdminPlatformApi.ManagedUserDto user) {
        new AlertDialog.Builder(this)
                .setTitle("Duyệt mở khóa thiết bị")
                .setMessage(
                        "Thu hồi thiết bị cũ của "
                                + user.fullName
                                + " để cho phép đăng nhập trên điện thoại mới?")
                .setNegativeButton("Hủy", null)
                .setPositiveButton(
                        "Xác nhận Reset",
                        (d, w) ->
                                adminApi.approveDeviceReset(user.id)
                                        .enqueue(
                                                new Callback<ApiEnvelope<Map<String, Object>>>() {
                                                    @Override
                                                    public void onResponse(
                                                            @NonNull Call<ApiEnvelope<Map<String, Object>>> call,
                                                            @NonNull Response<ApiEnvelope<Map<String, Object>>> res) {
                                                        runOnUiThread(
                                                                () -> {
                                                                    if (res.isSuccessful()) {
                                                                        Toast.makeText(
                                                                                        AdminUsersActivity.this,
                                                                                        "Đã mở khóa & reset thiết bị cho "
                                                                                                + user.fullName
                                                                                                + ".",
                                                                                        Toast.LENGTH_LONG)
                                                                                .show();
                                                                    } else {
                                                                        Toast.makeText(
                                                                                        AdminUsersActivity.this,
                                                                                        AdminApiErrorParser.extractMessage(
                                                                                                res,
                                                                                                "Không thể reset thiết bị."),
                                                                                        Toast.LENGTH_LONG)
                                                                                .show();
                                                                    }
                                                                });
                                                    }

                                                    @Override
                                                    public void onFailure(
                                                            @NonNull Call<ApiEnvelope<Map<String, Object>>> call,
                                                            @NonNull Throwable t) {
                                                        runOnUiThread(
                                                                () ->
                                                                        Toast.makeText(
                                                                                        AdminUsersActivity.this,
                                                                                        "Lỗi kết nối máy chủ.",
                                                                                        Toast.LENGTH_SHORT)
                                                                                .show());
                                                    }
                                                }))
                .show();
    }

    private void copyToClipboard(String text) {
        ClipboardManager cb = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cb != null && text != null) {
            cb.setPrimaryClip(ClipData.newPlainText("Mã mời chi nhánh", text));
        }
    }

    private static BigDecimal parseOptionalDecimal(String raw) {
        if (raw == null || raw.isEmpty()) return null;
        try {
            return new BigDecimal(raw);
        } catch (NumberFormatException ex) {
            return null;
        }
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
}
