# B06 — Package và enum mã nghiệp vụ

Ngày thực hiện: **13/11/2026**. Phạm vi: B06, Implementation Plan v1.0 / Project Description v1.3.

**Kết quả:** Đã triển khai chín enum dùng chung, kiểm tra đủ 33 mã và đối chiếu 12 miền mã trong CHECK SQL. Maven Verify **BUILD SUCCESS** với Java 21.0.12. Kiểm tra lại B05 qua JDBC đạt PASS, đọc đủ 5 khách hàng thật. Chờ chủ dự án nghiệm thu B06; chưa triển khai Giai đoạn 3.

## 1. Khảo sát local trước khi sửa

- Thư mục: `E:\Projects\Courier-Management-System`, working tree trực tiếp; không dùng ZIP hoặc tự fetch/pull.
- Nhánh: **`feature/b06-common-enums`**, HEAD lúc bắt đầu: **`b945db6`** (`Update Planning_v1`). Working tree sạch; không có thay đổi tracked/untracked lúc bắt đầu.
- Có 8 file Java chính: Main, 4 class Swing, ConnectionFactory, Customer model, CustomerDAO; có một chương trình test B05 CustomerJdbcSmoke.
- Tìm toàn bộ source Java trước khi triển khai: **chưa có định nghĩa enum**. Các package config, dao, factory, model, service, strategy, ui, util đã có; không cần di chuyển class hoặc tạo class rỗng.
- Đã đối chiếu Planning_v1, CLASS_OWNERSHIP, decisions, data-dictionary, api-contracts, relational-model và schema B02+B03. Các mã yêu cầu phù hợp với CHECK hiện tại, không có mâu thuẫn cần sửa DDL.
- Trong decisions.md cũ, VehicleType/VehicleStatus/ShipperWorkStatus còn nhãn “đề xuất”. Chủ dự án đã phê duyệt rõ cả ba tập mã trong yêu cầu B06 ngày 13/11/2026; báo cáo này ghi nhận xác nhận mới để triển khai, không mở lại quyết định hoặc thay tập mã.
- Giữ nguyên các class B05 và Customer nội bộ trong CustomerPanel. Việc tích hợp UI với Customer model chung thuộc C03.

## 2. Cấu trúc package

```text
com.courier
├── Main                         (giữ nguyên)
├── config                       (ConnectionFactory, giữ nguyên)
├── dao                          (CustomerDAO, giữ nguyên)
├── model
│   ├── Customer                 (giữ nguyên)
│   └── enums                    (mới tại B06)
│       ├── ShipmentStatus
│       ├── AssignmentStatus
│       ├── AssignmentEndReason
│       ├── TransactionType
│       ├── PaymentMethodCode
│       ├── ServiceCode
│       ├── VehicleType
│       ├── VehicleStatus
│       └── ShipperWorkStatus
├── service                      (giữ thư mục hiện có, chưa thêm class)
├── strategy                     (giữ thư mục hiện có, chưa thêm class)
├── factory                      (giữ thư mục hiện có, chưa thêm class)
├── ui                           (giữ toàn bộ Swing)
└── util                         (giữ thư mục hiện có, chưa thêm class)
```

Package enum duy nhất: **`com.courier.model.enums`**. Không tạo bản sao enum trong UI/DAO/Service hoặc package khác. Các class public giữ nguyên FQN đang hoạt động.

## 3. Chín enum và đối chiếu SQL

Tất cả file enum nằm tại `src/main/java/com/courier/model/enums/`.

| Enum / file Java | Tập mã chính xác | Cột và CHECK đối chiếu |
|---|---|---|
| ShipmentStatus.java | CHO_PHAN_CONG, DA_PHAN_CONG, DA_LAY_HANG, DANG_GIAO, DA_GIAO, GIAO_THAT_BAI, CHO_HOAN_HANG, DA_HOAN_HANG, DA_HUY | shipments.status → CK_shipments_status; tracking_logs.old_status/new_status → CK_tracking_logs_old_status/CK_tracking_logs_new_status |
| AssignmentStatus.java | ACTIVE, CLOSED, COMPLETED | assignments.status → CK_assignments_lifecycle |
| AssignmentEndReason.java | UNASSIGNED, CANCELED, DELIVERED, RETURNED | assignments.end_reason → CK_assignments_lifecycle |
| TransactionType.java | SHIPPING_FEE, COD_COLLECTED, COD_REMITTED | payments.transaction_type → CK_payments_transaction_type, CK_payments_assignment |
| PaymentMethodCode.java | CASH, BANK_TRANSFER, E_WALLET | payments.payment_method → CK_payments_method |
| ServiceCode.java | STANDARD, EXPRESS, SAME_DAY | service_types.service_code → CK_service_types_code |
| VehicleType.java | MOTORBIKE, VAN, TRUCK | vehicles.vehicle_type → CK_vehicles_type |
| VehicleStatus.java | ACTIVE, MAINTENANCE, INACTIVE | vehicles.status → CK_vehicles_status |
| ShipperWorkStatus.java | ACTIVE, ON_LEAVE | shippers.work_status → CK_shippers_work_status |

Có **33 hằng số** trên chín loại enum. Tổng **12 miền mã** được so sánh tự động vì ShipmentStatus xuất hiện ở ba cột, TransactionType xuất hiện trong hai CHECK, và CHECK lifecycle chứa hai miền status/end_reason.

CHECK lifecycle vẫn bảo vệ tổ hợp trạng thái/lý do/thời điểm; enum chỉ định nghĩa tập mã. Không đưa ma trận chuyển trạng thái, phân công, tính phí hoặc điều kiện COD vào enum ở B06. NULL hợp lệ của old_status/end_reason vẫn thuộc ánh xạ cột và quy tắc nghiệp vụ, không tạo hằng NULL hoặc UNKNOWN.

## 4. Quy ước sử dụng

```java
String databaseCode = ShipmentStatus.DA_GIAO.name();
ShipmentStatus status = ShipmentStatus.valueOf(databaseCode);
```

- Dùng `name()` để biểu diễn mã VARCHAR; không lưu ordinal.
- `valueOf()` yêu cầu mã đúng chính tả/case; mã không hợp lệ ném IllegalArgumentException. Không tự ánh xạ mã lạ sang một trạng thái mặc định, không tự trim/chuyển case trong enum.
- Không override toString hoặc thêm nhãn tiếng Việt. UI sẽ xử lý nhãn ở giai đoạn phù hợp; không dùng nhãn làm mã lưu DB.
- Mã đúng là **CANCELED**, không phải CANCELLED.
- PaymentMethodCode là enum mã lưu DB. Interface PaymentMethod và các implementation thanh toán chưa tạo trong B06.

## 5. Bài kiểm tra và kết quả

File mới: `src/test/java/com/courier/model/enums/CommonEnumsSmoke.java`.

Bài kiểm tra không dùng framework/dependency mới, không kết nối SQL Server. Nó đọc `sql/01_schema.sql` để đối chiếu các miền mã theo tên constraint/cột:

1. Kiểm tra số lượng và toàn bộ tên hằng số của từng enum so với danh sách được duyệt, kể cả thứ tự khai báo.
2. Gọi values(), name(), valueOf() cho toàn bộ 33 mã, kiểm tra round-trip chính xác.
3. Kiểm tra mã INVALID_CODE bị từ chối cho cả chín loại; CANCELLED bị từ chối riêng ở AssignmentEndReason.
4. Kiểm tra toString giữ mã gốc và không bị override.
5. Đọc biểu thức IN hoặc phép so sánh bằng trong CHECK hiện hành, chỉ lấy mã của cột cần kiểm tra; so tập mã enum với đủ 12 miền SQL, không nhầm status với end_reason trong lifecycle.
6. Quét source Java dưới src, kiểm tra đúng chín định nghĩa enum và đúng package; mỗi tên chỉ khai báo một lần, không có enum ngoài danh sách.

Kết quả chạy thực tế:

```text
PASS ShipmentStatus: 9 codes
PASS AssignmentStatus: 3 codes
PASS AssignmentEndReason: 4 codes
PASS TransactionType: 3 codes
PASS PaymentMethodCode: 3 codes
PASS ServiceCode: 3 codes
PASS VehicleType: 3 codes
PASS VehicleStatus: 3 codes
PASS ShipperWorkStatus: 2 codes
B06 PASS: 9 unique enums, 33 exact codes, 12 SQL domains; values/name/valueOf and invalid codes checked.
```

Maven Verify: **BUILD SUCCESS**, Java **21.0.12**, compiler release **21**, biên dịch 17 source chính và 2 source test. Giữ nguyên pom.xml và dependency JDBC hiện có.

**Kiểm tra hồi quy B05:** chạy nguyên chương trình CustomerJdbcSmoke qua Windows Authentication, `localhost:1434`, database **CourierManagement_B04_Test_20261112_01**. Kết quả đọc được Nguyễn Văn An, Trần Thị Bích, Lê Minh Đức, Phạm Ngọc Hà, Đặng Thu Thảo; hai email NULL, một inactive, timestamp đúng. Kết thúc:

```text
B05 PASS: five real rows; Unicode/NULL/inactive/timestamps correct; connection closed; DAO error propagated.
```

Không thay đổi ConnectionFactory, Customer model, CustomerDAO hoặc smoke B05. Phép thử JDBC chỉ đọc; không sửa dữ liệu SQL Server, cấu trúc DB hoặc seed.

## 6. Chạy lại

Từ thư mục project, dùng JDK 21:

```powershell
mvn verify
java -cp 'target/classes;target/test-classes' com.courier.model.enums.CommonEnumsSmoke
```

Nếu Maven chưa có trong PATH, dùng Maven bundled trong IntelliJ (Maven → Lifecycle → verify). Trong lần kiểm chứng local, dùng `mvn.cmd` của IntelliJ Community 2025.2.6.3 với JAVA_HOME trỏ `C:\Program Files\Java\jdk-21.0.12`.

Trong IntelliJ, mở CommonEnumsSmoke và chạy main; working directory đặt `E:\Projects\Courier-Management-System`. Hoặc truyền thư mục project làm argument nếu chạy từ nơi khác.

CommonEnumsSmoke và CustomerJdbcSmoke là chương trình main chạy riêng; **Maven Verify biên dịch chúng nhưng không tự chạy chúng**. Kết quả PASS nêu trên đến từ các lần chạy riêng sau build. Hướng dẫn cấu hình/DLL để chạy lại B05 nằm tại [B05_JDBC_NOTES.md](B05_JDBC_NOTES.md).

## 7. File thay đổi và giới hạn nghiệm thu

Chỉ tạo **11 file mới**: chín enum ở mục 3, CommonEnumsSmoke và báo cáo này. Không sửa file tracked có sẵn, không di chuyển package/class. Không tạo class nghiệp vụ rỗng, Service/DAO/Factory/Strategy mới hoặc Vehicle subclass.

Đối chiếu SQL là kiểm tra tĩnh trên file schema local, không phải chạy lại bộ test constraint B03. Bộ đọc miền mã chỉ phục vụ cú pháp CHECK hiện tại của project; không phải parser T-SQL tổng quát. Các quy tắc liên bảng và chuyển trạng thái vẫn dành cho Service ở giai đoạn sau.

Chưa kiểm chứng trên máy thành viên khác. B06 chỉ chốt package và enum; không xác nhận toàn bộ điều kiện tích hợp Giai đoạn 2 trên máy người thứ hai đã hoàn tất. Chờ nghiệm thu trước khi nhận nhiệm vụ Giai đoạn 3.

Không commit, push, merge hoặc đổi nhánh Git; không sửa DDL/dữ liệu mẫu, Main hoặc CustomerPanel/Swing.
