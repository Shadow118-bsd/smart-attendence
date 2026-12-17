package com.smartattendance.modules.scheduling.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface WorkShiftJpaRepository extends JpaRepository<WorkShiftJpaEntity, UUID> {

    Optional<WorkShiftJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);

    List<WorkShiftJpaEntity> findByTenantIdAndSplitGroupId(UUID tenantId, UUID splitGroupId);

    @Query("""
            SELECT s FROM WorkShiftJpaEntity s
            WHERE s.tenantId = :tenantId
              AND s.userId = :userId
              AND s.scheduledEndAt > :from
              AND s.scheduledStartAt < :to
            ORDER BY s.scheduledStartAt ASC
            """)
    List<WorkShiftJpaEntity> findUserShiftsOverlappingWindow(
            @Param("tenantId") UUID tenantId,
            @Param("userId") UUID userId,
            @Param("from") Instant from,
            @Param("to") Instant to
    );

    @Query("""
            SELECT s FROM WorkShiftJpaEntity s
            WHERE s.tenantId = :tenantId
              AND s.branchId = :branchId
              AND s.scheduledEndAt > :from
              AND s.scheduledStartAt < :to
            ORDER BY s.scheduledStartAt ASC
            """)
    List<WorkShiftJpaEntity> findBranchShiftsOverlappingWindow(
            @Param("tenantId") UUID tenantId,
            @Param("branchId") UUID branchId,
            @Param("from") Instant from,
            @Param("to") Instant to
    );
}
