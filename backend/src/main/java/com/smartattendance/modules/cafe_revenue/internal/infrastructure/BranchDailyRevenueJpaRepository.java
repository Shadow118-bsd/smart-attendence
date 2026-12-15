package com.smartattendance.modules.cafe_revenue.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

interface BranchDailyRevenueJpaRepository extends JpaRepository<BranchDailyRevenueJpaEntity, UUID> {
    Optional<BranchDailyRevenueJpaEntity> findByTenantIdAndId(UUID tenantId, UUID id);
    Optional<BranchDailyRevenueJpaEntity> findByTenantIdAndBranchIdAndRevenueDate(UUID tenantId, UUID branchId, LocalDate revenueDate);
    List<BranchDailyRevenueJpaEntity> findByTenantIdAndRevenueDateBetweenOrderByRevenueDateDesc(UUID tenantId, LocalDate from, LocalDate to);
    List<BranchDailyRevenueJpaEntity> findByTenantIdAndBranchIdAndRevenueDateBetweenOrderByRevenueDateDesc(
            UUID tenantId, UUID branchId, LocalDate from, LocalDate to
    );
    List<BranchDailyRevenueJpaEntity> findByTenantIdAndStatusOrderByRevenueDateAsc(UUID tenantId, String status);
}
