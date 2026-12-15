package com.smartedu.modules.system_monitoring.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.academic_management.repository.CourseRepository;
import com.smartedu.modules.academic_management.repository.CourseSectionRepository;
import com.smartedu.modules.system_monitoring.dto.AdminDashboardSummary;
import com.smartedu.modules.system_monitoring.repository.ActivityLogRepository;
import com.smartedu.modules.user_management.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminDashboardService {

    private final UserRepository userRepository;
    private final CourseRepository courseRepository;
    private final CourseSectionRepository sectionRepository;
    private final ActivityLogRepository activityLogRepository;
    private final AdminAccessGuard adminAccessGuard;

    @Transactional(readOnly = true)
    public AdminDashboardSummary getSummary() {
        adminAccessGuard.requireAdmin();
        return new AdminDashboardSummary(
                userRepository.countByAccountStatusNot("DELETED"),
                userRepository.countByRole_CodeAndAccountStatusNot("STUDENT", "DELETED"),
                userRepository.countByAccountStatusIgnoreCase("ACTIVE"),
                userRepository.countByAccountStatusIgnoreCase("PENDING"),
                courseRepository.count(),
                courseRepository.countByIsActiveTrue(),
                sectionRepository.count(),
                sectionRepository.countOpenSectionsWithSeats(),
                activityLogRepository.count());
    }
}
