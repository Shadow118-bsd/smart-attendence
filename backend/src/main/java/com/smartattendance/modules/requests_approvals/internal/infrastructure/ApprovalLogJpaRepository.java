package com.smartattendance.modules.requests_approvals.internal.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

interface ApprovalLogJpaRepository extends JpaRepository<ApprovalLogJpaEntity, UUID> {}
