package com.smartattendance.m2;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.modules.attendance.contracts.AttendanceContextPort;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Real PostgreSQL 16 + Flyway V1..V9 Integration Tests for Coffee Shop Chain (CAFE) Operations:
 * - CAFE Onboarding with seedDemoData (2 branches, roles, hourly rates, 5 F&B shift templates)
 * - 1-hour Branch Invite -> Join -> Approval -> 1-Branch Lock conflict -> Expiry -> Unlink
 * - 2-Window Split Shift + Manual Time Adjustment cross-check + 1-Level-Up Missing Checkout Escalation
 * - Daily Revenue OPEN -> LOCKED -> Blocked Edit Log -> Immutable Trigger -> Edit Request + Owner Approval
 * - 3-Day (Accountant) & 7-Day (Owner + Accountant) Overdue Alerts + Labor Cost % Summary & Branch Detail
 */
@SpringBootTest(properties = {
        "spring.datasource.url=${M3_TEST_POSTGRES_URL}",
        "spring.datasource.username=${M3_TEST_POSTGRES_USER:postgres}",
        "spring.datasource.password=${M3_TEST_POSTGRES_PASSWORD:}",
        "app.biometrics.enabled=true",
        "app.biometrics.model=fixture",
        "app.biometrics.dimensions=2",
        "app.biometrics.key-id=e2e-fixture",
        "app.biometrics.keys=e2e-fixture:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.payroll.enabled=true",
        "app.payroll.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "app.security.jwt-secret=e2e_integration_test_jwt_secret_key_at_least_32_bytes_long"
})
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "M3_TEST_POSTGRES_URL", matches = "jdbc:postgresql:.*")
class CafeChainOperationsIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired AttendanceContextPort attendanceContextPort;

    @Test
    void cafeOnboardingSeedInvitesSplitShiftAndEscalationsEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        // 1. Onboard CAFE organization with seedDemoData = true
        JsonNode onboard = postJson("/api/v1/organizations/onboarding", null, Map.of(
                "organizationName", "Chuoi Cafe Test " + suffix,
                "orgType", "CAFE",
                "branchName", "Chi nhánh Quận 1",
                "branchType", "CAFE",
                "ownerName", "Nguyễn Chủ Quán",
                "ownerEmail", "cafe_owner_" + suffix + "@test.vn",
                "ownerPassword", "Secret@123",
                "seedDemoData", true,
                "closingTime", "22:00"
        ), 201);

        String ownerToken = onboard.at("/data/accessToken").asText();
        String ownerId = onboard.at("/data/user/id").asText();
        assertThat(onboard.at("/data/orgType").asText()).isEqualTo("CAFE");
        assertThat(onboard.at("/data/assignedBranches").size()).isEqualTo(2);
        String branch1Id = onboard.at("/data/assignedBranches/0/id").asText();
        String branch2Id = onboard.at("/data/assignedBranches/1/id").asText();
        assertThat(onboard.at("/data/assignedBranches/0/closingTime").asText()).isEqualTo("22:00");

        UUID tenantId = jdbc.queryForObject("SELECT tenant_id FROM users WHERE id = ?", UUID.class, UUID.fromString(ownerId));

        // Verify 5 F&B shift templates were seeded via CafeDemoSeedRequestedEvent
        JsonNode templates = getJson("/api/v1/shifts/templates", ownerToken, 200);
        assertThat(templates.at("/data").size()).isEqualTo(5);

        // Verify seeded demo users (Owner + Accountant + Manager + 3 Employees = 6)
        JsonNode users = getJson("/api/v1/users", ownerToken, 200);
        assertThat(users.at("/data").size()).isEqualTo(6);

        String managerEmail = null;
        String accountantEmail = null;
        String managerUserId = null;
        String accountantUserId = null;
        for (JsonNode u : users.at("/data")) {
            if ("MANAGER".equals(u.path("role").asText())) {
                managerEmail = u.path("email").asText();
                managerUserId = u.path("id").asText();
            } else if ("ACCOUNTANT".equals(u.path("role").asText())) {
                accountantEmail = u.path("email").asText();
                accountantUserId = u.path("id").asText();
            }
        }
        assertThat(managerEmail).isNotBlank();
        assertThat(accountantEmail).isNotBlank();

        String managerToken = loginToken(managerEmail, "123456");
        String accountantToken = loginToken(accountantEmail, "123456");

        // 2. Branch Invite 1-hour lifecycle
        // Manager cannot create invite for Branch 2 (ABAC)
        postJson("/api/v1/branches/" + branch2Id + "/invites", managerToken, Map.of("requiresApproval", true), 403);

        // Manager creates 1-hour invite for Branch 1
        JsonNode invite1 = postJson("/api/v1/branches/" + branch1Id + "/invites", managerToken,
                Map.of("requiresApproval", true), 201);
        String code1 = invite1.at("/data/code").asText();
        assertThat(code1).startsWith("CF-");
        assertThat(invite1.at("/data/status").asText()).isEqualTo("ACTIVE");

        // New employee joins via code1 -> PENDING_APPROVAL
        String empEmail = "barista_join_" + suffix + "@test.vn";
        JsonNode joinRes = postJson("/api/v1/auth/join-by-code", null, Map.of(
                "inviteCode", code1,
                "fullName", "Phạm Gia Bảo",
                "email", empEmail,
                "password", "Secret@123",
                "jobTitle", "Barista"
        ), 201);
        assertThat(joinRes.at("/data/joinStatus").asText()).isEqualTo("PENDING_APPROVAL");
        String joinLogId = joinRes.at("/data/joinLogId").asText();

        // Login blocked while PENDING_APPROVAL
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", empEmail, "password", "Secret@123"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("JOIN_PENDING_APPROVAL"));

        // Manager approves join with hourlyRate = 25000 & jobTitle = "Barista trưởng"
        JsonNode decidedJoin = postJson("/api/v1/branches/join-requests/" + joinLogId + "/decision", managerToken, Map.of(
                "decision", "APPROVE",
                "hourlyRate", 25000,
                "jobTitle", "Barista trưởng",
                "reason", "Đạt thử việc"
        ), 200);
        assertThat(decidedJoin.at("/data/status").asText()).isEqualTo("APPROVED");
        String joinedEmpId = decidedJoin.at("/data/userId").asText();

        // Now employee can log in and see read-only hourlyRate & displayNameWithTitle in /users/me
        String empToken = loginToken(empEmail, "Secret@123");
        JsonNode empProfile = getJson("/api/v1/users/me", empToken, 200);
        assertThat(empProfile.at("/data/hourlyRate").decimalValue()).isEqualByComparingTo("25000");
        assertThat(empProfile.at("/data/branchLocked").asBoolean()).isTrue();
        assertThat(empProfile.at("/data/displayNameWithTitle").asText()).isEqualTo("Phạm Gia Bảo - Barista trưởng");

        // Owner creates invite for Branch 2; locked employee tries to join Branch 2 -> 409 ALREADY_LOCKED_TO_BRANCH
        JsonNode invite2 = postJson("/api/v1/branches/" + branch2Id + "/invites", ownerToken,
                Map.of("requiresApproval", false), 201);
        String code2 = invite2.at("/data/code").asText();

        mockMvc.perform(post("/api/v1/auth/join-by-code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "inviteCode", code2,
                                "fullName", "Phạm Gia Bảo",
                                "email", empEmail,
                                "password", "Secret@123"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ALREADY_LOCKED_TO_BRANCH"))
                .andExpect(jsonPath("$.error.message").value("Bạn đã là nhân viên của chi nhánh Chi nhánh Quận 1 rồi."));

        // Simulate expired invite -> rejected with 400 INVITE_EXPIRED
        JsonNode inviteExpired = postJson("/api/v1/branches/" + branch1Id + "/invites", managerToken,
                Map.of("requiresApproval", true), 201);
        UUID expiredInviteId = UUID.fromString(inviteExpired.at("/data/id").asText());
        jdbc.update("UPDATE branch_invites SET expires_at = created_at + interval '1 second', created_at = NOW() - interval '2 hours' WHERE id = ?",
                expiredInviteId);
        jdbc.update("UPDATE branch_invites SET expires_at = NOW() - interval '1 hour' WHERE id = ?", expiredInviteId);

        mockMvc.perform(post("/api/v1/auth/join-by-code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "inviteCode", inviteExpired.at("/data/code").asText(),
                                "fullName", "Người Mới",
                                "email", "expired_try_" + suffix + "@test.vn",
                                "password", "Secret@123"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVITE_EXPIRED"));

        // Owner unlinks employee with mandatory reason -> employee unlocked and can now join Branch 2
        JsonNode unlinked = postJson("/api/v1/users/" + joinedEmpId + "/unlink-branch", ownerToken, Map.of(
                "reason", "Điều chuyển sang Chi nhánh Quận 3",
                "deactivateUser", false
        ), 200);
        assertThat(unlinked.at("/data/status").asText()).isEqualTo("UNLINKED");

        JsonNode joinBranch2 = postJson("/api/v1/auth/join-by-code", null, Map.of(
                "inviteCode", code2,
                "fullName", "Phạm Gia Bảo",
                "email", empEmail,
                "password", "Secret@123"
        ), 201);
        assertThat(joinBranch2.at("/data/joinStatus").asText()).isEqualTo("APPROVED");
        assertThat(joinBranch2.at("/data/branchId").asText()).isEqualTo(branch2Id);

        // 3. Split Shift 2-window assignment
        ZoneId vn = ZoneId.of("Asia/Ho_Chi_Minh");
        LocalDate tomorrow = LocalDate.now(vn).plusDays(2);
        Instant s1Start = ZonedDateTime.of(tomorrow, java.time.LocalTime.of(7, 0), vn).toInstant();
        Instant s1End = ZonedDateTime.of(tomorrow, java.time.LocalTime.of(11, 0), vn).toInstant();
        Instant s2Start = ZonedDateTime.of(tomorrow, java.time.LocalTime.of(17, 0), vn).toInstant();
        Instant s2End = ZonedDateTime.of(tomorrow, java.time.LocalTime.of(21, 0), vn).toInstant();

        JsonNode splitShifts = postJson("/api/v1/shifts/roster/split", ownerToken, Map.of(
                "userId", joinedEmpId,
                "branchId", branch2Id,
                "segment1StartAt", s1Start.toString(),
                "segment1EndAt", s1End.toString(),
                "segment2StartAt", s2Start.toString(),
                "segment2EndAt", s2End.toString()
        ), 201);
        assertThat(splitShifts.at("/data").size()).isEqualTo(2);
        String splitGroup0 = splitShifts.at("/data/0/splitGroupId").asText();
        String splitGroup1 = splitShifts.at("/data/1/splitGroupId").asText();
        assertThat(splitGroup0).isNotBlank().isEqualTo(splitGroup1);

        // Overlapping split shift must be rejected with 409 SHIFT_OVERLAP
        postJson("/api/v1/shifts/roster/split", ownerToken, Map.of(
                "userId", joinedEmpId,
                "branchId", branch2Id,
                "segment1StartAt", s1Start.plus(1, ChronoUnit.HOURS).toString(),
                "segment1EndAt", s1End.plus(1, ChronoUnit.HOURS).toString(),
                "segment2StartAt", s2Start.toString(),
                "segment2EndAt", s2End.toString()
        ), 409);

        // 4. Manual time adjustment cross-check: approving CORRECTION requires non-blank comment & notifies Accountant + Owner
        String freshEmpToken = loginToken(empEmail, "Secret@123");
        JsonNode corrReq = postJson("/api/v1/requests", freshEmpToken, Map.of(
                "requestType", "CORRECTION",
                "summary", "Bổ sung giờ ra ca tối",
                "startAt", s2Start.toString(),
                "endAt", s2End.toString(),
                "reason", "Quên bấm checkout lúc đóng quán"
        ), 201);
        String corrReqId = corrReq.at("/data/id").asText();

        // Blank comment rejected with 400 REASON_REQUIRED
        mockMvc.perform(post("/api/v1/approvals/" + corrReqId + "/decision")
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "decision", "APPROVE",
                                "expectedVersion", 0,
                                "comment", "   "
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("REASON_REQUIRED"));

        // Approve with valid reason -> notifies Accountant and appears in /approvals/manual-adjustments
        postJson("/api/v1/approvals/" + corrReqId + "/decision", ownerToken, Map.of(
                "decision", "APPROVE",
                "expectedVersion", 0,
                "comment", "Đã đối soát camera quầy thu ngân 21:00"
        ), 200);

        JsonNode manualAdjustments = getJson("/api/v1/approvals/manual-adjustments", accountantToken, 200);
        assertThat(manualAdjustments.at("/data").size()).isGreaterThanOrEqualTo(1);
        assertThat(manualAdjustments.at("/data/0/approverComment").asText()).contains("camera");

        Integer accNotifCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE tenant_id = ? AND user_id = ? AND type = 'MANUAL_TIME_ADJUSTMENT_ALERT'",
                Integer.class, tenantId, UUID.fromString(accountantUserId)
        );
        assertThat(accNotifCount).isGreaterThanOrEqualTo(1);

        // 5. Missing checkout 1-level-up escalation:
        //    - Employee in Branch 1 -> notifies Branch 1 Manager
        //    - Manager in Branch 1 -> notifies Owner (NOT themselves)
        UUID sessionMgr = UUID.randomUUID();
        attendanceContextPort.enqueueMissingCheckout(
                tenantId, UUID.fromString(managerUserId), UUID.fromString(branch1Id), null, sessionMgr
        );
        Integer ownerEscalationCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE tenant_id = ? AND user_id = ? AND type = 'MISSING_CHECKOUT_ALERT' AND reference_id = ?",
                Integer.class, tenantId, UUID.fromString(ownerId), sessionMgr.toString()
        );
        assertThat(ownerEscalationCount).isEqualTo(1);
    }

    @Test
    void cafeRevenueLockImmutabilityEditRequestOverdueAlertsAndSummaryEndToEnd() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        JsonNode onboard = postJson("/api/v1/organizations/onboarding", null, Map.of(
                "organizationName", "Cafe Revenue " + suffix,
                "orgType", "CAFE",
                "branchName", "Quán Trung Tâm",
                "branchType", "CAFE",
                "ownerName", "Trần Chủ Chuỗi",
                "ownerEmail", "rev_owner_" + suffix + "@test.vn",
                "ownerPassword", "Secret@123",
                "seedDemoData", true
        ), 201);

        String ownerToken = onboard.at("/data/accessToken").asText();
        String ownerId = onboard.at("/data/user/id").asText();
        String branch1Id = onboard.at("/data/assignedBranches/0/id").asText();
        UUID tenantId = jdbc.queryForObject("SELECT tenant_id FROM users WHERE id = ?", UUID.class, UUID.fromString(ownerId));

        JsonNode users = getJson("/api/v1/users", ownerToken, 200);
        String accEmail = null;
        String accId = null;
        String mgrEmail = null;
        String baristaId = null;
        for (JsonNode u : users.at("/data")) {
            if ("ACCOUNTANT".equals(u.path("role").asText())) {
                accEmail = u.path("email").asText();
                accId = u.path("id").asText();
            } else if ("MANAGER".equals(u.path("role").asText()) && mgrEmail == null) {
                mgrEmail = u.path("email").asText();
            } else if ("EMPLOYEE".equals(u.path("role").asText()) && baristaId == null) {
                baristaId = u.path("id").asText();
            }
        }
        String accToken = loginToken(accEmail, "123456");
        String mgrToken = loginToken(mgrEmail, "123456");

        JsonNode allBranches = getJson("/api/v1/branches", ownerToken, 200);
        String branch2Id = null;
        for (JsonNode b : allBranches.at("/data")) {
            if (!branch1Id.equals(b.path("id").asText())) {
                branch2Id = b.path("id").asText();
                break;
            }
        }

        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));

        // 0. Owner & Manager MUST NOT be allowed to input revenue (403 FORBIDDEN)
        postJson("/api/v1/revenues", ownerToken, Map.of(
                "branchId", branch1Id,
                "revenueDate", today.toString(),
                "totalRevenue", 12500000,
                "orderCount", 210,
                "note", "Owner không được phép nhập doanh thu"
        ), 403);
        postJson("/api/v1/revenues", mgrToken, Map.of(
                "branchId", branch1Id,
                "revenueDate", today.toString(),
                "totalRevenue", 12500000,
                "orderCount", 210,
                "note", "Manager không được phép nhập doanh thu"
        ), 403);

        // 1. Accountant enters OPEN daily revenue & updates it freely
        JsonNode rev1 = postJson("/api/v1/revenues", accToken, Map.of(
                "branchId", branch1Id,
                "revenueDate", today.toString(),
                "totalRevenue", 12500000,
                "orderCount", 210,
                "note", "Chốt tạm ca tối"
        ), 201);
        String rev1Id = rev1.at("/data/id").asText();
        assertThat(rev1.at("/data/status").asText()).isEqualTo("OPEN");

        // Owner MUST NOT be allowed to lock revenue either (403 FORBIDDEN)
        postJson("/api/v1/revenues/" + rev1Id + "/lock", ownerToken, Map.of("expectedVersion", 0), 403);

        JsonNode rev1Updated = postJson("/api/v1/revenues", accToken, Map.of(
                "branchId", branch1Id,
                "revenueDate", today.toString(),
                "totalRevenue", 13000000,
                "orderCount", 218,
                "note", "Bổ sung đơn GrabFood cuối ngày"
        ), 201);
        assertThat(rev1Updated.at("/data/totalRevenue").decimalValue()).isEqualByComparingTo("13000000");

        // 2. Accountant locks revenue
        long ver = rev1Updated.at("/data/version").asLong();
        JsonNode rev1Locked = postJson("/api/v1/revenues/" + rev1Id + "/lock", accToken, Map.of("expectedVersion", ver), 200);
        assertThat(rev1Locked.at("/data/status").asText()).isEqualTo("LOCKED");

        // 3. Direct edit on LOCKED revenue MUST fail 409 REVENUE_LOCKED AND persist BLOCKED_EDIT_LOCKED log!
        mockMvc.perform(post("/api/v1/revenues")
                        .header("Authorization", "Bearer " + accToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "branchId", branch1Id,
                                "revenueDate", today.toString(),
                                "totalRevenue", 9900000,
                                "orderCount", 150,
                                "note", "Sửa chui sau khóa"
                        ))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("REVENUE_LOCKED"));

        Integer blockedLogCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM revenue_change_logs WHERE tenant_id = ? AND revenue_id = ? AND action = 'BLOCKED_EDIT_LOCKED'",
                Integer.class, tenantId, UUID.fromString(rev1Id)
        );
        assertThat(blockedLogCount).isEqualTo(1);

        // 4. Verify DB immutability trigger forbids UPDATE and DELETE on revenue_change_logs
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE revenue_change_logs SET reason = 'tampered' WHERE revenue_id = ?", UUID.fromString(rev1Id)
        )).isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update(
                "DELETE FROM revenue_change_logs WHERE revenue_id = ?", UUID.fromString(rev1Id)
        )).isInstanceOf(DataAccessException.class);

        // 5. Owner cannot create edit-requests (403); Accountant submits edit request with mandatory reason -> Accountant cannot self-approve (403) -> Owner approves
        postJson("/api/v1/revenues/" + rev1Id + "/edit-requests", ownerToken, Map.of(
                "proposedRevenue", 13250000,
                "proposedOrderCount", 222,
                "reason", "Owner không gửi yêu cầu sửa thay Kế toán"
        ), 403);

        JsonNode editReq = postJson("/api/v1/revenues/" + rev1Id + "/edit-requests", accToken, Map.of(
                "proposedRevenue", 13250000,
                "proposedOrderCount", 222,
                "reason", "Đối soát sao kê ngân hàng thiếu 4 đơn chuyển khoản"
        ), 201);
        String editReqId = editReq.at("/data/id").asText();

        postJson("/api/v1/revenues/edit-requests/" + editReqId + "/decision", accToken, Map.of(
                "decision", "APPROVE",
                "expectedVersion", 0,
                "decisionNote", "Self approve attempt"
        ), 403);

        JsonNode approvedEdit = postJson("/api/v1/revenues/edit-requests/" + editReqId + "/decision", ownerToken, Map.of(
                "decision", "APPROVE",
                "expectedVersion", 0,
                "decisionNote", "Đã kiểm tra sao kê MB Bank"
        ), 200);
        assertThat(approvedEdit.at("/data/status").asText()).isEqualTo("APPROVED");
        assertThat(approvedEdit.at("/data/currentRevenue").decimalValue()).isEqualByComparingTo("13250000");

        // Verify full history includes CREATE, UPDATE_OPEN, LOCK, BLOCKED_EDIT_LOCKED, EDIT_REQUESTED, EDIT_APPROVED
        JsonNode history = getJson("/api/v1/revenues/" + rev1Id + "/history", ownerToken, 200);
        assertThat(history.at("/data").size()).isEqualTo(6);

        // 6. Overdue 3-day (Accountant only) & 7-day (Owner + Accountant) unlock alerts
        postJson("/api/v1/revenues", accToken, Map.of(
                "branchId", branch1Id,
                "revenueDate", today.minusDays(4).toString(),
                "totalRevenue", 8000000,
                "orderCount", 120,
                "note", "Chưa chốt 4 ngày"
        ), 201);
        postJson("/api/v1/revenues", accToken, Map.of(
                "branchId", branch1Id,
                "revenueDate", today.minusDays(8).toString(),
                "totalRevenue", 9000000,
                "orderCount", 135,
                "note", "Chưa chốt 8 ngày"
        ), 201);

        JsonNode check1 = postJson("/api/v1/revenues/check-overdue", ownerToken, Map.of(), 200);
        assertThat(check1.at("/data/alertsTriggered").asInt()).isEqualTo(2);
        assertThat(check1.at("/data/overdueEntries").size()).isEqualTo(2);

        // Verify Owner got 7d alert (1), Accountant got both 3d + 7d alerts
        Integer owner7dAlerts = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE tenant_id = ? AND user_id = ? AND type = 'REVENUE_OVERDUE_7D'",
                Integer.class, tenantId, UUID.fromString(ownerId)
        );
        Integer owner3dAlerts = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE tenant_id = ? AND user_id = ? AND type = 'REVENUE_OVERDUE_3D'",
                Integer.class, tenantId, UUID.fromString(ownerId)
        );
        Integer acc3dAlerts = jdbc.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE tenant_id = ? AND user_id = ? AND type = 'REVENUE_OVERDUE_3D'",
                Integer.class, tenantId, UUID.fromString(accId)
        );
        assertThat(owner7dAlerts).isEqualTo(1);
        assertThat(owner3dAlerts).isZero();
        assertThat(acc3dAlerts).isEqualTo(1);

        // Idempotent second run triggers 0 duplicate alerts
        JsonNode check2 = postJson("/api/v1/revenues/check-overdue", ownerToken, Map.of(), 200);
        assertThat(check2.at("/data/alertsTriggered").asInt()).isZero();

        // 7. Summary endpoint returns totals, locked/open breakdown, overdue alerts, daily series, and branch staff formatted "Họ tên - Chức danh"
        JsonNode summary = getJson(
                "/api/v1/revenues/summary?from=" + today.minusDays(10) + "&to=" + today,
                ownerToken, 200
        );
        assertThat(summary.at("/data/totalRevenue").decimalValue()).isEqualByComparingTo("30250000");
        assertThat(summary.at("/data/lockedRevenue").decimalValue()).isEqualByComparingTo("13250000");
        assertThat(summary.at("/data/openRevenue").decimalValue()).isEqualByComparingTo("17000000");
        assertThat(summary.at("/data/overdueAlerts").size()).isEqualTo(2);
        assertThat(summary.at("/data/branches").size()).isEqualTo(2);
        assertThat(summary.at("/data/branches/0/staff/0/displayNameWithTitle").asText()).contains(" - ");

        // 8. Accountant views revenue-only summary (quarterly/year range supported, Labor Cost hidden)
        JsonNode accSummary = getJson(
                "/api/v1/revenues/summary?from=" + today.getYear() + "-01-01&to=" + today.getYear() + "-12-31",
                accToken, 200
        );
        assertThat(accSummary.at("/data/totalRevenue").decimalValue()).isEqualByComparingTo("30250000");
        assertThat(accSummary.at("/data/laborCostStatus").asText()).isEqualTo("HIDDEN");
        assertThat(accSummary.at("/data/laborCostPercent").isNull()).isTrue();
        assertThat(accSummary.at("/data/dailySeries").size()).isGreaterThanOrEqualTo(3);

        // 9. Accountant full employee payroll workflow: update pay-rate, assign M3 pay policy, preview & view reports
        assertThat(baristaId).isNotBlank();
        JsonNode updatedRate = putJson("/api/v1/users/" + baristaId + "/pay-rate", accToken, null, Map.of(
                "employmentType", "HOURLY_SHIFT",
                "hourlyRate", 28000
        ), 200);
        assertThat(updatedRate.at("/data/hourlyRate").decimalValue()).isEqualByComparingTo("28000");

        LocalDate periodStart = today.withDayOfMonth(1);
        LocalDate periodEnd = today.withDayOfMonth(today.lengthOfMonth());
        UUID policyId = UUID.randomUUID();
        JsonNode policyUpdated = putJson("/api/v1/payroll/policies/" + policyId, accToken, UUID.randomUUID().toString(), Map.of(
                "name", "Lương Barista giờ",
                "employmentType", "HOURLY_SHIFT",
                "baseRate", 28000,
                "roundingRule", "ACTUAL_MINUTES",
                "effectiveFrom", periodStart.toString(),
                "effectiveTo", periodEnd.toString(),
                "employeeIds", java.util.List.of(baristaId),
                "version", 0
        ), 200);
        assertThat(policyUpdated.at("/data/id").asText()).isEqualTo(policyId.toString());
        assertThat(policyUpdated.at("/data/version").asLong()).isEqualTo(1L);

        // Verify GET /payroll/policies returns active assignment & allows Accountant to update salary cleanly (no 409!)
        JsonNode activePolicies = getJson("/api/v1/payroll/policies?from=" + periodStart + "&to=" + periodEnd, accToken, 200);
        assertThat(activePolicies.at("/data").size()).isEqualTo(1);
        assertThat(activePolicies.at("/data/0/policyId").asText()).isEqualTo(policyId.toString());
        assertThat(activePolicies.at("/data/0/version").asLong()).isEqualTo(1L);

        JsonNode policyUpdatedV2 = putJson("/api/v1/payroll/policies/" + policyId, accToken, UUID.randomUUID().toString(), Map.of(
                "name", "Lương Barista giờ (cập nhật)",
                "employmentType", "HOURLY_SHIFT",
                "baseRate", 30000,
                "roundingRule", "ACTUAL_MINUTES",
                "effectiveFrom", periodStart.toString(),
                "effectiveTo", periodEnd.toString(),
                "employeeIds", java.util.List.of(baristaId),
                "version", 1
        ), 200);
        assertThat(policyUpdatedV2.at("/data/version").asLong()).isEqualTo(2L);

        postJson("/api/v1/payroll/runs/preview", accToken, Map.of(
                "periodStart", periodStart.toString(),
                "periodEnd", periodEnd.toString()
        ), 200);
        getJson("/api/v1/payroll/reports?from=" + periodStart + "&to=" + periodEnd, accToken, 200);

        // 10. Accountant work hours analytics: all branches, single branch, and individual employee detail
        ZoneId vn = ZoneId.of("Asia/Ho_Chi_Minh");
        Instant shiftStart = ZonedDateTime.of(today.minusDays(1), java.time.LocalTime.of(8, 0), vn).toInstant();
        Instant shiftEnd = ZonedDateTime.of(today.minusDays(1), java.time.LocalTime.of(12, 0), vn).toInstant();
        JsonNode shiftRes = postJson("/api/v1/shifts/roster/bulk", ownerToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", baristaId,
                        "branchId", branch1Id,
                        "scheduledStartAt", shiftStart.toString(),
                        "scheduledEndAt", shiftEnd.toString()
                ))
        ), 201);
        UUID createdShiftId = UUID.fromString(shiftRes.at("/data/0/id").asText());
        jdbc.update(
                """
                INSERT INTO attendance_sessions(
                    id, tenant_id, client_session_id, work_shift_id, branch_id, user_id,
                    status, check_in_at, check_out_at, worked_minutes, late_minutes, early_leave_minutes, version
                ) VALUES (?, ?, ?, ?, ?, ?, 'CHECKED_OUT', ?, ?, 270, 5, 0, 0)
                """,
                UUID.randomUUID(), tenantId, UUID.randomUUID(), createdShiftId,
                UUID.fromString(branch1Id), UUID.fromString(baristaId),
                Timestamp.from(shiftStart), Timestamp.from(shiftEnd.plus(30, ChronoUnit.MINUTES))
        );

        JsonNode whAll = getJson(
                "/api/v1/analytics/work-hours/summary?from=" + today.minusDays(7) + "&to=" + today,
                accToken, 200
        );
        assertThat(whAll.at("/data/totalWorkedMinutes").asInt()).isEqualTo(270);
        assertThat(whAll.at("/data/totalRegularMinutes").asInt()).isEqualTo(240);
        assertThat(whAll.at("/data/totalOtMinutes").asInt()).isEqualTo(30);
        assertThat(whAll.at("/data/branches").size()).isEqualTo(2);

        JsonNode whBranch = getJson(
                "/api/v1/analytics/work-hours/summary?from=" + today.minusDays(7) + "&to=" + today + "&branchId=" + branch1Id,
                accToken, 200
        );
        assertThat(whBranch.at("/data/branches").size()).isEqualTo(1);
        assertThat(whBranch.at("/data/totalWorkedMinutes").asInt()).isEqualTo(270);

        JsonNode whEmp = getJson(
                "/api/v1/analytics/work-hours/employees/" + baristaId + "?from=" + today.minusDays(7) + "&to=" + today,
                accToken, 200
        );
        assertThat(whEmp.at("/data/totalWorkedMinutes").asInt()).isEqualTo(270);
        assertThat(whEmp.at("/data/totalOtMinutes").asInt()).isEqualTo(30);
        assertThat(whEmp.at("/data/dailySeries").size()).isEqualTo(1);
        assertThat(whEmp.at("/data/sessions").size()).isEqualTo(1);

        // 11. Manager RBAC & Branch ABAC isolation:
        //     - Manager CANNOT view another branch's revenue (403)
        //     - Manager CAN view read-only revenue of own branch ONLY (laborCost HIDDEN)
        //     - Manager CANNOT view Accountant's work hours (403) or see Accountant in branch work-hours/policies
        if (branch2Id != null) {
            getJson("/api/v1/revenues/summary?from=" + today.minusDays(7) + "&to=" + today + "&branchId=" + branch2Id, mgrToken, 403);
        }
        JsonNode mgrRevOwn = getJson("/api/v1/revenues/summary?from=" + today.minusDays(7) + "&to=" + today, mgrToken, 200);
        assertThat(mgrRevOwn.at("/data/branches").size()).isEqualTo(1);
        assertThat(mgrRevOwn.at("/data/branches/0/branchId").asText()).isEqualTo(branch1Id);
        assertThat(mgrRevOwn.at("/data/laborCostStatus").asText()).isEqualTo("HIDDEN");

        getJson("/api/v1/analytics/work-hours/employees/" + accId + "?from=" + today.minusDays(7) + "&to=" + today, mgrToken, 403);
        JsonNode mgrWh = getJson("/api/v1/analytics/work-hours/summary?from=" + today.minusDays(7) + "&to=" + today, mgrToken, 200);
        assertThat(mgrWh.at("/data/branches").size()).isEqualTo(1);
        for (JsonNode empRow : mgrWh.at("/data/employees")) {
            assertThat(empRow.path("role").asText()).isEqualTo("EMPLOYEE");
            assertThat(empRow.path("employeeId").asText()).isNotEqualTo(accId);
        }
        JsonNode mgrPolicies = getJson("/api/v1/payroll/policies?from=" + periodStart + "&to=" + periodEnd, mgrToken, 200);
        for (JsonNode pol : mgrPolicies.at("/data")) {
            assertThat(pol.path("employeeId").asText()).isNotEqualTo(accId);
        }

        // 12. Manager shift assignment RBAC:
        //     - Manager CANNOT assign shift to OWNER or ACCOUNTANT (403 FORBIDDEN)
        //     - Manager CAN assign shift to themselves (covering shift) and branch EMPLOYEE (201 CREATED)
        String mgrId = null;
        for (JsonNode u : users.at("/data")) {
            if ("MANAGER".equals(u.path("role").asText())) {
                mgrId = u.path("id").asText();
                break;
            }
        }
        Instant testShiftStart = ZonedDateTime.of(today.plusDays(3), java.time.LocalTime.of(8, 0), vn).toInstant();
        Instant testShiftEnd = ZonedDateTime.of(today.plusDays(3), java.time.LocalTime.of(12, 0), vn).toInstant();

        postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", ownerId,
                        "branchId", branch1Id,
                        "scheduledStartAt", testShiftStart.toString(),
                        "scheduledEndAt", testShiftEnd.toString()
                ))
        ), 403);
        postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", accId,
                        "branchId", branch1Id,
                        "scheduledStartAt", testShiftStart.toString(),
                        "scheduledEndAt", testShiftEnd.toString()
                ))
        ), 403);
        postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", mgrId,
                        "branchId", branch1Id,
                        "scheduledStartAt", testShiftStart.toString(),
                        "scheduledEndAt", testShiftEnd.toString()
                ))
        ), 201);
        JsonNode baristaAssigned = postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", baristaId,
                        "branchId", branch1Id,
                        "scheduledStartAt", testShiftStart.toString(),
                        "scheduledEndAt", testShiftEnd.toString(),
                        "assignedPosition", "Thu ngân"
                ))
        ), 201);
        assertThat(baristaAssigned.at("/data/0/assignedPosition").asText()).isEqualTo("Thu ngân");

        // 13. Weekly branch shift view is readable by ALL roles (including EMPLOYEE for own branch, 403 for other branch)
        String baristaEmail = null;
        for (JsonNode u : users.at("/data")) {
            if (baristaId.equals(u.path("id").asText())) {
                baristaEmail = u.path("email").asText();
                break;
            }
        }
        String baristaToken = loginToken(baristaEmail, "123456");
        JsonNode empBranchShifts = getJson("/api/v1/branches/" + branch1Id + "/shifts", baristaToken, 200);
        assertThat(empBranchShifts.at("/data").size()).isGreaterThanOrEqualTo(1);
        if (branch2Id != null) {
            getJson("/api/v1/branches/" + branch2Id + "/shifts", baristaToken, 403);
        }

        // 14. Multi-position same shift setting + strict partial-overlap rejection (e.g. 06:30-14:30 vs 09:00-15:00)
        Instant shift1Start = ZonedDateTime.of(today.plusDays(4), java.time.LocalTime.of(6, 30), vn).toInstant();
        Instant shift1End = ZonedDateTime.of(today.plusDays(4), java.time.LocalTime.of(14, 30), vn).toInstant();
        Instant splitOverlapStart = ZonedDateTime.of(today.plusDays(4), java.time.LocalTime.of(9, 0), vn).toInstant();
        Instant splitOverlapEnd = ZonedDateTime.of(today.plusDays(4), java.time.LocalTime.of(15, 0), vn).toInstant();

        // Assign position 1 (Barista) in 06:30-14:30
        postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", baristaId,
                        "branchId", branch1Id,
                        "scheduledStartAt", shift1Start.toString(),
                        "scheduledEndAt", shift1End.toString(),
                        "assignedPosition", "Barista"
                ))
        ), 201);

        // Same shift 2nd position WITHOUT allowMultiPositionSameShift -> 409 SHIFT_OVERLAP
        postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", baristaId,
                        "branchId", branch1Id,
                        "scheduledStartAt", shift1Start.toString(),
                        "scheduledEndAt", shift1End.toString(),
                        "assignedPosition", "Thu ngân",
                        "allowMultiPositionSameShift", false
                ))
        ), 409);

        // Same shift 2nd position WITH allowMultiPositionSameShift=true, maxPositionsPerShift=2 -> 201 CREATED
        postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", baristaId,
                        "branchId", branch1Id,
                        "scheduledStartAt", shift1Start.toString(),
                        "scheduledEndAt", shift1End.toString(),
                        "assignedPosition", "Thu ngân",
                        "allowMultiPositionSameShift", true,
                        "maxPositionsPerShift", 2
                ))
        ), 201);

        // Same shift 3rd position when maxPositionsPerShift=2 -> 409 SHIFT_OVERLAP
        postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", baristaId,
                        "branchId", branch1Id,
                        "scheduledStartAt", shift1Start.toString(),
                        "scheduledEndAt", shift1End.toString(),
                        "assignedPosition", "Phục vụ",
                        "allowMultiPositionSameShift", true,
                        "maxPositionsPerShift", 2
                ))
        ), 409);

        // Partial time overlap (06:30-14:30 vs CA GÃY 09:00-15:00) ALWAYS -> 409 SHIFT_OVERLAP even with allowMultiPositionSameShift=true
        postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", baristaId,
                        "branchId", branch1Id,
                        "scheduledStartAt", splitOverlapStart.toString(),
                        "scheduledEndAt", splitOverlapEnd.toString(),
                        "assignedPosition", "Phục vụ",
                        "allowMultiPositionSameShift", true,
                        "maxPositionsPerShift", 3
                ))
        ), 409);

        // 15. Multi-employee per position toggle + DELETE /api/v1/shifts/{shiftId}
        //     Manager tries to add themselves into Barista 06:30-14:30 (already held by baristaId):
        //     - allowMultiEmployeeSamePosition=false -> 409 POSITION_OCCUPIED
        postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", mgrId,
                        "branchId", branch1Id,
                        "scheduledStartAt", shift1Start.toString(),
                        "scheduledEndAt", shift1End.toString(),
                        "assignedPosition", "Barista",
                        "allowMultiEmployeeSamePosition", false
                ))
        ), 409);
        //     - allowMultiEmployeeSamePosition=true -> 201 CREATED
        JsonNode secondEmpShift = postJson("/api/v1/shifts/roster/bulk", mgrToken, Map.of(
                "items", java.util.List.of(Map.of(
                        "userId", mgrId,
                        "branchId", branch1Id,
                        "scheduledStartAt", shift1Start.toString(),
                        "scheduledEndAt", shift1End.toString(),
                        "assignedPosition", "Barista",
                        "allowMultiEmployeeSamePosition", true
                ))
        ), 201);
        String createdShiftToDelete = secondEmpShift.at("/data/0/id").asText();

        // EMPLOYEE cannot delete a shift (403 FORBIDDEN)
        mockMvc.perform(delete("/api/v1/shifts/" + createdShiftToDelete)
                        .header("Authorization", "Bearer " + baristaToken))
                .andExpect(status().isForbidden());

        // MANAGER can delete shift in own branch (200 OK -> CANCELLED and omitted from branch shifts)
        mockMvc.perform(delete("/api/v1/shifts/" + createdShiftToDelete)
                        .header("Authorization", "Bearer " + mgrToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        JsonNode afterDelete = getJson("/api/v1/branches/" + branch1Id + "/shifts", mgrToken, 200);
        for (JsonNode s : afterDelete.at("/data")) {
            assertThat(s.path("id").asText()).isNotEqualTo(createdShiftToDelete);
        }
    }

    private String loginToken(String email, String password) throws Exception {
        JsonNode res = postJson("/api/v1/auth/login", null, Map.of(
                "email", email,
                "password", password
        ), 200);
        return res.at("/data/accessToken").asText();
    }

    private JsonNode postJson(String path, String token, Map<String, Object> body, int expectedStatus) throws Exception {
        var req = post(path).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body != null ? body : new LinkedHashMap<>()));
        if (token != null) req.header("Authorization", "Bearer " + token);
        MvcResult result = mockMvc.perform(req).andReturn();
        assertThat(result.getResponse().getStatus())
                .withFailMessage("POST %s expected %d but got %d: %s",
                        path, expectedStatus, result.getResponse().getStatus(), result.getResponse().getContentAsString())
                .isEqualTo(expectedStatus);
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    private JsonNode getJson(String path, String token, int expectedStatus) throws Exception {
        var req = get(path);
        if (token != null) req.header("Authorization", "Bearer " + token);
        MvcResult result = mockMvc.perform(req).andExpect(status().is(expectedStatus)).andReturn();
        return json.readTree(result.getResponse().getContentAsByteArray());
    }

    private JsonNode putJson(String path, String token, String idempotencyKey, Map<String, Object> body, int expectedStatus) throws Exception {
        var req = put(path).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body != null ? body : new LinkedHashMap<>()));
        if (token != null) req.header("Authorization", "Bearer " + token);
        if (idempotencyKey != null) req.header("Idempotency-Key", idempotencyKey);
        MvcResult result = mockMvc.perform(req).andReturn();
        assertThat(result.getResponse().getStatus())
                .withFailMessage("PUT %s expected %d but got %d: %s",
                        path, expectedStatus, result.getResponse().getStatus(), result.getResponse().getContentAsString())
                .isEqualTo(expectedStatus);
        return json.readTree(result.getResponse().getContentAsByteArray());
    }
}
