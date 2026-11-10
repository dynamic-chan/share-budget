package com.sharedledger.domain.audit.service;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.sharedledger.domain.audit.entity.AuditLog;
import com.sharedledger.domain.audit.repository.AuditLogRepository;
import com.sharedledger.domain.auth.service.ClientInfo;

import lombok.RequiredArgsConstructor;

/**
 * 감사 로그 기록. 호출한 비즈니스 트랜잭션에 참여하므로 본 작업이 롤백되면 로그도 남지 않는다.
 * detail 에 비밀번호·토큰 등 민감정보를 넣지 않는다.
 */
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogRepository auditLogRepository;

    @Transactional
    public void record(Long actorId, Long bookId, String action, String targetType, Long targetId,
                       Map<String, Object> detail) {
        ClientInfo client = currentClient();
        auditLogRepository.save(AuditLog.of(actorId, bookId, action, targetType, targetId, detail,
                client.ipAddress(), client.userAgent()));
    }

    private static ClientInfo currentClient() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return ClientInfo.from(attributes.getRequest());
        }
        return ClientInfo.unknown();
    }
}
