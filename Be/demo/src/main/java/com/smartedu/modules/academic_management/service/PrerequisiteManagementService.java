package com.smartedu.modules.academic_management.service;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.academic_management.dto.PrerequisiteDtos;
import com.smartedu.modules.academic_management.entity.Course;
import com.smartedu.modules.academic_management.entity.CoursePrerequisite;
import com.smartedu.modules.academic_management.repository.CoursePrerequisiteRepository;
import com.smartedu.modules.academic_management.repository.CourseRepository;
import com.smartedu.modules.system_monitoring.service.ActivityLogWriter;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PrerequisiteManagementService {

    private final CourseRepository courseRepository;
    private final CoursePrerequisiteRepository prerequisiteRepository;
    private final AdminAccessGuard adminAccessGuard;
    private final ActivityLogWriter activityLogWriter;

    @Transactional
    public PrerequisiteDtos.PrerequisiteResponse create(
            PrerequisiteDtos.CreateRequest request
    ) {
        var actor = adminAccessGuard.requireAdmin();
        if (request.courseId().equals(request.prerequisiteCourseId())) {
            throw new BusinessException(
                    "Một học phần không thể là điều kiện tiên quyết của chính nó.",
                    HttpStatus.BAD_REQUEST
            );
        }

        Course course = getCourse(request.courseId());
        Course prerequisite = getCourse(request.prerequisiteCourseId());

        if (prerequisiteRepository.existsByCourseIdAndPrerequisiteCourseId(
                course.getId(),
                prerequisite.getId()
        )) {
            throw new BusinessException(
                    "Điều kiện tiên quyết đã tồn tại.",
                    HttpStatus.CONFLICT
            );
        }

        if (wouldCreateCycle(course.getId(), prerequisite.getId())) {
            throw new BusinessException(
                    "Không thể thêm điều kiện này vì sẽ tạo chu trình tiên quyết.",
                    HttpStatus.BAD_REQUEST
            );
        }

        CoursePrerequisite entity = CoursePrerequisite.builder()
                .course(course)
                .prerequisiteCourse(prerequisite)
                .createdBy(actor)
                .build();

        CoursePrerequisite saved = prerequisiteRepository.save(entity);
        activityLogWriter.record("ADMIN_PREREQUISITE_CREATED", "COURSE_PREREQUISITE", saved.getId(),
                java.util.Map.of("courseId", course.getId(), "prerequisiteCourseId", prerequisite.getId()));
        return toResponse(saved);
    }

    @Transactional
    public PrerequisiteDtos.PrerequisiteResponse update(
            Long relationId,
            PrerequisiteDtos.CreateRequest request
    ) {
        var actor = adminAccessGuard.requireAdmin();
        CoursePrerequisite relation = prerequisiteRepository.findById(relationId)
                .orElseThrow(() -> new BusinessException("Không tìm thấy điều kiện tiên quyết.", HttpStatus.NOT_FOUND));
        if (request.courseId().equals(request.prerequisiteCourseId())) {
            throw new BusinessException("Một học phần không thể là điều kiện tiên quyết của chính nó.", HttpStatus.BAD_REQUEST);
        }

        Course course = getCourse(request.courseId());
        Course prerequisite = getCourse(request.prerequisiteCourseId());
        if (prerequisiteRepository.existsByCourseIdAndPrerequisiteCourseIdAndIdNot(
                course.getId(), prerequisite.getId(), relationId)) {
            throw new BusinessException("Điều kiện tiên quyết đã tồn tại.", HttpStatus.CONFLICT);
        }
        if (wouldCreateCycle(course.getId(), prerequisite.getId(), relationId)) {
            throw new BusinessException("Không thể thêm điều kiện này vì sẽ tạo chu trình tiên quyết.", HttpStatus.BAD_REQUEST);
        }

        Long previousCourseId = relation.getCourse().getId();
        Long previousPrerequisiteId = relation.getPrerequisiteCourse().getId();
        relation.setCourse(course);
        relation.setPrerequisiteCourse(prerequisite);
        CoursePrerequisite saved = prerequisiteRepository.save(relation);
        activityLogWriter.record(actor, "ADMIN_PREREQUISITE_UPDATED", "COURSE_PREREQUISITE", saved.getId(),
                java.util.Map.of("fromCourseId", previousCourseId,
                        "fromPrerequisiteCourseId", previousPrerequisiteId,
                        "courseId", course.getId(),
                        "prerequisiteCourseId", prerequisite.getId()));
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<PrerequisiteDtos.PrerequisiteResponse> getAll() {
        adminAccessGuard.requireAdmin();
        return prerequisiteRepository.findAll().stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<PrerequisiteDtos.PrerequisiteResponse> getByCourse(
            Long courseId
    ) {
        adminAccessGuard.requireAdmin();
        getCourse(courseId);

        return prerequisiteRepository.findByCourseId(courseId)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public void delete(Long courseId, Long prerequisiteCourseId) {
        adminAccessGuard.requireAdmin();
        if (!prerequisiteRepository.existsByCourseIdAndPrerequisiteCourseId(
                courseId,
                prerequisiteCourseId
        )) {
            throw new BusinessException(
                    "Không tìm thấy điều kiện tiên quyết.",
                    HttpStatus.NOT_FOUND
            );
        }

        prerequisiteRepository.deleteByCourseIdAndPrerequisiteCourseId(
                courseId,
                prerequisiteCourseId
        );
        activityLogWriter.record("ADMIN_PREREQUISITE_DELETED", "COURSE", courseId,
                java.util.Map.of("prerequisiteCourseId", prerequisiteCourseId));
    }

    private boolean wouldCreateCycle(
            Long courseId,
            Long prerequisiteCourseId
    ) {
        return wouldCreateCycle(courseId, prerequisiteCourseId, null);
    }

    private boolean wouldCreateCycle(
            Long courseId,
            Long prerequisiteCourseId,
            Long ignoredRelationId
    ) {
        // Nếu prerequisite đã phụ thuộc trực tiếp hoặc gián tiếp vào course,
        // thêm course -> prerequisite sẽ tạo chu trình.
        return canReach(
                prerequisiteCourseId,
                courseId,
                new HashSet<>(),
                ignoredRelationId
        );
    }

    private boolean canReach(
            Long currentCourseId,
            Long targetCourseId,
            Set<Long> visited,
            Long ignoredRelationId
    ) {
        if (currentCourseId.equals(targetCourseId)) {
            return true;
        }

        if (!visited.add(currentCourseId)) {
            return false;
        }

        List<CoursePrerequisite> edges =
                prerequisiteRepository.findByCourseId(currentCourseId);

        for (CoursePrerequisite edge : edges) {
            if (ignoredRelationId != null && ignoredRelationId.equals(edge.getId())) {
                continue;
            }
            if (canReach(
                    edge.getPrerequisiteCourse().getId(),
                    targetCourseId,
                    visited,
                    ignoredRelationId
            )) {
                return true;
            }
        }

        return false;
    }

    private Course getCourse(Long id) {
        return courseRepository.findById(id)
                .orElseThrow(() -> new BusinessException(
                        "Không tìm thấy học phần.",
                        HttpStatus.NOT_FOUND
                ));
    }

    private PrerequisiteDtos.PrerequisiteResponse toResponse(
            CoursePrerequisite entity
    ) {
        return new PrerequisiteDtos.PrerequisiteResponse(
                entity.getId(),
                entity.getCourse().getId(),
                entity.getCourse().getCourseCode(),
                entity.getCourse().getCourseName(),
                entity.getPrerequisiteCourse().getId(),
                entity.getPrerequisiteCourse().getCourseCode(),
                entity.getPrerequisiteCourse().getCourseName()
        );
    }
}
