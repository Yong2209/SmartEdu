package com.smartedu.modules.schedule_management.service;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartedu.common.exception.BusinessException;
import com.smartedu.common.security.CurrentUserResolver;
import com.smartedu.modules.schedule_management.dto.SavedScheduleDtos;
import com.smartedu.modules.schedule_management.dto.WeeklyScheduleDtos;
import com.smartedu.modules.schedule_management.entity.SavedSchedule;
import com.smartedu.modules.schedule_management.repository.SavedScheduleRepository;
import com.smartedu.modules.schedule_management.repository.ScheduleOptionRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SavedScheduleService {

    private final SavedScheduleRepository savedRepository;
    private final ScheduleOptionRepository optionRepository;
    private final CurrentUserResolver currentUserResolver;
    private final WeeklyScheduleService weeklyScheduleService;
    private final ObjectMapper objectMapper;

    @Transactional
    public SavedScheduleDtos.SavedScheduleResponse save(
            SavedScheduleDtos.SaveRequest request
    ) {
        var user = currentUserResolver.requireCurrentUser();

        var displayName = request.displayName().strip();
        SavedSchedule.SavedScheduleBuilder savedBuilder = SavedSchedule.builder()
                .user(user)
                .displayName(displayName);

        if (request.optionId() != null && request.snapshot() == null) {
            var option = optionRepository
                    .findByIdAndScheduleGenerationRegistrationPlanUserId(
                            request.optionId(),
                            user.getId()
                    )
                    .orElseThrow(() -> new BusinessException(
                            "Không tìm thấy phương án.",
                            HttpStatus.NOT_FOUND
                    ));

            if (savedRepository.existsByUserIdAndScheduleOptionId(
                    user.getId(),
                    option.getId()
            )) {
                throw new BusinessException(
                        "Phương án này đã được lưu trước đó.",
                        HttpStatus.CONFLICT
                );
            }
            savedBuilder.scheduleOption(option);
        } else if (request.optionId() == null && isValidSnapshot(request.snapshot())) {
            try {
                String snapshotJson = objectMapper.writeValueAsString(request.snapshot());
                if (snapshotJson.length() > 1_000_000) {
                    throw new BusinessException(
                            "Dữ liệu thời khóa biểu vượt quá giới hạn lưu trữ.",
                            HttpStatus.PAYLOAD_TOO_LARGE
                    );
                }
                savedBuilder.snapshotJson(snapshotJson);
            } catch (JsonProcessingException exception) {
                throw new BusinessException(
                        "Không thể đọc dữ liệu thời khóa biểu.",
                        HttpStatus.BAD_REQUEST
                );
            }
        } else {
            throw new BusinessException(
                    "Cần cung cấp phương án Backend hoặc lịch nhập tay hợp lệ.",
                    HttpStatus.BAD_REQUEST
            );
        }

        return toResponse(savedRepository.save(savedBuilder.build()));
    }

    @Transactional(readOnly = true)
    public List<SavedScheduleDtos.SavedScheduleResponse> getMySchedules() {
        Long userId = currentUserResolver.requireCurrentUser().getId();

        return savedRepository.findByUserIdOrderBySavedAtDesc(userId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public SavedScheduleDtos.SavedScheduleDetail getDetails(Long savedId) {
        Long userId = currentUserResolver.requireCurrentUser().getId();
        SavedSchedule saved = getOwnedSavedSchedule(savedId, userId);
        var response = toResponse(saved);
        WeeklyScheduleDtos.WeeklyScheduleResponse weeklySchedule = saved.getScheduleOption() == null
                ? null
                : weeklyScheduleService.getWeeklySchedule(saved.getScheduleOption().getId());

        return new SavedScheduleDtos.SavedScheduleDetail(
                response.id(),
                response.optionId(),
                response.optionName(),
                response.displayName(),
                response.savedAt(),
                response.semesterName(),
                response.courseCount(),
                response.totalCredits(),
                response.manual(),
                weeklySchedule,
                saved.getScheduleOption() == null ? snapshotNode(saved) : null
        );
    }

    @Transactional
    public SavedScheduleDtos.SavedScheduleResponse rename(
            Long savedId,
            SavedScheduleDtos.RenameRequest request
    ) {
        Long userId = currentUserResolver.requireCurrentUser().getId();

        SavedSchedule saved = getOwnedSavedSchedule(savedId, userId);
        saved.setDisplayName(request.displayName().strip());

        return toResponse(savedRepository.save(saved));
    }

    @Transactional
    public void delete(Long savedId) {
        Long userId = currentUserResolver.requireCurrentUser().getId();

        SavedSchedule saved = getOwnedSavedSchedule(savedId, userId);
        savedRepository.delete(saved);
    }

    private SavedSchedule getOwnedSavedSchedule(Long id, Long userId) {
        return savedRepository.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new BusinessException(
                        "Không tìm thấy thời khóa biểu đã lưu.",
                        HttpStatus.NOT_FOUND
                ));
    }

    private SavedScheduleDtos.SavedScheduleResponse toResponse(
            SavedSchedule saved
    ) {
        boolean manual = saved.getScheduleOption() == null;
        JsonNode snapshot = manual ? snapshotNode(saved) : null;
        var option = saved.getScheduleOption();
        String optionName = manual
                ? snapshot.path("option").path("optionName").asText("Lịch nhập tay")
                : option.getOptionName();
        String semesterName = manual
                ? snapshot.path("semesterName").asText(null)
                : semesterLabel(option);
        int courseCount = manual
                ? snapshot.path("option").path("sections").size()
                : option.getSections().size();
        var totalCredits = manual
                ? snapshot.path("option").path("totalCredits").decimalValue()
                : option.getTotalCredits();

        return new SavedScheduleDtos.SavedScheduleResponse(
                saved.getId(),
                option == null ? null : option.getId(),
                optionName,
                saved.getDisplayName(),
                saved.getSavedAt() == null
                        ? java.time.LocalDateTime.now().toString()
                        : saved.getSavedAt().toString(),
                semesterName,
                courseCount,
                totalCredits,
                manual
        );
    }

    private String semesterLabel(
            com.smartedu.modules.schedule_management.entity.ScheduleOption option
    ) {
        var semester = option.getScheduleGeneration().getRegistrationPlan().getSemester();
        return semester.getSemesterName() + " · " + semester.getAcademicYear();
    }

    private boolean isValidSnapshot(JsonNode snapshot) {
        return snapshot != null
                && snapshot.isObject()
                && snapshot.path("option").isObject()
                && snapshot.path("option").path("sections").isArray()
                && snapshot.path("weeklySchedule").isObject()
                && snapshot.path("weeklySchedule").path("meetings").isArray()
                && snapshot.path("option").path("totalCredits").isNumber();
    }

    private JsonNode snapshotNode(SavedSchedule saved) {
        try {
            return objectMapper.readTree(saved.getSnapshotJson());
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Thời khóa biểu đã lưu bị lỗi dữ liệu.", exception);
        }
    }
}
