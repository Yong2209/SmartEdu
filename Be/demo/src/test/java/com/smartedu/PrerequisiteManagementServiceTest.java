package com.smartedu;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.academic_management.dto.PrerequisiteDtos.CreateRequest;
import com.smartedu.modules.academic_management.entity.Course;
import com.smartedu.modules.academic_management.entity.CoursePrerequisite;
import com.smartedu.modules.academic_management.repository.CoursePrerequisiteRepository;
import com.smartedu.modules.academic_management.repository.CourseRepository;
import com.smartedu.modules.academic_management.service.PrerequisiteManagementService;
import com.smartedu.modules.system_monitoring.service.ActivityLogWriter;
import com.smartedu.modules.user_management.entity.User;

@ExtendWith(MockitoExtension.class)
class PrerequisiteManagementServiceTest {

    @Mock private CourseRepository courseRepository;
    @Mock private CoursePrerequisiteRepository prerequisiteRepository;
    @Mock private AdminAccessGuard adminAccessGuard;
    @Mock private ActivityLogWriter activityLogWriter;

    private PrerequisiteManagementService service;
    private Course courseA;
    private Course courseB;
    private Course courseC;
    private Course courseD;
    private CoursePrerequisite relationToReplace;
    private CoursePrerequisite pathAtoD;
    private CoursePrerequisite pathDtoB;

    @BeforeEach
    void setUp() {
        service = new PrerequisiteManagementService(
                courseRepository, prerequisiteRepository, adminAccessGuard, activityLogWriter);
        when(adminAccessGuard.requireAdmin()).thenReturn(new User());

        courseA = course(1L, "CS101");
        courseB = course(2L, "CS201");
        courseC = course(3L, "CS102");
        courseD = course(4L, "CS150");
        relationToReplace = edge(10L, courseA, courseC);
        pathAtoD = edge(11L, courseA, courseD);
        pathDtoB = edge(12L, courseD, courseB);
    }

    @Test
    void updateRejectsCycleAcrossOtherPrerequisiteRelations() {
        when(prerequisiteRepository.findById(10L)).thenReturn(Optional.of(relationToReplace));
        when(courseRepository.findById(1L)).thenReturn(Optional.of(courseA));
        when(courseRepository.findById(2L)).thenReturn(Optional.of(courseB));
        when(prerequisiteRepository.existsByCourseIdAndPrerequisiteCourseIdAndIdNot(2L, 1L, 10L))
                .thenReturn(false);
        when(prerequisiteRepository.findByCourseId(1L)).thenReturn(List.of(relationToReplace, pathAtoD));
        when(prerequisiteRepository.findByCourseId(4L)).thenReturn(List.of(pathDtoB));

        assertThatThrownBy(() -> service.update(10L, new CreateRequest(2L, 1L)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("chu trình");

        verify(prerequisiteRepository, org.mockito.Mockito.never()).save(any());
    }

    private Course course(Long id, String code) {
        return Course.builder().id(id).courseCode(code).courseName(code).build();
    }

    private CoursePrerequisite edge(Long id, Course course, Course prerequisite) {
        return CoursePrerequisite.builder()
                .id(id)
                .course(course)
                .prerequisiteCourse(prerequisite)
                .build();
    }
}
