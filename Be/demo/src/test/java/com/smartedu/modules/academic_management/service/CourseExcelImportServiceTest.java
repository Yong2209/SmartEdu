package com.smartedu.modules.academic_management.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.academic_management.entity.Course;
import com.smartedu.modules.academic_management.repository.CourseRepository;
import com.smartedu.modules.system_monitoring.service.ActivityLogWriter;

class CourseExcelImportServiceTest {
    @Test
    void skipsInvalidRowsWithoutOverwritingExistingCourses() throws Exception {
        CourseRepository repo = mock(CourseRepository.class);
        Course old = Course.builder().courseCode("OLD").courseName("Existing").build();
        when(repo.findAll()).thenReturn(List.of(old));
        var service = new CourseExcelImportService(repo, mock(AdminAccessGuard.class), mock(ActivityLogWriter.class));
        var bytes = new ByteArrayOutputStream();
        try (var workbook = new XSSFWorkbook()) {
            var sheet = workbook.createSheet();
            String[][] data = {
                {"Code", "Name", "Credits"}, {"A", "Math", "3"}, null, {"a", "Other", "2"},
                {"old", "Overwrite", "3"}, {"B", "", "3"}, {"B", "Math", "3"},
                {"B", "Physics", "invalid"}, {"B", "Physics", "3"}
            };
            for (int i = 0; i < data.length; i++) {
                if (data[i] == null) continue;
                var row = sheet.createRow(i);
                for (int j = 0; j < data[i].length; j++) row.createCell(j).setCellValue(data[i][j]);
            }
            workbook.write(bytes);
        }
        var result = service.importCourses(new MockMultipartFile("file", "test.xlsx", null, bytes.toByteArray()));
        assertThat(result.successRows()).isEqualTo(2);
        assertThat(result.rows()).filteredOn(r -> !r.success()).extracting(r -> r.rowNumber())
                .containsExactly(4, 5, 6, 7, 8);
        assertThat(result.rows().get(3).message()).contains("tên học phần");
        assertThat(old.getCourseName()).isEqualTo("Existing");
        verify(repo, times(2)).save(any(Course.class));
    }
}
