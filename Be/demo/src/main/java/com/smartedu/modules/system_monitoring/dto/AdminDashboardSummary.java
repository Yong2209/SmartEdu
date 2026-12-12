package com.smartedu.modules.system_monitoring.dto;

public record AdminDashboardSummary(
        long totalAccounts,
        long studentAccounts,
        long activeAccounts,
        long pendingAccounts,
        long totalCourses,
        long activeCourses,
        long totalSections,
        long openSections,
        long recordedActivities
) {
}
