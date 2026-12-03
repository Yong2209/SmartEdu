package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.smartedu.modules.academic_management.entity.Course;
import com.smartedu.modules.academic_management.entity.CoursePrerequisite;
import com.smartedu.modules.academic_management.repository.CoursePrerequisiteRepository;
import com.smartedu.modules.academic_management.repository.CourseRepository;
import com.smartedu.modules.academic_management.repository.CourseSectionRepository;
import com.smartedu.modules.academic_management.repository.SectionMeetingRepository;
import com.smartedu.modules.course_registration.dto.RegistrationDtos.PrerequisiteCheckRequest;
import com.smartedu.modules.course_registration.entity.StudentCourseRecord;
import com.smartedu.modules.course_registration.repository.RegistrationPlanRepository;
import com.smartedu.modules.course_registration.repository.RegistrationPreferenceRepository;
import com.smartedu.modules.course_registration.repository.StudentCourseRecordRepository;
import com.smartedu.modules.course_registration.service.RegistrationCheckService;
import com.smartedu.modules.course_registration.service.RegistrationPlanService;
import com.smartedu.modules.user_management.entity.User;

@ExtendWith(MockitoExtension.class)
class RegistrationCheckPrerequisiteTest {

    @Mock private RegistrationPlanService planService;
    @Mock private RegistrationPlanRepository planRepository;
    @Mock private RegistrationPreferenceRepository preferenceRepository;
    @Mock private CourseRepository courseRepository;
    @Mock private CourseSectionRepository courseSectionRepository;
    @Mock private SectionMeetingRepository sectionMeetingRepository;
    @Mock private CoursePrerequisiteRepository prerequisiteRepository;
    @Mock private StudentCourseRecordRepository studentCourseRecordRepository;

    private RegistrationCheckService service;
    private User student;
    private Course targetCourse;
    private Course prerequisiteCourse;
    private CoursePrerequisite relation;

    @BeforeEach
    void setUp() {
        service = new RegistrationCheckService(
                planService,
                planRepository,
                preferenceRepository,
                courseRepository,
                courseSectionRepository,
                sectionMeetingRepository,
                prerequisiteRepository,
                studentCourseRecordRepository);

        student = new User();
        student.setId(500L);
        targetCourse = course(202L, "DEMO-CS202", "Lập trình hướng đối tượng");
        prerequisiteCourse = course(102L, "DEMO-CS102", "Lập trình căn bản");
        relation = CoursePrerequisite.builder()
                .course(targetCourse)
                .prerequisiteCourse(prerequisiteCourse)
                .build();

        when(courseRepository.findAllById(any())).thenReturn(List.of(targetCourse));
        when(prerequisiteRepository.findByCourseIdIn(List.of(targetCourse.getId())))
                .thenReturn(List.of(relation));
    }

    @Test
    void checkListsMissingPrerequisiteWhenStudentHasNotPassedIt() {
        when(studentCourseRecordRepository.findByUserIdAndResultStatusIgnoreCase(500L, "PASSED"))
                .thenReturn(List.of());

        var result = service.checkPrerequisites(
                student,
                new PrerequisiteCheckRequest(null, List.of(targetCourse.getId())));

        assertThat(result.getEligibleCount()).isZero();
        assertThat(result.getIneligibleCount()).isEqualTo(1);
        assertThat(result.getIneligibleCourses()).singleElement().satisfies(course -> {
            assertThat(course.getCourseName()).isEqualTo("Lập trình hướng đối tượng");
            assertThat(course.getMissingPrerequisites()).singleElement().satisfies(missing -> {
                assertThat(missing.getCourseCode()).isEqualTo("DEMO-CS102");
                assertThat(missing.getCourseName()).isEqualTo("Lập trình căn bản");
            });
        });
    }

    @Test
    void checkAllowsCourseWhenStudentHasPassedItsPrerequisite() {
        when(studentCourseRecordRepository.findByUserIdAndResultStatusIgnoreCase(500L, "PASSED"))
                .thenReturn(List.of(StudentCourseRecord.builder()
                        .user(student)
                        .course(prerequisiteCourse)
                        .resultStatus("PASSED")
                        .build()));

        var result = service.checkPrerequisites(
                student,
                new PrerequisiteCheckRequest(null, List.of(targetCourse.getId())));

        assertThat(result.getEligibleCount()).isEqualTo(1);
        assertThat(result.getIneligibleCount()).isZero();
        assertThat(result.getEligibleCourses()).singleElement().satisfies(course -> {
            assertThat(course.getCourseName()).isEqualTo("Lập trình hướng đối tượng");
            assertThat(course.getMissingPrerequisites()).isEmpty();
        });
    }

    private Course course(Long id, String code, String name) {
        return Course.builder()
                .id(id)
                .courseCode(code)
                .courseName(name)
                .credits(BigDecimal.valueOf(3))
                .build();
    }
}
