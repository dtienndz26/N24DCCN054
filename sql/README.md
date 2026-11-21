# SQL Server — Schema và dữ liệu mẫu

Các file dùng **T-SQL/Microsoft SQL Server** theo [Project Description v1.3](../docs/specifications/Courier_Management_System_Project_Description_v1.3_SQLServer.md), D03/D04 và B02–B04 đã triển khai. Hướng dẫn cài Java/JDBC nằm trong [README gốc](../README.md).

**Seed hiện tại đã mở rộng:** chạy `01_schema.sql` rồi `02_sample_data.sql` trên một database **mới, trống**. Kết quả là 1 Admin, 3 dịch vụ, 25 khách, 12 xe, 10 Shipper, 40 vận đơn, 22 assignment, 79 tracking và 10 payment. Schema chỉ cho phép 3 mã dịch vụ. Bộ `tests/b04_sample_data_tests.sql` và `CustomerJdbcSmoke` kiểm tra seed B04 **cũ** (5 khách, 0 đơn), nên không chạy chúng trên seed mở rộng.

## 1. Chọn đúng luồng và database

| Mục đích | Tên database | Thứ tự chạy |
|---|---|---|
| Cài mới với seed mở rộng, dùng cho Java/JDBC | `CourierManagement_Seed_Test_<hậu_tố_mới>` | 01_schema.sql → 02_sample_data.sql |
| Kiểm tra ràng buộc B03 riêng | `CourierManagement_B03_Test_<hậu_tố_mới>` | 01_schema.sql → tests/b03_constraints_tests.sql; **không seed B04** |

Ví dụ cài mới: **`CourierManagement_Seed_Test_Setup01`**. Nếu đã tồn tại, dùng hậu tố mới, không DROP hoặc xóa dữ liệu cũ. Chọn đúng tên này trong cấu hình JDBC local khi muốn chạy ứng dụng với seed mở rộng.

Script seed chặn database hệ thống, **`CourierManagementDB`** và tiền tố **`CourierManagement_B03_`**. Không đổi tên database B03 thành đích seed. Bộ test B04 cũ chỉ chấp nhận tiền tố **`CourierManagement_B04_Test_`** và không tương thích số dòng mới.

## 2. Thứ tự cài mới trong SSMS

1. Kết nối Database Engine của đúng server/instance. Windows Authentication dùng tài khoản Windows được cấp quyền; SSMS là công cụ quản trị, không thay thế SQL Server.
2. Tạo một database **mới, trống**, dành riêng cho lần cài này bằng Databases → New Database…; ví dụ CourierManagement_Seed_Test_Setup01.
3. Mở [01_schema.sql](01_schema.sql), chọn đúng database mới ở thanh công cụ. Dùng cửa sổ không có transaction mở, bỏ vùng bôi đen và Execute/F5 **toàn bộ file**.
4. Chỉ sau khi schema thành công mới mở [02_sample_data.sql](02_sample_data.sql). Chọn lại đúng database ở tab vừa mở, chạy toàn bộ file.
5. Kiểm tra thông báo thành công, số dòng của 9 bảng và dữ liệu tiếng Việt trong SSMS. Không chạy bộ test B04 cũ trên seed mở rộng.

Các file schema/seed không tự CREATE DATABASE hoặc USE một database cố định. Mỗi tab SSMS có database đích riêng; luôn nhìn lại ô chọn trước khi Execute. Không chạy từng đoạn của transaction/TRY/CATCH.

### 01_schema.sql — schema hoàn chỉnh B02+B03

File dựng đúng **9 bảng, 71 cột**, có 9 PK, 11 FK NO ACTION, 7 UNIQUE, 28 CHECK, 2 filtered UNIQUE và 8 index phụ, cùng DEFAULT/IDENTITY/computed của B02. Không có seed trong file này. Comment “B04 chưa thực hiện” ở đầu schema nói về phạm vi của **file schema**, không phải trạng thái hiện tại của toàn project.

Schema chỉ chạy trên database mới chưa có bảng dự án. Nếu đã có đối tượng trùng tên, file từ chối thay vì DROP/ghi đè hoặc bỏ qua từng bảng. **Không chạy lại schema trên database đã dựng thành công**; muốn thử cài lại thì tạo database mới khác. Không có file B03 bổ sung cần chạy sau schema.

### 02_sample_data.sql — dữ liệu ban đầu

| Bảng | Số dòng sau seed |
|---|---:|
| admins | 1 |
| service_types | 3 |
| customers | 25 |
| vehicles | 12 |
| shippers | 10 |
| shipments | 40 |
| assignments | 22 |
| tracking_logs | 79 |
| payments | 10 |

Tài khoản `admin_demo` chỉ lưu hash BCrypt; không đưa mật khẩu rõ vào repository. Hồ sơ/biển số/SĐT là dữ liệu giả lập; email dùng example.com. Giữ nguyên 5 khách, 3 xe và 4 Shipper đầu tiên của B04; SP1 không có assignment ACTIVE, SP4 chưa có xe.

Cấu hình ba dịch vụ theo D04 (VNĐ, kg):

| service_code | base_fee | extra_kg_fee | surcharge_amount | surcharge_threshold_kg | max_weight_kg |
|---|---:|---:|---:|---:|---:|
| STANDARD | 25000 | 5000 | 0 | NULL | 30 |
| EXPRESS | 35000 | 10000 | 10000 | 3 | 20 |
| SAME_DAY | 50000 | 15000 | 20000 | NULL | 5 |

Seed yêu cầu **cả chín bảng trống**. Toàn bộ INSERT nằm trong một transaction, có xử lý lỗi/rollback. FK xe được tra theo biển số UNIQUE, không yêu cầu IDENTITY bắt đầu từ 1. ID có thể tăng sau lỗi/rollback; không reseed để ép ID liên tục.

Seed **không được thiết kế chạy lặp lại trên database đã có dữ liệu**. Chạy lần hai báo **54003** trước INSERT và không tự cập nhật dữ liệu. Đây là kết quả mong đợi nếu chủ động kiểm tra chạy lần hai; không coi là lỗi của lần cài đầu. Dùng database mới khi cần cài lại, không xóa dữ liệu database hiện có.

### tests/b04_sample_data_tests.sql — kiểm tra lịch sử cho seed B04 cũ

Bộ kiểm tra này chỉ đúng với dữ liệu B04 cũ: 5 khách, 3 xe, 4 Shipper và bốn bảng nghiệp vụ trống. Không chạy trên seed mở rộng; các kết quả bên dưới là kết quả lịch sử B04.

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

Với seed mở rộng: 9 bảng, 71 cột, 25 khách hàng và 0 transaction mở. Java đọc khách hàng qua CustomerDAO.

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
- 54001: seed đang nhắm database bị chặn. Chọn database mới đúng tên; không gỡ guard để chạy trên database cũ.
- 54002: schema chưa đủ B03. Kiểm tra đã chạy đúng schema trên database mới và đọc thông báo lỗi; không chạy ALTER bổ sung thủ công theo phỏng đoán.
- 54003: đã có dữ liệu, thường do chạy seed lần hai. Không DROP/DELETE để chạy lại; dùng database mới khi cần kiểm tra cài mới.
- Bộ test báo sai tên database: kiểm tra prefix B03/B04 và đích đang chọn ở chính tab SSMS.
- Script từ chối transaction đang mở: dùng cửa sổ query mới, kiểm tra transaction của cửa sổ cũ theo công việc đang thực hiện; không rollback mù transaction khác.

Nếu muốn dùng terminal, sau khi tự tạo database seed mới và thay tên ví dụ bằng tên của mình, chạy từ thư mục gốc project:

```powershell
sqlcmd -S localhost -E -C -d CourierManagement_Seed_Test_Setup01 -b -f 65001 -i sql/01_schema.sql
sqlcmd -S localhost -E -C -d CourierManagement_Seed_Test_Setup01 -b -f 65001 -i sql/02_sample_data.sql
```

Chạy lần lượt và chỉ chuyển lệnh sau khi lệnh trước thành công. `-E` là Windows Authentication; `-C` chỉ phù hợp local/lab với chứng chỉ tự ký. Đổi `-S` theo server thực tế; nếu cần ép TCP thì dùng dạng `tcp:host,port`. sqlcmd là công cụ tùy chọn, không thay cho JDBC smoke của Java.

## 5. Tài liệu và phạm vi

- [Hướng dẫn cài đặt/chạy Java ở README gốc](../README.md).
- [D03 — mô hình quan hệ](../docs/erd/relational-model.md), [D04 — từ điển dữ liệu](../docs/design/data-dictionary.md).
- [Ghi chú B02 lịch sử](B02_SCHEMA_NOTES.md), [B03 constraints](../docs/planning/B03_CONSTRAINTS_NOTES.md), [B04 sample data](../docs/planning/B04_SAMPLE_DATA_NOTES.md).
- [B05 JDBC](../docs/planning/B05_JDBC_NOTES.md), [B06 enum](../docs/planning/B06_PACKAGE_ENUM_NOTES.md).

Chưa cần file view/stored procedure/trigger tùy chọn để hoàn thành luồng Giai đoạn 2; không tự thêm khi làm theo hướng dẫn này. Không đưa .mdf/.ndf/.ldf, backup .bak/.trn hoặc mật khẩu cá nhân vào Git.

Các kết quả B03/B04 cũ nêu ở đây là kết quả lịch sử trong các báo cáo. Seed mở rộng đã được chạy riêng trên database kiểm thử mới; không dùng kết quả B04 cũ làm bằng chứng cho số dòng mới.
