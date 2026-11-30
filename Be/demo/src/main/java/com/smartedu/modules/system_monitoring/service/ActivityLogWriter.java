package com.smartedu.modules.system_monitoring.service;

import org.springframework.stereotype.Component;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartedu.common.security.CurrentUserResolver;
import com.smartedu.modules.system_monitoring.entity.ActivityLog;
import com.smartedu.modules.system_monitoring.repository.ActivityLogRepository;
import com.smartedu.modules.user_management.entity.User;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class ActivityLogWriter {

    private final ActivityLogRepository activityLogRepository;
    private final CurrentUserResolver currentUserResolver;
    private final ObjectMapper objectMapper;

    public void record(String actionCode, String entityType, Long entityId, Object detail) {
        record(currentUserResolver.requireCurrentUser(), actionCode, entityType, entityId, detail);
    }

    public void record(User actor, String actionCode, String entityType, Long entityId, Object detail) {
        ActivityLog log = new ActivityLog();
        log.setActor(actor);
        log.setActionCode(actionCode);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        try {
            log.setDetail(detail == null ? null : objectMapper.writeValueAsString(detail));
        } catch (JsonProcessingException exception) {
            throw new IllegalArgumentException("Không thể ghi chi tiết nhật ký hoạt động.", exception);
        }
        activityLogRepository.save(log);
    }
}
