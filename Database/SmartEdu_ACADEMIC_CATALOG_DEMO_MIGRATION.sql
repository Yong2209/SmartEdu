/*
   Idempotent demo catalogue data for SmartEdu_Connect_Retry.
   Run after SmartEdu_SQLServer_SETUP_RETRY.sql and SmartEdu_SQLServer_DEMO_SEED.sql.
   Adds the missing demo courses and fills the active demo semester to ten courses
   with three sections each. Existing rows are preserved.
*/
SET NOCOUNT ON;
SET XACT_ABORT ON;

DECLARE @semesterId BIGINT = (
    SELECT id FROM dbo.semesters WHERE semester_code = N'DEMO-HK1-2026'
);
IF @semesterId IS NULL
    THROW 51000, 'Run the SmartEdu demo seed first; DEMO-HK1-2026 was not found.', 1;

IF NOT EXISTS (SELECT 1 FROM dbo.rooms WHERE room_code = N'DEMO-A101')
   OR NOT EXISTS (SELECT 1 FROM dbo.rooms WHERE room_code = N'DEMO-LAB02')
    THROW 51001, 'The demo rooms were not found. Run the SmartEdu demo seed first.', 1;

BEGIN TRANSACTION;

DECLARE @courses TABLE (
    course_code NVARCHAR(30) NOT NULL PRIMARY KEY,
    course_name NVARCHAR(255) NOT NULL,
    credits DECIMAL(4,1) NOT NULL,
    description NVARCHAR(1000) NOT NULL
);
INSERT INTO @courses (course_code, course_name, credits, description) VALUES
(N'DEMO-CS101', N'Nhập môn Công nghệ thông tin', 3.0, N'Kiến thức nền tảng về máy tính, phần mềm và công nghệ thông tin.'),
(N'DEMO-CS102', N'Lập trình căn bản', 3.0, N'Tư duy thuật toán, kiểu dữ liệu, cấu trúc điều khiển và hàm.'),
(N'DEMO-CS201', N'Cơ sở dữ liệu', 3.0, N'Mô hình quan hệ, thiết kế cơ sở dữ liệu và ngôn ngữ SQL.'),
(N'DEMO-CS202', N'Lập trình hướng đối tượng', 3.0, N'Lớp, đối tượng, đóng gói, kế thừa, đa hình và Java.'),
(N'DEMO-CS301', N'Kỹ thuật phần mềm', 3.0, N'Quy trình, yêu cầu, thiết kế và kiểm thử phần mềm.'),
(N'DEMO-CS302', N'Mạng máy tính', 3.0, N'Kiến trúc mạng, giao thức và dịch vụ mạng.'),
(N'DEMO-CS303', N'Trí tuệ nhân tạo', 3.0, N'Tìm kiếm, biểu diễn tri thức và các phương pháp học máy cơ bản.'),
(N'DEMO-CS304', N'Phát triển ứng dụng Web', 3.0, N'Phát triển giao diện và dịch vụ cho ứng dụng Web.'),
(N'DEMO-CS305', N'An toàn thông tin', 3.0, N'Nguyên tắc bảo mật, kiểm soát truy cập và an toàn ứng dụng.'),
(N'DEMO-CS306', N'Phân tích và thiết kế hệ thống', 3.0, N'Mô hình hóa yêu cầu, quy trình và kiến trúc hệ thống.');

INSERT INTO dbo.courses (course_code, course_name, credits, description, is_active)
SELECT source.course_code, source.course_name, source.credits, source.description, 1
FROM @courses AS source
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.courses AS existing
    WHERE UPPER(existing.course_code) = UPPER(source.course_code)
);

-- Keep the six courses introduced by this migration in sync if it is rerun.
UPDATE existing
SET existing.course_name = source.course_name,
    existing.credits = source.credits,
    existing.description = source.description
FROM dbo.courses AS existing
JOIN @courses AS source ON UPPER(source.course_code) = UPPER(existing.course_code)
WHERE source.course_code IN (
    N'DEMO-CS301', N'DEMO-CS302', N'DEMO-CS303',
    N'DEMO-CS304', N'DEMO-CS305', N'DEMO-CS306'
);

DECLARE @sections TABLE (
    course_code NVARCHAR(30) NOT NULL,
    section_code NVARCHAR(50) NOT NULL PRIMARY KEY,
    instructor_name NVARCHAR(150) NOT NULL,
    weekday TINYINT NOT NULL,
    start_period TINYINT NOT NULL,
    end_period TINYINT NOT NULL,
    start_time TIME NOT NULL,
    end_time TIME NOT NULL,
    room_code NVARCHAR(30) NOT NULL,
    current_enrollment INT NOT NULL
);
INSERT INTO @sections VALUES
(N'DEMO-CS101', N'DEMO-CS101-01', N'Nguyễn An', 2, 1, 3, '07:00', '09:30', N'DEMO-A101', 25),
(N'DEMO-CS101', N'DEMO-CS101-02', N'Phạm Bình', 4, 1, 3, '07:00', '09:30', N'DEMO-LAB02', 12),
(N'DEMO-CS101', N'DEMO-CS101-03', N'Lê Cường', 3, 4, 6, '13:00', '15:30', N'DEMO-A101', 8),
(N'DEMO-CS102', N'DEMO-CS102-01', N'Trần Dung', 2, 1, 3, '07:00', '09:30', N'DEMO-LAB02', 14),
(N'DEMO-CS102', N'DEMO-CS102-02', N'Võ Hạnh', 3, 4, 6, '13:00', '15:30', N'DEMO-A101', 17),
(N'DEMO-CS102', N'DEMO-CS102-03', N'Đặng Khoa', 5, 7, 9, '15:40', '18:10', N'DEMO-LAB02', 10),
(N'DEMO-CS201', N'DEMO-CS201-01', N'Trần Bình', 4, 4, 6, '13:00', '15:30', N'DEMO-LAB02', 18),
(N'DEMO-CS201', N'DEMO-CS201-02', N'Nguyễn Lan', 7, 1, 3, '07:00', '09:30', N'DEMO-A101', 9),
(N'DEMO-CS201', N'DEMO-CS201-03', N'Phan Minh', 2, 4, 6, '13:00', '15:30', N'DEMO-LAB02', 11),
(N'DEMO-CS202', N'DEMO-CS202-01', N'Lê Cường', 6, 1, 3, '07:00', '09:30', N'DEMO-A101', 20),
(N'DEMO-CS202', N'DEMO-CS202-02', N'Hoàng Nhi', 6, 4, 6, '13:00', '15:30', N'DEMO-LAB02', 13),
(N'DEMO-CS202', N'DEMO-CS202-03', N'Bùi Phúc', 3, 1, 3, '07:00', '09:30', N'DEMO-A101', 16),
(N'DEMO-CS301', N'DEMO-CS301-01', N'Nguyễn Quân', 2, 7, 9, '15:40', '18:10', N'DEMO-LAB02', 7),
(N'DEMO-CS301', N'DEMO-CS301-02', N'Trần Sơn', 4, 1, 3, '07:00', '09:30', N'DEMO-A101', 15),
(N'DEMO-CS301', N'DEMO-CS301-03', N'Lê Thảo', 5, 4, 6, '13:00', '15:30', N'DEMO-LAB02', 19),
(N'DEMO-CS302', N'DEMO-CS302-01', N'Võ Uyên', 3, 1, 3, '07:00', '09:30', N'DEMO-LAB02', 5),
(N'DEMO-CS302', N'DEMO-CS302-02', N'Đỗ Vân', 5, 7, 9, '15:40', '18:10', N'DEMO-A101', 18),
(N'DEMO-CS302', N'DEMO-CS302-03', N'Phạm Xuân', 7, 4, 6, '13:00', '15:30', N'DEMO-LAB02', 9),
(N'DEMO-CS303', N'DEMO-CS303-01', N'Nguyễn Yến', 4, 4, 6, '13:00', '15:30', N'DEMO-A101', 12),
(N'DEMO-CS303', N'DEMO-CS303-02', N'Trần An', 6, 7, 9, '15:40', '18:10', N'DEMO-LAB02', 6),
(N'DEMO-CS303', N'DEMO-CS303-03', N'Lê Bảo', 2, 4, 6, '13:00', '15:30', N'DEMO-A101', 21),
(N'DEMO-CS304', N'DEMO-CS304-01', N'Vũ Chi', 5, 1, 3, '07:00', '09:30', N'DEMO-LAB02', 10),
(N'DEMO-CS304', N'DEMO-CS304-02', N'Đặng Duy', 7, 7, 9, '15:40', '18:10', N'DEMO-A101', 14),
(N'DEMO-CS304', N'DEMO-CS304-03', N'Hoàng Giang', 3, 7, 9, '15:40', '18:10', N'DEMO-LAB02', 16),
(N'DEMO-CS305', N'DEMO-CS305-01', N'Bùi Hà', 6, 4, 6, '13:00', '15:30', N'DEMO-A101', 8),
(N'DEMO-CS305', N'DEMO-CS305-02', N'Phan Khánh', 2, 4, 6, '13:00', '15:30', N'DEMO-LAB02', 17),
(N'DEMO-CS305', N'DEMO-CS305-03', N'Nguyễn Lâm', 4, 7, 9, '15:40', '18:10', N'DEMO-A101', 11),
(N'DEMO-CS306', N'DEMO-CS306-01', N'Trần Mai', 7, 1, 3, '07:00', '09:30', N'DEMO-LAB02', 6),
(N'DEMO-CS306', N'DEMO-CS306-02', N'Lê Nam', 3, 7, 9, '15:40', '18:10', N'DEMO-A101', 20),
(N'DEMO-CS306', N'DEMO-CS306-03', N'Võ Oanh', 5, 4, 6, '13:00', '15:30', N'DEMO-LAB02', 13);

INSERT INTO dbo.course_sections (
    semester_id, course_id, section_code, instructor_name,
    max_capacity, current_enrollment, section_status
)
SELECT @semesterId, course.id, source.section_code, source.instructor_name,
       40, source.current_enrollment, N'OPEN'
FROM @sections AS source
JOIN dbo.courses AS course ON UPPER(course.course_code) = UPPER(source.course_code)
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.course_sections AS existing
    WHERE existing.semester_id = @semesterId
      AND UPPER(existing.section_code) = UPPER(source.section_code)
);

INSERT INTO dbo.section_meetings (
    course_section_id, weekday, start_period, end_period,
    start_time, end_time, room_id
)
SELECT section.id, source.weekday, source.start_period, source.end_period,
       source.start_time, source.end_time, room.id
FROM @sections AS source
JOIN dbo.course_sections AS section
  ON section.semester_id = @semesterId
 AND UPPER(section.section_code) = UPPER(source.section_code)
JOIN dbo.rooms AS room ON UPPER(room.room_code) = UPPER(source.room_code)
WHERE NOT EXISTS (
    SELECT 1 FROM dbo.section_meetings AS existing
    WHERE existing.course_section_id = section.id
);

DECLARE @prerequisites TABLE (
    course_code NVARCHAR(30) NOT NULL,
    prerequisite_course_code NVARCHAR(30) NOT NULL,
    PRIMARY KEY (course_code, prerequisite_course_code)
);
INSERT INTO @prerequisites (course_code, prerequisite_course_code) VALUES
(N'DEMO-CS201', N'DEMO-CS102'),
(N'DEMO-CS202', N'DEMO-CS102'),
(N'DEMO-CS301', N'DEMO-CS201'),
(N'DEMO-CS303', N'DEMO-CS201'),
(N'DEMO-CS303', N'DEMO-CS202'),
(N'DEMO-CS304', N'DEMO-CS202'),
(N'DEMO-CS305', N'DEMO-CS201'),
(N'DEMO-CS306', N'DEMO-CS301');

DECLARE @createdBy BIGINT = (SELECT TOP (1) id FROM dbo.users WHERE id = 9003);
INSERT INTO dbo.course_prerequisites (course_id, prerequisite_course_id, created_by)
SELECT target.id, required.id, @createdBy
FROM @prerequisites AS source
JOIN dbo.courses AS target ON UPPER(target.course_code) = UPPER(source.course_code)
JOIN dbo.courses AS required ON UPPER(required.course_code) = UPPER(source.prerequisite_course_code)
WHERE target.id <> required.id
  AND NOT EXISTS (
      SELECT 1 FROM dbo.course_prerequisites AS existing
      WHERE existing.course_id = target.id
        AND existing.prerequisite_course_id = required.id
  );

COMMIT TRANSACTION;

SELECT course.course_code, course.course_name, COUNT(section.id) AS section_count
FROM dbo.courses AS course
LEFT JOIN dbo.course_sections AS section
  ON section.course_id = course.id AND section.semester_id = @semesterId
WHERE course.course_code LIKE N'DEMO-CS%'
GROUP BY course.course_code, course.course_name
ORDER BY course.course_code;

SELECT COUNT(DISTINCT course.id) AS demo_course_count,
       COUNT(DISTINCT section.id) AS demo_section_count
FROM @courses AS source
JOIN dbo.courses AS course ON UPPER(course.course_code) = UPPER(source.course_code)
LEFT JOIN dbo.course_sections AS section
  ON section.course_id = course.id AND section.semester_id = @semesterId;

SELECT COUNT(*) AS demo_prerequisite_count
FROM dbo.course_prerequisites AS relation
JOIN dbo.courses AS target ON target.id = relation.course_id
WHERE target.course_code LIKE N'DEMO-CS%';
