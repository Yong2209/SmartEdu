package com.smartedu.modules.schedule_management.dto;

import java.math.BigDecimal;

import com.fasterxml.jackson.databind.JsonNode;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class SavedScheduleDtos {

    private SavedScheduleDtos() {
    }

    public record SaveRequest(
            Long optionId,
            @NotBlank @Size(max = 255) String displayName,
            JsonNode snapshot
    ) {
    }

    public record RenameRequest(
            @NotBlank @Size(max = 255) String displayName
    ) {
    }

    public record SavedScheduleResponse(
            Long id,
            Long optionId,
            String optionName,
            String displayName,
            String savedAt,
            String semesterName,
            Integer courseCount,
            BigDecimal totalCredits,
            boolean manual
    ) {
    }

    public record SavedScheduleDetail(
            Long id,
            Long optionId,
            String optionName,
            String displayName,
            String savedAt,
            String semesterName,
            Integer courseCount,
            BigDecimal totalCredits,
            boolean manual,
            WeeklyScheduleDtos.WeeklyScheduleResponse weeklySchedule,
            JsonNode snapshot
    ) {
    }
}
