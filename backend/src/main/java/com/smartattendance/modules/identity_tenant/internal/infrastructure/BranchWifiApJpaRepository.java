package com.smartattendance.modules.identity_tenant.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

interface BranchWifiApJpaRepository extends JpaRepository<BranchWifiApJpaEntity, UUID> {
    List<BranchWifiApJpaEntity> findByTenantIdAndBranchIdAndActiveTrue(UUID tenantId, UUID branchId);
    List<BranchWifiApJpaEntity> findByTenantIdAndBranchIdInAndActiveTrue(UUID tenantId, Collection<UUID> branchIds);

    @Modifying
    @Query("DELETE FROM BranchWifiApJpaEntity w WHERE w.tenantId = :tenantId AND w.branchId = :branchId")
    void deleteByTenantIdAndBranchId(@Param("tenantId") UUID tenantId, @Param("branchId") UUID branchId);
}
