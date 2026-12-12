package com.smartedu.modules.system_monitoring.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.smartedu.common.api.ApiResponse;
import com.smartedu.modules.system_monitoring.dto.AdminDashboardSummary;
import com.smartedu.modules.system_monitoring.service.AdminDashboardService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/dashboard")
@RequiredArgsConstructor
public class AdminDashboardController {

    private final AdminDashboardService service;

    @GetMapping("/summary")
    public ApiResponse<AdminDashboardSummary> summary() {
        return ApiResponse.success(service.getSummary());
    }
}
