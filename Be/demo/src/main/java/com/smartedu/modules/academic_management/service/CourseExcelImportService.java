package com.smartedu.modules.academic_management.service;

import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Locale;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.academic_management.dto.CourseImportDtos;
import com.smartedu.modules.academic_management.entity.Course;
import com.smartedu.modules.academic_management.repository.CourseRepository;
import com.smartedu.modules.system_monitoring.service.ActivityLogWriter;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CourseExcelImportService {

    private final CourseRepository courseRepository;
    private final AdminAccessGuard adminAccessGuard;
    private final ActivityLogWriter activityLogWriter;

    @Transactional(isolation = Isolation.SERIALIZABLE)
    public CourseImportDtos.ImportResponse importCourses(
            MultipartFile file
    ) {
        adminAccessGuard.requireAdmin();
        if (file == null || file.isEmpty()) {
            throw new BusinessException(
                    "Vui lòng chọn file Excel.",
                    HttpStatus.BAD_REQUEST
            );
        }

        List<CourseImportDtos.ImportRowResult> results = new ArrayList<>();

        DataFormatter formatter = new DataFormatter();

        try (InputStream input = file.getInputStream();
             Workbook workbook = WorkbookFactory.create(input)) {

            List<Course> existing = courseRepository.findAll();
            CourseNames names = new CourseNames(existing);
            var codes = new HashSet<String>();
            existing.forEach(c -> codes.add(c.getCourseCode().trim().toUpperCase(Locale.ROOT)));
            Sheet sheet = workbook.getSheetAt(0);

            for (int i = 1; i <= sheet.getLastRowNum(); i++) {

                Row row = sheet.getRow(i);

                if (row == null) {
                    continue;
                }

                String courseCode = formatter.formatCellValue(row.getCell(0)).trim();
                String courseName = formatter.formatCellValue(row.getCell(1)).trim();
                String creditsText = formatter.formatCellValue(row.getCell(2)).trim();
                String description = formatter.formatCellValue(row.getCell(3)).trim();

                if (courseCode.isEmpty() && courseName.isEmpty() && creditsText.isEmpty() && description.isEmpty()) {
                    continue;
                }
                try {
                    List<String> missing = new ArrayList<>();
                    if (courseCode.isBlank()) missing.add("mã học phần");
                    if (courseName.isBlank()) missing.add("tên học phần");
                    if (creditsText.isBlank()) missing.add("số tín chỉ");
                    if (!missing.isEmpty()) throw new IllegalArgumentException("Thiếu " + String.join(", ", missing) + ".");
                    if (courseCode.length() > 30 || courseName.length() > 255) {
                        throw new IllegalArgumentException("Mã dài quá 30 ký tự hoặc tên dài quá 255 ký tự.");
                    }
                    String key = courseCode.toUpperCase(Locale.ROOT);
                    if (codes.contains(key) || courseRepository.findByCourseCodeIgnoreCase(courseCode).isPresent()) {
                        throw new IllegalArgumentException("Trùng mã học phần " + courseCode + ".");
                    }
                    BigDecimal credits;
                    try {
                        credits = new BigDecimal(creditsText.replace(',', '.'));
                    } catch (NumberFormatException ex) {
                        throw new IllegalArgumentException("Số tín chỉ không hợp lệ.");
                    }
                    if (credits.signum() <= 0 || credits.compareTo(BigDecimal.TEN) > 0
                            || credits.stripTrailingZeros().scale() > 1) {
                        throw new IllegalArgumentException("Tín chỉ phải từ 0,1 đến 10 và có tối đa một chữ số thập phân.");
                    }
                    names.check(courseName, courseCode);
                    Course course = new Course();
                    course.setCourseCode(courseCode);
                    course.setCourseName(courseName);
                    course.setCredits(credits);
                    course.setDescription(description);
                    course.setIsActive(true);

                    courseRepository.save(course);
                    codes.add(key);
                    names.saved(courseCode, null, courseName);

                    results.add(new CourseImportDtos.ImportRowResult(
                            i + 1,
                            courseCode,
                            null,
                            true,
                            "Nhập học phần thành công."
                    ));

                } catch (Exception ex) {
                    results.add(new CourseImportDtos.ImportRowResult(
                            i + 1,
                            courseCode,
                            null,
                            false,
                            ex.getMessage()
                    ));
                }
            }

        } catch (Exception ex) {
            throw new BusinessException(
                    "Không thể đọc file Excel: " + ex.getMessage(),
                    HttpStatus.BAD_REQUEST
            );
        }

        int success = (int) results.stream()
                .filter(CourseImportDtos.ImportRowResult::success)
                .count();

        CourseImportDtos.ImportResponse response = new CourseImportDtos.ImportResponse(
                results.size(),
                success,
                results.size() - success,
                results
        );
        activityLogWriter.record("ADMIN_COURSES_IMPORTED", "COURSE", null,
                java.util.Map.of("totalRows", response.totalRows(), "successRows", response.successRows(), "errorRows", response.errorRows()));
        return response;
    }
}
