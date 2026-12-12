# SmartEdu

SmartEdu giúp sinh viên biến tài liệu môn học thành câu hỏi ôn tập, luyện đề có giới hạn thời gian và so sánh các phương án thời khóa biểu trước khi đăng ký học phần.

**[Mở SmartEdu](https://smartedu-web.onrender.com/)** · [Hướng dẫn ôn tập](#ôn-tập-từ-học-liệu) · [Lập thời khóa biểu](#lập-thời-khóa-biểu) · [Tải Excel mẫu](Fe/outputs/smartedu-schedule-sample/thoi-khoa-bieu-mau.xlsx)

![Trang chủ SmartEdu với nút Đăng nhập và Bắt đầu miễn phí](docs/images/home.png)

## Bắt đầu

1. Mở [website](https://smartedu-web.onrender.com/) và chọn **Đăng nhập** nếu đã có tài khoản.
2. Nếu là người dùng mới, chọn **Bắt đầu miễn phí**, điền thông tin đăng ký và làm theo yêu cầu xác minh email.
3. Sau khi đăng nhập, chọn **Học liệu** để ôn tập hoặc **Lập thời khóa biểu** để lên kế hoạch cho học kỳ.

> **Lưu ý về bản triển khai**
>
> SmartEdu chạy trên Render Free nên lần mở đầu tiên sau một thời gian không sử dụng có thể mất vài phút. Bản này chưa xác nhận gửi được mã OTP qua email hoặc tạo câu hỏi AI. Nếu chưa nhận được mã, hãy kiểm tra thư rác và liên hệ quản trị viên trước khi yêu cầu gửi lại.

## Ôn tập từ học liệu

### 1. Tải tài liệu

Trong **Học liệu**, chọn **Tải lên học liệu** và chọn tệp PDF hoặc DOCX. Khi tài liệu xuất hiện trong thư viện, dùng bộ lọc định dạng hoặc sắp xếp theo tên để tìm lại. Hãy giữ bản gốc trên máy vì tệp tải lên có thể mất khi dịch vụ miễn phí khởi động lại.

### 2. Tạo và kiểm tra câu hỏi

Mở **Câu hỏi AI → Tạo mới**. Chọn học liệu nguồn, phạm vi nội dung, dạng câu hỏi, số lượng và độ khó. Để thử với một chương ngắn, bạn có thể chọn 10 câu trắc nghiệm ở mức trung bình.

Chọn **Tạo câu hỏi bằng AI**. Đối chiếu đáp án và giải thích với tài liệu gốc, chỉnh sửa nếu cần rồi chọn **Lưu bộ câu hỏi**. Bạn có thể mở lại bộ đề trong **Bộ câu hỏi đã lưu**.

![Màn hình Câu hỏi AI với phần thiết lập yêu cầu bên trái và xem lại câu hỏi bên phải](docs/images/ai.png)

### 3. Làm bài và ôn lại câu sai

Trong **Tự luyện → Bài tự luyện**, chọn bộ câu hỏi đã lưu, đặt thời gian từ 10 đến 30 phút rồi chọn **Bắt đầu làm bài**. Hệ thống tự nộp khi hết giờ.

Sau khi làm bài, mở **Câu trả lời sai** để ôn lại những câu cần củng cố. Dùng **Lịch sử** để so sánh kết quả giữa các lần làm bài.

![Màn hình Tự luyện với ô chọn bộ câu hỏi, thời gian và hoạt động gần đây](docs/images/practice.png)

## Lập thời khóa biểu

1. **Chọn học phần.** Chọn học kỳ và các môn trong **Danh mục SmartEdu**. Để dùng dữ liệu riêng, chuyển sang **Excel / nhập thủ công** và chọn **Nhập Excel / CSV**.
2. **Thiết lập tiêu chí.** Chọn **Tiếp tục thiết lập**. Bổ sung học phần đã hoàn thành để kiểm tra điều kiện tiên quyết, đặt khoảng tín chỉ và chọn ca học ưu tiên. Nếu muốn có thêm ngày nghỉ, hãy thử bật **Gom lịch học**.
3. **So sánh phương án.** Chọn **Tạo thời khóa biểu tối ưu**. Kiểm tra các buổi học, khoảng trống giữa các ca và tổng tín chỉ. Nếu chưa có lịch phù hợp, thử nới giới hạn tín chỉ hoặc chọn thêm lớp cho học phần có ít lựa chọn.
4. **Lưu và xuất lịch.** Chọn **Lưu phương án** để mở lại trong **Lịch đã lưu**, hoặc chọn **Xuất PDF** hay **Xuất PNG** để lưu trên thiết bị.

![Thiết lập giới hạn tín chỉ, ca học ưu tiên và tiêu chí sắp xếp thời khóa biểu](docs/images/schedule.png)

**Cách điền [tệp Excel mẫu](Fe/outputs/smartedu-schedule-sample/thoi-khoa-bieu-mau.xlsx)**

Mỗi dòng tương ứng với một buổi học. Ví dụ, một lớp học vào thứ Hai và thứ Năm cần hai dòng có cùng mã học phần và mã lớp. SmartEdu sẽ gom hai buổi vào cùng một lớp khi xếp lịch.

Lịch đã lưu là phương án tham khảo. Bạn vẫn cần đăng ký học phần trên hệ thống của trường.

*Các ảnh minh họa được chụp từ giao diện chạy tại máy với dữ liệu mẫu.*

## Thông tin kỹ thuật

| Thành phần | Công nghệ và tài liệu |
| --- | --- |
| Giao diện | [HTML, CSS và JavaScript](Fe/) |
| API | [Java 21, Spring Boot và Maven Wrapper](Be/demo/README.md) |
| Cơ sở dữ liệu | [SQL Server và các tập lệnh khởi tạo](Database/README.md) |
| Website | Docker trên Render Singapore, kết nối Azure SQL tại Australia East |
| Kiểm tra API | [GET /api/health](https://smartedu-web.onrender.com/api/health) trả về `data` bằng `UP` khi API đang chạy |

### Chạy trên Windows

1. Cài JDK 21 và SQL Server. Chuẩn bị cơ sở dữ liệu theo [hướng dẫn SQL Server](Database/README.md). Kiểm tra đúng tên database trước khi chạy các tập lệnh.
2. Từ thư mục gốc, chạy lệnh sau trong PowerShell để tạo cấu hình nếu chưa có.

```powershell
Set-Location Be/demo
if (-not (Test-Path .env)) { Copy-Item .env.example .env }
```

3. Điền thông tin kết nối SQL Server và khóa JWT trong `.env` theo [hướng dẫn backend](Be/demo/README.md). Cấu hình thêm email và khóa AI nếu cần dùng các chức năng tương ứng. Giữ tệp này ngoài Git.
4. Chạy backend trong cùng cửa sổ PowerShell.

```powershell
.\mvnw.cmd spring-boot:run
```

5. Kiểm tra [API cục bộ](http://localhost:8080/api/health). Dùng Live Server mở [Fe/super_index.html](Fe/super_index.html) tại cổng 5500. Giao diện mặc định gọi API trên cổng 8080.

### Bản triển khai

Render lấy mã từ nhánh [render-deploy](https://github.com/Yong2209/SmartEdu/tree/render-deploy). Nhánh này đóng gói giao diện và API vào cùng một dịch vụ Docker. Tự động triển khai đang tắt. Dữ liệu trên Azure SQL độc lập với bản SQL Server chạy trên máy cá nhân.
