# Điểm danh bằng QR

## Phase 1 — Kiểm tra vị trí ô trong Google Sheets

Cần JDK 21, Maven và MySQL nếu chạy Java trực tiếp. Cấu hình MySQL ở Phase 5, rồi chạy trong thư mục dự án:

```powershell
mvn spring-boot:run
```

Mở [trang thử Phase 1](http://localhost:8085/).

- Để đọc Google Sheet trực tiếp khi khởi động, đặt biến môi trường `SHEET_PREVIEW_ID` bằng ID ở giữa `/d/` và `/edit` trong URL. Phase này đọc CSV của tab `gid=0` và cần file có thể xem qua link.
- Với dữ liệu mẫu, nhập `SV001`, `Sinh viên Mẫu Một` và chọn `Slot3`. Kết quả là ô `E2`.
- Để thử dữ liệu thật, mở tab điểm danh trong Google Sheets, chọn **Tệp → Tải xuống → Giá trị được phân tách bằng dấu phẩy (.csv)** rồi nạp file trên trang thử.
- Hàng 1 cần có tiêu đề `MSSV`, `Họ và tên` và `Slot1` đến `Slot10`. Dòng tổng hợp có thể để trống cả MSSV và họ tên. Các dòng trống giữa danh sách vẫn được tính để giữ số dòng khớp với Sheet.
- Dữ liệu CSV nạp lên chỉ tồn tại trong phiên thử. Bước này xem trước địa chỉ ô và chưa cập nhật Google Sheets.

Chạy kiểm thử bằng `mvn test`.

## Phase 2 — QR chung và kiểm tra vị trí

1. Mở [trang quản trị](http://localhost:8085/admin) và đăng nhập bằng tên `admin`. Nếu chưa đặt biến môi trường `SPRING_SECURITY_USER_PASSWORD`, Spring Boot tạo mật khẩu tạm và in trong log lúc chạy.
2. Chọn slot và dán tọa độ lớp từ Google Maps. Có thể dùng dạng số thập phân hoặc độ, phút, giây. Đặt bán kính và thời lượng rồi mở buổi.
3. Bấm **Mở link check-in để thử** trên cùng máy. Trước khi cấp quyền hoặc khi vị trí không hợp lệ, trang chỉ hiện bước vị trí. Sau khi máy chủ xác nhận vị trí, trình duyệt có ba phút để sử dụng form nhập MSSV và họ tên.
4. Quay lại Admin và đóng buổi. Mở lại đường dẫn vừa tạo để kiểm tra thông báo buổi đã đóng.

Mỗi chế độ chỉ có một buổi đang mở. Buổi được lưu trong MySQL theo cấu hình ở Phase 5.

QR localhost chỉ mở được từ máy đang chạy web. Để thử trên điện thoại khác, dán địa chỉ HTTPS của tunnel vào mục **Link HTTPS của tunnel** lúc mở buổi. Có thể đặt `ATTENDANCE_PUBLIC_BASE_URL` để điền sẵn địa chỉ trên Admin.

## Phase 3 — Gửi check-in và đánh dấu ô slot

Sau khi vị trí hợp lệ, sinh viên nhập MSSV và họ tên rồi bấm **Check-in**. Máy chủ lấy slot từ buổi đang mở, đối chiếu danh sách và ghi giá trị checkbox `TRUE` vào đúng ô. Ô đã được tích sẽ hiện thông báo đã điểm danh.

Mặc định ứng dụng chạy chế độ `demo` và ghi nhận thử trong phạm vi dữ liệu demo của MySQL. Chế độ này có thể đối chiếu danh sách thật đã nạp qua `SHEET_PREVIEW_ID`, nhưng không cập nhật file Google Sheets.

Để bật ghi thật, bật Google Sheets API trong dự án Google Cloud và cấp quyền **Editor** trên file cho email của service account. Giữ tệp khóa JSON ngoài thư mục dự án, rồi đặt các biến môi trường trước khi chạy server:

```powershell
$env:ATTENDANCE_WRITE_MODE = 'google'
$env:ATTENDANCE_SHEET_ID = '<ID của Google Sheet>'
$env:ATTENDANCE_SHEET_TAB = 'Trang tính1'
$env:GOOGLE_APPLICATION_CREDENTIALS = '<đường dẫn tuyệt đối tới tệp JSON của service account>'
mvn spring-boot:run
```

Nếu đang thử trên bản sao, dùng ID của bản sao. Google Sheets nhận dấu tích ở ô slot.

## Phase 4 — Theo dõi điểm danh

Trong Admin, mở **Theo dõi điểm danh**, chọn slot và lọc theo trạng thái. Các ô đã tích từ trước vẫn hiện là đã có trong Sheet. Hàng đó hiển thị dấu gạch ngang ở cột thời gian và địa chỉ khi app chưa có chi tiết.

Lượt mới ghi nhận giờ Việt Nam và tên khu vực gần tọa độ check-in trong Admin. Tọa độ không được gửi cho dịch vụ tra địa chỉ. Dữ liệu địa điểm Việt Nam được lọc từ bản trích xuất [GeoNames](https://www.geonames.org/export) theo giấy phép [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Tệp TSV chỉ giữ tọa độ, tên khu vực và một số loại địa danh. Địa chỉ là khu vực gần điểm đo, không phải tên đường hay số nhà.

Nếu Google Sheets lỗi tạm thời, app thử đồng bộ lại và hiện **Chờ đồng bộ**.

## Phase 5 — MySQL và Docker Compose

Mở Docker Desktop và chạy trong thư mục dự án. Tạo một file cấu hình ngoài thư mục mã nguồn, ví dụ `D:\CODEX\diemdanhtool-secrets\docker.env`, với các biến sau:

```dotenv
ATTENDANCE_DB_PASSWORD=<mật khẩu MySQL cho app>
MYSQL_ROOT_PASSWORD=<mật khẩu MySQL root riêng>
ATTENDANCE_ADMIN_SETUP_CODE=<mã thiết lập ngẫu nhiên, ít nhất 24 ký tự>
ATTENDANCE_SHEET_ID=<ID file Google Sheets>
ATTENDANCE_GOOGLE_KEY_FILE=<đường dẫn tuyệt đối tới file JSON service account>
```

Bật bản ghi thật:

```powershell
docker compose --env-file D:/CODEX/diemdanhtool-secrets/docker.env -f compose.yaml -f compose.google.yaml up -d --build
```

Bỏ tùy chọn `-f compose.google.yaml` để chạy thử bằng danh sách mẫu. Mở [Admin](http://localhost:8085/admin). Nếu dùng HTTPS tunnel, tiếp tục trỏ tunnel về cổng của app như trước. MySQL chỉ truy cập được bên trong mạng Docker.

Để nghiệm thu, mở một buổi rồi check-in, sau đó chạy `docker compose restart app` với cùng cấu hình. QR vẫn hoạt động trong thời gian buổi còn mở. Admin sẽ yêu cầu đăng nhập lại. MySQL giữ các lượt đã nhận và các lượt đang chờ. Dữ liệu nằm trong volume `mysql-data`. Lệnh thường dùng để dừng app là `docker compose stop`.

Nếu chạy Java trực tiếp, đặt `ATTENDANCE_DB_URL`, `ATTENDANCE_DB_USER` và `ATTENDANCE_DB_PASSWORD` trỏ tới MySQL trước khi chạy Maven.

## Tài khoản Admin

Khi chưa có tài khoản, mở [Thiết lập lần đầu](http://localhost:8085/admin/setup). Nhập mã `ATTENDANCE_ADMIN_SETUP_CODE` và tự đặt tên đăng nhập, mật khẩu tối thiểu 12 ký tự. App lưu bản băm BCrypt trong MySQL và khóa trang thiết lập sau khi tạo xong.

Đăng nhập tại [Admin](http://localhost:8085/admin). Dùng **Đổi mật khẩu** trong menu khi cần. Sau khi đổi, mọi phiên Admin cũ phải đăng nhập lại. Mã thiết lập có thể bỏ khỏi cấu hình sau khi tài khoản đã tạo.
