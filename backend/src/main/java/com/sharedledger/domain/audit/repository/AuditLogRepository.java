package com.sharedledger.domain.audit.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.sharedledger.domain.audit.entity.AuditLog;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {
}
