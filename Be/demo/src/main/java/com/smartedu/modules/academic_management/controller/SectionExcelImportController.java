package com.smartedu.modules.academic_management.controller;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.smartedu.common.api.ApiResponse;
import com.smartedu.modules.academic_management.dto.SectionImportDtos;
import com.smartedu.modules.academic_management.service.SectionExcelImportService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/admin/academic/sections")
@RequiredArgsConstructor
public class SectionExcelImportController {

    private final SectionExcelImportService importService;

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<SectionImportDtos.ImportResponse> importExcel(@RequestParam("file") MultipartFile file) {
        return ApiResponse.success(importService.importSections(file), "Đã xử lý file Excel lớp học phần.");
    }

    @GetMapping("/template")
    public ResponseEntity<ByteArrayResource> downloadTemplate() {
        byte[] content = importService.createTemplate();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename("Mau_nhap_lop_hoc_phan.xlsx").build().toString())
                .contentLength(content.length)
                .body(new ByteArrayResource(content));
    }
}
