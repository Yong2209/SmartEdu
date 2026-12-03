package com.smartedu.modules.academic_management.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.smartedu.modules.academic_management.entity.CourseSection;

public interface CourseSectionRepository extends JpaRepository<CourseSection, Long> {
    List<CourseSection> findBySemesterIdOrderBySectionCodeAsc(Long semesterId);
    List<CourseSection> findBySemesterIdAndCourseIdOrderBySectionCodeAsc(Long semesterId, Long courseId);
    Optional<CourseSection> findBySemesterIdAndSectionCodeIgnoreCase(Long semesterId, String sectionCode);
    boolean existsBySemesterIdAndCourseId(Long semesterId, Long courseId);
    boolean existsBySemesterIdAndSectionCodeIgnoreCase(Long semesterId, String sectionCode);
    boolean existsByCourseId(Long courseId);

    @Query("SELECT COUNT(section) FROM CourseSection section "
            + "WHERE UPPER(section.sectionStatus) = 'OPEN' "
            + "AND section.currentEnrollment < section.maxCapacity")
    long countOpenSectionsWithSeats();

    @Query("SELECT section FROM CourseSection section "
            + "WHERE section.semester.id = :semesterId "
            + "AND section.course.isActive = true "
            + "AND UPPER(section.sectionStatus) = 'OPEN' "
            + "AND section.currentEnrollment < section.maxCapacity "
            + "ORDER BY section.sectionCode ASC")
    List<CourseSection> findAvailableBySemesterId(@Param("semesterId") Long semesterId);

    @Query("SELECT section FROM CourseSection section "
            + "WHERE section.semester.id = :semesterId "
            + "AND section.course.id = :courseId "
            + "AND section.course.isActive = true "
            + "AND UPPER(section.sectionStatus) = 'OPEN' "
            + "AND section.currentEnrollment < section.maxCapacity "
            + "ORDER BY section.sectionCode ASC")
    List<CourseSection> findAvailableBySemesterIdAndCourseId(
            @Param("semesterId") Long semesterId,
            @Param("courseId") Long courseId);
}
