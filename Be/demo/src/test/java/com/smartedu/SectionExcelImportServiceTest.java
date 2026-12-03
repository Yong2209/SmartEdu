package com.smartedu;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.academic_management.dto.AcademicDtos;
import com.smartedu.modules.academic_management.entity.Course;
import com.smartedu.modules.academic_management.entity.Room;
import com.smartedu.modules.academic_management.entity.Semester;
import com.smartedu.modules.academic_management.repository.CourseRepository;
import com.smartedu.modules.academic_management.repository.RoomRepository;
import com.smartedu.modules.academic_management.repository.SemesterRepository;
import com.smartedu.modules.academic_management.service.AdminAcademicService;
import com.smartedu.modules.academic_management.service.SectionExcelImportService;

@ExtendWith(MockitoExtension.class)
class SectionExcelImportServiceTest {

    @Mock private AdminAccessGuard adminAccessGuard;
    @Mock private AdminAcademicService adminAcademicService;
    @Mock private SemesterRepository semesterRepository;
    @Mock private CourseRepository courseRepository;
    @Mock private RoomRepository roomRepository;
    @InjectMocks private SectionExcelImportService importService;

    @Test
    void createsXlsxTemplateWithImportHeadersAndGuide() throws Exception {
        byte[] template = importService.createTemplate();

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(template))) {
            assertThat(workbook.getSheet("LopHocPhan").getRow(0).getCell(0).getStringCellValue())
                    .isEqualTo("Mã học kỳ");
            assertThat(workbook.getSheet("LopHocPhan").getRow(0).getLastCellNum()).isEqualTo((short) 10);
            assertThat(workbook.getSheet("HuongDan").getLastRowNum()).isGreaterThan(0);
        }
    }

    @Test
    void importsRowsByCatalogCodesAndReportsErrorsWithoutStoppingOtherRows() throws Exception {
        when(semesterRepository.findBySemesterCodeIgnoreCase("HK1"))
                .thenReturn(java.util.Optional.of(Semester.builder().id(11L).semesterCode("HK1").build()));
        when(courseRepository.findByCourseCodeIgnoreCase("CS101"))
                .thenReturn(java.util.Optional.of(Course.builder().id(21L).courseCode("CS101").build()));
        when(roomRepository.findByRoomCodeIgnoreCase("A101"))
                .thenReturn(java.util.Optional.of(Room.builder().id(31L).roomCode("A101").build()));

        byte[] content;
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("LopHocPhan");
            Row header = sheet.createRow(0);
            String[] headers = {
                    "Mã học kỳ", "Mã học phần", "Mã lớp", "Giảng viên", "Sức chứa tối đa",
                    "Trạng thái (OPEN/CLOSED/CANCELLED)", "Thứ (1=CN, 2=T2, ... 7=T7)",
                    "Tiết bắt đầu", "Tiết kết thúc", "Mã phòng (để trống nếu chưa xếp)"
            };
            for (int i = 0; i < headers.length; i++) header.createCell(i).setCellValue(headers[i]);
            Row valid = sheet.createRow(1);
            String[] values = {"HK1", "CS101", "CS101-01", "Nguyễn Văn A", "45", "OPEN", "2", "1", "3", "A101"};
            for (int i = 0; i < values.length; i++) valid.createCell(i).setCellValue(values[i]);
            Row invalid = sheet.createRow(2);
            invalid.createCell(0).setCellValue("NO-TERM");
            invalid.createCell(1).setCellValue("CS101");
            invalid.createCell(2).setCellValue("CS101-02");
            invalid.createCell(4).setCellValue("45");
            invalid.createCell(6).setCellValue("2");
            invalid.createCell(7).setCellValue("1");
            invalid.createCell(8).setCellValue("3");
            workbook.write(output);
            content = output.toByteArray();
        }
        MockMultipartFile file = new MockMultipartFile(
                "file", "sections.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", content);

        var result = importService.importSections(file);

        assertThat(result.totalRows()).isEqualTo(2);
        assertThat(result.successRows()).isEqualTo(1);
        assertThat(result.errorRows()).isEqualTo(1);
        assertThat(result.rows().get(1).message()).contains("Không tìm thấy học kỳ");
        verify(adminAcademicService).createSection(any(AcademicDtos.CourseSectionAdminRequest.class));
    }
}
