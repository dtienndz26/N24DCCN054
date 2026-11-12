# B02 — SQL Server Database Schema

Ngày bàn giao: **12/11/2026**. Nguồn làm việc: `Projects.zip` do chủ dự án đính kèm. Chủ dự án xác nhận D01–D06 và B01 đã hoàn thành. Các nhãn “để duyệt” còn trong tài liệu cũ không được dùng để hủy xác nhận này.

**Trạng thái:** Đã soạn DDL B02 và đối chiếu tĩnh với thiết kế. **Chưa chạy SQL Server, chưa đánh dấu B02 Done theo tiêu chí “DDL chạy sạch trên database mới”. B03 chưa triển khai.**

## 1. Kiểm tra trước khi sửa

- Nhánh Git trong bản đính kèm: `docs/stage-1-design`. Đây là trạng thái của bản ZIP, không phải kết quả fetch repository từ xa.
- Git báo sẵn 8 file modified: `.github/pull_request_template.md`, `docs/planning/GIT_WORKFLOW.md`, `pom.xml`, `src/main/java/com/courier/Main.java`, `CustomerPanel.java`, `DashboardPanel.java`, `LoginFrame.java`, `MainFrame.java` trong `src/main/java/com/courier/ui/`. Giữ nguyên byte của tất cả các file này.
- `sql/` ban đầu chỉ có `README.md`; chưa có `01_schema.sql` và chưa có file `.sql` khác. Không có schema cũ để ghi đè.
- Đã đọc [mô hình quan hệ](../erd/relational-model.md), [từ điển dữ liệu](../design/data-dictionary.md), [quyết định thiết kế](../design/decisions.md) và đối chiếu B02/B03 trong [Planning_v1.md](Planning_v1.md).
- Chưa thấy xung đột tên bảng/cột, kiểu hoặc NULL giữa các nguồn trên cần thay đổi baseline. Không sửa các tài liệu thiết kế đã chốt.
- Không đổi nhánh, stage, commit, push hoặc merge; không sửa Java/Swing, Maven, cấu hình kết nối hay metadata Git.

## 2. Các file bàn giao

| File | Thay đổi |
|---|---|
| [sql/01_schema.sql](../../sql/01_schema.sql) | Tạo mới, chỉ triển khai B02 |
| [sql/README.md](../../sql/README.md) | Cập nhật trạng thái, phạm vi và liên kết hướng dẫn; giữ lưu ý không lưu DB/secrets |
| `docs/planning/B02_SCHEMA_NOTES.md` | Tài liệu này: giải thích, bằng chứng kiểm tra tĩnh và cách chạy local |

Gói `Courier_B02_Update.zip` chỉ chứa ba file trên, theo đường dẫn tương đối từ thư mục gốc repository; không chứa `.git`, không thay thế toàn bộ project. Giải nén vào thư mục tạm và đối chiếu trước khi chép nếu project local đã có thay đổi mới hơn bản ZIP đầu vào.

## 3. Phạm vi theo Implementation Plan v1.0

| Bước | Thực hiện trong lần này | Nội dung |
|---|---|---|
| B02 | Có | CREATE TABLE đúng 9 bảng, 71 cột, đúng thứ tự; kiểu/độ dài/precision/scale, NULL, IDENTITY, computed và các DEFAULT được từ điển ghi rõ |
| B03 | Chưa | PK/FK, CHECK, UNIQUE, hai filtered unique index, khóa ghép COD, index phụ và thử dữ liệu sai |
| B04 | Chưa | Seed Admin hash, ba dịch vụ, khách hàng, shipper, xe |
| B05–B06 | Chưa | JDBC/DAO, cấu hình kết nối, Model/enum chung |

DEFAULT là một loại constraint trong SQL Server nhưng được khai báo cùng cấu trúc cột ở B02 theo phạm vi đã nêu tại B02.1. Không dùng DEFAULT để thay CHECK/UNIQUE. Các ràng buộc toàn vẹn mà kế hoạch liệt kê riêng ở B03 vẫn chưa được tạo. File B02 là trạng thái trung gian, chưa phải schema cuối đủ bảo vệ nghiệp vụ.

| Thứ tự tạo | Bảng | Số cột |
|---|---|---:|
| 1 | admins | 4 |
| 2 | customers | 7 |
| 3 | vehicles | 5 |
| 4 | service_types | 9 |
| 5 | shippers | 7 |
| 6 | shipments | 15 |
| 7 | assignments | 8 |
| 8 | tracking_logs | 7 |
| 9 | payments | 9 |
| | **Tổng** | **71** |

Thứ tự này đặt các bảng được tham chiếu trước bảng con, sẵn sàng bổ sung FK tại B03 mà không đổi cấu trúc cột. Các cột mang vai trò FK hiện chỉ là `INT` đúng kiểu/NULL; chưa có FK thực thi.

## 4. Giải thích SQL để học và bảo vệ

### 4.1. IDENTITY không thay PRIMARY KEY

Chín ID chính khai `INT IDENTITY(1,1) NOT NULL`: SQL Server sinh số bắt đầu từ 1, tăng 1. B02 chưa tạo PRIMARY KEY; việc chống trùng ở mức constraint thuộc B03. IDENTITY có thể có khoảng trống sau lỗi/rollback; không dùng COUNT/MAX+1 và không yêu cầu mã liên tục. Tham khảo [Microsoft: IDENTITY](https://learn.microsoft.com/en-us/sql/t-sql/statements/create-table-transact-sql-identity-property).

### 4.2. tracking_code là computed column

Biểu thức đã soạn:

```sql
tracking_code AS
    (CONVERT(VARCHAR(20), 'VD' + CONVERT(VARCHAR(11), shipment_id)))
```

`CONVERT` phía trong chuyển ID thành chuỗi thập phân đầy đủ; độ dài 11 đủ cho toàn miền INT kể cả dấu âm, trong khi ID sinh mặc định bắt đầu từ 1. Tiền tố `VD` không cắt số lớn. `CONVERT` phía ngoài cố định kiểu kết quả `VARCHAR(20)` theo baseline. Ví dụ về công thức: ID 123 → VD123; ID 2147483647 → VD2147483647. Đây là đối chiếu biểu thức, chưa phải kết quả SELECT đã chạy trên SQL Server.

Không khai kiểu/NOT NULL thủ công như cột thường; ghi chú N* của từ điển nói rõ điều này. Không dùng PERSISTED vì biểu thức đơn giản được tính khi đọc; không thêm cột lưu bản sao. DAO sau này phải bỏ `tracking_code` khỏi danh sách cột INSERT/UPDATE. Khả năng tạo UNIQUE và metadata của computed column phải được xác minh thực tế; chưa tạo index trong B02. Tham khảo [computed columns](https://learn.microsoft.com/en-us/sql/relational-databases/tables/specify-computed-columns-in-a-table) và [index trên computed columns](https://learn.microsoft.com/en-us/sql/relational-databases/indexes/indexes-on-computed-columns).

### 4.3. Kiểu dữ liệu và NULL

- `NVARCHAR` cho tên, địa chỉ, mô tả, ghi chú tiếng Việt; `VARCHAR` cho mã, số điện thoại, email và hash đúng từ điển. SĐT là chuỗi để giữ số 0 đầu.
- `DECIMAL(12,0)` cho tiền VNĐ nguyên; `DECIMAL(8,2)` cho kg. Không dùng FLOAT/REAL để lưu các đại lượng này.
- `BIT` cho cờ hoạt động. `DATETIME2(0)` cho thời điểm chính xác đến giây.
- `NOT NULL` bắt buộc có giá trị nhưng chưa chặn chuỗi rỗng hoặc số âm. Các CHECK tương ứng thuộc B03; không tuyên bố B02 đã kiểm tra nghiệp vụ này.
- `shippers.vehicle_id` nullable vì shipper có thể chưa có xe; `assignments.vehicle_id` NOT NULL vì lưu xe đã dùng lúc phân công. `payments.assignment_id` nullable ở mức cột; điều kiện theo loại giao dịch sẽ được CHECK ở B03.

### 4.4. DEFAULT và thời gian

Có đúng **11 DEFAULT** được từ điển chỉ rõ: ba cờ `is_active=1`; `service_types.surcharge_amount=0`; `shipments.cod_amount=0`; `shipments.status='CHO_PHAN_CONG'`; năm mốc `created_at/assigned_at/changed_at/recorded_at` dùng `SYSDATETIME()` ở bảng tương ứng.

Không tự thêm DEFAULT ACTIVE cho xe/shipper/assignment hoặc giá dịch vụ vì từ điển không quy định. Không đặt DEFAULT cho `ended_at`: assignment ACTIVE cần để NULL, lúc đóng Service sẽ dùng thời điểm DB.

Tên `DF_<table>_<column>` giúp tìm/quản lý default, không thay đổi nghiệp vụ. DEFAULT áp dụng khi INSERT bỏ cột hoặc dùng DEFAULT; nó không cấm ghi giá trị khác. Việc cấm UI nhập/sửa thời điểm thuộc hợp đồng Service/DAO; không tạo trigger để làm việc đó.

`SYSDATETIME()` dùng thời gian máy chạy SQL Server; DATETIME2 không lưu múi giờ. Theo v1.3, server demo phải dùng UTC+7; script không tự chuyển múi giờ hay thay bằng giờ UTC. Năm DEFAULT độc lập không bảo đảm nhiều lệnh ghi cùng một thời điểm; đồng bộ thời điểm cho transaction nghiệp vụ vẫn theo hợp đồng Service. Tham khảo [SYSDATETIME](https://learn.microsoft.com/en-us/sql/t-sql/functions/sysdatetime-transact-sql).

### 4.5. Bảo toàn database và lỗi khi dựng schema

Script sử dụng schema `dbo`, không tự CREATE DATABASE hoặc USE một tên cố định. Người chạy phải chọn đúng database dự án trống; script chỉ chặn bốn database hệ thống và các đối tượng trùng tên dự án, không thể tự nhận biết mọi database người dùng bị chọn nhầm.

Nếu tồn tại một trong chín đối tượng dự án trong `dbo`, script dừng, không DROP, ALTER hoặc bỏ qua từng bảng để tạo cảm giác thành công. Đây là script cài mới, không phải migration cập nhật database đang dùng.

Chín CREATE TABLE nằm trong một transaction với TRY/CATCH, `SET XACT_ABORT ON`, rollback khi bắt được lỗi và THROW lại lỗi gốc. Có kiểm tra transaction đang mở trước khi dựng bảng; nhánh từ chối dùng RAISERROR rồi RETURN để tránh chủ động rollback transaction của caller. Không dùng GO giữa TRY/CATCH. Đây là cơ chế triển khai, không phải transaction thu/nộp COD.

TRY/CATCH và XACT_ABORT không bắt/xử lý mọi loại lỗi, đặc biệt lỗi cú pháp biên dịch cùng cấp. Không coi việc có transaction là bằng chứng script đã chạy hoặc khôi phục thành công trên SQL Server local. Tham khảo [XACT_ABORT](https://learn.microsoft.com/en-us/sql/t-sql/statements/set-xact-abort-transact-sql) và [TRY/CATCH](https://learn.microsoft.com/en-us/sql/t-sql/language-elements/try-catch-transact-sql).

Các SET option đầu file chuẩn bị nhất quán cho computed column và việc tạo index tại B03; không tự tạo index. Sau này các kết nối ghi vào bảng có indexed computed column cũng cần cấu hình phù hợp; SET ở script này không tự cấu hình mọi JDBC connection tương lai. Cú pháp THROW yêu cầu SQL Server 2012 trở lên; phiên bản thực tế của nhóm chưa được xác nhận.

## 5. Kết quả kiểm tra đã thực hiện

Đây là **kiểm tra tĩnh file**, không kết nối Database Engine:

- Đúng tên/thứ tự 9 CREATE TABLE và đủ 71 cột, bao gồm một computed column; không có bảng/cột ngoài baseline.
- Đối chiếu tên/thứ tự cột, kiểu/độ dài/precision/scale và NULL với từ điển; computed được đối chiếu riêng theo ghi chú N*.
- Đúng 9 IDENTITY và 11 DEFAULT; đúng vị trí DEFAULT, không thêm giá trị ngầm ngoài thiết kế.
- Không có câu lệnh thực thi PK/FK/CHECK/UNIQUE/CREATE INDEX, seed DML, trigger/view/procedure hoặc thay đổi database.
- Kiểm tra dấu ngoặc/chuỗi, cấu trúc transaction, tên constraint DEFAULT và không có GO chia batch.
- So sánh hash các file trước/sau: chỉ sửa `sql/README.md`, thêm hai file đã liệt kê; source Java/Swing, `pom.xml`, thiết kế đã chốt và nội dung `.git` giữ nguyên.

Chưa kiểm tra bằng parser/Database Engine SQL Server. Chưa xác minh thực tế kiểu/nullability/determinism/indexability của tracking_code, tạo bảng dưới quyền tài khoản local, rollback, chạy lại hay các ràng buộc B03.

## 6. Chạy và kiểm tra B02 trên máy local

**Phần này là hướng dẫn chưa thực hiện, không phải biên bản test đạt.** Không cần cài lại hoặc sửa Java/Swing.

1. Kết nối SQL Server bằng SSMS. Chuẩn bị một database dự án mới, trống; tài khoản chạy cần quyền tạo bảng và thao tác trong schema `dbo`.
2. Mở cửa sổ query mới, chọn database đó ở danh sách database. Kiểm tra thông tin dưới đây; không suy ra tên instance/database từ ví dụ JDBC.

```sql
SELECT DB_NAME() AS selected_database,
       @@VERSION AS sql_server_version,
       SYSDATETIMEOFFSET() AS server_time_with_offset;
```

3. Mở [01_schema.sql](../../sql/01_schema.sql) và Execute **toàn bộ file một lần** trong database vừa chọn. Nếu lỗi, giữ nguyên thông báo và kiểm tra nguyên nhân; không xóa dữ liệu/bỏ bảo vệ để ép chạy lại.
4. Nếu script thành công, dùng truy vấn chỉ đọc sau để đếm bảng/cột. Kỳ vọng: 9 dòng bảng theo bảng ở mục 3 và dòng TỔNG = 71. Kiểm tra thêm database không có bảng nghiệp vụ ngoài 9 bảng đã chốt.

```sql
SELECT COALESCE(t.name, N'TOTAL') AS table_name,
       COUNT(c.column_id) AS column_count
FROM sys.tables AS t
JOIN sys.columns AS c ON c.object_id = t.object_id
WHERE t.schema_id = SCHEMA_ID(N'dbo')
  AND t.name IN
      (N'admins', N'customers', N'vehicles', N'service_types', N'shippers',
       N'shipments', N'assignments', N'tracking_logs', N'payments')
GROUP BY ROLLUP(t.name);
```

5. Xem metadata computed column; đối chiếu kiểu/độ dài và định nghĩa với mục 4.2. `is_nullable` cần ghi nhận đúng giá trị Engine trả, không gán kết quả giả từ N*.

```sql
SELECT c.name,
       TYPE_NAME(c.system_type_id) AS data_type,
       c.max_length,
       c.is_nullable,
       c.is_computed,
       cc.is_persisted,
       cc.definition,
       COLUMNPROPERTY(c.object_id, c.name, 'IsDeterministic') AS is_deterministic,
       COLUMNPROPERTY(c.object_id, c.name, 'IsPrecise') AS is_precise
FROM sys.columns AS c
JOIN sys.computed_columns AS cc
  ON cc.object_id = c.object_id AND cc.column_id = c.column_id
WHERE c.object_id = OBJECT_ID(N'dbo.shipments')
  AND c.name = N'tracking_code';
```

Kỳ vọng về thiết kế: VARCHAR(20), computed = 1, persisted = 0; biểu thức chỉ dựa trên shipment_id. Việc đọc metadata không tạo UNIQUE hoặc chứng minh B03 đã đạt. Không chèn dữ liệu nghiệp vụ chỉ để kiểm tra B02 trước khi có ràng buộc.

Ghi lại phiên bản SQL Server, database thử, Messages, kết quả hai truy vấn và lỗi nếu có trước khi nghiệm thu B02. Môi trường hiện tại không có SQL Server Engine/sqlcmd/Docker/Podman và chưa có cấu hình kết nối tới máy nhóm, nên các bước trên chưa được thực hiện.

## 7. Bàn giao sang B03 khi có yêu cầu riêng

Không có SQL triển khai hay bộ test dữ liệu sai B03 kèm lần này. B03 cần giữ đủ thiết kế đã chốt:

- PK cho 9 bảng; FK theo 11 quan hệ trong từ điển, bao gồm FK ghép COD và khóa UNIQUE `(assignment_id, shipment_id)` làm đích tham chiếu; UPDATE/DELETE NO ACTION.
- UNIQUE theo baseline, đặc biệt tracking_code computed và `(shipment_id, transaction_type)`; không UNIQUE phone/reference_code.
- Hai filtered unique index: một assignment ACTIVE/đơn, một shipper hiện tại/xe không NULL; cùng các index phụ đã duyệt.
- CHECK miền mã, giá trị dương/không âm, bộ status–ended_at–end_reason và điều kiện assignment/reference theo loại payment, xử lý NULL/UNKNOWN đúng thiết kế.

Ngay cả sau B03, chuyển trạng thái hợp lệ, tải/suất tổng hợp, tính phí Strategy, COD chỉ sau giao thành công, cùng assignment, thu trước nộp và batch cùng shipper vẫn theo Service/transaction; không đẩy thành trigger hoặc thêm bảng/cột ngoài đặc tả.
