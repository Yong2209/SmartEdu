package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import com.smartedu.modules.academic_management.dto.AcademicDtos.CourseDto;
import com.smartedu.modules.academic_management.dto.AcademicDtos.CourseSectionDto;
import com.smartedu.modules.academic_management.service.AcademicCatalogService;
import com.smartedu.modules.academic_management.repository.SemesterRepository;
import com.smartedu.modules.ai_integration.dto.AiDtos.UpdateQuestionRequest;
import com.smartedu.modules.ai_integration.entity.Question;
import com.smartedu.modules.ai_integration.entity.QuestionOption;
import com.smartedu.modules.ai_integration.entity.QuestionSet;
import com.smartedu.modules.ai_integration.service.AiQuestionService;
import com.smartedu.modules.schedule_management.repository.SavedScheduleRepository;
import com.smartedu.modules.schedule_management.service.WeeklyScheduleService;
import com.smartedu.common.security.CurrentUserResolver;
import com.smartedu.modules.user_management.repository.UserRepository;

@SpringBootTest
class SmartEduApplicationTests {

    @Autowired
    private SavedScheduleRepository savedScheduleRepository;

    @Autowired
    private AcademicCatalogService academicCatalogService;

    @Autowired
    private SemesterRepository semesterRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CurrentUserResolver currentUserResolver;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private WeeklyScheduleService weeklyScheduleService;

    @Autowired
    private AiQuestionService aiQuestionService;

    @Test
    void contextLoads() {
    }

    @Test
    @Transactional
    void changingAQuestionAnswerPersistsWithoutReplacingOptions() {
        var owner = userRepository.findAll().stream().findFirst().orElseThrow();
        var set = QuestionSet.builder().user(owner).title("AI answer integration check").build();
        entityManager.persist(set);
        var question = Question.builder().questionSet(set).questionType("TRUE_FALSE")
                .content("Nội dung kiểm thử").displayOrder(1).build();
        var oldAnswer = QuestionOption.builder().question(question).optionLabel("A").displayOrder(1)
                .content("Đúng").isCorrect(true).build();
        var newAnswer = QuestionOption.builder().question(question).optionLabel("B").displayOrder(2)
                .content("Sai").isCorrect(false).build();
        question.getOptions().addAll(List.of(oldAnswer, newAnswer));
        entityManager.persist(question);
        entityManager.flush();
        entityManager.clear();

        var update = new UpdateQuestionRequest();
        update.setContent(question.getContent());
        update.setDifficulty("HARD");
        update.setCorrectOptionId(newAnswer.getId());
        aiQuestionService.updateQuestion(owner, question.getId(), update);
        entityManager.flush();
        entityManager.clear();

        assertThat(entityManager.find(QuestionOption.class, oldAnswer.getId()).getIsCorrect()).isFalse();
        assertThat(entityManager.find(QuestionOption.class, newAnswer.getId()).getIsCorrect()).isTrue();
        assertThat(entityManager.find(Question.class, question.getId()).getDifficulty()).isEqualTo("HARD");
    }

    @Test
    void savedScheduleLibraryQueryWorksAgainstConfiguredDatabase() {
        savedScheduleRepository.findByUserIdOrderBySavedAtDesc(Long.MAX_VALUE);
    }

    @Test
    void currentUserRoleIsInitializedForStudentGuardsAfterRepositoryReturns() {
        var existingUser = userRepository.findAll().stream().findFirst().orElseThrow();
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(existingUser.getUsername(), null, List.of()));
        try {
            var resolvedUser = currentUserResolver.requireCurrentUser();
            assertThat(resolvedUser.getRole().getCode()).isNotBlank();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void weeklyScheduleLoadsWithoutFetchingMultipleListCollections() {
        List<Object[]> ownedOptions = entityManager.createQuery("""
                select scheduleOption.id, owner.username
                from ScheduleOption scheduleOption
                join scheduleOption.scheduleGeneration generation
                join generation.registrationPlan plan
                join plan.user owner
                order by scheduleOption.id desc
                """, Object[].class).setMaxResults(1).getResultList();
        assertThat(ownedOptions).isNotEmpty();

        Long optionId = ((Number) ownedOptions.getFirst()[0]).longValue();
        String username = (String) ownedOptions.getFirst()[1];
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(username, null, List.of()));
        try {
            var weekly = weeklyScheduleService.getWeeklySchedule(optionId);
            assertThat(weekly.optionId()).isEqualTo(optionId);
            assertThat(weekly.meetings()).isNotEmpty();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void demoCatalogMatchesAdminAndStudentViewsInSqlServer() {
        Long semesterId = semesterRepository.findBySemesterCodeIgnoreCase("DEMO-HK1-2026")
                .orElseThrow().getId();
        List<CourseDto> adminCourses = academicCatalogService.listAdminCourses(semesterId, "DEMO-CS");
        List<CourseDto> studentCourses = academicCatalogService.getCoursesInSemester(semesterId, "DEMO-CS");
        List<CourseSectionDto> studentSections = academicCatalogService.getAvailableSectionsInSemester(semesterId, null)
                .stream().filter(section -> section.getCourseCode().startsWith("DEMO-CS")).toList();

        assertThat(adminCourses).hasSize(10);
        assertThat(studentCourses).hasSize(10);
        assertThat(studentSections).hasSize(30);
        assertThat(studentCourses).extracting(CourseDto::getCourseCode)
                .containsExactlyElementsOf(adminCourses.stream().map(CourseDto::getCourseCode).toList());
        assertThat(adminCourses).allSatisfy(course -> assertThat(course.getOpenSectionsCount()).isEqualTo(3));
        assertThat(studentSections).allSatisfy(section -> {
            assertThat(section.getSectionStatus()).isEqualToIgnoringCase("OPEN");
            assertThat(section.getCurrentEnrollment()).isLessThan(section.getMaxCapacity());
            assertThat(section.getInstructorName()).isNotBlank();
            assertThat(section.getMeetings()).isNotEmpty();
            assertThat(section.getMeetings()).allSatisfy(meeting -> {
                assertThat(meeting.getRoomCode()).isNotBlank();
                assertThat(meeting.getWeekday()).isBetween(1, 7);
                assertThat(meeting.getStartPeriod()).isLessThanOrEqualTo(meeting.getEndPeriod());
            });
        });

        CourseDto objectOriented = studentCourses.stream()
                .filter(course -> "DEMO-CS202".equals(course.getCourseCode()))
                .findFirst().orElseThrow();
        assertThat(objectOriented.getPrerequisites()).extracting("courseCode").contains("DEMO-CS102");
        CourseDto artificialIntelligence = studentCourses.stream()
                .filter(course -> "DEMO-CS303".equals(course.getCourseCode()))
                .findFirst().orElseThrow();
        assertThat(artificialIntelligence.getPrerequisites()).extracting("courseCode")
                .containsExactlyInAnyOrder("DEMO-CS201", "DEMO-CS202");
    }
}
