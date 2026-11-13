# SQL Server — Schema, dữ liệu mẫu và kiểm thử Giai đoạn 2

Các file dùng **T-SQL/Microsoft SQL Server** theo [Project Description v1.3](../docs/specifications/Courier_Management_System_Project_Description_v1.3_SQLServer.md), D03/D04 và B02–B04 đã triển khai. Hướng dẫn cài Java/JDBC nằm trong [README gốc](../README.md).

## 1. Chọn đúng luồng và database

| Mục đích | Tên database | Thứ tự chạy |
|---|---|---|
| Cài mới có dữ liệu B04, dùng cho Java/JDBC | `CourierManagement_B04_Test_<hậu_tố_mới>` | 01_schema.sql → 02_sample_data.sql → tests/b04_sample_data_tests.sql |
| Kiểm tra ràng buộc B03 riêng | `CourierManagement_B03_Test_<hậu_tố_mới>` | 01_schema.sql → tests/b03_constraints_tests.sql; **không seed B04** |

Ví dụ cài mới: **`CourierManagement_B04_Test_Setup01`**. Nếu đã tồn tại, dùng hậu tố mới, không DROP hoặc xóa dữ liệu cũ. Database B04 này cũng là tên cần điền trong `db.database` và Program arguments của CustomerJdbcSmoke.

Script seed chặn database hệ thống, **`CourierManagementDB`** và tiền tố **`CourierManagement_B03_`**. Bộ test B04 chỉ chấp nhận tiền tố **`CourierManagement_B04_Test_`**. Vì vậy hãy dùng mẫu tên trên cho toàn bộ quá trình cài/kiểm thử; không đổi tên database B03 thành đích seed.

## 2. Thứ tự cài mới trong SSMS

1. Kết nối Database Engine của đúng server/instance. Windows Authentication dùng tài khoản Windows được cấp quyền; SSMS là công cụ quản trị, không thay thế SQL Server.
2. Tạo một database **mới, trống**, dành riêng cho lần cài này bằng Databases → New Database…; ví dụ CourierManagement_B04_Test_Setup01.
3. Mở [01_schema.sql](01_schema.sql), chọn đúng database mới ở thanh công cụ. Dùng cửa sổ không có transaction mở, bỏ vùng bôi đen và Execute/F5 **toàn bộ file**.
4. Chỉ sau khi schema thành công mới mở [02_sample_data.sql](02_sample_data.sql). Chọn lại đúng database ở tab vừa mở, chạy toàn bộ file.
5. Mở [tests/b04_sample_data_tests.sql](tests/b04_sample_data_tests.sql), chọn cùng database đã seed, chạy toàn bộ để xác minh dữ liệu.
6. Kiểm tra thông báo thành công và bảng tổng kết. Có thể Refresh Object Explorer → Tables để xem các bảng dbo; tên/địa chỉ tiếng Việt trong Results phải đủ dấu.

Các file schema/seed không tự CREATE DATABASE hoặc USE một database cố định. Mỗi tab SSMS có database đích riêng; luôn nhìn lại ô chọn trước khi Execute. Không chạy từng đoạn của transaction/TRY/CATCH.

### 01_schema.sql — schema hoàn chỉnh B02+B03

File dựng đúng **9 bảng, 71 cột**, có 9 PK, 11 FK NO ACTION, 7 UNIQUE, 28 CHECK, 2 filtered UNIQUE và 8 index phụ, cùng DEFAULT/IDENTITY/computed của B02. Không có seed trong file này. Comment “B04 chưa thực hiện” ở đầu schema nói về phạm vi của **file schema**, không phải trạng thái hiện tại của toàn project.

Schema chỉ chạy trên database mới chưa có bảng dự án. Nếu đã có đối tượng trùng tên, file từ chối thay vì DROP/ghi đè hoặc bỏ qua từng bảng. **Không chạy lại schema trên database đã dựng thành công**; muốn thử cài lại thì tạo database mới khác. Không có file B03 bổ sung cần chạy sau schema.

### 02_sample_data.sql — dữ liệu ban đầu

| Bảng | Số dòng sau seed |
|---|---:|
| admins | 1 |
| service_types | 3 |
| customers | 5 |
| vehicles | 3 |
| shippers | 4 |
| shipments | 0 |
| assignments | 0 |
| tracking_logs | 0 |
| payments | 0 |

Tài khoản `admin_demo` chỉ lưu hash BCrypt; không đưa mật khẩu rõ vào repository. Đăng nhập ứng dụng bằng dữ liệu SQL chưa triển khai. Hồ sơ/biển số/SĐT là dữ liệu giả lập; email dùng example.com. Có hai email khách hàng NULL, một khách hàng inactive và một shipper chưa có xe; ba xe được gán cho ba shipper khác nhau.

Cấu hình ba dịch vụ theo D04 (VNĐ, kg):

| service_code | base_fee | extra_kg_fee | surcharge_amount | surcharge_threshold_kg | max_weight_kg |
|---|---:|---:|---:|---:|---:|
| STANDARD | 25000 | 5000 | 0 | NULL | 30 |
| EXPRESS | 35000 | 10000 | 10000 | 3 | 20 |
| SAME_DAY | 50000 | 15000 | 20000 | NULL | 5 |

Seed yêu cầu **cả chín bảng trống**. Toàn bộ INSERT nằm trong một transaction, có xử lý lỗi/rollback. FK xe được tra theo biển số UNIQUE, không yêu cầu IDENTITY bắt đầu từ 1. ID có thể tăng sau lỗi/rollback; không reseed để ép ID liên tục.

Seed **không được thiết kế chạy lặp lại trên database đã có dữ liệu**. Chạy lần hai báo **54003** trước INSERT và không tự cập nhật dữ liệu. Đây là kết quả mong đợi nếu chủ động kiểm tra chạy lần hai; không coi là lỗi của lần cài đầu. Dùng database mới khi cần cài lại, không xóa dữ liệu database hiện có.

### tests/b04_sample_data_tests.sql — xác minh sau seed

Bộ kiểm tra chỉ đọc dữ liệu nghiệp vụ, kiểm tra đủ hồ sơ/giá/ngưỡng/Unicode/NULL/FK/CHECK/index và bốn bảng nghiệp vụ trống. Nó dùng biến bảng để tổng hợp kết quả, không tạo bảng/procedure thường trú; có thể chạy lại trên bộ seed chưa bị thay đổi.

Mong đợi:

```text
total_checks  passed  failed  open_transactions
13            13      0       0
PASS: 13 kiem tra du lieu B04; khong thay doi du lieu; BCrypt checkpw va rollback xem bao cao.
```

Kiểm tra hash trong SQL chỉ là kiểm tra định dạng BCrypt; bằng chứng checkpw thật và phép thử rollback nằm trong [báo cáo B04](../docs/planning/B04_SAMPLE_DATA_NOTES.md). Nếu thay dữ liệu mẫu sau này, bộ kiểm tra expected ban đầu có thể FAIL; không tự sửa dữ liệu đang dùng để ép PASS.

Kiểm tra thêm trong query của chính database đang cài:

```sql
SELECT DB_NAME() AS current_database, @@TRANCOUNT AS open_transactions;
SELECT COUNT(*) AS user_tables FROM sys.tables WHERE is_ms_shipped = 0;
SELECT COUNT(*) AS user_columns
FROM sys.columns c JOIN sys.tables t ON t.object_id = c.object_id
WHERE t.is_ms_shipped = 0;
SELECT customer_id, name, phone, email, address, is_active, created_at
FROM dbo.customers ORDER BY customer_id;
```

Kết quả: 9 bảng, 71 cột, 0 transaction mở; 5 khách hàng đúng tiếng Việt, 2 email NULL, 1 inactive. Java sẽ đọc bảy cột này qua CustomerDAO.

## 3. tests/b03_constraints_tests.sql — chạy tách biệt

Không chạy file này trên database B04 đã seed hoặc database đang dùng. Bộ test B03 yêu cầu **database riêng tên CourierManagement_B03_Test_<hậu_tố>**, đã chạy schema nhưng **cả chín bảng chưa có dòng nào**, kể cả năm bảng dữ liệu nền.

1. Tạo database B03 mới với hậu tố chưa dùng.
2. Chạy toàn bộ [01_schema.sql](01_schema.sql) trong database đó.
3. Chạy toàn bộ [tests/b03_constraints_tests.sql](tests/b03_constraints_tests.sql); không chạy seed B04 trước hoặc sau trong database B03 này.
4. Mong đợi **153 PASS, 0 FAIL, 0 transaction mở** và thông báo cuối:

```text
PASS: B03 constraints; all test rows rolled back; no open transaction.
```

Mỗi ca có dữ liệu phụ thuộc riêng trong transaction và rollback. Các lỗi PK/FK/UNIQUE/CHECK/index dự kiến được bắt và tính **PASS khi bị từ chối đúng**. Nếu cột detail có thông báo vi phạm constraint nhưng result=PASS thì đó là kết quả đúng, không phải toàn script thất bại. Nếu dữ liệu sai được chấp nhận hoặc lỗi không đúng dự kiến, ca FAIL và cuối script THROW.

Có thể chạy lại riêng test B03 khi database B03 vẫn không có dòng dữ liệu; IDENTITY tăng sau rollback là bình thường. Xem [báo cáo B03](../docs/planning/B03_CONSTRAINTS_NOTES.md) để biết giới hạn kiểm chứng.

## 4. Unicode, thời gian và lỗi cài đặt

- Mở file SQL bằng UTF-8 trong SSMS; giữ nguyên tiền tố `N'...'` cho Unicode. Nếu chạy bằng sqlcmd, dùng `-f 65001`. Không chuyển tên tiếng Việt sang VARCHAR để chữa lỗi console.
- Các DEFAULT dùng thời gian SQL Server; môi trường demo theo UTC+7. Khi cài máy mới, kiểm tra múi giờ server trước khi đánh giá báo cáo theo ngày.
- 54001: seed đang nhắm database bị chặn. Chọn database B04 mới đúng tên; không gỡ guard để chạy trên database cũ.
- 54002: schema chưa đủ B03. Kiểm tra đã chạy đúng schema trên database mới và đọc thông báo lỗi; không chạy ALTER bổ sung thủ công theo phỏng đoán.
- 54003: đã có dữ liệu, thường do chạy seed lần hai. Không DROP/DELETE để chạy lại; dùng database mới khi cần kiểm tra cài mới.
- Bộ test báo sai tên database: kiểm tra prefix B03/B04 và đích đang chọn ở chính tab SSMS.
- Script từ chối transaction đang mở: dùng cửa sổ query mới, kiểm tra transaction của cửa sổ cũ theo công việc đang thực hiện; không rollback mù transaction khác.

Nếu muốn dùng terminal, sau khi tự tạo database B04 mới và thay tên ví dụ bằng tên của mình, chạy từ thư mục gốc project:

```powershell
sqlcmd -S localhost -E -C -d CourierManagement_B04_Test_Setup01 -b -f 65001 -i sql/01_schema.sql
sqlcmd -S localhost -E -C -d CourierManagement_B04_Test_Setup01 -b -f 65001 -i sql/02_sample_data.sql
sqlcmd -S localhost -E -C -d CourierManagement_B04_Test_Setup01 -b -f 65001 -i sql/tests/b04_sample_data_tests.sql
```

Chạy lần lượt và chỉ chuyển lệnh sau khi lệnh trước thành công. `-E` là Windows Authentication; `-C` chỉ phù hợp local/lab với chứng chỉ tự ký. Đổi `-S` theo server thực tế; nếu cần ép TCP thì dùng dạng `tcp:host,port`. sqlcmd là công cụ tùy chọn, không thay cho JDBC smoke của Java.

## 5. Tài liệu và phạm vi

- [Hướng dẫn cài đặt/chạy Java ở README gốc](../README.md).
- [D03 — mô hình quan hệ](../docs/erd/relational-model.md), [D04 — từ điển dữ liệu](../docs/design/data-dictionary.md).
- [Ghi chú B02 lịch sử](B02_SCHEMA_NOTES.md), [B03 constraints](../docs/planning/B03_CONSTRAINTS_NOTES.md), [B04 sample data](../docs/planning/B04_SAMPLE_DATA_NOTES.md).
- [B05 JDBC](../docs/planning/B05_JDBC_NOTES.md), [B06 enum](../docs/planning/B06_PACKAGE_ENUM_NOTES.md).

Chưa cần file view/stored procedure/trigger tùy chọn để hoàn thành luồng Giai đoạn 2; không tự thêm khi làm theo hướng dẫn này. Không đưa .mdf/.ndf/.ldf, backup .bak/.trn hoặc mật khẩu cá nhân vào Git.

Các kết quả B03/B04 nêu ở đây là kết quả đã kiểm thử trong các báo cáo, không phải bằng chứng một máy thành viên khác đã chạy lại. Lượt cập nhật README chỉ thay tài liệu, không chạy lại DDL/seed hoặc đổi dữ liệu SQL Server.
