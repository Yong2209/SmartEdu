# Triển khai Smart Edu

Dùng thư mục gốc làm build context cho Dockerfile. Trên Railway, tạo một service ứng dụng, đặt các biến bên dưới trong Variables rồi chạy `railway up --service smartedu-web` từ thư mục gốc đã liên kết với dự án. Đổi tên service trong lệnh nếu cần. Tạo tên miền trong Networking sau khi ứng dụng khởi động.

## Biến môi trường

- SMARTEDU_DB_URL dùng dạng `jdbc:sqlserver://sql.example.com:1433;databaseName=SmartEdu_Connect_Retry;encrypt=true;trustServerCertificate=false`. Thay tên máy chủ và tên database theo thực tế. Máy chủ ứng dụng phải kết nối được tới SQL Server và xác thực được chứng chỉ.
- SMARTEDU_DB_USERNAME và SMARTEDU_DB_PASSWORD dùng tài khoản ứng dụng.
- SMARTEDU_JWT_SECRET dùng chuỗi ngẫu nhiên riêng.
- SMARTEDU_CORS_ALLOWED_ORIGINS và SMARTEDU_CORS_ALLOWED_ORIGIN_PATTERNS đặt bằng địa chỉ HTTPS của website.
- Cấu hình SMTP cho OTP và khóa AI nếu dùng các tính năng này, xem Be/demo/.env.example.

Giữ bí mật trong biến môi trường của dịch vụ. Kiểm tra schema theo Database/README.md trước khi chạy. Không chạy lại script setup trên cơ sở dữ liệu đã có dữ liệu. Gắn ổ lưu trữ tại /app/uploads nếu cần giữ tệp qua các lần triển khai và cấp quyền ghi cho UID 10001.

## Kiểm tra

Ứng dụng đọc PORT, mặc định 8080. SMARTEDU_SERVER_PORT có mức ưu tiên cao hơn. Mở / để xem trang đăng nhập và /api/health để kiểm tra tiến trình. Đăng nhập bằng tài khoản thử nghiệm để xác nhận kết nối dữ liệu. Kiểm tra gửi OTP nếu đã cấu hình SMTP.

Với bản JAR đóng gói sẵn, chạy `java -jar SmartEdu-web.jar` bằng Java 21 trong thư mục có quyền ghi và cùng các biến môi trường trên.
