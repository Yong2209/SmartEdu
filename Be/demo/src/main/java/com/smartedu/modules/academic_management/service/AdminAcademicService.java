package com.smartedu.modules.academic_management.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.academic_management.dto.AcademicDtos;
import com.smartedu.modules.academic_management.entity.Course;
import com.smartedu.modules.academic_management.entity.CourseSection;
import com.smartedu.modules.academic_management.entity.Room;
import com.smartedu.modules.academic_management.entity.SectionMeeting;
import com.smartedu.modules.academic_management.entity.Semester;
import com.smartedu.modules.academic_management.repository.CourseRepository;
import com.smartedu.modules.academic_management.repository.CourseSectionRepository;
import com.smartedu.modules.academic_management.repository.CoursePrerequisiteRepository;
import com.smartedu.modules.academic_management.repository.RoomRepository;
import com.smartedu.modules.academic_management.repository.SemesterRepository;
import com.smartedu.modules.system_monitoring.service.ActivityLogWriter;
import com.smartedu.modules.course_registration.repository.RegistrationPlanCourseRepository;
import com.smartedu.modules.course_registration.repository.StudentCourseRecordRepository;
import com.smartedu.modules.schedule_management.repository.ScheduleOptionSectionRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminAcademicService {

    private final AcademicCatalogService catalogService;
    private final CourseRepository courseRepository;
    private final CourseSectionRepository sectionRepository;
    private final CoursePrerequisiteRepository prerequisiteRepository;
    private final StudentCourseRecordRepository academicRecordRepository;
    private final RegistrationPlanCourseRepository planCourseRepository;
    private final ScheduleOptionSectionRepository scheduleOptionSectionRepository;
    private final SemesterRepository semesterRepository;
    private final RoomRepository roomRepository;
    private final AdminAccessGuard adminAccessGuard;
    private final ActivityLogWriter activityLogWriter;

    @Transactional(readOnly = true)
    public List<AcademicDtos.SemesterDto> listSemesters() {
        adminAccessGuard.requireAdmin();
        return catalogService.listSemesters();
    }

    @Transactional(readOnly = true)
    public List<AcademicDtos.CourseDto> listCourses(Long semesterId, String keyword) {
        adminAccessGuard.requireAdmin();
        if (semesterId != null && !semesterRepository.existsById(semesterId)) {
            throw new BusinessException("Không tìm thấy học kỳ.", HttpStatus.NOT_FOUND);
        }
        return catalogService.listAdminCourses(semesterId, keyword);
    }

    @Transactional(readOnly = true)
    public List<AcademicDtos.CourseSectionDto> listSections(Long semesterId, Long courseId) {
        adminAccessGuard.requireAdmin();
        return catalogService.getSectionsInSemester(semesterId, courseId);
    }

    @Transactional(readOnly = true)
    public List<AcademicDtos.RoomDto> listRooms() {
        adminAccessGuard.requireAdmin();
        return roomRepository.findAllByOrderByRoomCodeAsc().stream()
                .map(room -> new AcademicDtos.RoomDto(
                        room.getId(), room.getRoomCode(), room.getRoomName(),
                        room.getCampus() == null ? null : room.getCampus().getCampusName()))
                .toList();
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public AcademicDtos.CourseDto createCourse(AcademicDtos.CourseAdminRequest request) {
        adminAccessGuard.requireAdmin();
        String code = request.courseCode().trim();
        if (courseRepository.findByCourseCodeIgnoreCase(code).isPresent()) {
            throw new BusinessException("Mã học phần đã tồn tại.", HttpStatus.CONFLICT);
        }
        new CourseNames(courseRepository.findAll()).check(request.courseName(), code);
        Course course = Course.builder()
                .courseCode(code)
                .courseName(request.courseName().trim())
                .credits(request.credits())
                .description(normalize(request.description()))
                .isActive(request.isActive())
                .build();
        Course saved = courseRepository.save(course);
        activityLogWriter.record("ADMIN_COURSE_CREATED", "COURSE", saved.getId(),
                Map.of("courseCode", saved.getCourseCode(), "courseName", saved.getCourseName()));
        return courseDto(saved);
    }

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public AcademicDtos.CourseDto updateCourse(Long courseId, AcademicDtos.CourseAdminRequest request) {
        adminAccessGuard.requireAdmin();
        Course course = courseRepository.findById(courseId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy học phần.", HttpStatus.NOT_FOUND));
        String code = request.courseCode().trim();
        courseRepository.findByCourseCodeIgnoreCase(code)
                .filter(existing -> !existing.getId().equals(courseId))
                .ifPresent(existing -> { throw new BusinessException("Mã học phần đã tồn tại.", HttpStatus.CONFLICT); });

        new CourseNames(courseRepository.findAll()).check(request.courseName(), course.getCourseCode());
        course.setCourseCode(code);
        course.setCourseName(request.courseName().trim());
        course.setCredits(request.credits());
        course.setDescription(normalize(request.description()));
        course.setIsActive(request.isActive());
        Course saved = courseRepository.save(course);
        activityLogWriter.record("ADMIN_COURSE_UPDATED", "COURSE", saved.getId(),
                Map.of("courseCode", saved.getCourseCode(), "isActive", saved.getIsActive()));
        return courseDto(saved);
    }

    @Transactional
    public void deleteCourse(Long courseId) {
        adminAccessGuard.requireAdmin();
        Course course = getCourse(courseId);
        if (sectionRepository.existsByCourseId(courseId)
                || academicRecordRepository.existsByCourseId(courseId)
                || planCourseRepository.existsByCourseId(courseId)
                || prerequisiteRepository.existsByCourseIdOrPrerequisiteCourseId(courseId, courseId)) {
            throw new BusinessException(
                    "Không thể xóa học phần đang được lớp, bảng điểm, kế hoạch hoặc điều kiện tiên quyết tham chiếu. Hãy ngừng hoạt động học phần nếu cần ẩn khỏi danh mục.",
                    HttpStatus.CONFLICT);
        }
        activityLogWriter.record("ADMIN_COURSE_DELETED", "COURSE", courseId,
                Map.of("courseCode", course.getCourseCode(), "courseName", course.getCourseName()));
        courseRepository.delete(course);
    }

    @Transactional
    public AcademicDtos.CourseSectionDto createSection(AcademicDtos.CourseSectionAdminRequest request) {
        adminAccessGuard.requireAdmin();
        validateSection(request, 0);
        if (sectionRepository.existsBySemesterIdAndSectionCodeIgnoreCase(
                request.semesterId(), request.sectionCode().trim())) {
            throw new BusinessException("Mã lớp đã tồn tại trong học kỳ này.", HttpStatus.CONFLICT);
        }
        CourseSection section = CourseSection.builder()
                .semester(getSemester(request.semesterId()))
                .course(getCourse(request.courseId()))
                .sectionCode(request.sectionCode().trim())
                .instructorName(normalize(request.instructorName()))
                .maxCapacity(request.maxCapacity())
                .currentEnrollment(0)
                .sectionStatus(request.sectionStatus().trim().toUpperCase())
                .meetings(new ArrayList<>())
                .build();
        setMeeting(section, request);
        CourseSection saved = sectionRepository.save(section);
        activityLogWriter.record("ADMIN_SECTION_CREATED", "COURSE_SECTION", saved.getId(),
                Map.of("sectionCode", saved.getSectionCode(), "courseId", saved.getCourse().getId()));
        return catalogService.toSectionDto(saved);
    }

    @Transactional
    public AcademicDtos.CourseSectionDto updateSection(Long sectionId, AcademicDtos.CourseSectionAdminRequest request) {
        adminAccessGuard.requireAdmin();
        CourseSection section = sectionRepository.findById(sectionId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy lớp học phần.", HttpStatus.NOT_FOUND));
        validateSection(request, section.getCurrentEnrollment());
        boolean duplicateCode = sectionRepository.existsBySemesterIdAndSectionCodeIgnoreCase(
                request.semesterId(), request.sectionCode().trim());
        if (duplicateCode && (!section.getSemester().getId().equals(request.semesterId())
                || !section.getSectionCode().equalsIgnoreCase(request.sectionCode().trim()))) {
            throw new BusinessException("Mã lớp đã tồn tại trong học kỳ này.", HttpStatus.CONFLICT);
        }
        if (section.getCurrentEnrollment() > 0
                && (!section.getSemester().getId().equals(request.semesterId())
                        || !section.getCourse().getId().equals(request.courseId()))) {
            throw new BusinessException(
                    "Không thể chuyển lớp sang học kỳ hoặc học phần khác khi đã có sinh viên đăng ký.",
                    HttpStatus.CONFLICT);
        }

        section.setSemester(getSemester(request.semesterId()));
        section.setCourse(getCourse(request.courseId()));
        section.setSectionCode(request.sectionCode().trim());
        section.setInstructorName(normalize(request.instructorName()));
        section.setMaxCapacity(request.maxCapacity());
        section.setSectionStatus(request.sectionStatus().trim().toUpperCase());
        setMeeting(section, request);
        CourseSection saved = sectionRepository.save(section);
        activityLogWriter.record("ADMIN_SECTION_UPDATED", "COURSE_SECTION", saved.getId(),
                Map.of("sectionCode", saved.getSectionCode(), "courseId", saved.getCourse().getId()));
        return catalogService.toSectionDto(saved);
    }

    @Transactional
    public void deleteSection(Long sectionId) {
        adminAccessGuard.requireAdmin();
        CourseSection section = sectionRepository.findById(sectionId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy lớp học phần.", HttpStatus.NOT_FOUND));
        if (section.getCurrentEnrollment() > 0) {
            throw new BusinessException("Không thể xóa lớp đã có sinh viên đăng ký.", HttpStatus.CONFLICT);
        }
        if (scheduleOptionSectionRepository.existsByCourseSectionId(sectionId)) {
            throw new BusinessException("Không thể xóa lớp đã được dùng trong phương án thời khóa biểu.", HttpStatus.CONFLICT);
        }
        activityLogWriter.record("ADMIN_SECTION_DELETED", "COURSE_SECTION", sectionId,
                Map.of("sectionCode", section.getSectionCode(), "courseCode", section.getCourse().getCourseCode()));
        sectionRepository.delete(section);
    }

    private void validateSection(AcademicDtos.CourseSectionAdminRequest request, int currentEnrollment) {
        if (currentEnrollment > request.maxCapacity()) {
            throw new BusinessException("Sĩ số hiện tại không thể vượt quá sức chứa.", HttpStatus.BAD_REQUEST);
        }
        if (request.startPeriod() > request.endPeriod()) {
            throw new BusinessException("Tiết bắt đầu phải trước hoặc bằng tiết kết thúc.", HttpStatus.BAD_REQUEST);
        }
        if (!List.of("OPEN", "CLOSED", "CANCELLED").contains(request.sectionStatus().trim().toUpperCase())) {
            throw new BusinessException("Trạng thái lớp học phần không hợp lệ.", HttpStatus.BAD_REQUEST);
        }
    }

    private void setMeeting(CourseSection section, AcademicDtos.CourseSectionAdminRequest request) {
        Room room = request.roomId() == null ? null : roomRepository.findById(request.roomId())
                .orElseThrow(() -> new BusinessException("Không tìm thấy phòng học.", HttpStatus.NOT_FOUND));
        SectionMeeting meeting = section.getMeetings().isEmpty()
                ? SectionMeeting.builder().courseSection(section).build()
                : section.getMeetings().get(0);
        meeting.setWeekday(request.weekday());
        meeting.setStartPeriod(request.startPeriod());
        meeting.setEndPeriod(request.endPeriod());
        meeting.setRoom(room);
        if (section.getMeetings().isEmpty()) {
            section.getMeetings().add(meeting);
        }
    }

    private AcademicDtos.CourseDto courseDto(Course course) {
        return catalogService.listAdminCourses(null, course.getCourseCode()).stream()
                .filter(item -> item.getId().equals(course.getId()))
                .findFirst()
                .orElseThrow(() -> new BusinessException("Không thể đọc lại học phần vừa lưu."));
    }

    private Course getCourse(Long id) {
        return courseRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Không tìm thấy học phần.", HttpStatus.NOT_FOUND));
    }

    private Semester getSemester(Long id) {
        return semesterRepository.findById(id)
                .orElseThrow(() -> new BusinessException("Không tìm thấy học kỳ.", HttpStatus.NOT_FOUND));
    }

    private String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
