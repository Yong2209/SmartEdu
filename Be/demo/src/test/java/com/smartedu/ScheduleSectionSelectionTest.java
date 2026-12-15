package com.smartedu;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.common.security.CurrentUserResolver;
import com.smartedu.modules.academic_management.entity.CourseSection;
import com.smartedu.modules.academic_management.repository.CoursePrerequisiteRepository;
import com.smartedu.modules.academic_management.repository.CourseSectionRepository;
import com.smartedu.modules.course_registration.entity.RegistrationPlan;
import com.smartedu.modules.course_registration.entity.RegistrationPlanCourse;
import com.smartedu.modules.course_registration.entity.RegistrationPreference;
import com.smartedu.modules.course_registration.repository.RegistrationPlanRepository;
import com.smartedu.modules.course_registration.repository.RegistrationPreferenceRepository;
import com.smartedu.modules.course_registration.repository.StudentCourseRecordRepository;
import com.smartedu.modules.schedule_management.dto.ScheduleDtos.GenerateRequest;
import com.smartedu.modules.schedule_management.repository.ScheduleGenerationRepository;
import com.smartedu.modules.schedule_management.repository.ScheduleOptionRepository;
import com.smartedu.modules.schedule_management.service.ScheduleGenerationService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ScheduleSectionSelectionTest {
    @Test void onlyRequestedOpenClassesBecomeCandidates() {
        var user = mock(CurrentUserResolver.class, RETURNS_DEEP_STUBS);
        var plans = mock(RegistrationPlanRepository.class);
        var prefs = mock(RegistrationPreferenceRepository.class);
        var sections = mock(CourseSectionRepository.class);
        var generations = mock(ScheduleGenerationRepository.class);
        var service = new ScheduleGenerationService(plans, prefs, sections,
                mock(CoursePrerequisiteRepository.class), mock(StudentCourseRecordRepository.class),
                generations, mock(ScheduleOptionRepository.class), user);
        var plan = mock(RegistrationPlan.class, RETURNS_DEEP_STUBS);
        var course = mock(RegistrationPlanCourse.class, RETURNS_DEEP_STUBS);
        when(user.requireCurrentUser().getId()).thenReturn(1L);
        when(plans.findByIdAndUserId(2L, 1L)).thenReturn(Optional.of(plan));
        when(plan.getId()).thenReturn(2L);
        when(plan.getSemester().getId()).thenReturn(3L);
        when(course.getCourse().getId()).thenReturn(4L);
        when(course.getCourse().getCredits()).thenReturn(BigDecimal.valueOf(3));
        when(plan.getPlanCourses()).thenReturn(List.of(course));
        var pref = mock(RegistrationPreference.class);
        when(pref.getMinCredits()).thenReturn(BigDecimal.valueOf(12));
        when(pref.getMaxCredits()).thenReturn(BigDecimal.valueOf(25));
        when(prefs.findByRegistrationPlanId(2L)).thenReturn(Optional.of(pref));
        var subject = course.getCourse();
        var classes = List.of(10L, 11L, 12L).stream().map(id -> {
            var section = mock(CourseSection.class);
            when(section.getId()).thenReturn(id);
            when(section.getCourse()).thenReturn(subject);
            when(section.getSectionStatus()).thenReturn("OPEN");
            when(section.getMaxCapacity()).thenReturn(20);
            when(section.getCurrentEnrollment()).thenReturn(id == 12L ? 20 : 0);
            return section;
        }).toList();
        when(sections.findBySemesterIdAndCourseIdOrderBySectionCodeAsc(3L,4L)).thenReturn(classes);
        when(generations.save(any())).thenAnswer(inv -> inv.getArgument(0));
        assertThat(service.generate(new GenerateRequest(2L,20)).totalCandidates()).isEqualTo(2L);
        var filtered = service.generate(new GenerateRequest(2L,20,List.of(11L,11L,12L)));
        assertThat(filtered.totalCandidates()).isEqualTo(1L);
        assertThat(filtered.feasibleCandidates()).isZero();
        for (var ids : List.of(List.<Long>of(),List.of(12L),List.of(999L))) {
            assertThatThrownBy(() -> service.generate(new GenerateRequest(2L,20,ids)))
                    .isInstanceOf(BusinessException.class).hasMessageContaining("còn chỗ");
        }
    }
}
