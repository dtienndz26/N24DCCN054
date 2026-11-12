# B04 — Dữ liệu mẫu SQL Server

Ngày thực hiện: **12/11/2026**. Phạm vi: **B04, Implementation Plan v1.0 / Project Description v1.3 SQL Server**.

**Trạng thái:** Đã triển khai và kiểm thử thực tế trên SQL Server local, chờ chủ dự án nghiệm thu. Bộ kiểm tra dữ liệu đạt **13/13 PASS, 0 FAIL, 0 transaction mở**; kiểm tra BCrypt thật, chạy seed lần hai và rollback lỗi giữa chừng đều đạt. Chưa thực hiện B05–B06.

## 1. Kiểm tra project trước khi sửa

- Làm trực tiếp tại `E:\Projects\Courier-Management-System`; dùng working tree local hiện hành, không dùng ZIP, không fetch/pull hoặc suy đoán trạng thái remote.
- Nhánh: `feature/b04-sample-data`; HEAD lúc bắt đầu: `c792200` (`add class structure`). Working tree sạch, không có thay đổi tracked/untracked lúc bắt đầu.
- `docs/planning/CLASS_OWNERSHIP.md` đã được Git theo dõi; giữ nguyên.
- Chưa có `sql/02_sample_data.sql`, báo cáo B04 hoặc bộ kiểm tra B04; không ghi đè công việc cũ.
- Đã đọc schema tích hợp B02+B03; đối chiếu `data-dictionary.md`, `decisions.md`, `business-rules.md`, `relational-model.md`, Implementation Plan v1.0, Project Description v1.3 và bộ test B03. Không phát hiện mâu thuẫn nghiệp vụ cần đổi thiết kế.
- Chủ dự án xác nhận B03 đã nghiệm thu, chạy lại SSMS đạt 153/153 PASS. Báo cáo B03 ở nhánh local này vẫn còn nhãn chờ nghiệm thu; ghi nhận xác nhận mới của chủ dự án và không sửa lại file B03 trong nhiệm vụ B04.
- Không đổi nhánh, stage, commit, push hoặc merge Git. Không sửa Java, Swing, Maven, schema hoặc test B03.

## 2. File bàn giao

| File | Vai trò |
|---|---|
| [sql/02_sample_data.sql](../../sql/02_sample_data.sql) | Seed chính thức, chỉ INSERT vào năm bảng được yêu cầu |
| [sql/tests/b04_sample_data_tests.sql](../../sql/tests/b04_sample_data_tests.sql) | 13 phép kiểm tra chỉ đọc, hiển thị dữ liệu để nghiệm thu trong SSMS |
| [B04_SAMPLE_DATA_NOTES.md](B04_SAMPLE_DATA_NOTES.md) | Báo cáo kết quả, hướng dẫn chạy và giới hạn |

Hai file SQL lưu **UTF-8 có BOM** để SSMS nhận diện tiếng Việt; mọi literal tiếng Việt dùng `N'...'`. Khi dùng sqlcmd, chỉ rõ `-f 65001`.

## 3. Nội dung seed

| Bảng | Số dòng | Nội dung |
|---|---:|---|
| admins | 1 | `admin_demo`, hoạt động, password_hash BCrypt thật |
| service_types | 3 | STANDARD, EXPRESS, SAME_DAY, đều hoạt động |
| customers | 5 | Bốn khách hàng hoạt động, một ngừng hoạt động; hai email NULL |
| vehicles | 3 | Một MOTORBIKE, một VAN, một TRUCK; đều ACTIVE |
| shippers | 4 | Ba ACTIVE có xe khác nhau; một ON_LEAVE chưa có xe và service_area NULL |
| shipments / assignments / tracking_logs / payments | 0 mỗi bảng | Không tạo dữ liệu nghiệp vụ trong B04 |

Tất cả hồ sơ, số điện thoại và biển số là dữ liệu giả lập cho demo, không phải dữ liệu khách hàng thật. Email sử dụng `example.com`.

### 3.1. Bảng giá giữ nguyên D04 mục 5

| service_code | name | base_fee | extra_kg_fee | surcharge_amount | surcharge_threshold_kg | max_weight_kg |
|---|---|---:|---:|---:|---:|---:|
| STANDARD | Tiêu chuẩn | 25000 | 5000 | 0 | NULL | 30 |
| EXPRESS | Chuyển phát nhanh | 35000 | 10000 | 10000 | 3 | 20 |
| SAME_DAY | Giao trong ngày | 50000 | 15000 | 20000 | NULL | 5 |

Tiền tính bằng VNĐ, trọng lượng bằng kg. Seed chỉ lưu cấu hình, không tính phí vận đơn hoặc thêm công thức SQL. Tên tiếng Việt dùng để hiển thị; mã dịch vụ ổn định để Strategy/Factory sử dụng ở giai đoạn sau.

### 3.2. Khách hàng

| Họ tên | SĐT | Email | Địa chỉ | is_active |
|---|---|---|---|---:|
| Nguyễn Văn An | 0901000001 | an.nguyen@example.com | 12 Nguyễn Đình Chiểu, TP. Hồ Chí Minh | 1 |
| Trần Thị Bích | 0901000002 | NULL | 85 Lê Văn Sỹ, TP. Hồ Chí Minh | 1 |
| Lê Minh Đức | 0901000003 | duc.le@example.com | 27 Võ Văn Ngân, TP. Hồ Chí Minh | 1 |
| Phạm Ngọc Hà | 0901000004 | ha.pham@example.com | 46 Nguyễn Văn Cừ, TP. Hồ Chí Minh | 1 |
| Đặng Thu Thảo | 0901000005 | NULL | 109 Quang Trung, TP. Hồ Chí Minh | 0 |

`created_at` sử dụng DEFAULT `SYSDATETIME()` của B02. Khách hàng ngừng hoạt động phục vụ kiểm tra bộ lọc/chọn khách hàng ở giai đoạn sau.

### 3.3. Xe và shipper

| Biển số | vehicle_type | capacity_kg | status |
|---|---|---:|---|
| 59A1-123.45 | MOTORBIKE | 50.00 | ACTIVE |
| 51D-234.56 | VAN | 500.00 | ACTIVE |
| 51C-345.67 | TRUCK | 1500.00 | ACTIVE |

Tải trọng 50 kg của xe máy là giới hạn tổng tải mô phỏng; không thay quy tắc tối đa 20 kg mỗi kiện của v1.3. Quy tắc loại xe/tổng tải thuộc Service, chưa triển khai trong B04.

| Shipper | SĐT | Khu vực | work_status | max_active_shipments | Xe hiện tại |
|---|---|---|---|---:|---|
| Lê Văn Cường | 0912000001 | Khu vực trung tâm | ACTIVE | 5 | 59A1-123.45 |
| Nguyễn Hoàng Nam | 0912000002 | Khu vực phía đông | ACTIVE | 10 | 51D-234.56 |
| Trần Quốc Huy | 0912000003 | Khu vực phía tây | ACTIVE | 15 | 51C-345.67 |
| Võ Thị Mai | 0912000004 | NULL | ON_LEAVE | 5 | NULL |

Xe được INSERT trước, sau đó lấy `vehicle_id` bằng `plate_number` có UNIQUE. Không giả định ID là 1/2/3, không dùng IDENTITY_INSERT hoặc reseed. Kiểm tra cả ba ID tra được trước khi thêm shipper để không vô tình biến liên kết bị thiếu thành NULL hợp lệ.

### 3.4. Tài khoản Admin demo và BCrypt

- Username: **`admin_demo`**, `is_active=1`.
- Hash tạo bằng **pyca/bcrypt 5.0.0**, `bcrypt.hashpw` với `bcrypt.gensalt(rounds=12, prefix=b"2b")`; salt ngẫu nhiên, hash 60 ký tự, tiền tố `$2b$12$`.
- Đã kiểm tra bằng `bcrypt.checkpw`: mật khẩu demo đúng trả **True**, mật khẩu sai trả **False**. Sau seed đã đọc hash từ cả hai database thử nghiệm, xác nhận bằng hash trong file SQL và lặp lại hai phép kiểm tra này.
- Không dùng HASHBYTES, không mô phỏng BCrypt bằng chuỗi có tiền tố. Không lưu mật khẩu rõ trong SQL, báo cáo hoặc file nào của project. Thông tin đăng nhập đầy đủ được bàn giao riêng trong phản hồi cho chủ dự án.
- Không đưa thư viện Python vào project hoặc sửa Maven: công cụ BCrypt/ODBC chỉ được cài vào thư mục tạm ngoài repository phục vụ kiểm chứng.
- SQL test chỉ kiểm tra định dạng hash, không thể thay thế `checkpw`. Bằng chứng mật khẩu khớp là phép kiểm tra BCrypt độc lập nêu trên.

Tham khảo API tạo salt/hash và kiểm tra mật khẩu tại [tài liệu chính thức pyca/bcrypt](https://github.com/pyca/bcrypt#usage).

## 4. Cách chạy và xử lý lỗi của seed

- Yêu cầu schema B02+B03 đã có và **cả 9 bảng chưa có dữ liệu**. Script kiểm tra bảng, số lượng khóa/CHECK, trạng thái enabled/trusted và filtered index gán xe trước khi INSERT.
- Script chặn database hệ thống, `CourierManagementDB` và tên database B03 theo tiền tố `CourierManagement_B03_`. Không tự CREATE DATABASE, USE, DROP, DELETE, UPDATE hoặc thay schema.
- Từ chối cửa sổ có transaction mở bằng RAISERROR/RETURN, không tự rollback transaction của người gọi.
- Một transaction bao trùm toàn bộ seed; kiểm tra các bảng trống với khóa bảng, dùng `XACT_ABORT ON`, TRY/CATCH, rollback khi có lỗi và THROW lỗi gốc.
- **Không idempotent:** chạy lần đầu trên database mới/trống sẽ INSERT; chạy lần hai trên database đã seed sẽ báo **54003** trước INSERT. Không coi lần hai là thành công hoặc tự thêm/bỏ qua từng dòng.
- IDENTITY có thể tăng khi INSERT lỗi/rollback. Script vẫn chạy đúng khi ID không bắt đầu từ 1; không yêu cầu ID liên tục.

## 5. Kết quả kiểm thử thực tế

SQL Server local default instance qua `localhost`, Windows Authentication, ProductVersion **17.0.1000.7**. Thực thi bằng Python/pyodbc 5.3.0 và Microsoft ODBC Driver 18; schema/seed được đọc nguyên văn từ các file local. Không chạy Java/JDBC.

Chỉ tạo và sử dụng hai database **mới** trong lần B04 này:

| Database | Kiểm thử và trạng thái cuối |
|---|---|
| CourierManagement_B04_Test_20261112_01 | Dựng schema nguyên bản B02+B03; seed thành công trên database mới; 13/13 kiểm tra PASS; giữ lại 16 dòng seed |
| CourierManagement_B04_Test_Rollback_20261112_01 | Dựng schema mới; chủ động gây lỗi ở bước shipper để kiểm tra rollback; sau đó chạy seed chính thức thành công với ID đã tăng; 13/13 kiểm tra PASS; giữ lại 16 dòng seed |

Không DROP hoặc sửa `CourierManagementDB`, `CourierManagement_B03_Test_20261112_01`, `CourierManagement_B03_Test_Review01`. Chỉ đọc danh sách tên database ở server để lựa chọn tên mới, không chạy seed/test trên các database cũ.

### 5.1. Bộ kiểm tra dữ liệu SQL

| # | Điều xác minh | Kết quả |
|---:|---|---|
| 1 | Số dòng admins/service_types/customers/vehicles/shippers = 1/3/5/3/4 | PASS |
| 2 | Đủ ba code/tên dịch vụ và toàn bộ giá/ngưỡng/is_active đúng D04 | PASS |
| 3 | Họ tên, SĐT, email, địa chỉ, trạng thái của năm khách hàng đúng; so Unicode bằng collation BIN2 | PASS |
| 4 | Đủ ba loại xe, biển số/tải trọng/trạng thái đúng | PASS |
| 5 | Hồ sơ shipper, Unicode khu vực, giới hạn và ánh xạ xe theo biển số đúng | PASS |
| 6 | Hai email NULL; một shipper vehicle_id/service_area NULL | PASS |
| 7 | Không có vehicle_id khác NULL bị gán trùng | PASS |
| 8 | DBCC CHECKCONSTRAINTS không trả vi phạm FK/CHECK | PASS |
| 9 | FK/CHECK và hai filtered unique index B03 vẫn enabled/trusted theo loại đối tượng | PASS |
| 10 | Admin active và hash có định dạng BCrypt 2b/cost12 | PASS |
| 11 | shipments/assignments/tracking_logs/payments đều 0 dòng | PASS |
| 12 | created_at khách hàng được sinh | PASS |
| 13 | Vẫn đúng 9 bảng, 71 cột | PASS |

Kết quả trên **cả hai** database: `total_checks=13, passed=13, failed=0, open_transactions=0`. Ngoài đối chiếu Unicode trong SQL, đã đọc tên khách hàng qua ODBC và so chính xác chuỗi Unicode trong Python: khớp đủ dấu tiếng Việt.

### 5.2. Chạy lần hai, rollback và IDENTITY

1. **Chạy seed lần hai:** trên mỗi database đã seed, chạy lại nguyên file chính thức. Kết quả mong đợi và thực tế: **54003**, không thêm/sửa dữ liệu. Đã so snapshot toàn bộ cột/dòng của cả 9 bảng trước/sau: giống hệt, `@@TRANCOUNT=0`, `XACT_STATE()=0`.
2. **Lỗi giữa chừng:** trên database rollback mới, dùng một bản seed chỉ trong bộ nhớ, đổi `max_active_shipments` của Võ Thị Mai từ 5 thành 0. Không sửa file seed chính thức và không thêm trigger/constraint. Lỗi **547 / CK_shippers_max_active** xuất hiện sau khi bốn INSERT admins/service_types/customers/vehicles đã chạy. Sau CATCH, kiểm tra cả 9 bảng: **đều 0 dòng**, `@@TRANCOUNT=0`, `XACT_STATE()=0`.
3. **Seed sau rollback:** chạy nguyên file chính thức trên database vừa rollback. Xe nhận ID **4, 5, 6**; shipper vẫn liên kết đúng biển số, không dùng giả định ID 1/2/3. Bộ kiểm tra dữ liệu tiếp tục đạt 13/13 PASS.
4. **BCrypt:** hash lấy trực tiếp từ database kiểm tra mật khẩu đúng/sai lần lượt True/False trên cả hai database. Kiểm tra các file project không chứa mật khẩu demo rõ.

Hai database thử nghiệm được giữ lại để chủ dự án xem. Database có chữ `Rollback` hiện **đã seed thành công sau phép thử lỗi**, không còn ở trạng thái trống; kết quả “9 bảng trống” là thời điểm ngay sau lỗi chủ động, trước lần seed hợp lệ.

## 6. Hướng dẫn nghiệm thu trong SSMS

### Xem lại database thử nghiệm đã có seed

1. Kết nối `localhost` bằng Windows Authentication. Chọn **`CourierManagement_B04_Test_20261112_01`**.
2. Mở `sql/tests/b04_sample_data_tests.sql`. Kiểm tra database đích ở thanh công cụ; có thể thêm `USE [CourierManagement_B04_Test_20261112_01];` vào đầu tab query để chọn rõ đích.
3. Chạy toàn bộ file. Mong đợi 13 PASS, 0 FAIL, 0 transaction mở và các bảng dữ liệu hiển thị đúng tiếng Việt.
4. Không chạy lại `01_schema.sql` trên database đã có bảng. Không chạy test B03 trên database đã seed vì bộ B03 yêu cầu database trống và tên database B03 riêng.
5. Có thể chạy lại bộ kiểm tra B04 nhiều lần vì nó chỉ đọc dữ liệu nghiệp vụ, không tạo đối tượng thường trú, không in hash hoặc mật khẩu.

### Thử cài mới từ đầu

1. Tạo một database mới, ví dụ **`CourierManagement_B04_Test_Review01`** nếu tên này chưa tồn tại. Không dùng database chính hoặc B03.
2. Mở cửa sổ query mới, chọn database vừa tạo. Chạy toàn bộ `sql/01_schema.sql`, sau đó toàn bộ `sql/02_sample_data.sql`.
3. Chạy toàn bộ `sql/tests/b04_sample_data_tests.sql`. Kiểm tra tổng `13 / 13 / 0 / 0` và dữ liệu hiện ra.
4. Nếu muốn thử chạy seed lần hai, chạy lại `02_sample_data.sql`: **lỗi 54003 là kết quả đúng của phép thử này**. Chạy lại test chỉ đọc để xác nhận dữ liệu vẫn hợp lệ. Không xóa dữ liệu hoặc DROP database để chạy lại.

Tùy chọn terminal từ thư mục project, sau khi tự tạo database mới và xác nhận tên:

```powershell
sqlcmd -S localhost -E -C -d CourierManagement_B04_Test_Review01 -b -f 65001 -i sql/01_schema.sql
sqlcmd -S localhost -E -C -d CourierManagement_B04_Test_Review01 -b -f 65001 -i sql/02_sample_data.sql
sqlcmd -S localhost -E -C -d CourierManagement_B04_Test_Review01 -b -f 65001 -i sql/tests/b04_sample_data_tests.sql
```

`-C` dùng cho kết nối local/lab có chứng chỉ tự ký. Bộ kiểm tra chỉ chấp nhận tên database `CourierManagement_B04_Test_<suffix>`.

### Kiểm tra rollback bằng SSMS nếu cần

Tạo **một database B04 thử nghiệm mới khác**, chỉ chạy schema. Mở seed trong tab SSMS, đổi riêng số 5 ở dòng Võ Thị Mai thành 0 **trong tab, không lưu vào file chính thức**, rồi chạy toàn bộ. Mong đợi lỗi 547/CK_shippers_max_active. Trong cùng tab, chạy riêng các truy vấn sau để kiểm tra:

```sql
SELECT @@TRANCOUNT AS open_transactions, XACT_STATE() AS transaction_state;
SELECT 'admins' AS table_name, COUNT(*) AS row_count FROM dbo.admins
UNION ALL SELECT 'service_types', COUNT(*) FROM dbo.service_types
UNION ALL SELECT 'customers', COUNT(*) FROM dbo.customers
UNION ALL SELECT 'vehicles', COUNT(*) FROM dbo.vehicles
UNION ALL SELECT 'shippers', COUNT(*) FROM dbo.shippers
UNION ALL SELECT 'shipments', COUNT(*) FROM dbo.shipments
UNION ALL SELECT 'assignments', COUNT(*) FROM dbo.assignments
UNION ALL SELECT 'tracking_logs', COUNT(*) FROM dbo.tracking_logs
UNION ALL SELECT 'payments', COUNT(*) FROM dbo.payments;
```

Cả hai trạng thái transaction và toàn bộ số dòng phải bằng 0. Sau đó mở lại file seed chính thức không chỉnh sửa và chạy để kiểm tra phục hồi sau rollback; không reseed IDENTITY.

## 7. Giới hạn và lưu ý khi chuyển B05

- B04 chỉ chuẩn bị dữ liệu nền. Chưa kiểm thử đăng nhập qua Swing/Java hoặc kết nối JDBC, chưa triển khai DAO/Service/enum; không xác nhận B05–B06 hoàn thành.
- BCrypt đã kiểm chứng bằng pyca/bcrypt; khi chọn thư viện Java ở giai đoạn sau phải xác minh hỗ trợ **`$2b$`** và chạy checkpw tương đương với hash đã seed. Không đổi tiền tố hash bằng sửa chuỗi hoặc băm lại để so sánh trực tiếp (salt khác sẽ cho hash khác).
- Tài khoản `admin_demo` là tài khoản ứng dụng, không phải tài khoản SQL Server. Thông tin kết nối DB phải cấu hình riêng, không đưa mật khẩu DB vào mã nguồn.
- Các kết nối JDBC ghi vào bảng có computed/filtered index cần SET option tương thích B03. Script seed chỉ thiết lập phiên đang chạy, không cấu hình các kết nối Java tương lai.
- Customer/shipper/vehicle ID phải đọc từ DB; không dùng số ID trong báo cáo làm hằng số. Thời gian lấy DEFAULT SQL Server; B04 không thay đổi múi giờ server.
- Chưa chạy lại trên máy thành viên khác hoặc SQL Server cũ, chưa đo hiệu năng/cạnh tranh nhiều phiên. Kết quả thực tế chỉ xác minh trên phiên bản local nêu ở mục 5.
- Không tạo vận đơn/phân công/tracking/payment hoặc bổ sung chức năng ngoài B04. Các file B02/B03, tài liệu thiết kế và CLASS_OWNERSHIP được giữ nguyên.
