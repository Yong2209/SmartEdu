package com.smartedu.modules.schedule_management.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import com.smartedu.modules.schedule_management.entity.SavedSchedule;

public interface SavedScheduleRepository
        extends JpaRepository<SavedSchedule, Long> {

    @EntityGraph(attributePaths = {
            "scheduleOption.scheduleGeneration.registrationPlan.semester",
            "scheduleOption.sections.courseSection.course"
    })
    List<SavedSchedule> findByUserIdOrderBySavedAtDesc(Long userId);

    @EntityGraph(attributePaths = {
            "scheduleOption.scheduleGeneration.registrationPlan.semester",
            "scheduleOption.sections.courseSection.course"
    })
    Optional<SavedSchedule> findByIdAndUserId(Long id, Long userId);

    boolean existsByUserIdAndScheduleOptionId(Long userId, Long optionId);
}
