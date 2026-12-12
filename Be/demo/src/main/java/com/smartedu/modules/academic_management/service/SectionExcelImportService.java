package com.smartedu.modules.academic_management.service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.smartedu.common.exception.BusinessException;
import com.smartedu.common.security.AdminAccessGuard;
import com.smartedu.modules.academic_management.dto.AcademicDtos;
import com.smartedu.modules.academic_management.dto.SectionImportDtos;
import com.smartedu.modules.academic_management.entity.Course;
import com.smartedu.modules.academic_management.entity.Room;
import com.smartedu.modules.academic_management.entity.Semester;
import com.smartedu.modules.academic_management.repository.CourseRepository;
import com.smartedu.modules.academic_management.repository.RoomRepository;
import com.smartedu.modules.academic_management.repository.SemesterRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class SectionExcelImportService {

    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    private static final String[] HEADERS = {
            "Mã học kỳ", "Mã học phần", "Mã lớp", "Giảng viên", "Sức chứa tối đa",
            "Trạng thái (OPEN/CLOSED/CANCELLED)", "Thứ (1=CN, 2=T2, ... 7=T7)",
            "Tiết bắt đầu", "Tiết kết thúc", "Mã phòng (để trống nếu chưa xếp)"
    };

    private final AdminAccessGuard adminAccessGuard;
    private final AdminAcademicService adminAcademicService;
    private final SemesterRepository semesterRepository;
    private final CourseRepository courseRepository;
    private final RoomRepository roomRepository;

    public SectionImportDtos.ImportResponse importSections(MultipartFile file) {
        adminAccessGuard.requireAdmin();
        if (file == null || file.isEmpty()) {
            throw new BusinessException("Vui lòng chọn file Excel lớp học phần.", HttpStatus.BAD_REQUEST);
        }
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new BusinessException("File Excel không được vượt quá 10 MB.", HttpStatus.BAD_REQUEST);
        }

        List<SectionImportDtos.ImportRowResult> results = new ArrayList<>();
        DataFormatter formatter = new DataFormatter(Locale.forLanguageTag("vi-VN"));
        try (InputStream input = file.getInputStream(); Workbook workbook = WorkbookFactory.create(input)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new IllegalArgumentException("File Excel không có trang tính.");
            }
            Sheet sheet = workbook.getSheetAt(0);
            validateHeaders(sheet.getRow(0), formatter);

            for (int index = 1; index <= sheet.getLastRowNum(); index++) {
                Row row = sheet.getRow(index);
                if (row == null || isBlank(row, formatter)) {
                    continue;
                }
                String sectionCode = cell(row, 2, formatter).toUpperCase(Locale.ROOT);
                try {
                    AcademicDtos.CourseSectionAdminRequest request = parseRequest(row, formatter, sectionCode);
                    adminAcademicService.createSection(request);
                    results.add(new SectionImportDtos.ImportRowResult(
                            index + 1, sectionCode, true, "Đã tạo lớp học phần."));
                } catch (RuntimeException exception) {
                    String message = exception.getMessage();
                    results.add(new SectionImportDtos.ImportRowResult(
                            index + 1, sectionCode, false,
                            message == null || message.isBlank() ? "Dữ liệu không hợp lệ." : message));
                }
            }
        } catch (BusinessException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new BusinessException(
                    "Không thể đọc file Excel lớp học phần: " + exception.getMessage(),
                    HttpStatus.BAD_REQUEST);
        }

        int successRows = (int) results.stream().filter(SectionImportDtos.ImportRowResult::success).count();
        return new SectionImportDtos.ImportResponse(
                results.size(), successRows, results.size() - successRows, List.copyOf(results));
    }

    public byte[] createTemplate() {
        adminAccessGuard.requireAdmin();
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("LopHocPhan");
            Row header = sheet.createRow(0);
            var headerStyle = workbook.createCellStyle();
            var font = workbook.createFont();
            font.setBold(true);
            headerStyle.setFont(font);
            headerStyle.setWrapText(true);
            for (int column = 0; column < HEADERS.length; column++) {
                Cell cell = header.createCell(column);
                cell.setCellValue(HEADERS[column]);
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(column, column == 5 || column == 6 || column == 9 ? 6800 : 5000);
            }
            sheet.createFreezePane(0, 1);
            sheet.setDefaultRowHeightInPoints(30);

            Sheet guide = workbook.createSheet("HuongDan");
            String[][] instructions = {
                    {"HƯỚNG DẪN NHẬP LỚP HỌC PHẦN"},
                    {"Nhập dữ liệu bắt đầu từ dòng 2 trên trang LopHocPhan. Không đổi thứ tự hoặc tên các cột."},
                    {"Mã học kỳ và mã học phần phải trùng với dữ liệu đang có trong Danh mục SmartEdu."},
                    {"Mã phòng phải là mã phòng hiện có; để trống nếu lớp chưa được xếp phòng."},
                    {"Thứ dùng số: 1 = Chủ nhật, 2 = Thứ 2, ..., 7 = Thứ 7."},
                    {"Tiết bắt đầu/kết thúc: số nguyên từ 1 đến 20; tiết bắt đầu không lớn hơn tiết kết thúc."},
                    {"Trạng thái: OPEN, CLOSED hoặc CANCELLED. Có thể để trống để mặc định OPEN."},
                    {"Mã lớp không được trùng trong cùng học kỳ. Dòng lỗi không làm mất các dòng nhập thành công."}
            };
            for (int index = 0; index < instructions.length; index++) {
                guide.createRow(index).createCell(0).setCellValue(instructions[index][0]);
            }
            guide.setColumnWidth(0, 15000);
            workbook.write(output);
            return output.toByteArray();
        } catch (Exception exception) {
            throw new BusinessException("Không thể tạo file Excel mẫu: " + exception.getMessage(),
                    HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    private AcademicDtos.CourseSectionAdminRequest parseRequest(Row row, DataFormatter formatter, String sectionCode) {
        String semesterCode = required(row, 0, "Mã học kỳ", formatter).toUpperCase(Locale.ROOT);
        String courseCode = required(row, 1, "Mã học phần", formatter).toUpperCase(Locale.ROOT);
        if (sectionCode.isBlank()) {
            throw new IllegalArgumentException("Mã lớp không được để trống.");
        }

        Semester semester = semesterRepository.findBySemesterCodeIgnoreCase(semesterCode)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy học kỳ " + semesterCode + "."));
        Course course = courseRepository.findByCourseCodeIgnoreCase(courseCode)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy học phần " + courseCode + "."));

        String roomCode = cell(row, 9, formatter).toUpperCase(Locale.ROOT);
        Room room = roomCode.isBlank() ? null : roomRepository.findByRoomCodeIgnoreCase(roomCode)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy phòng " + roomCode + "."));

        String status = cell(row, 5, formatter).toUpperCase(Locale.ROOT);
        if (status.isBlank()) status = "OPEN";
        String instructorName = cell(row, 3, formatter);
        int capacity = parseInteger(row, 4, "Sức chứa tối đa", formatter);
        int weekday = parseInteger(row, 6, "Thứ", formatter);
        int startPeriod = parseInteger(row, 7, "Tiết bắt đầu", formatter);
        int endPeriod = parseInteger(row, 8, "Tiết kết thúc", formatter);

        if (sectionCode.length() > 50) throw new IllegalArgumentException("Mã lớp tối đa 50 ký tự.");
        if (instructorName.length() > 150) throw new IllegalArgumentException("Tên giảng viên tối đa 150 ký tự.");
        if (capacity < 1 || capacity > 1000) throw new IllegalArgumentException("Sức chứa tối đa phải từ 1 đến 1000.");
        if (weekday < 1 || weekday > 7) throw new IllegalArgumentException("Thứ phải nằm trong khoảng 1 đến 7.");
        if (startPeriod < 1 || startPeriod > 20 || endPeriod < 1 || endPeriod > 20) {
            throw new IllegalArgumentException("Tiết học phải nằm trong khoảng 1 đến 20.");
        }
        if (startPeriod > endPeriod) throw new IllegalArgumentException("Tiết bắt đầu không được sau tiết kết thúc.");
        if (!List.of("OPEN", "CLOSED", "CANCELLED").contains(status)) {
            throw new IllegalArgumentException("Trạng thái phải là OPEN, CLOSED hoặc CANCELLED.");
        }

        return new AcademicDtos.CourseSectionAdminRequest(
                semester.getId(), course.getId(), sectionCode, instructorName.isBlank() ? null : instructorName,
                capacity, status, weekday, startPeriod, endPeriod, room == null ? null : room.getId());
    }

    private void validateHeaders(Row row, DataFormatter formatter) {
        if (row == null) throw new IllegalArgumentException("Thiếu dòng tiêu đề trong file Excel.");
        for (int index = 0; index < HEADERS.length; index++) {
            String actual = cell(row, index, formatter).trim();
            if (!HEADERS[index].equalsIgnoreCase(actual)) {
                throw new IllegalArgumentException("Tiêu đề cột " + (index + 1)
                        + " không đúng mẫu. Hãy tải và sử dụng file Excel mẫu.");
            }
        }
    }

    private boolean isBlank(Row row, DataFormatter formatter) {
        for (int index = 0; index < HEADERS.length; index++) {
            if (!cell(row, index, formatter).isBlank()) return false;
        }
        return true;
    }

    private String required(Row row, int column, String label, DataFormatter formatter) {
        String value = cell(row, column, formatter);
        if (value.isBlank()) throw new IllegalArgumentException(label + " không được để trống.");
        return value;
    }

    private int parseInteger(Row row, int column, String label, DataFormatter formatter) {
        String value = required(row, column, label, formatter);
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(label + " phải là số nguyên.");
        }
    }

    private String cell(Row row, int column, DataFormatter formatter) {
        return formatter.formatCellValue(row.getCell(column, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL)).trim();
    }
}
