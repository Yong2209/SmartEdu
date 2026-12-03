package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.common.security.CurrentUserResolver;
import com.smartedu.modules.academic_management.dto.AcademicDtos;
import com.smartedu.modules.academic_management.repository.CourseRepository;
import com.smartedu.modules.academic_management.repository.CourseSectionRepository;
import com.smartedu.modules.academic_management.repository.RoomRepository;
import com.smartedu.modules.academic_management.repository.SemesterRepository;
import com.smartedu.modules.academic_management.service.AdminAcademicService;
import com.smartedu.modules.system_monitoring.repository.ActivityLogRepository;
import com.smartedu.modules.user_management.repository.UserRepository;

@SpringBootTest
class AdminSectionCreationDatabaseTest {

    @Autowired private AdminAcademicService academicService;
    @Autowired private SemesterRepository semesterRepository;
    @Autowired private CourseRepository courseRepository;
    @Autowired private RoomRepository roomRepository;
    @Autowired private CourseSectionRepository sectionRepository;
    @Autowired private EntityManager entityManager;
    @Autowired private ActivityLogRepository activityLogRepository;
    @Autowired private UserRepository userRepository;

    @MockitoBean private AdminAccessGuard adminAccessGuard;
    @MockitoBean private CurrentUserResolver currentUserResolver;

    @Test
    @Transactional
    void createsSectionAndMeetingAgainstSqlServerThenRollsBackTestRow() {
        var semester = semesterRepository.findBySemesterCodeIgnoreCase("DEMO-HK1-2026").orElseThrow();
        var course = courseRepository.findByCourseCodeIgnoreCase("DEMO-CS101").orElseThrow();
        var room = roomRepository.findAllByOrderByRoomCodeAsc().stream().findFirst().orElseThrow();
        when(currentUserResolver.requireCurrentUser()).thenReturn(userRepository.findAll().stream().findFirst().orElseThrow());
        String sectionCode = "VERIFY-" + UUID.randomUUID().toString().substring(0, 12);

        var created = academicService.createSection(new AcademicDtos.CourseSectionAdminRequest(
                semester.getId(), course.getId(), sectionCode, "Kiểm thử tạo lớp", 35,
                "OPEN", 4, 2, 4, room.getId()));

        assertThat(created.getSectionCode()).isEqualTo(sectionCode);
        assertThat(created.getCourseCode()).isEqualTo("DEMO-CS101");
        assertThat(created.getMeetings()).hasSize(1);
        assertThat(created.getMeetings().get(0).getRoomCode()).isEqualTo(room.getRoomCode());
        assertThat(sectionRepository.findBySemesterIdAndSectionCodeIgnoreCase(semester.getId(), sectionCode))
                .isPresent();
        entityManager.flush();
        entityManager.clear();
        assertThat(activityLogRepository.findAllByOrderByCreatedAtDesc())
                .anySatisfy(log -> {
                    assertThat(log.getActionCode()).isEqualTo("ADMIN_SECTION_CREATED");
                    assertThat(log.getEntityId()).isEqualTo(created.getId());
                    assertThat(log.getCreatedAt()).isNotNull();
                });
    }

    @Test
    @Transactional
    void updatesClassFieldsAndMeetingInSqlServerThenRollsBackChanges() {
        var semester = semesterRepository.findBySemesterCodeIgnoreCase("DEMO-HK1-2026").orElseThrow();
        var course = courseRepository.findByCourseCodeIgnoreCase("DEMO-CS101").orElseThrow();
        var section = sectionRepository.findBySemesterIdAndCourseIdOrderBySectionCodeAsc(semester.getId(), course.getId())
                .stream().findFirst().orElseThrow();
        when(currentUserResolver.requireCurrentUser()).thenReturn(userRepository.findAll().stream().findFirst().orElseThrow());
        var alternativeRoom = roomRepository.findAllByOrderByRoomCodeAsc().stream()
                .filter(item -> section.getMeetings().isEmpty()
                        || section.getMeetings().get(0).getRoom() == null
                        || !item.getId().equals(section.getMeetings().get(0).getRoom().getId()))
                .findFirst().orElseGet(() -> roomRepository.findAllByOrderByRoomCodeAsc().get(0));

        var updated = academicService.updateSection(section.getId(), new AcademicDtos.CourseSectionAdminRequest(
                semester.getId(), course.getId(), section.getSectionCode(), "Giảng viên kiểm thử cập nhật", 1000,
                "CLOSED", 5, 7, 9, alternativeRoom.getId()));
        entityManager.flush();
        entityManager.clear();
        var reloaded = sectionRepository.findById(section.getId()).orElseThrow();

        assertThat(updated.getInstructorName()).isEqualTo("Giảng viên kiểm thử cập nhật");
        assertThat(updated.getMaxCapacity()).isEqualTo(1000);
        assertThat(updated.getSectionStatus()).isEqualTo("CLOSED");
        assertThat(updated.getMeetings().get(0).getWeekday()).isEqualTo(5);
        assertThat(updated.getMeetings().get(0).getStartPeriod()).isEqualTo(7);
        assertThat(updated.getMeetings().get(0).getEndPeriod()).isEqualTo(9);
        assertThat(updated.getMeetings().get(0).getRoomCode()).isEqualTo(alternativeRoom.getRoomCode());
        assertThat(reloaded.getInstructorName()).isEqualTo("Giảng viên kiểm thử cập nhật");
        assertThat(reloaded.getSectionStatus()).isEqualTo("CLOSED");
        assertThat(reloaded.getMeetings().get(0).getRoom().getId()).isEqualTo(alternativeRoom.getId());
        assertThat(activityLogRepository.findAllByOrderByCreatedAtDesc())
                .anySatisfy(log -> {
                    assertThat(log.getActionCode()).isEqualTo("ADMIN_SECTION_UPDATED");
                    assertThat(log.getEntityId()).isEqualTo(section.getId());
                    assertThat(log.getCreatedAt()).isNotNull();
                });
    }
}
