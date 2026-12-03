package com.smartedu.modules.academic_management.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.smartedu.common.api.ApiResponse;
import com.smartedu.modules.academic_management.dto.AcademicDtos;
import com.smartedu.modules.academic_management.service.AdminAcademicService;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/academic")
@RequiredArgsConstructor
public class AdminAcademicController {

    private final AdminAcademicService service;

    @GetMapping("/semesters")
    public ApiResponse<List<AcademicDtos.SemesterDto>> semesters() {
        return ApiResponse.success(service.listSemesters());
    }

    @GetMapping("/courses")
    public ApiResponse<List<AcademicDtos.CourseDto>> courses(
            @RequestParam(required = false) Long semesterId,
            @RequestParam(required = false) String keyword
    ) {
        return ApiResponse.success(service.listCourses(semesterId, keyword));
    }

    @PostMapping("/courses")
    public ApiResponse<AcademicDtos.CourseDto> createCourse(
            @Valid @RequestBody AcademicDtos.CourseAdminRequest request
    ) {
        return ApiResponse.success(service.createCourse(request));
    }

    @PutMapping("/courses/{id}")
    public ApiResponse<AcademicDtos.CourseDto> updateCourse(
            @PathVariable Long id,
            @Valid @RequestBody AcademicDtos.CourseAdminRequest request
    ) {
        return ApiResponse.success(service.updateCourse(id, request));
    }

    @DeleteMapping("/courses/{id}")
    public ApiResponse<Void> deleteCourse(@PathVariable Long id) {
        service.deleteCourse(id);
        return ApiResponse.success(null, "Đã xóa học phần.");
    }

    @GetMapping("/sections")
    public ApiResponse<List<AcademicDtos.CourseSectionDto>> sections(
            @RequestParam Long semesterId,
            @RequestParam(required = false) Long courseId
    ) {
        return ApiResponse.success(service.listSections(semesterId, courseId));
    }

    @PostMapping("/sections")
    public ApiResponse<AcademicDtos.CourseSectionDto> createSection(
            @Valid @RequestBody AcademicDtos.CourseSectionAdminRequest request
    ) {
        return ApiResponse.success(service.createSection(request));
    }

    @PutMapping("/sections/{id}")
    public ApiResponse<AcademicDtos.CourseSectionDto> updateSection(
            @PathVariable Long id,
            @Valid @RequestBody AcademicDtos.CourseSectionAdminRequest request
    ) {
        return ApiResponse.success(service.updateSection(id, request));
    }

    @DeleteMapping("/sections/{id}")
    public ApiResponse<Void> deleteSection(@PathVariable Long id) {
        service.deleteSection(id);
        return ApiResponse.success(null, "Đã xóa lớp học phần.");
    }

    @GetMapping("/rooms")
    public ApiResponse<List<AcademicDtos.RoomDto>> rooms() {
        return ApiResponse.success(service.listRooms());
    }
}
