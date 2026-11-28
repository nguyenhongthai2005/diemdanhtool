# Hướng dẫn sử dụng DiemDanhTool

Mỗi buổi điểm danh có một mã QR dùng chung cho cả lớp. Sinh viên quét QR, cấp quyền vị trí rồi nhập mã sinh viên và họ tên. Nếu vị trí hợp lệ và thông tin khớp danh sách, hệ thống tích checkbox ở đúng dòng sinh viên và cột slot. Trang Admin hiển thị số lượt, thời gian và khu vực điểm danh gần đúng.

## 1. Cài công cụ và tải mã nguồn

- Cài và mở [Docker Desktop cho Windows](https://docs.docker.com/desktop/setup/install/windows-install/). Docker Compose sẽ chạy cả ứng dụng Java và MySQL trên máy này.
- Cài Git nếu muốn dùng lệnh bên dưới. Bạn cũng có thể chọn **Code → Download ZIP** trên [GitHub](https://github.com/nguyenhongthai2005/diemdanhtool), giải nén và mở PowerShell tại thư mục chứa `compose.yaml`.
- Để sinh viên quét QR từ điện thoại, tải [cloudflared cho Windows](https://developers.cloudflare.com/tunnel/downloads/#windows). Chọn **Executable 64-bit** nếu dùng Windows x64, đổi tên file thành `cloudflared.exe` và lưu ngoài thư mục mã nguồn, ví dụ `C:\diemdanhtool-tunnel\cloudflared.exe`.

```powershell
git clone https://github.com/nguyenhongthai2005/diemdanhtool.git
cd diemdanhtool
docker compose version
```

## 2. Chuẩn bị Google Sheets

Bỏ qua bước này nếu chỉ muốn chạy thử với danh sách mẫu.

1. Trong Google Cloud, bật [Google Sheets API](https://developers.google.com/workspace/guides/enable-apis) trong cùng project với service account.
2. Trong **IAM & Admin → Service Accounts**, chọn tài khoản rồi vào **Keys → Add key → Create new key → JSON**. Nếu đã có khóa phù hợp, dùng lại tệp JSON đó. [Hướng dẫn tạo khóa](https://docs.cloud.google.com/iam/docs/keys-create-delete).
3. Mở bảng tính, bấm **Chia sẻ** và cấp quyền **Người chỉnh sửa (Editor)** cho email service account. Bảng tính có thể để chế độ **Hạn chế**.
4. Đặt tên tab điểm danh là `Trang tính1` để dùng cấu hình mặc định. Hàng đầu tiên cần có đủ `MSSV`, `Họ và tên` và `Slot1` đến `Slot10`. Mỗi sinh viên có một dòng với MSSV duy nhất. Chèn checkbox mặc định vào các ô slot của sinh viên.
5. Lấy ID bảng tính ở giữa `/d/` và `/edit` trong URL. Giá trị `gid` là ID của tab.

## 3. Điền cấu hình và chạy ứng dụng

Tạo file cấu hình ngoài thư mục mã nguồn. Ví dụ dưới đây dùng ổ C để có thể chạy trên máy Windows mới. Nếu bạn đã có file cấu hình, dùng đường dẫn file đó thay cho giá trị của `$config`.

```powershell
New-Item -ItemType Directory -Force C:/diemdanhtool-secrets | Out-Null
notepad C:/diemdanhtool-secrets/docker.env
```

Dán nội dung sau vào `docker.env`, thay các giá trị mẫu rồi lưu dưới dạng UTF-8. Nếu dùng Notepad, kiểm tra tên file là `docker.env` thay vì `docker.env.txt`.

```dotenv
ATTENDANCE_DB_PASSWORD='THAY_MAT_KHAU_MYSQL_CUA_APP'
MYSQL_ROOT_PASSWORD='THAY_MAT_KHAU_MYSQL_ROOT'
ATTENDANCE_ADMIN_SETUP_CODE='THAY_BANG_MA_NGAU_NHIEN_IT_NHAT_24_KY_TU'
ATTENDANCE_SHEET_ID='THAY_ID_BANG_TINH'
ATTENDANCE_GOOGLE_KEY_FILE='C:/diemdanhtool-secrets/service-account.json'
```

- Đặt hai mật khẩu MySQL riêng. Giữ nguyên thông tin kết nối nếu đang dùng lại volume MySQL đã khởi tạo.
- `ATTENDANCE_ADMIN_SETUP_CODE` dùng để tạo tài khoản lần đầu. Đặt một mã ngẫu nhiên dài ít nhất 24 ký tự. Sau khi có tài khoản Admin, có thể bỏ dòng này khỏi file.
- Hai biến cuối chỉ cần khi ghi vào Google Sheets. Sửa đường dẫn JSON theo vị trí thực tế. Giữ cả `docker.env` và file JSON ngoài thư mục mã nguồn.
- Nếu tab có tên khác `Trang tính1`, thêm dòng dưới đây vào khối `services.app.environment` trong `compose.google.yaml`. Sau đó thêm `ATTENDANCE_SHEET_TAB='Tên tab của bạn'` vào `docker.env`. Đổi tên hiển thị của **file** Google Sheets vẫn dùng được cùng ID.

```yaml
      ATTENDANCE_SHEET_TAB: "${ATTENDANCE_SHEET_TAB:-Trang tính1}"
```

Chạy **một** trong hai chế độ dưới đây từ thư mục chứa `compose.yaml`.

**Ghi thật vào Google Sheets**

```powershell
$config = 'C:/diemdanhtool-secrets/docker.env'
docker compose --env-file $config -f compose.yaml -f compose.google.yaml up -d --build
```

**Chạy thử với dữ liệu mẫu**

```powershell
$config = 'C:/diemdanhtool-secrets/docker.env'
docker compose --env-file $config -f compose.yaml up -d --build
```

Khi chạy thử, có thể dùng MSSV `SV001` và họ tên `Sinh viên Mẫu Một`. Lượt thử được lưu trong MySQL ở chế độ demo.

## 4. Đăng nhập Admin

- Lần đầu mở [Thiết lập Admin](http://localhost:8085/admin/setup), nhập mã thiết lập trong `docker.env`, đặt tên đăng nhập và mật khẩu dài ít nhất 12 ký tự.
- Các lần sau mở [trang Admin](http://localhost:8085/admin) và đăng nhập bằng tài khoản đã tạo. Dùng mục **Đổi mật khẩu** khi cần.
- Khi ghi thật, kiểm tra mục **Google Sheets** trên Admin để xem tên file, tên tab và số lượng sinh viên. Dùng **Kiểm tra lại kết nối** sau khi sửa danh sách.

## 5. Mở tunnel HTTPS

Giữ Docker Desktop và ứng dụng đang chạy. Mở một cửa sổ PowerShell riêng, rồi chạy lệnh theo đúng đường dẫn đã lưu `cloudflared.exe`.

```powershell
& 'C:/diemdanhtool-tunnel/cloudflared.exe' tunnel --url http://127.0.0.1:8085
```

Sao chép địa chỉ dạng `https://ten-ngau-nhien.trycloudflare.com` trong log. Quick Tunnel cấp địa chỉ tạm thời và cần giữ cửa sổ PowerShell đang chạy trong suốt buổi. Địa chỉ thường đổi khi chạy lại tunnel. Nếu địa chỉ đổi trong buổi, đóng buổi cũ, mở lại cùng slot bằng link mới rồi chia sẻ QR mới. [Tài liệu Cloudflare Quick Tunnels](https://developers.cloudflare.com/tunnel/get-started/quick-tunnels/).

## 6. Mở buổi và điểm danh

1. Vào [Admin](http://localhost:8085/admin), chọn slot và thời lượng từ 1 đến 120 phút.
2. Trong [Google Maps](https://www.google.com/maps), bấm chuột phải vào vị trí lớp rồi bấm vào cặp tọa độ để sao chép. Dán vào ô **Tọa độ lớp từ Google Maps** và chọn bán kính từ 25 đến 2.000 m.
3. Dán địa chỉ HTTPS gốc của tunnel vào ô **Link HTTPS của tunnel**. Giữ tiền tố `https://` và tên miền, bỏ đường dẫn `/admin` hoặc `/check-in/…` nếu có. Bấm **Mở buổi và tạo QR**. Cả lớp dùng chung một QR trong thời gian buổi còn mở.
4. Sinh viên quét QR bằng điện thoại, bấm **Cho phép vị trí** và cấp quyền khi trình duyệt hỏi. Khi vị trí hợp lệ, form mở để sinh viên nhập MSSV và họ tên. Sinh viên có 3 phút để gửi form sau khi vị trí được xác nhận.
5. Vào **Theo dõi điểm danh**, chọn slot để xem số lượt, giờ và khu vực gần đúng. Nếu trạng thái là **Chờ đồng bộ**, ứng dụng đã nhận lượt và sẽ thử ghi lại vào Google Sheets.
6. Bấm **Đóng buổi** khi kết thúc. Muốn điểm danh slot tiếp theo, mở buổi mới và chia sẻ QR mới. Có thể dùng lại link tunnel nếu tunnel vẫn đang chạy.

Khi cần cho một sinh viên điểm danh lại, bỏ dấu tích đúng MSSV và slot trong Google Sheets rồi bấm **Đồng bộ từ Sheet** ở trang **Theo dõi điểm danh**. App đọc lại toàn bộ tab và đưa các lượt đã đồng bộ có ô bị bỏ tích về **Chưa check-in**. Sinh viên có thể điểm danh lại khi slot tương ứng đang mở. Lượt mới ghi thời gian và địa điểm mới.

Trong một buổi, trình duyệt chỉ có thể gửi lượt check-in cho một MSSV. App nhận diện trình duyệt bằng cookie. Chế độ ẩn danh, trình duyệt khác hoặc việc xóa cookie tạo một phiên nhận diện riêng. Một MSSV vẫn chỉ có một lượt ghi nhận trong slot, trừ khi được mở lại qua **Đồng bộ từ Sheet**.

## 7. Dừng ứng dụng và xử lý lỗi thường gặp

Dùng `Ctrl+C` tại cửa sổ PowerShell chạy tunnel để dừng link công khai. Dừng ứng dụng bằng lệnh dưới đây. Dữ liệu điểm danh và tài khoản Admin được giữ trong volume MySQL `mysql-data`.

```powershell
$config = 'C:/diemdanhtool-secrets/docker.env'
docker compose --env-file $config -f compose.yaml -f compose.google.yaml stop
```

Nếu chạy demo, bỏ `-f compose.google.yaml` khỏi lệnh. Tránh dùng `down -v` nếu muốn giữ dữ liệu.

| Hiện tượng | Cách kiểm tra |
| --- | --- |
| Điện thoại mở QR ra `localhost` hoặc báo lỗi | Đảm bảo tunnel đang chạy, dán đúng địa chỉ HTTPS hiện tại trong Admin và tạo lại QR. `localhost` trong QR chỉ dùng để thử trên máy chạy ứng dụng. |
| Điện thoại báo ngoài vùng hoặc sai số lớn | Bật vị trí chính xác và cấp quyền cho trình duyệt trên điện thoại. Kiểm tra lại tọa độ lớp trên Google Maps. Ứng dụng dùng tọa độ lớp làm tâm và kiểm tra cả sai số của vị trí do điện thoại báo. |
| Admin không đọc hoặc ghi được Google Sheets | Kiểm tra đang chạy với `compose.google.yaml`, đúng ID bảng tính, tên tab và đường dẫn JSON. Kiểm tra API đã bật ở project chứa service account và email đó có quyền Editor trên bảng tính. |
| Không mở được Admin ở cổng 8085 | Kiểm tra Docker Desktop và trạng thái app bằng `docker compose --env-file $config ps`. Nếu cổng bị trùng, thêm `ATTENDANCE_HTTP_PORT=8086` vào `docker.env`, chạy lại lệnh khởi động rồi dùng cổng 8086 cho cả Admin và đích tunnel. |

Tại Đại học FPT Đà Nẵng, Admin ưu tiên hiển thị tòa Alpha hoặc Gamma gần điểm check-in khi sai số GPS đủ nhỏ để phân biệt hai tòa. Với các vị trí khác ở khu vực đô thị Đà Nẵng, app tra tên địa điểm gần rồi tra tên đường. Nếu dữ liệu chi tiết chưa đủ, app dùng địa danh từ [GeoNames](https://www.geonames.org/export) theo giấy phép [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). Việc dò địa danh diễn ra trong ứng dụng.

Hai tệp `osm-da-nang-*.tsv` chứa dữ liệu © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), được lọc từ [bản trích xuất Việt Nam của Geofabrik](https://download.geofabrik.de/asia/vietnam.html) và phân phối theo [Open Database License 1.0](https://opendatacommons.org/licenses/odbl/1-0/).
