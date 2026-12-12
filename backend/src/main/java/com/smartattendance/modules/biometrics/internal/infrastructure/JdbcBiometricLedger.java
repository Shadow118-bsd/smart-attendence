package com.smartattendance.modules.biometrics.internal.infrastructure;

import com.smartattendance.modules.biometrics.internal.application.BiometricLedger;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

final class JdbcBiometricLedger implements BiometricLedger {
    private final JdbcTemplate jdbc;

    JdbcBiometricLedger(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void lock(UUID tenant, UUID user) {
        jdbc.query("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))",
                rs -> null, "biometrics/" + tenant + "/" + user);
    }

    @Override
    public Optional<Profile> profile(UUID tenant, UUID user) {
        return jdbc.query("""
                SELECT id, model_version, enrolled_at, revision, status, encryption_key_id, encrypted_embedding
                FROM face_profiles WHERE tenant_id = ? AND user_id = ?
                """, (rs, row) -> new Profile(rs.getObject("id", UUID.class), rs.getString("model_version"),
                rs.getTimestamp("enrolled_at").toInstant(), rs.getLong("revision"), "ACTIVE".equals(rs.getString("status")),
                rs.getString("encryption_key_id"), rs.getBytes("encrypted_embedding")), tenant, user).stream().findFirst();
    }

    @Override
    public Optional<Receipt> receipt(UUID tenant, UUID user, String operation, UUID requestId) {
        return jdbc.query("""
                SELECT device_id, capture_id, proof_digest, profile_id, model_version, enrolled_at
                FROM biometric_captures WHERE tenant_id = ? AND user_id = ? AND operation = ? AND request_id = ?
                """, (rs, row) -> new Receipt(operation, requestId, rs.getObject("device_id", UUID.class),
                rs.getObject("capture_id", UUID.class), rs.getBytes("proof_digest"),
                rs.getObject("profile_id", UUID.class), rs.getString("model_version"),
                rs.getTimestamp("enrolled_at").toInstant()), tenant, user, operation, requestId).stream().findFirst();
    }

    @Override
    public boolean captureUsed(UUID tenant, UUID user, UUID captureId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM biometric_captures WHERE tenant_id = ? AND user_id = ? AND capture_id = ?)
                """, Boolean.class, tenant, user, captureId));
    }

    @Override
    public Optional<Grant> pendingGrant(UUID tenant, UUID user, long revision) {
        return jdbc.query("""
                SELECT approval_id, approver_id, profile_revision, approved_at
                FROM biometric_reenrollment_grants
                WHERE tenant_id = ? AND user_id = ? AND profile_revision = ? AND consumed_at IS NULL
                """, JdbcBiometricLedger::mapGrant, tenant, user, revision).stream().findFirst();
    }

    @Override
    public Optional<Grant> grant(UUID tenant, UUID user, UUID approvalId) {
        return jdbc.query("""
                SELECT approval_id, approver_id, profile_revision, approved_at
                FROM biometric_reenrollment_grants WHERE tenant_id = ? AND user_id = ? AND approval_id = ?
                """, JdbcBiometricLedger::mapGrant, tenant, user, approvalId).stream().findFirst();
    }

    @Override
    public void saveProfile(UUID tenant, UUID user, Profile profile) {
        jdbc.update("""
                INSERT INTO face_profiles (id, tenant_id, user_id, encrypted_embedding, model_version,
                    status, enrolled_at, revision, encryption_key_id)
                VALUES (?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?)
                ON CONFLICT (tenant_id, user_id) DO UPDATE SET encrypted_embedding = excluded.encrypted_embedding,
                    model_version = excluded.model_version, status = 'ACTIVE', enrolled_at = excluded.enrolled_at,
                    revision = excluded.revision, encryption_key_id = excluded.encryption_key_id
                """, profile.id(), tenant, user, profile.ciphertext(), profile.model(), Timestamp.from(profile.enrolledAt()),
                profile.revision(), profile.keyId());
    }

    @Override
    public void saveReceipt(UUID tenant, UUID user, Receipt receipt) {
        jdbc.update("""
                INSERT INTO biometric_captures (tenant_id, user_id, device_id, operation, request_id, capture_id,
                    proof_digest, profile_id, model_version, enrolled_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, tenant, user, receipt.deviceId(), receipt.operation(), receipt.requestId(), receipt.captureId(),
                receipt.proofDigest(), receipt.profileId(), receipt.model(), Timestamp.from(receipt.enrolledAt()));
    }

    @Override
    public void saveGrant(UUID tenant, UUID user, Grant grant) {
        jdbc.update("""
                INSERT INTO biometric_reenrollment_grants
                    (tenant_id, user_id, approval_id, approver_id, profile_revision, approved_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, tenant, user, grant.approvalId(), grant.approverId(), grant.profileRevision(), Timestamp.from(grant.approvedAt()));
    }

    @Override
    public void consumeGrant(UUID tenant, UUID user, UUID approvalId, Instant usedAt) {
        jdbc.update("""
                UPDATE biometric_reenrollment_grants SET consumed_at = ?
                WHERE tenant_id = ? AND user_id = ? AND approval_id = ? AND consumed_at IS NULL
                """, Timestamp.from(usedAt), tenant, user, approvalId);
    }

    private static Grant mapGrant(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Grant(rs.getObject("approval_id", UUID.class), rs.getObject("approver_id", UUID.class),
                rs.getLong("profile_revision"), rs.getTimestamp("approved_at").toInstant());
    }
}
