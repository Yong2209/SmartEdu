package com.smartedu.modules.system_monitoring.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.ai_integration.repository.AiCallLogRepository;
import com.smartedu.modules.system_monitoring.dto.SystemLogDtos;
import com.smartedu.modules.system_monitoring.repository.ActivityLogRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SystemLogService {

    private final ActivityLogRepository activityLogRepository;
    private final AiCallLogRepository aiCallLogRepository;
    private final AdminAccessGuard adminAccessGuard;

    @Transactional(readOnly = true)
    public List<SystemLogDtos.ActivityLogResponse> getActivityLogs(
            LocalDate from,
            LocalDate to
    ) {
        adminAccessGuard.requireAdmin();
        if (from != null && to != null && from.isAfter(to)) {
            throw new com.smartedu.common.exception.BusinessException("Khoảng ngày lọc nhật ký không hợp lệ.");
        }
        var logs = activityLogRepository.findWithinDateRange(
                from == null ? null : from.atStartOfDay(),
                to == null ? null : to.plusDays(1).atStartOfDay());

        return logs.stream()
                .map(log -> new SystemLogDtos.ActivityLogResponse(
                        log.getId(),
                        log.getActor() == null
                                ? null
                                : log.getActor().getFullName(),
                        log.getActionCode(),
                        log.getEntityType(),
                        log.getEntityId(),
                        log.getDetail(),
                        log.getIpAddress(),
                        log.getCreatedAt()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<SystemLogDtos.AiLogResponse> getAiLogs() {
        adminAccessGuard.requireAdmin();
        return aiCallLogRepository.findTop100ByOrderByCalledAtDesc()
                .stream()
                .map(log -> new SystemLogDtos.AiLogResponse(
                        log.getId(),
                        log.getOperationType(),
                        log.getProvider(),
                        log.getModelName(),
                        log.getResponseTimeMs(),
                        log.getPromptTokens(),
                        log.getCompletionTokens(),
                        log.getTotalTokens(),
                        log.getCallStatus(),
                        log.getErrorCode(),
                        log.getErrorMessage(),
                        log.getCalledAt()
                ))
                .toList();
    }
}
