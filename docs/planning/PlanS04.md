# PlanS04 — TẠO VẬN ĐƠN VÀ TRACKING LOG TRONG MỘT TRANSACTION

> **Bản hiệu chỉnh v1.1 — 18/11/2026.** Đã đối chiếu báo cáo review Codex với D06 hiện hành. **Tài liệu có thể dùng để TV3–TV4 chốt thiết kế; chưa được khởi công khi S03 chưa merge hoặc helper TV4 chưa thống nhất.**

**Dự án:** Courier Management System v1.3  
**Kế hoạch gốc:** Implementation Plan v1.0 — Giai đoạn 4, mã việc **S04**  
**Người phụ trách chính:** **TV3 — Shipment/Pricing**  
**Phối hợp bắt buộc:** **TV4 — Tracking**; TV1 hỗ trợ tích hợp giao diện/PR nếu cần  
**Công nghệ:** Java 21, Swing, Maven, JDBC, Microsoft SQL Server (T-SQL)  
**Nhánh dự kiến:** `feature/s04-shipment-transaction` 
**Tình trạng:** **REVIEWED / ĐỦ ĐỂ CHỐT API — CHƯA READY THI CÔNG** cho đến khi S03 đã ở `origin/develop`, TV3–TV4 thống nhất helper và S04 có nhánh riêng an toàn.  
**Nguồn:** `Planning_v1.md` (S01–S05); đặc tả v1.3 (mục 5.6); `docs/design/api-contracts.md` (D06); `docs/design/data-dictionary.md` (D04); `sql/01_schema.sql`.

> **Thông điệp quan trọng dành cho TV3:** S04 không phải viết lại form, DAO hay Strategy. S04 là bước **kết nối các phần đã có thành thao tác tạo vận đơn an toàn**, trong đó `shipments` và `tracking_logs` phải được lưu **cùng một JDBC transaction**. Chỉ báo tạo thành công **sau khi commit thành công**.

---

## I. Mục tiêu và định nghĩa hoàn thành

### 1. Mục tiêu nghiệp vụ

Sau S04, Admin có thể thực hiện trọn vẹn luồng:

1. Đăng nhập, mở menu **Vận đơn**.
2. Nhấn **Tạo vận đơn**, chọn khách hàng đang hoạt động.
3. Nhập người nhận, địa chỉ, mô tả, trọng lượng, dịch vụ, COD và ghi chú.
4. Xem **phí dự kiến** do Strategy S02 tính.
5. Nhấn **Lưu**.
6. Form gửi **mức phí preview kỳ vọng** (`expectedPreviewFee`), chỉ để đối chiếu chứ **không có quyền quyết định phí chốt**.
7. `ShipmentService` mở transaction, kiểm tra Admin, khóa/đọc customer rồi service type và **tính lại phí** bằng Strategy S02. Nếu phí thay đổi: **không INSERT**, đóng transaction, trả `PRICE_CHANGED` kèm báo giá mới để Admin xác nhận ngoài transaction.
8. Chỉ khi phí khớp và dữ liệu hợp lệ, hệ thống INSERT **một** shipment `CHO_PHAN_CONG` và **một** tracking log đầu tiên.
9. Hai bản ghi được **commit cùng nhau**; chỉ sau commit xác nhận mới báo đã lưu. Refresh thất bại không biến kết quả ghi thành thất bại.

Nếu phát sinh lỗi sau khi đã chèn vận đơn nhưng trước khi tạo tracking log, **toàn bộ transaction rollback**: không tồn tại vận đơn mồ côi và không báo thành công.

### 2. Đầu ra bắt buộc

- API tạo vận đơn **public** tại `ShipmentService` có `expectedPreviewFee` để `ShipmentPanel` gọi; có nhánh lỗi `PRICE_CHANGED` và phân loại rõ kết quả commit.
- Một đường tạo vận đơn thực sự qua **UI → Service → DAO → SQL Server**.
- Một API/helper ghi **initial tracking log** do TV4 phụ trách hoặc đã phối hợp thống nhất.
- Dữ liệu hợp lệ được lưu và đọc lại từ SQL Server.
- Transaction, rollback, điều kiện nghiệp vụ và các smoke test **PASS trên database test riêng**.
- Không thay đổi schema 9 bảng/71 cột, không làm mất dữ liệu seed.

### 3. Phân biệt mục tiêu S04 với việc khác

| Công việc | Thuộc S04? | Ghi chú |
|---|---|---|
| Tạo vận đơn + log đầu tiên trong một transaction | **Có — bắt buộc** | Trọng tâm S04 |
| Tính lại phí khi Lưu bằng Strategy S02 | **Có — bắt buộc** | Dùng lại công thức S02 |
| Bật nút **Lưu** và tải lại bảng sau commit | **Có — bắt buộc** | Kết nối UI S03 |
| Ghi tracking log đầu tiên qua API do TV4 sở hữu | **Có — bắt buộc** | Chỉ phạm vi khởi tạo |
| Phân công shipper/xe | **Không** | Giai đoạn 5 — T01/T02 |
| Chuyển trạng thái giao hàng, giao thất bại, hoàn hàng | **Không** | Giai đoạn 5 — T03–T05 |
| Thu phí/COD, đối soát | **Không** | Giai đoạn 6 |
| Bốn tab chi tiết vận đơn hoàn chỉnh | **Không** | S05 |
| Hoàn chỉnh **sửa/hủy** vận đơn | **Không phải tiêu chí lõi S04** | Đây là phần S03 còn tồn; xem mục XII |

**Không được đánh dấu toàn bộ S03 là xong nghiệp vụ ghi/sửa/hủy chỉ vì S04 đã làm được nút Lưu.**

---

## II. Hiện trạng và điều kiện bắt đầu

### 1. Các phần được báo cáo đã có

| Mốc | Thành phần | Có thể tái sử dụng |
|---|---|---|
| **S01** | `Shipment`, `ServiceType`, `ShipmentDAO`, `ServiceTypeDAO`, `ShipmentService` | Model/JDBC, `ShipmentDAO.insert(Connection, ...)` và truy vấn đọc |
| **S02** | `ShippingFeeStrategy`, ba Strategy, Factory, `ShipmentService.quoteFee(...)` | Tính phí `BigDecimal` từ `service_types` |
| **S03** | `ShipmentPanel`, tìm/lọc/form, tích hợp `MainFrame`, `SwingWorker` | Form tạo, phí dự kiến, danh sách và thông báo |

Theo các báo cáo trước, `ShipmentPanel` đã đọc 40 vận đơn demo, Express 2 kg = 45.000đ; nút Lưu chưa được kích hoạt. **Đây là thông tin bàn giao; TV3 phải kiểm tra lại source hiện tại trước khi chỉnh sửa.**

### 2. Điều kiện Git

- Chỉ bắt đầu trên nhánh S04 được tạo từ **`develop` có S03 đã merge**. Theo báo cáo Codex tại thời điểm review: `feature/s03-shipment-panel` ở `56a860c`, còn `origin/develop` ở `ab38729` (mới có S02); **không coi S03 đã merge chỉ vì source có tại worktree**. Các commit này là ảnh chụp thời điểm review, phải `git fetch`/kiểm tra lại trước triển khai.
- Nếu PR S03 chưa merge, hoặc Git còn thay đổi chưa commit gây xung đột, **dừng để đồng bộ**, không tự `reset`, `stash`, `clean` hay ép `switch`.
- Không tạo thêm worktree nếu không có yêu cầu.
- Giữ nguyên `src/main/java/com/courier/service/ServiceSupport.java` đang **untracked**; không chỉnh sửa, stage hay vô tình đưa vào build/commit.
- Bảo đảm code S04 không phụ thuộc vào file untracked đó.

### 3. Tài liệu cần đọc trước khi viết code

1. `docs/planning/Planning_v1.md` — S04 và điều kiện qua Giai đoạn 4.
2. Đặc tả v1.3 — mục **5.6.2 Tạo đơn**, **5.6.3 Sửa/hủy**.
3. `docs/design/api-contracts.md` — mục **4.1 Tạo vận đơn**; phân quyền TV3/TV4.
4. `docs/design/data-dictionary.md` — hai bảng `shipments`, `tracking_logs`.
5. `sql/01_schema.sql` và **các ràng buộc B03 đã áp dụng**.
6. Source thực tế mới nhất của `ShipmentService`, `ShipmentDAO`, `ServiceTypeDAO`, `CustomerDAO`, Strategy, `ShipmentPanel`, `AdminSession`, `ConnectionFactory`. Đối chiếu **bản D06 mới nhất trong repo** có `expectedPreviewFee`, `PRICE_CHANGED`, `OUTCOME_UNKNOWN` và giao thức khóa — không dùng bản D06 cũ chỉ nêu `create(Shipment, adminId)`.
7. Kiểm tra repo đã có `TrackingService`, `TrackingLogDAO` hoặc phần nào của TV4 chưa; **không tạo class trùng**.

---

## III. Phân công TV3–TV4 và hợp đồng API **phải chốt trước khi code**

| Thành viên | Trách nhiệm S04 | Không làm thay |
|---|---|---|
| **TV3 (chủ trì)** | `ShipmentService.create(...)`, command nhập, kiểm tra nghiệp vụ, transaction, tính phí, gọi helper Tracking, kích hoạt Lưu trong `ShipmentPanel`, test Service/UI | Không tự viết INSERT tracking thứ hai; không triển khai T03 |
| **TV4 (phối hợp bắt buộc)** | Chốt/cung cấp `TrackingService.appendInitialLog(...)` và đường INSERT trong `TrackingLogDAO`; test log ban đầu | Không tự mở connection/commit/rollback trong helper |
| **TV1** | Hỗ trợ tích hợp GUI/PR, xác nhận build sạch | Không tạo Service/DAO cùng chức năng |
| **TV2** | Chỉ nhận dữ liệu Shipment về sau để triển khai Dispatch | Chưa thêm assignment trong S04 |

**Chốt D06:** `TrackingService` là **nguồn ghi tracking log duy nhất**. Trong S04 chỉ bổ sung nhánh **initial log**; không cần triển khai toàn bộ chuyển trạng thái T03–T05.

### 1. API TV3 nên cung cấp

Chữ ký **đề xuất theo D06 hiện hành**, chưa phải khai báo đang tồn tại:

```java
Shipment create(ShipmentCreateCommand command,
                BigDecimal expectedPreviewFee,
                AdminSession session)
        throws SQLException, ShipmentException;
```

- `ShipmentCreateCommand` là **đối tượng dữ liệu nhập tối thiểu**: `senderCustomerId`, `recipientName`, `recipientPhone`, `pickupAddress`, `deliveryAddress`, `goodsDescription`, `weightKg`, `serviceTypeId`, `codAmount`, `notes`. Chưa có trong source ở thời điểm review; TV3 có thể tạo một class/record nhỏ theo conventions, **không tạo DTO framework**.
- `expectedPreviewFee`: số tiền **Admin vừa được báo qua** `quoteFee`, không phải số tiền UI được phép tự quyết định. Yêu cầu không null, đúng định dạng VND `DECIMAL(12,0)`; từ chối preview thiếu, hết hiệu lực so với cân nặng/dịch vụ hiện đang nhập.
- `ShipmentException` hiện là **checked exception (`extends Exception`)** trong `ShipmentService`: phải đưa vào nhánh rollback nếu phát sinh sau khi transaction mở.
- Kết quả thành công có thể là `Shipment` hiện có (đã gồm ID/tracking code), không buộc tạo `ShipmentDetail` khi S05 chưa làm. Mã lỗi `PRICE_CHANGED` phải truyền được cho UI theo cách xử lý lỗi đang dùng; **không áp đặt `Result<T>`/framework mới**.

**Quy trình giá đổi:** `create(...)` tự tính phí trong transaction. Nếu khác `expectedPreviewFee`, trả `PRICE_CHANGED` **kèm giá mới và các thông tin cần cập nhật preview** sau khi transaction kết thúc, không chèn shipment/log. UI hiển thị giá mới và yêu cầu Admin xác nhận; **lệnh tạo mới** phải gửi lại `expectedPreviewFee` bằng giá Admin vừa xác nhận. Không giữ khóa/Connection khi hộp thoại xác nhận mở. Nếu giá đổi tiếp, lại trả `PRICE_CHANGED`; không âm thầm bỏ qua lần đối chiếu.

### 2. API TV4 cần cung cấp

```java
// API/helper nội bộ, không phải public UI:
void appendInitialLog(Connection connection,
                      int shipmentId,
                      int adminId,
                      String note) throws SQLException;
```

- `old_status = NULL` (SQL NULL), `new_status = 'CHO_PHAN_CONG'`, `shipment_id` là ID vừa được `ShipmentDAO.insert` trả; `admin_id` lấy từ `AdminSession`.
- `changed_at` do DEFAULT của SQL Server; không truyền ngày tùy ý.
- Dùng **đúng `connection` đã được TV3 tạo**, không tự kết nối, commit, rollback, đóng Connection của caller hoặc nuốt lỗi.
- Thống nhất quyền gọi và visibility giữa package `service` và DAO theo source thật; không làm API public cho GUI để ghi log tùy ý.
- `TrackingLogDAO.insert` do TV4 sở hữu; nếu chưa có thì TV4 tạo bản tối thiểu. Không triển khai trước toàn bộ lịch sử/status transitions T03.

### 3. Những gì **đã có** và **chưa có** theo báo cáo Codex

| Thành phần | Tình trạng tại thời điểm review | Hành động |
|---|---|---|
| `ShipmentDAO.insert(Connection, ...)` | **Đã có**, trả `Shipment` có ID/mã `VD...` đọc trong cùng Connection | **Tái sử dụng**, không viết lại theo pseudocode `int id = insert(...)` |
| `CustomerDAO.lockById(Connection,id)` | **Đã có** theo review | TV3 kiểm tra signature, dùng trong transaction |
| `ServiceTypeDAO.findById` | Đã có, nhưng **chưa khóa giá** | TV3 bổ sung `lockRateById(Connection,id)` hoặc tương đương |
| `ShipmentService.quoteFee(...)` | Đã có từ S02 | Tái dùng Strategy, **không dùng API preview mở Connection riêng bên trong transaction tạo** |
| `ShipmentPanel` | Đã có từ S03, nút Lưu còn khóa | Bổ sung command và các nhánh xử lý Save |
| `TrackingService`/`TrackingLogDAO` | **Chưa có** | TV4 phụ trách triển khai helper tối thiểu |
| `ShipmentCreateCommand` | **Chưa có** | TV3 tạo dạng nhỏ nếu thực sự cần |

**Đầu ra S04.0:** TV3 và TV4 ghi nhận chữ ký helper, ownership và đường dùng Connection; chỉ bắt đầu triển khai khi S03 đã ở `origin/develop`.

---

## IV. Dữ liệu và bất biến bắt buộc

### 1. Bảng `dbo.shipments` — 15 cột

| Nhóm | Cột | Quy tắc |
|---|---|---|
| ID/mã | `shipment_id`, `tracking_code` | ID `IDENTITY`; mã `VD` + ID do SQL Server computed; **không INSERT/UPDATE mã** |
| Người gửi | `sender_customer_id` | FK đến `customers`; chỉ chọn khách **active** |
| Người nhận | `recipient_name`, `recipient_phone` | Bắt buộc, trim/validate |
| Địa chỉ | `pickup_address`, `delivery_address` | Bắt buộc, lưu địa chỉ của đơn tại thời điểm lập |
| Hàng hóa | `goods_description`, `weight_kg` | Mô tả bắt buộc; `weight_kg` `DECIMAL(8,2)`, dương, trong giới hạn dịch vụ |
| Dịch vụ | `service_type_id`, `shipping_fee` | Dịch vụ active; **phí được tính lại tại Service**, lưu `DECIMAL(12,0)` |
| COD | `cod_amount` | `DECIMAL(12,0)` và `>= 0` |
| Trạng thái | `status` | Luôn khởi tạo `CHO_PHAN_CONG` |
| Ghi chú | `notes` | Nullable, `NVARCHAR(500)` |
| Thời gian | `created_at` | `DEFAULT SYSDATETIME()`, không lấy từ form |

### 2. Bảng `dbo.tracking_logs` — 7 cột

| Cột | Giá trị lúc tạo đơn |
|---|---|
| `tracking_id` | `IDENTITY` do SQL Server tạo |
| `shipment_id` | ID của bản ghi shipment mới |
| `old_status` | **SQL NULL** |
| `new_status` | **`CHO_PHAN_CONG`** |
| `note` | Có thể `N'Tạo vận đơn'` hoặc `NULL` nếu nhóm thống nhất |
| `changed_at` | `DEFAULT SYSDATETIME()` |
| `admin_id` | ID Admin hợp lệ đang thực hiện thao tác |

Hai bản ghi đều phải cùng `Connection`. **Không tạo `assignments` hoặc `payments` khi chỉ lập vận đơn.**

### 3. Những bất biến phải luôn đúng

1. Nếu tạo đơn thành công: `shipments.status = 'CHO_PHAN_CONG'` và tồn tại log đầu tiên của chính đơn đó.
2. Log đầu tiên có `old_status IS NULL` và `new_status = 'CHO_PHAN_CONG'`.
3. Không có shipment mới nào còn lại sau khi lỗi tạo tracking log.
4. Mã `tracking_code` do database tính từ ID, không nhận từ UI, không dùng `COUNT(*) + 1`.
5. `shipping_fee` được tính trong transaction bằng Strategy S02 trên bản giá đã khóa; giá preview chỉ để đối chiếu. Nếu khác `expectedPreviewFee` thì không có INSERT hoặc commit dữ liệu.
6. `cod_amount` không âm; trọng lượng dương và không vượt giới hạn dịch vụ.
7. Khách gửi và dịch vụ phải đang active **tại thời điểm lưu**, không chỉ khi mở form; kiểm tra trên các dòng khóa trong transaction theo thứ tự **customers → service_types**.
8. Chỉ Admin có phiên xác thực hợp lệ được thao tác; không tin vào ID Admin do UI tự nhập.
9. Dòng mới phải đọc lại được bằng DAO sau commit; nếu refresh lỗi sau commit phải báo **đã lưu nhưng chưa tải lại được**. Nếu mất xác nhận commit, phải trả `OUTCOME_UNKNOWN` và không tự ghi lại.
10. Phí của **vận đơn cũ** không đổi khi bảng giá dịch vụ được cập nhật.

---

## V. Quy trình transaction và các tình huống kết quả

### 1. Luồng chuẩn theo D06 (được ưu tiên hơn pseudocode cũ)

```mermaid
sequenceDiagram
    actor Admin
    participant UI as ShipmentPanel (TV3)
    participant SS as ShipmentService (TV3)
    participant SD as ShipmentDAO (TV3)
    participant TS as TrackingService (TV4)
    participant DB as SQL Server

    Admin->>UI: Xem quote / nhấn Lưu
    UI->>SS: create(command, expectedPreviewFee, session)
    SS->>DB: open Connection; autoCommit=false
    SS->>DB: Kiểm tra Admin (không dùng làm mutex)
    SS->>DB: lock customer theo ID, kiểm active
    SS->>DB: lock service_type / giá, kiểm active
    SS->>SS: Validate, tính phí bằng Strategy S02
    alt Giá hiện tại khác expectedPreviewFee
        SS->>DB: rollback / kết thúc transaction, thả khóa
        SS-->>UI: PRICE_CHANGED + FeeQuote mới; không ghi DB
        UI-->>Admin: Hiện giá mới; xin xác nhận
        Admin->>UI: Đồng ý lưu theo giá mới
        UI->>SS: Lệnh create MỚI (quote đã xác nhận)
    else Phí khớp, dữ liệu hợp lệ
        SS->>SD: insert(conn, dữ liệu đã chốt)
        SD->>DB: INSERT shipments
        DB-->>SD: Shipment có ID và computed code
        SS->>TS: appendInitialLog(conn, id, adminId, note)
        TS->>DB: INSERT tracking_logs
        alt Trước COMMIT có lỗi
            SS->>DB: rollback
            SS-->>UI: Lỗi / rollback đã xác nhận
        else Hai INSERT hoàn tất
            SS->>DB: COMMIT
            alt COMMIT có xác nhận
                SS-->>UI: Shipment đã lưu
                UI->>DB: Refresh danh sách sau commit
                UI-->>Admin: Đã lưu (refresh có thể báo lỗi riêng)
            else Không xác định được kết quả COMMIT
                SS-->>UI: OUTCOME_UNKNOWN
                UI-->>Admin: Kiểm tra lại dữ liệu, không bấm Lưu lần nữa
            end
        end
    end
```

**Quan trọng:** Không mở Connection hoặc giữ lock khi Admin đang đọc hộp thoại xác nhận giá mới.

### 2. Trình tự ở `ShipmentService.create(...)`

1. **Trước transaction:** kiểm tra input thuần Java (rỗng, giới hạn chiều dài, cân nặng/COD định dạng), `expectedPreviewFee` phải được gửi cùng đúng lựa chọn dịch vụ/trọng lượng đang hiển thị. Không cho phép UI tự sửa phí.
2. Mở **một JDBC Connection**, `setAutoCommit(false)`; xác nhận session/Admin hợp lệ theo convention hiện có. Admin không dùng làm mutex toàn hệ thống.
3. Khóa/đọc **customer trước** bằng `CustomerDAO.lockById(conn, customerId)`; kiểm tra tồn tại và `is_active=1`.
4. Khóa/đọc **service type sau** bằng `ServiceTypeDAO.lockRateById(conn, serviceTypeId)`; kiểm tra tồn tại, `is_active=1`, mã dịch vụ đúng và cấu hình giá hợp lệ. Hợp đồng D06 dùng thứ tự **customers → service_types** (các nhóm khác không tham gia lệnh tạo).
5. Dùng Factory/Strategy S02 **trên dữ liệu `ServiceType` vừa khóa**, kiểm tra `weightKg > 0` và `<= max_weight_kg`, tính `BigDecimal shippingFee` với quy tắc làm tròn hiện có. **Không gọi `quoteFee()` nếu nó mở Connection khác** để quyết định phí chốt.
6. So sánh tiền bằng giá trị số (`BigDecimal.compareTo(...)`), không so chuỗi hoặc scale. Nếu khác `expectedPreviewFee`, phát `PRICE_CHANGED` **kèm báo giá mới**; kết thúc transaction, **không có INSERT**, UI xác nhận ngoài transaction trước một lệnh create mới. Không tự chọn giá cũ hoặc tự commit giá mới.
7. Nếu phí khớp, dùng `ShipmentDAO.insert(conn, ...)` **đã tồn tại**: method hiện trả **`Shipment`**, không tự viết một DAO INSERT khác. Đơn ở `CHO_PHAN_CONG`, phí chốt từ S02, `tracking_code` computed SQL Server.
8. TV3 gọi helper TV4 `appendInitialLog(conn, created.getId(), session.adminId, note)`; `old_status` SQL NULL, `new_status=CHO_PHAN_CONG`. Kiểm tra kết quả DAO/log nếu API có row count; lỗi phải truyền lên.
9. Đọc/kiểm lại Shipment nếu cần **trong cùng Connection**; sau đó gọi `commit()` một lần.
10. Chỉ khi **commit đã được xác nhận** mới trả success, đóng tài nguyên. Refresh/UI xảy ra **sau** commit, ngoài transaction.

**Giao thức khóa:** D06 đề xuất READ COMMITTED với `UPDLOCK`/`HOLDLOCK` trên **dòng cần khóa**, giữ đến cuối transaction. `CustomerDAO.lockById` đã có; `ServiceTypeDAO.lockRateById` cần xây dựng. TV3 phải đối chiếu cú pháp/độ cô lập với code thực tế, không gắn hint vào mọi SELECT. Việc sửa bảng giá bằng công cụ ngoài app song song không tự động tuân thủ mọi quy tắc của ứng dụng; test và hướng dẫn vận hành phải nêu giới hạn đó.

### 3. Pseudocode xử lý lỗi — không copy nguyên xi

```java
// PSEUDOCODE: các tên createCommand, lockRateById, checkedException... chỉ là định hướng.
// Cần dùng API thật tại source; ShipmentDAO.insert hiện trả Shipment.
validatePlainFields(command, expectedPreviewFee);
try (Connection conn = connectionFactory.open()) {
    conn.setAutoCommit(false);
    boolean commitAttempted = false;
    try {
        validateSessionInDb(conn, session);
        Customer customer = customerDAO.lockById(conn, command.senderCustomerId());
        ServiceType rate = serviceTypeDAO.lockRateById(conn, command.serviceTypeId());
        validateActiveAndLimits(customer, rate, command);

        BigDecimal actualFee = strategyFor(rate).calculate(command.weightKg(), rate);
        if (actualFee.compareTo(expectedPreviewFee) != 0) {
            throw priceChangedWithNewQuote(actualFee, rate, command);
        }

        Shipment created = shipmentDAO.insert(conn, validatedInputWithFee(...));
        trackingService.appendInitialLog(
            conn, created.getShipmentId(), session.getAdminId(), "Tạo vận đơn");

        commitAttempted = true;
        conn.commit();
        return created; // đã xác nhận commit
    } catch (SQLException | ShipmentException | RuntimeException error) {
        if (!commitAttempted) {
            rollbackPreservingOriginalError(conn, error);
            // PRICE_CHANGED chỉ trả cho UI sau khi transaction đã kết thúc
        } else {
            // Nếu commit thất bại và DB không xác nhận rollback:
            // phân loại OUTCOME_UNKNOWN, tuyệt đối không retry ghi mù.
        }
        throw error; // hoặc ánh xạ AppError theo convention hiện có
    }
}
```

- `ShipmentException` **là checked exception**, vì vậy không được quên trong nhánh `catch`.
- Rollback có thể tự lỗi: ghi nhận dưới dạng **suppressed**, không che lỗi gốc. Nếu rollback không xác nhận được thì không được báo chắc chắn dữ liệu đã hoàn tác.
- `commitAttempted` là khái niệm để phân biệt giai đoạn lỗi, **không** tự chứng minh commit đã/không xảy ra. SQL exception có bằng chứng transaction đã rollback có thể xử lý riêng; lỗi mạng/mất xác nhận khi commit cần `OUTCOME_UNKNOWN`.
- Không ép dự án thêm một lớp transaction framework chỉ để triển khai pseudocode. Có thể dùng `ShipmentException`/error code đang có; giữ nguyên quy tắc truyền nguyên nhân `SQLException` phục vụ debug.
- Nếu đóng Connection lỗi **sau khi commit xác nhận**, không biến kết quả ghi thành thông báo thất bại. Phân biệt với lỗi trước commit.

### 4. Ba kết quả UI **không được nhập nhằng**

| Kết quả | Bằng chứng | UI nên làm |
|---|---|---|
| **FAILED / ROLLED_BACK** | Lỗi trước commit, rollback đã xác nhận | Giữ form và lỗi rõ, cho sửa/thử lại khi phù hợp |
| **COMMITTED, REFRESH_FAILED** | Commit đã xác nhận; chỉ tải lại danh sách thất bại | Báo **“Đã lưu vận đơn VD..., nhưng chưa tải lại danh sách. Hãy nhấn Làm mới.”**; **không** bấm Lưu lại |
| **OUTCOME_UNKNOWN** | Mất xác nhận commit / không biết DB ghi hay chưa | Khóa hoặc cảnh báo ngăn bấm Lưu lại ngay; reconnect/đọc lại DB để kiểm tra, chỉ cho thử lại sau khi đã xác minh |

**Giá thay đổi (`PRICE_CHANGED`) là trường hợp thứ tư, không phải commit failure:** hoàn toàn **chưa ghi**, trả quote mới; nếu Admin đồng ý mới gửi **lệnh ghi mới**. UI không cho tạo vận đơn chỉ bằng việc đổi nhãn phí trên màn hình.

**Lưu ý xác minh `OUTCOME_UNKNOWN`:** Vì schema không có idempotency key, không thể luôn khẳng định chỉ từ `sender + recipient + thời gian` rằng một đơn tương tự chính là lệnh bị mất xác nhận. Không tự thêm cột/bảng để xử lý. Có thể đối chiếu các vận đơn mới nhất theo dữ liệu nhập/ngữ cảnh và báo **cần xác minh thủ công** khi còn mơ hồ; không hứa hệ thống tự nhận dạng chính xác mọi lệnh.

---

## VI. Các bước triển khai theo thứ tự (không làm vượt phạm vi)

### S04.0 — Preflight Git, kiểm tra source và chốt TV3–TV4

1. `git status -sb`, `git fetch origin` rồi xác nhận **S03 thật sự có trong `origin/develop`**. Theo ảnh chụp review Codex: **chưa**; tuyệt đối không mở S04 từ develop thiếu S03. Không reset/stash/clean để ép checkout.
2. Khi S03 đã merge, cập nhật develop bằng `git pull --ff-only`, tạo/sử dụng nhánh `feature/s04-shipment-transaction` từ nền đó; không tạo thêm worktree nếu không cần.
3. Kiểm tra `ShipmentService`, `ShipmentDAO.insert` (đang trả `Shipment`), `ShipmentPanel`, `CustomerDAO.lockById`, `ServiceTypeDAO`, `AdminSession`, Strategy. Không tạo API hoặc mapper trùng.
4. **TV4 chốt helper `appendInitialLog(Connection, shipmentId, adminId, note)`** và ai tạo `TrackingService` / `TrackingLogDAO` tối thiểu.
5. Đồng ý quy tắc PRICE_CHANGED, thứ tự khóa, xử lý `ShipmentException` và OUTCOME_UNKNOWN trong UI.
6. Chuẩn bị **database S04 test riêng** và thống nhất quyền sử dụng; không đụng Demo/C04/C05/S01.

**Đầu ra:** bảng ownership, API có/chưa có, nhánh sạch, cơ chế lỗi/khóa thống nhất. Nếu thiếu điều kiện, báo **BLOCKED** thay vì viết code trước.

### S04.1 — Tracking initial log tối thiểu (TV4)

1. Kiểm tra source Tracking của TV4 đã merge hay chưa; nếu chưa có, tạo class nhỏ đúng ownership.
2. `TrackingLogDAO.insert(...)` nhận **Connection caller**, dùng `PreparedStatement`, SQL NULL cho old status, default SQL Server cho changed_at.
3. `TrackingService.appendInitialLog(...)` kiểm soát logic initial log; không tự mở/commit/rollback/close Connection.
4. Ném lỗi cho `ShipmentService` khi insert log thất bại; không ghi bản log thứ hai ở ShipmentDAO hoặc trigger.
5. Test riêng helper dưới transaction **rollback** trên DB S04 Test nếu cần.

**Đầu ra:** TV3 gọi helper thành công, TV4 kiểm chứng bằng test và cam kết quyền sở hữu.

### S04.2 — `ShipmentService.create(...)` + giá và khóa (TV3)

1. Tạo `ShipmentCreateCommand` **nhỏ** nếu source chưa có; chỉ dữ liệu thuộc form. Phương thức create nhận thêm `expectedPreviewFee` và session.
2. Validate đơn giản ngoài transaction (trim/độ dài/BigDecimal/giá preview); không tin status, phí hoặc mã vận đơn từ UI.
3. **Mở transaction trước khi đọc dữ liệu cần khóa**: check phiên/Admin, `CustomerDAO.lockById(...)`, `ServiceTypeDAO.lockRateById(...)` theo thứ tự customers → service_types.
4. Trong transaction: kiểm tra active và giá trị bảng giá, dùng Strategy hiện tại tính lại phí; không gọi một phiên quote đọc trên Connection khác.
5. Giá khác `expectedPreviewFee` → `PRICE_CHANGED` kèm quote mới, rollback/kết thúc transaction, **không INSERT**.
6. Giá khớp → gọi **`ShipmentDAO.insert` hiện có**, nhận `Shipment` chứa ID/mã computed; không viết DAO INSERT thứ hai.
7. Gọi helper Tracking TV4 trên **cùng Connection**. Chỉ commit khi log thành công và mọi phép đọc kiểm tra hoàn tất.
8. Lỗi trước commit gồm `SQLException`, **checked `ShipmentException`** và `RuntimeException` → rollback; giữ lỗi gốc. Nếu không xác định được commit đã xảy ra, xử lý `OUTCOME_UNKNOWN` (không ghi lại mù).
9. Không tái tính phí hay ghi log trong DAO; không cập nhật `shipping_fee` của vận đơn cũ.

**Đầu ra:** API tạo đơn trả ID/mã/trạng thái sau **commit xác nhận**, có thể trả giá mới mà không ghi trong trường hợp PRICE_CHANGED.

### S04.3 — Kết nối nút Lưu của `ShipmentPanel` (TV3)

1. Gom dữ liệu form thành command, gắn đúng **mức phí preview hiện hành** với weight/service mà Admin đang xem; kết quả `SwingWorker` cũ không được ghi đè quote mới.
2. Gửi create ở `SwingWorker`; disable Lưu trong lúc xử lý, không block EDT.
3. Nếu **PRICE_CHANGED**, cập nhật phí, hiện dialog xác nhận **sau khi Service đã đóng transaction/khóa**; sau xác nhận gửi **lệnh mới** bằng giá preview mới. Nếu từ chối thì form vẫn mở, DB không đổi.
4. Nếu **COMMITTED**, thông báo ID/mã VD; sau đó refresh. Refresh lỗi thì báo **đã lưu nhưng chưa tải mới**, giữ dấu hiệu đã lưu và hướng dẫn Làm mới; **không gợi ý bấm Lưu lại**.
5. Nếu **OUTCOME_UNKNOWN**, báo chưa thể xác định, ngăn gửi lệnh create y hệt ngay và hướng dẫn kiểm tra dữ liệu/nhờ xác minh. Không tự retry.
6. Nếu **FAILED / rollback xác nhận**, hiện lỗi phù hợp, giữ form để sửa, chỉ cho retry khi an toàn.
7. Không bật **Sửa/Hủy** khi chưa có API riêng; không thay đổi MainFrame, C03–C05 ngoài điểm tích hợp thực sự cần.

**Đầu ra:** GUI tạo đơn và xử lý đủ bốn nhánh (success, price changed, known failure, unknown), có nhánh success nhưng refresh lỗi.

### S04.4 — Test có fixture xác minh được (TV3 + TV4)

1. Trên DB test S04 mới đã được phép ghi: schema + seed, kiểm baseline các bảng và dữ liệu giá/customer/Admin.
2. Test commit 3 dịch vụ; đối chiếu số shipment + log trước/sau, ID computed, admin, phí và notes; test rollback có lỗi sau INSERT.
3. Test riêng `PRICE_CHANGED` (không ghi), khóa/đọc active, checked exception rollback, refresh sau commit lỗi, OUTCOME_UNKNOWN (mô phỏng tại biên nếu không thể gây network failure an toàn).
4. Test fixture ngừng hoạt động/đổi giá/Admin trong **DB test duy nhất**; có phương án khôi phục bằng transaction/cleanup có kiểm chứng, không để test ảnh hưởng nhau.
5. Maven Verify JDK 21; test JDBC và GUI thật; hồi quy S01/S02/S03, C03–C05 trong phạm vi thực tế. Đánh dấu PASS chỉ khi thật sự chạy; test được biên dịch không đồng nghĩa đã chạy.
6. Kiểm tra compile không phụ thuộc `ServiceSupport.java` đang untracked bằng phép biên dịch từ tracked code + file S04, hoặc cách tương đương.

**Đầu ra:** ma trận test có PASS/FAIL/BLOCKED, ghi database/fixture thật, không quảng cáo PASS giả.

### S04.5 — Bàn giao, PR (TV3; chủ dự án duyệt)

1. Nêu danh sách file tạo/sửa, contract TV4, API UI, kết quả transaction và các giới hạn.
2. `git diff --check` (cả file mới sau stage cần `git diff --cached --check`), kiểm staged đúng phạm vi; không dùng `git add .` hoặc `git add -A`.
3. Chỉ sau khi chủ dự án chấp thuận: commit, push PR vào `develop`; **không tự merge**.
4. Không tự thay đổi SQL schema/seed, các database khác, hoặc file `ServiceSupport.java`.

---

## VII. Danh sách file dự kiến (tôn trọng code đang có)

| File | Owner | Kỳ vọng S04 | Lưu ý |
|---|---|---|---|
| `service/ShipmentService.java` | TV3 | **Sửa** | Thêm create + expected fee + transaction/lock/errors; tái dùng Strategy |
| `model/ShipmentCreateCommand.java` hoặc class nhỏ tương đương | TV3 | **Tạo nếu chưa có** | Chỉ dữ liệu form; không framework |
| `dao/ServiceTypeDAO.java` | TV3 | **Sửa** | Thêm `lockRateById(conn,id)`; giữ API đọc S01/S03 |
| `dao/CustomerDAO.java` | TV1 | **Ưu tiên không sửa** | Đã có `lockById` theo review; TV3 dùng lại |
| `dao/ShipmentDAO.java` | TV3 | **Ưu tiên không sửa** | `insert` đã có, trả `Shipment` ID/mã; chỉ sửa nếu kiểm chứng cần |
| `ui/ShipmentPanel.java` | TV3 | **Sửa** | Save, fee preview expected, refresh/error outcomes |
| `service/TrackingService.java` | TV4 | **Tạo/bổ sung tối thiểu** | Helper log đầu, không full T03 |
| `dao/TrackingLogDAO.java` | TV4 | **Tạo/bổ sung tối thiểu** | INSERT log dùng Connection caller |
| `model/TrackingLog.java` | TV4 | **Tùy nhu cầu thật** | Không tạo chỉ để đủ file |
| `src/test/java/com/courier/.../*S04*Smoke.java` | TV3 + TV4 | **Tạo tests có mục tiêu** | JDBC commit/rollback, PRICE_CHANGED, UI, hồi quy |
| `sql/01_schema.sql`, `sql/02_sample_data.sql` | Nhóm | **Không sửa** | Database S04 test mới được tạo từ script hiện có |
| `config/ConnectionFactory.java`, `MainFrame.java`, C03–C05 | TV1/nhóm | **Không sửa nếu không cần** | Chỉ sửa khi có bằng chứng cần thiết |

**Không tạo** lớp DataAccess/transaction framework, bảng/cột/trigger mới, hệ thống Tracking đầy đủ, hoặc API commit bên trong DAO. Trong Git S04, tuyệt đối không stage `ServiceSupport.java` untracked.

---

## VIII. Ma trận kiểm thử S04 và fixture bắt buộc

### 1. Nguyên tắc kiểm thử

- Trước mọi test ghi: ghi lại **baseline 9 bảng**, danh tính Admin hoạt động, khách hàng hoạt động, 3 loại dịch vụ và bảng giá. Seed mở rộng dự kiến có **40 shipments / 79 tracking logs**, nhưng phải đọc **số thực tế** của DB vừa dựng; không giả định số đếm cố định sau các ca commit.
- Test positive có thể commit trong **S04 Test** đã phê duyệt, dùng recipient/note đánh dấu test để truy vết; test negative rollback, dữ liệu seed không bị sửa.
- Test thay đổi giá/trạng thái chỉ diễn ra trong DB test, mỗi ca phải **khôi phục/kiểm lại giá trị gốc** bằng transaction hoặc fixture có cleanup chắc chắn; tách fixture khi dùng hai Connection cần commit cho thấy thay đổi.
- Sau commit/rollback, dùng **Connection khác** đọc lại; khi test ID rollback, **ghi nhận ID được cấp ngay sau INSERT trước khi helper cố tình lỗi**. `IDENTITY` tăng dù rollback là bình thường.
- Kiểm tra **cả bảng `shipments` lẫn `tracking_logs`** trước/sau, không chỉ thông báo GUI.
- Test HEADLESS, JDBC thực, GUI thật và Maven phải được báo **riêng**.

### 2. Ca kiểm thử

| ID | Tình huống / fixture | Hành động | Kết quả mong đợi | Mức |
|---|---|---|---|---|
| **S04-T01** | Admin+customer active; STANDARD 2kg, đúng preview | Save | Phí **30.000đ**, +1 shipment, +1 log, commit | Bắt buộc |
| **S04-T02** | EXPRESS 2kg, preview 45.000đ | Save | Phí **45.000đ**, `CHO_PHAN_CONG`, log đúng | Bắt buộc |
| **S04-T03** | SAME_DAY 2kg, preview 85.000đ | Save | Phí **85.000đ**, +1/+1 | Bắt buộc |
| **S04-T04** | SAME_DAY 6kg | Save | Từ chối trọng lượng, +0/+0 | Bắt buộc |
| **S04-T05** | Cân `0`, âm, vượt max các dịch vụ | Save | VALIDATION_ERROR/đúng lỗi nghiệp vụ, không ghi | Bắt buộc |
| **S04-T06** | Customer/service không tồn tại hoặc `is_active=0` trong fixture DB test | Save | Từ chối, +0/+0; dữ liệu fixture được khôi phục | Bắt buộc |
| **S04-T07** | COD âm, input rỗng/quá dài, sai số điện thoại theo quy tắc đã chốt | Save | Từ chối trước ghi, không làm thay đổi DB | Bắt buộc |
| **S04-T08** | Helper tracking **cố tình lỗi sau khi ShipmentDAO INSERT**, capture generated ID trước lỗi | Save, gây lỗi, rollback | Kiểm từ Connection khác: ID mới **không tồn tại**, không log; count như trước | **Cốt lõi** |
| **S04-T09** | SQLException, `ShipmentException` **checked**, RuntimeException tại điểm sau mở transaction | Gây lỗi riêng từng loại | Tất cả rollback; lỗi không bị nuốt, Connection đóng | Bắt buộc |
| **S04-T10** | Notes SQL NULL, COD 0 | Save | Ghi/đọc NULL và 0 đúng; log đúng | Bắt buộc |
| **S04-T11** | Data hợp lệ, auto-generated ID | Save | `tracking_code = 'VD' + id` từ SQL Server, không tự tính `COUNT(*)+1` | Bắt buộc |
| **S04-T12** | Form UI thật, DB S04 Test | Tạo, đóng/mở form, refresh | Đơn xuất hiện, log đọc được, không báo thành công sớm | Bắt buộc |
| **S04-T13** | Click Lưu liên tiếp khi SwingWorker đang chạy | Double click | Chỉ một request từ cùng form, không tạo thêm do click lặp | Bắt buộc |
| **S04-T14** | Đơn cũ đã commit; DB test thay đổi giá dịch vụ tạm thời | Đọc lại đơn cũ, sau đó hoàn nguyên bảng giá | `shipping_fee` đơn cũ **không đổi**; giá fixture khôi phục | Bắt buộc |
| **S04-T15** | Quote 45.000đ, **DB test** thay giá EXPRESS trước Save | Gửi `expectedPreviewFee=45.000` | **PRICE_CHANGED** kèm quote mới; **+0 shipment/+0 log**; xác nhận rồi gửi lệnh mới với giá mới, sau đó +1/+1 | **Cốt lõi** |
| **S04-T16** | Admin inactive/session không hợp lệ trong DB test tách biệt | Save | Từ chối không ghi, trạng thái Admin khôi phục | Bắt buộc |
| **S04-T17** | DB/UI không có thay đổi ngoài S04 | Chạy S01/S02/S03 smoke, chuyển menu C03–C05 | Không hồi quy; ghi rõ test nào chạy thật | Bắt buộc |
| **S04-T18** | Hai request đồng thời, fixture có đủ điều kiện | Save song song | Mã/ID riêng, mỗi đơn đúng 1 log; không mất dữ liệu | Khuyến nghị |
| **S04-T19** | **Commit đã xác nhận**, ép lỗi **chỉ ở bước UI refresh** bằng test seam | Save | DB vẫn +1/+1, UI báo **đã lưu nhưng refresh lỗi**; không cho lặp Save | **Bắt buộc** |
| **S04-T20** | Mô phỏng mất xác nhận **trong/sát sau commit** ở ranh giới kết nối (không phá DB thật) | Gây kết quả không chắc chắn | UI nhận `OUTCOME_UNKNOWN`, không tự retry; hướng dẫn đọc lại. Ghi rõ đây là **simulation**, không tuyên bố thử mất mạng SQL thật | **Bắt buộc ở mức test xử lý**, network thật khuyến nghị |

**Fixture T08:** Không phá constraint/seed để tạo lỗi. Dùng helper tracking test seam tối thiểu hoặc stub lỗi sau khi nhận ID thật từ `ShipmentDAO.insert` trên DB S04 Test, bảo đảm đã thấy ID được cấp **trước** khi rollback; sau rollback truy vấn ID đó qua Connection mới.

**Fixture T14/T15:** Trên DB S04 Test, chụp các trường giá trước khi thay; thay giá bằng transaction test được quản lý, xác minh `PRICE_CHANGED`, sau đó khôi phục chính xác các cột đã sửa. Với T15, có thể mô phỏng hai lần Save (lần 1 bị từ chối giá cũ; lần 2 sau Admin xác nhận giá mới được commit). Cuối test, kiểm tra giá seed và không còn bản ghi giả không mong muốn.

**Fixture T16:** Dùng một Admin test riêng trong DB S04 Test hoặc cập nhật có kiểm soát rồi khôi phục; không chỉnh tài khoản demo trên bất kỳ DB khác.

**T19/T20:** Hai ca hoàn toàn khác nhau: **T19 chắc chắn đã commit** nhưng UI refresh lỗi, còn **T20 không biết** commit đã xảy ra hay chưa. Kiểm thử UI/service classification bằng seam có kiểm soát; test JDBC thực gây disconnect là **tùy chọn** nếu môi trường không cho phép.

**Về chi phí:** Các mốc 30k/45k/85k là kết quả của **seed chuẩn**. Đối chiếu kết quả theo chính bảng giá hiện hành của fixture, không buộc ứng dụng hard-code các con số đó.

---

## IX. Database thử nghiệm và đối chiếu kết quả

### 1. Chỉ dùng database S04 Test

**Gợi ý tên:** `CourierManagement_S04_Test_20261118_01` (nếu chưa tồn tại). Tạo database riêng theo quyền của chủ dự án, chạy `01_schema.sql` rồi `02_sample_data.sql`. Kiểm tra **9 bảng/71 cột**, constraints và seed mới trước khi test.

**Không ghi vào** `CourierManagement_Demo_01`, các DB B04/C04/C05/S01 Test hay Stage3Dev; không tự drop/reset bất kỳ database nào. Không đưa thông tin đăng nhập máy cá nhân vào Git.

### 2. Chụp baseline và xác nhận kết nối

Chạy trong cửa sổ query đã chọn đúng DB S04 Test:

```sql
SELECT DB_NAME() AS DatabaseName;

SELECT COUNT(*) AS admins FROM dbo.admins;
SELECT COUNT(*) AS customers FROM dbo.customers;
SELECT COUNT(*) AS service_types FROM dbo.service_types;
SELECT COUNT(*) AS shipments FROM dbo.shipments;
SELECT COUNT(*) AS tracking_logs FROM dbo.tracking_logs;

SELECT service_type_id, service_code, base_fee, extra_kg_fee,
       surcharge_amount, surcharge_threshold_kg, max_weight_kg, is_active
FROM dbo.service_types
ORDER BY service_type_id;
```

Ngoài các bảng trên, ghi baseline của `shippers`, `vehicles`, `assignments`, `payments`. Số lượng dự kiến trên seed mở rộng: Admin 1, Customer 25, ServiceType 3, Shipment 40, TrackingLog 79; **xác minh trước** thay vì chỉ dựa vào con số cũ.

### 3. Xác minh một lần tạo đơn thành công

Dùng ID do API **thực tế** trả, không suy từ `COUNT(*)+1`; ví dụ đặt `@ShipmentId` là ID test mới:

```sql
DECLARE @ShipmentId INT = 41; -- CHỈ LÀ VÍ DỤ, phải thay bằng generated ID thật

SELECT shipment_id, tracking_code, sender_customer_id, service_type_id,
       weight_kg, shipping_fee, cod_amount, status, notes, created_at
FROM dbo.shipments
WHERE shipment_id = @ShipmentId;

SELECT tracking_id, shipment_id, old_status, new_status, note,
       changed_at, admin_id
FROM dbo.tracking_logs
WHERE shipment_id = @ShipmentId
ORDER BY changed_at, tracking_id;
```

Kỳ vọng: một shipment `CHO_PHAN_CONG`, tracking_code `VD` + ID, **đúng một** log khởi tạo `old_status IS NULL`, `new_status='CHO_PHAN_CONG'`, admin đúng. Số count tăng **+1 shipment / +1 log**, các bảng khác giữ nguyên (ngoại trừ fixture test đã được chủ động tạo).

### 4. Kiểm tra rollback và PRICE_CHANGED

- **T08:** Trước khi helper lỗi, test lưu generated ID vào biến test; sau khi rollback hoàn tất mới mở Connection khác kiểm ID không tồn tại, không có log liên quan, tổng số shipment/log trở về baseline trước test.
- **T15:** Chụp count hai bảng và bản ghi service_type **sau khi** điều chỉnh giá fixture nhưng **trước Save**; gửi expected preview cũ, xác nhận nhận `PRICE_CHANGED`, count **không đổi**, không tạo ID/log cho request bị từ chối. Sau Admin xác nhận gửi create mới, kiểm +1/+1. Khôi phục rate về giá ban đầu cuối ca.
- **T16:** Chụp trạng thái Admin rồi đổi `is_active` trong DB S04 Test theo fixture, xác minh tạo bị chặn, khôi phục status, so lại count.
- **T19:** Commit đã xác nhận thì dữ liệu **tồn tại** dù refresh UI thất bại, phải hiển thị trạng thái lưu thành công.
- **T20:** Khi `OUTCOME_UNKNOWN`, không khẳng định DB có/không có dữ liệu chỉ từ phản hồi lỗi. Dùng đối chiếu thủ công hoặc dữ liệu định danh sẵn có nếu có thể; nếu mơ hồ giữ trạng thái chưa xác định, không tự retry.

**Về SQL Server `IDENTITY`:** ID có thể nhảy sau rollback. Không reset để ép mã VD liên tục.

### 5. Báo cáo test phải ghi

- Server, database thực sự kết nối, schema/seed/baseline.
- Với mỗi test: fixture, input, thao tác, expected fee/price, lỗi được ép bằng cách nào, status PASS/FAIL/BLOCKED.
- Commit thành công: ID, mã computed, phí, status, admin, log, delta count.
- Rollback: captured ID, nguyên nhân và bằng chứng đọc qua Connection khác.
- Giá và trạng thái Admin đã khôi phục/đối chiếu sau fixture.
- Phân biệt Maven Verify, smoke offline/JDBC, GUI headless/GUI thật, test mô phỏng outcome và test SQL thật.

---

## X. Kiến trúc OOP / Database mà TV3 cần giải thích khi bảo vệ

| Kiến thức | Ví dụ thực tế trong S04 |
|---|---|
| **Encapsulation (Đóng gói)** | UI không nắm cách INSERT/commit; Service điều phối |
| **Abstraction (Trừu tượng)** | UI gọi `ShipmentService.create(...)`, không tự viết JDBC |
| **Strategy + Polymorphism** | Phí tính theo Standard/Express/Same-day bằng S02 |
| **DAO Pattern** | `ShipmentDAO`/`TrackingLogDAO` quản lý SQL và mapping |
| **JDBC Transaction** | `setAutoCommit(false)` → 2 INSERT → `commit` / `rollback` |
| **Atomicity (Tính nguyên tử)** | Lưu **cả shipment lẫn log**, hoặc không lưu bản ghi nào |
| **Referential Integrity** | `tracking_logs.shipment_id` FK tới shipment; `admin_id` FK tới admins |
| **Separation of Concerns** | UI → Service → DAO, một nơi ghi tracking |

TV3 cần tự giải thích được: **“Tại sao hai INSERT phải dùng chung `Connection`? Nếu log lỗi sau khi đơn đã INSERT thì dữ liệu thế nào? Vì sao không để DAO tự commit?”**

---

## XI. Rủi ro, cách phòng ngừa và giới hạn được chấp nhận

| Rủi ro | Biện pháp trong S04 |
|---|---|
| S03 **chưa merge** trên `origin/develop` | Kiểm tra sau fetch; không mở nhánh S04 từ nền thiếu S03 |
| TV4 chưa có helper Tracking | Hai người chốt API và owner trước; TV4 làm helper ban đầu, không viết hai nguồn log |
| DAO INSERT bị viết lại | Tái dùng `ShipmentDAO.insert` **đang trả Shipment**, không tự phát minh `int id=...` rồi đổi API |
| Preview phí cũ nhưng Service tính giá mới | `expectedPreviewFee`, `PRICE_CHANGED`, không INSERT; xác nhận ngoài transaction, gửi lệnh mới |
| Đọc giá trước transaction hoặc Connection khác | Khóa customer trước service_type **bên trong** transaction; tính fee từ rate đã khóa |
| Deadlock/do lock không đúng thứ tự | Giao thức chung customers → service_types; test phù hợp, không giữ khóa khi mở dialog |
| `ShipmentException` checked không bị rollback | Bắt cả SQLException, ShipmentException, RuntimeException (hoặc cơ chế tương đương bảo đảm rollback) |
| Rollback cũng lỗi | Giữ nguyên lỗi gốc + suppressed; không báo đã rollback chắc chắn nếu chưa xác minh |
| Lỗi mất xác nhận COMMIT | `OUTCOME_UNKNOWN`; không retry tự động, kiểm tra DB trước khi thử lại |
| Đã commit nhưng refresh UI lỗi | Phân biệt đã ghi thành công; hướng dẫn Làm mới, không bấm Lưu lại |
| Bấm Lưu liên tục | Disable Lưu khi SwingWorker chạy; chỉ coi đây là chống double click, không phải idempotency tổng quát |
| Thử test làm hỏng Demo/C04/C05 | DB S04 Test riêng, fixtures có backup/restore giá và status hợp lệ |
| Maven vô tình phụ thuộc file local untracked | Biên dịch từ tracked source + file S04, loại `ServiceSupport.java` chưa stage |
| Tự triển khai sửa/hủy/Dispatch/Tracking ngoài S04 | Giữ các nút khác khóa; đặt việc riêng sau S04 lõi |

**Giới hạn S04 được chấp nhận:** Không có idempotency key trong schema, nên khi mất xác nhận commit có thể cần Admin kiểm tra thủ công; không tự thêm bảng/cột để giải quyết.

---

## XII. Phần còn lại của S03: sửa và hủy vận đơn

S04 **không tự đồng nghĩa** với đã làm xong tất cả thao tác ghi của S03. Đặc tả v1.3 có các quy tắc riêng:

- **Sửa:** chỉ khi `CHO_PHAN_CONG`; sau phân công cần bỏ phân công hợp lệ trước. Không đổi người gửi, ID, mã vận đơn, ngày tạo. Nếu sửa trọng lượng/dịch vụ phải tính lại phí.
- **Hủy ở `CHO_PHAN_CONG`:** không xóa vật lý; đổi sang `DA_HUY` và ghi tracking log.
- **Hủy ở `DA_PHAN_CONG`:** cần đóng assignment với `end_reason = CANCELED` **cùng transaction** và ghi tracking log. Đây là luồng **liên quan Dispatch/Tracking** chứ không phải INSERT khởi tạo.
- Các trạng thái từ `DA_LAY_HANG` trở đi theo đặc tả không được sửa/hủy tùy ý.

**Đề xuất phân kỳ:** TV3 hoàn thành S04 lõi (Tạo + initial log) trước; sau đó TV3 + TV4 và khi cần TV2 chốt một việc bổ sung cho **sửa/hủy an toàn**, để đáp ứng tiêu chí cuối Giai đoạn 4. Không tự bật các nút sửa/hủy khi chưa có transaction tương ứng. Cần ghi rõ nội dung còn mở trong báo cáo S04/PR.

---

## XIII. Definition of Done — nghiệm thu S04 lõi

Chỉ đánh dấu **S04 DONE** khi các mục bắt buộc đều đạt:

- [ ] S03 đã merge vào `origin/develop` và S04 được tạo từ nhánh tích hợp mới nhất; không ghi đè worktree cũ.
- [ ] TV3–TV4 thống nhất chữ ký initial-log helper; **TrackingService là nơi duy nhất quản lý ghi tracking**.
- [ ] Có public `ShipmentService.create(command, expectedPreviewFee, session)` hoặc API tương đương **đáp ứng đầy đủ D06**; form Lưu chỉ gọi API này.
- [ ] Dùng `ShipmentDAO.insert` hiện có, không tạo đường INSERT thứ hai.
- [ ] Trước ghi, Service kiểm tra Admin và **khóa customer rồi service_type trong transaction**; tái dùng `CustomerDAO.lockById`, bổ sung API khóa bảng giá nếu cần.
- [ ] Kiểm tra active/trọng lượng/COD và tính lại giá bằng Strategy S02 từ bảng giá đã khóa.
- [ ] Nếu giá khác expected preview: `PRICE_CHANGED` **kèm giá mới; không có shipment/log mới**, Admin xác nhận ngoài transaction rồi gửi lệnh mới.
- [ ] Shipment + initial log đều trên **một Connection** với autoCommit=false; log `NULL → CHO_PHAN_CONG`, đúng Admin.
- [ ] Thành công: **commit đã xác nhận**, có ID/tracking_code computed, status/phí/log đúng; không thay đổi phí đơn cũ.
- [ ] Lỗi sau INSERT (bao gồm SQLException, **checked ShipmentException**, RuntimeException theo đường test): rollback xác nhận, **không có shipment mồ côi**.
- [ ] Phân biệt **FAILED/ROLLED_BACK**, **COMMITTED + REFRESH_FAILED**, **OUTCOME_UNKNOWN**; không khuyến khích save lại ở hai kết quả cuối.
- [ ] Nút Lưu hoạt động qua SwingWorker, không treo EDT, chống double click; các nút Sửa/Hủy còn khóa khi chưa có API.
- [ ] T01–T17, T19, T20 PASS **ở mức kiểm thử được quy định**; T18 concurrency **khuyến nghị**.
- [ ] Đã ghi chính xác SQL Server/database/fixture và so count trước/sau (hai bảng `shipments`, `tracking_logs`); giá/admin fixture khôi phục.
- [ ] Maven Verify PASS; JDBC transaction smoke, GUI thật và hồi quy S01–S03 ghi kết quả riêng; chưa chạy thì ghi NOT RUN.
- [ ] Không sửa schema/seed/C03–C05 hoặc các database khác, không làm lệch dữ liệu demo.
- [ ] `ServiceSupport.java` untracked không được stage hoặc trở thành phụ thuộc không khai báo; đã kiểm compile sạch.
- [ ] TV3 bàn giao danh sách file, test evidence, giới hạn, PR đúng base `develop`; **không tự commit/push/merge** nếu chưa được chủ dự án chấp thuận.

**S04 DONE không đồng nghĩa S03 sửa/hủy DONE.** Các thao tác sửa/hủy và chi tiết S05 phải có bước triển khai/kiểm thử riêng, không tự bật khi vừa xong create.

---

## XIV. Mẫu bàn giao cho TV3 (ngắn nhưng đủ bằng chứng)

```text
S04 — BÁO CÁO BÀN GIAO

1. Git / tiền điều kiện
   - Worktree, branch, HEAD:
   - S03 có trên origin/develop: Có/Không (commit):
   - ServiceSupport.java và các thay đổi chưa commit được giữ nguyên:

2. API / ownership
   - ShipmentService.create(command, expectedPreviewFee, session):
   - ShipmentDAO.insert hiện có được tái sử dụng:
   - CustomerDAO.lockById / ServiceTypeDAO.lockRateById:
   - TrackingService.appendInitialLog: TV4, cùng Connection, không commit riêng:
   - ShipmentException checked được rollback:

3. Source / database
   - File mới / file sửa:
   - Không sửa schema/seed/C03–C05:
   - Server/database S04 Test; seed baseline:
   - Fixtures active/giá được khôi phục:

4. Kết quả nghiệp vụ
   - Save thành công, ID/VD/fee/status/log:
   - PRICE_CHANGED: giá mới, không INSERT, xác nhận rồi Save mới:
   - Rollback lỗi tracking sau INSERT:
   - Refresh lỗi sau commit:
   - OUTCOME_UNKNOWN (test mô phỏng hay thực tế):

5. Test PASS/FAIL/BLOCKED
   - Maven Verify JDK 21:
   - Smoke S04 JDBC (T01–T17) và GUI:
   - T19 refresh, T20 uncertain commit:
   - T18 concurrent (nếu chạy):
   - Regression S01/S02/S03, C03–C05:
   - Có phụ thuộc ServiceSupport.java untracked không:

6. Giới hạn / việc sau
   - Sửa/hủy vận đơn:
   - S05 / Dispatch / Tracking giai đoạn 5:
   - Những test không chạy, lý do:

7. PR:
   - Staged diff / git diff --check:
   - Chưa commit/push/merge, trừ khi có phê duyệt cụ thể:
```

---

## XV. Nguồn đối chiếu, thay đổi v1.1 và điều kiện bàn giao

### Nguồn ưu tiên

1. `docs/planning/Planning_v1.md` — S04: shipment và log đầu tiên trong **cùng transaction**.
2. `Courier_Management_System_Project_Description_v1.3_SQLServer.md` — mục 5.6.2 (create/giá/log đầu) và 5.6.3 (giới hạn sửa/hủy).
3. **`docs/design/api-contracts.md` phiên bản D06 mới nhất trong repo**, nhất là hợp đồng `create(ShipmentCreateCommand, expectedPreviewFee, session)`, lỗi `PRICE_CHANGED`, thứ tự khóa `customers → service_types`, các tình huống `OUTCOME_UNKNOWN`/refresh hậu commit. Không sử dụng bản D06 cũ có chữ ký `create(Shipment, adminId)` thay thế.
4. `docs/design/data-dictionary.md` — bảng `shipments`, `tracking_logs`, `service_types`, `customers`, `admins`.
5. `sql/01_schema.sql` và constraints B03; mã `VD...` computed, IDENTITY, DEFAULT thời gian.
6. **Báo cáo review Codex ngày 18/11/2026** đối chiếu trực tiếp source tại `E:\Projects\Courier-C05-Final`: `ShipmentDAO.insert` trả `Shipment`; `CustomerDAO.lockById` có sẵn; thiếu `ServiceTypeDAO.lockRateById`, `TrackingService`, `TrackingLogDAO`, `ShipmentCreateCommand`; hiện `ShipmentException extends Exception`. Các dữ kiện này là **kết quả kiểm tra của Codex**, TV3 vẫn phải xác minh trên commit triển khai thực tế.

### Những sửa đổi so với PlanS04 v1.0

- **Critical:** Thêm giá preview kỳ vọng và nhánh **`PRICE_CHANGED` không có INSERT**; Admin xác nhận ngoài transaction rồi mới gửi request mới.
- **Major:** Mở transaction **trước** khóa/đọc customer rồi service type; rate được tính từ dòng service type đã khóa.
- **Major:** Rollback bao phủ `ShipmentException` checked, giữ nguyên lỗi gốc khi rollback lỗi.
- **Major:** Phân loại rõ `FAILED / ROLLED_BACK`, `COMMITTED / REFRESH_FAILED`, `OUTCOME_UNKNOWN` và xử lý UI tương ứng.
- **Integration:** Đánh dấu API còn thiếu và trách nhiệm TV3/TV4, không viết lại `ShipmentDAO.insert` đã có.
- **Testing:** Bổ sung fixture/baseline, T15 kiểm không ghi khi price changed, T19 refresh sau commit, T20 kiểm thử outcome unknown; T18 concurrency vẫn khuyến nghị.
- **Git:** Ghi nhận trạng thái **S03 chưa ở origin/develop theo báo cáo review**, nên không tự tạo nhánh/triển khai khi chưa cập nhật.

### Nguyên tắc trước khi giao TV3 bắt tay lập trình

- **Bản kế hoạch v1.1 này là bản đã sửa để đọc/chốt API, không phải dấu xác nhận code đã được triển khai.**
- Chỉ chuyển trạng thái thực thi thành **READY** khi: **(a)** S03 đã merge vào `origin/develop` và tạo nhánh S04 từ đó; **(b)** TV3–TV4 chốt/helper initial log và ownership; **(c)** có database test S04 được phép ghi.
- Nếu có bất đồng với code mới nhất, chốt bằng đặc tả v1.3 + D06 hiện hành; không thêm bảng/cột/framework để “giải quyết nhanh”.
- Ưu tiên đơn giản, dễ chạy và dễ giải thích khi bảo vệ đồ án, nhưng **không bỏ qua nguyên tử transaction, tính phí đúng, khóa dữ liệu và thông báo không chắc chắn**.
