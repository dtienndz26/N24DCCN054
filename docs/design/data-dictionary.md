# D04 — Từ điển dữ liệu 9 bảng (định hướng SQL Server)

> **Trạng thái:** Kiểu/độ dài/NULL của 71 cột đã được duyệt theo **Q03 ngày 11/11/2026**; bản này đồng bộ nhãn Q02/Q04/Q05 và làm rõ CHECK. **Chưa phải DDL chạy được**.  
> Nguồn nghiệp vụ: **Đặc tả v1.3**, Mục 5–8. Các kiểu, độ dài và NULL/NOT NULL dưới đây là baseline Q03 đã chốt; cấu trúc không tăng cột. Tên constraint và cú pháp DDL được xác minh ở B02–B03.  
> Ký hiệu: **PK** khóa chính, **FK** khóa ngoại, **UQ** duy nhất; **N** = NOT NULL, **Y** = NULL. Mọi cột ID tham chiếu dùng `INT`.

## 1. `admins` — người quản trị

| Cột | SQL Server | NULL | Ràng buộc / ý nghĩa |
|---|---|---|---|
| `admin_id` | `INT IDENTITY(1,1)` | N | PK |
| `username` | `VARCHAR(50)` | N | UQ, mã đăng nhập |
| `password_hash` | `VARCHAR(255)` | N | BCrypt hash (không lưu mật khẩu gốc) |
| `is_active` | `BIT` | N | DEFAULT 1, chỉ tài khoản hoạt động được vào |

Không cần cột vai trò vì chỉ có một loại người dùng Admin. Seed một tài khoản demo là **quyết định đã duyệt** Q04, không làm màn hình quản trị tài khoản.

## 2. `customers` — khách hàng gửi

| Cột | SQL Server | NULL | Ràng buộc / ý nghĩa |
|---|---|---|---|
| `customer_id` | `INT IDENTITY(1,1)` | N | PK |
| `name` | `NVARCHAR(100)` | N | Không rỗng |
| `phone` | `VARCHAR(20)` | N | Không rỗng, kiểm tra định dạng ở Service |
| `email` | `VARCHAR(150)` | Y | Kiểm tra định dạng nếu nhập |
| `address` | `NVARCHAR(255)` | N | Địa chỉ mặc định, không rỗng |
| `is_active` | `BIT` | N | DEFAULT 1; không chọn khách hàng dừng hoạt động cho đơn mới |
| `created_at` | `DATETIME2(0)` | N | DEFAULT `SYSDATETIME()` |

Tên/SĐT người gửi trên **đơn cũ** được JOIN từ hồ sơ Customer hiện tại (quy ước v1.3); riêng `shipments.pickup_address` là dữ liệu tại thời điểm lập đơn.

**Không đặt UNIQUE bắt buộc cho `phone`:** đặc tả không chốt quy định một số điện thoại chỉ thuộc một khách hàng; nếu nhóm muốn kiểm tra trùng thì phê duyệt trước.

## 3. `vehicles` — phương tiện

| Cột | SQL Server | NULL | Ràng buộc / ý nghĩa |
|---|---|---|---|
| `vehicle_id` | `INT IDENTITY(1,1)` | N | PK |
| `plate_number` | `VARCHAR(20)` | N | UQ, chuẩn hóa trim/uppercase trước lưu |
| `vehicle_type` | `VARCHAR(16)` | N | Đề xuất: `MOTORBIKE`, `VAN`, `TRUCK` |
| `capacity_kg` | `DECIMAL(8,2)` | N | CHECK `> 0` |
| `status` | `VARCHAR(16)` | N | Đề xuất: `ACTIVE`, `MAINTENANCE`, `INACTIVE` |

Không lưu `current_shipper_id` trong Vehicles vì FK xe hiện tại đã đặt ở `shippers.vehicle_id`.

## 4. `shippers` — shipper và xe hiện tại

| Cột | SQL Server | NULL | Ràng buộc / ý nghĩa |
|---|---|---|---|
| `shipper_id` | `INT IDENTITY(1,1)` | N | PK |
| `name` | `NVARCHAR(100)` | N | Không rỗng |
| `phone` | `VARCHAR(20)` | N | Kiểm tra định dạng |
| `service_area` | `NVARCHAR(100)` | Y | Tham khảo khi điều phối, không tự động chặn |
| `work_status` | `VARCHAR(16)` | N | Đề xuất: `ACTIVE`, `ON_LEAVE` |
| `max_active_shipments` | `INT` | N | CHECK `>= 1`; Admin nhập mức giới hạn |
| `vehicle_id` | `INT` | Y | FK `vehicles(vehicle_id)` + **UNIQUE filtered WHERE vehicle_id IS NOT NULL** |

**Không** lưu `active_shipments_count` hoặc `remaining_capacity`. Tính từ Assignment ACTIVE và Shipment khi truy vấn.

## 5. `service_types` — dịch vụ và cấu hình giá

| Cột | SQL Server | NULL | Ràng buộc / ý nghĩa |
|---|---|---|---|
| `service_type_id` | `INT IDENTITY(1,1)` | N | PK |
| `service_code` | `VARCHAR(20)` | N | UQ, mã `STANDARD`, `EXPRESS`, `SAME_DAY` |
| `name` | `NVARCHAR(50)` | N | UQ (theo ví dụ v1.3) |
| `base_fee` | `DECIMAL(12,0)` | N | CHECK `> 0` |
| `extra_kg_fee` | `DECIMAL(12,0)` | N | CHECK `>= 0` |
| `surcharge_amount` | `DECIMAL(12,0)` | N | DEFAULT 0, CHECK `>= 0` |
| `surcharge_threshold_kg` | `DECIMAL(8,2)` | Y | CHECK `IS NULL OR > 0`; chủ yếu Express |
| `max_weight_kg` | `DECIMAL(8,2)` | N | CHECK `> 0` |
| `is_active` | `BIT` | N | DEFAULT 1 |

Ba dòng cấu hình baseline v1.3; không tự thay số tiền/ngưỡng khi seed:

| Code | `base_fee` | `extra_kg_fee` | `surcharge_amount` | `surcharge_threshold_kg` | `max_weight_kg` |
|---|---:|---:|---:|---:|---:|
| STANDARD | 25000 | 5000 | 0 | NULL | 30 |
| EXPRESS | 35000 | 10000 | 10000 | 3 | 20 |
| SAME_DAY | 50000 | 15000 | 20000 | NULL | 5 |

Phí chốt tính ở **Java Strategy**, không ở trigger/stored function thứ hai; `extraUnits=max(0,ceil(weightKg-1))`.

## 6. `shipments` — vận đơn

| Cột | SQL Server | NULL | Ràng buộc / ý nghĩa |
|---|---|---|---|
| `shipment_id` | `INT IDENTITY(1,1)` | N | PK |
| `tracking_code` | `VARCHAR(20)` **(computed theo Q02 đã duyệt)** | N* | UQ, mã tra cứu `VD` + `shipment_id`; xem ghi chú bên dưới |
| `sender_customer_id` | `INT` | N | FK `customers(customer_id)` |
| `recipient_name` | `NVARCHAR(100)` | N | Họ tên người nhận |
| `recipient_phone` | `VARCHAR(20)` | N | SĐT người nhận |
| `pickup_address` | `NVARCHAR(255)` | N | Ảnh chụp văn bản địa chỉ lấy hàng lúc tạo đơn |
| `delivery_address` | `NVARCHAR(255)` | N | Địa chỉ giao |
| `goods_description` | `NVARCHAR(255)` | N | Mô tả hàng (đề xuất bắt buộc) |
| `weight_kg` | `DECIMAL(8,2)` | N | CHECK `> 0`, không quá `max_weight_kg` của dịch vụ đã chọn (Service kiểm tra) |
| `service_type_id` | `INT` | N | FK `service_types(service_type_id)` |
| `shipping_fee` | `DECIMAL(12,0)` | N | CHECK `> 0`, phí **đã chốt** |
| `cod_amount` | `DECIMAL(12,0)` | N | DEFAULT 0, CHECK `>= 0` |
| `status` | `VARCHAR(20)` | N | DEFAULT `CHO_PHAN_CONG`, CHECK theo 9 trạng thái v1.3 |
| `notes` | `NVARCHAR(500)` | Y | Ghi chú đơn |
| `created_at` | `DATETIME2(0)` | N | DEFAULT `SYSDATETIME()` |

**Lưu ý `tracking_code`:** Q02 đã duyệt computed column tạo `VD` + số thập phân đầy đủ của `shipment_id`, ví dụ VD123. Không nhập/UPDATE trực tiếp, không dùng COUNT/MAX+1, không chèn NULL rồi vá mã. `N*` biểu thị giá trị nghiệp vụ luôn phải hiện hữu từ ID, không phải chỉ dẫn khai NOT NULL thủ công cho computed column. Kiểu kết quả logic VARCHAR(20) chứa đủ mã từ INT dương, không cắt còn 3/6 chữ số khi ID lớn. TV1 xác minh tính xác định, kiểu kết quả, metadata nullable và UNIQUE với các SET option phù hợp ở B02–B03; bước này chưa viết DDL. Không tự đổi thuật toán khi gặp lỗi thử nghiệm.

## 7. `assignments` — lịch sử phân công

| Cột | SQL Server | NULL | Ràng buộc / ý nghĩa |
|---|---|---|---|
| `assignment_id` | `INT IDENTITY(1,1)` | N | PK |
| `shipment_id` | `INT` | N | FK `shipments(shipment_id)` |
| `shipper_id` | `INT` | N | FK `shippers(shipper_id)` |
| `vehicle_id` | `INT` | N | FK `vehicles(vehicle_id)` **lưu xe lịch sử** |
| `assigned_at` | `DATETIME2(0)` | N | DEFAULT `SYSDATETIME()` |
| `ended_at` | `DATETIME2(0)` | Y | NULL khi ACTIVE, do hệ thống ghi lúc đóng |
| `status` | `VARCHAR(12)` | N | `ACTIVE`, `CLOSED`, `COMPLETED` |
| `end_reason` | `VARCHAR(16)` | Y | `UNASSIGNED`, `CANCELED`, `DELIVERED`, `RETURNED` |

**Bất biến cùng một dòng:**

- `(status='ACTIVE' AND ended_at IS NULL AND end_reason IS NULL)` **hoặc**
- `(status='CLOSED' AND ended_at IS NOT NULL AND end_reason IS NOT NULL AND end_reason IN ('UNASSIGNED','CANCELED'))` **hoặc**
- `(status='COMPLETED' AND ended_at IS NOT NULL AND end_reason IS NOT NULL AND end_reason IN ('DELIVERED','RETURNED'))`.

**Khóa và index:** `UNIQUE(assignment_id, shipment_id)` để composite FK Payment tham chiếu; `UNIQUE FILTERED(shipment_id) WHERE status='ACTIVE'`. Chỉ ghi assignment khi đã phân công hợp lệ và **không xóa lịch sử**.

## 8. `tracking_logs` — nhật ký sự kiện

| Cột | SQL Server | NULL | Ràng buộc / ý nghĩa |
|---|---|---|---|
| `tracking_id` | `INT IDENTITY(1,1)` | N | PK |
| `shipment_id` | `INT` | N | FK `shipments(shipment_id)` |
| `old_status` | `VARCHAR(20)` | Y | NULL chỉ cho log tạo đơn đầu tiên |
| `new_status` | `VARCHAR(20)` | N | Trạng thái vận đơn sau sự kiện |
| `note` | `NVARCHAR(500)` | Y | Lý do thất bại/bỏ gán (bắt buộc theo tình huống, Service kiểm tra) |
| `changed_at` | `DATETIME2(0)` | N | DEFAULT `SYSDATETIME()` |
| `admin_id` | `INT` | N | FK `admins(admin_id)` |

**Lưu ý:** Một vận đơn tạo thành công luôn có 1 log đầu tiên. Timeline `ORDER BY changed_at, tracking_id` để tránh đồng thời gian trong độ chính xác giây. Không lưu `delivered_at` trên `shipments`: báo cáo lấy từ `tracking_logs` khi `new_status='DA_GIAO'`.

## 9. `payments` — phí, thu COD, nộp COD

| Cột | SQL Server | NULL | Ràng buộc / ý nghĩa |
|---|---|---|---|
| `payment_id` | `INT IDENTITY(1,1)` | N | PK |
| `shipment_id` | `INT` | N | FK `shipments(shipment_id)` |
| `assignment_id` | `INT` | Y | NULL **chỉ với SHIPPING_FEE**, bắt buộc với hai loại COD; composite FK cùng `shipment_id` |
| `transaction_type` | `VARCHAR(20)` | N | CHECK `SHIPPING_FEE`, `COD_COLLECTED`, `COD_REMITTED` |
| `amount` | `DECIMAL(12,0)` | N | CHECK `> 0`; bằng phí hoặc COD tương ứng |
| `payment_method` | `VARCHAR(20)` | N | CHECK `CASH`, `BANK_TRANSFER`, `E_WALLET` |
| `reference_code` | `NVARCHAR(100)` | Y | Bắt buộc không rỗng nếu chuyển khoản/ví; **không UNIQUE** |
| `recorded_at` | `DATETIME2(0)` | N | DEFAULT `SYSDATETIME()`; Admin không sửa |
| `admin_id` | `INT` | N | FK `admins(admin_id)` |

**Ràng buộc cùng một dòng:**

- `UNIQUE (shipment_id, transaction_type)`.
- `CHECK` đối với loại giao dịch và `assignment_id`:
  - `SHIPPING_FEE` -> `assignment_id IS NULL`.
  - `COD_COLLECTED` / `COD_REMITTED` -> `assignment_id IS NOT NULL`.
- `CHECK` mã tham chiếu: `(payment_method='CASH' OR NULLIF(LTRIM(RTRIM(reference_code)),N'') IS NOT NULL)`.
- Composite FK `(assignment_id,shipment_id) -> assignments(assignment_id,shipment_id)`; với SHIPPING_FEE, `assignment_id=NULL` nên FK ghép không buộc có assignment; FK riêng `shipment_id -> shipments` vẫn có hiệu lực.
- Service đối chiếu `amount` với phí/COD đã chốt; `COD_REMITTED` cần tồn tại `COD_COLLECTED` cùng đơn, **cùng assignment**; assignment phải là `COMPLETED/DELIVERED`. Đây là kiểm tra **liên bảng**, không thể đặt thành CHECK thông thường trong một bảng.
- Với chuyển khoản/ví, `reference_code` có thể trùng khi một lần nộp gồm nhiều đơn; không thêm bảng `payment_batches`.

## 10. Quan hệ FK — danh sách để đối chiếu DDL

| Bảng con.cột | Bảng cha.cột | Null? |
|---|---|---|
| `shippers.vehicle_id` | `vehicles.vehicle_id` | Có |
| `shipments.sender_customer_id` | `customers.customer_id` | Không |
| `shipments.service_type_id` | `service_types.service_type_id` | Không |
| `assignments.shipment_id` | `shipments.shipment_id` | Không |
| `assignments.shipper_id` | `shippers.shipper_id` | Không |
| `assignments.vehicle_id` | `vehicles.vehicle_id` | Không |
| `tracking_logs.shipment_id` | `shipments.shipment_id` | Không |
| `tracking_logs.admin_id` | `admins.admin_id` | Không |
| `payments.shipment_id` | `shipments.shipment_id` | Không |
| `payments.admin_id` | `admins.admin_id` | Không |
| `payments.(assignment_id,shipment_id)` | `assignments.(assignment_id,shipment_id)` | `assignment_id` có thể NULL cho phí |

**Thứ tự tạo bảng hợp lệ:** `admins`, `customers`, `vehicles`, `service_types` → `shippers` → `shipments` → `assignments` → `tracking_logs` → `payments`. Chỉ tạo schema trong giai đoạn 2.

## 11. Những phép kiểm tra còn thuộc Service (không đẩy hết sang SQL)

- Tính phí Strategy theo dịch vụ và `weight_kg`; kiểm tra dịch vụ ACTIVE, trọng lượng không vượt `max_weight_kg`.
- Kiểm tra `shipper.max_active_shipments`/tải xe dựa trên các assignment ACTIVE **trong transaction có đồng bộ/khóa phù hợp**.
- Quy trình chuyển trạng thái hợp lệ, số lần giao thất bại < 3, bắt buộc lý do khi giao thất bại/bỏ phân công.
- COD chỉ sau `DA_GIAO`, assignment `COMPLETED/DELIVERED`; không nộp trước thu, nộp đúng tiền và không thu/nộp trùng.
- Những thay đổi nhiều bảng không được commit dở dang; time columns ghi bởi SQL Server theo quy ước demo UTC+7.
- Khi xác nhận COD_REMITTED cho nhiều vận đơn, PaymentService phải kiểm tra toàn bộ các đơn thuộc cùng một shipper thông qua assignment giao thành công. Mỗi đơn được nộp toàn phần, các bản ghi phải được lưu trong cùng một transaction; nếu bất kỳ đơn nào không hợp lệ thì rollback toàn bộ.

## 12. Checklist duyệt D04

- [ ] Không thừa/thiếu bảng; các trường khớp với Form trong v1.3.
- [ ] Mọi FK đã có và đúng vai trò (xe hiện tại vs xe lịch sử).
- [ ] Bộ enum/các CHECK được duyệt nhất quán.
- [x] Tên/độ dài/NULL baseline được duyệt theo Q03; giữ Q02 computed tracking_code; kiểm chứng kỹ thuật ở B02–B03.
- [ ] Hiểu rõ điều gì bảo đảm bằng DB, điều gì chỉ bảo đảm qua Service/transaction.


## 13. Làm rõ ràng buộc và trách nhiệm

- `ended_at` có giá trị thì phải ≥ `assigned_at`. Các nhánh kết thúc phải có end_reason IS NOT NULL rõ ràng: CHECK trong SQL Server có thể chấp nhận UNKNOWN, nên chỉ dùng IN với giá trị NULL là chưa đủ. Kiểu/NULL của cột không thay vì ACTIVE cần NULL.
- Shipping_fee/base_fee luôn >0. Không có thanh toán 0 hoặc dịch vụ miễn phí trong MVP. amount được Service lấy từ phí/COD đã chốt, không nhận tùy ý từ UI.
- Log tạo đơn: old_status NULL và new_status CHO_PHAN_CONG; log chuyển khác phải có old_status hợp lệ, khác new_status. Tối thiểu 1 log và chuỗi hợp lệ là trách nhiệm transaction, không được khẳng định chỉ FK bảo đảm.
- Chỉ có 3 service_code baseline. Nếu thiếu cấu hình/ngưỡng EXPRESS hoặc mã không biết, Service trả cấu hình không hợp lệ, không đặt giá mặc định. Không tự đổi CHECK thành một công thức tính phí SQL thứ hai.
- CASH có thể không có mã tham chiếu; nếu nhập thì trim và kiểm tra độ dài, không bắt buộc xóa mã hợp lệ. BANK_TRANSFER/E_WALLET bắt buộc mã không rỗng. reference_code không UNIQUE.
- Tất cả FK dùng NO ACTION khi UPDATE/DELETE; giữ lịch sử. Không tạo cột/cờ tính sẵn COD đã nộp, số đơn ACTIVE hoặc ngày giao trên shipments.
- Thời điểm do SQL Server ghi, demo server đặt UTC+7 theo S §3.3. Đề xuất N06 lấy một thời điểm DB sau khi khóa và ngay trước ghi cho một lệnh liên bảng, để log giao và ended_at không lệch ngày khi qua nửa đêm. Với một batch COD có thể dùng cùng thời điểm do DB sinh cho mọi dòng. UI không truyền thời điểm, không backdate; không dùng đồng hồ Java thay nguồn DB.

## 14. Index phụ dự kiến để nghiệm thu B03

| Chỉ mục | Khóa / mục tiêu |
|---|---|
| Bắt buộc UNIQUE filtered assignments | shipment_id khi status ACTIVE; giữ các assignment đóng cùng đơn |
| Bắt buộc UNIQUE filtered shippers | vehicle_id khi khác NULL; nhiều shipper chưa xe vẫn hợp lệ |
| UNIQUE payments | shipment_id,transaction_type; không thêm UQ reference_code |
| UNIQUE tracking_code computed | UNIQUE thông thường, không dùng filtered index cho computed tracking_code |
| shipments status/ngày | status,created_at; danh sách đơn theo trạng thái/kỳ |
| assignments tải/suất | shipper_id,status và vehicle_id,status |
| tracking timeline | shipment_id,changed_at,tracking_id |
| tracking báo cáo | new_status,changed_at; truy ngày giao/hoàn |
| payments báo cáo | transaction_type,recorded_at và assignment_id,transaction_type |
| customers phone | Tìm số điện thoại, không UNIQUE |

Các PK/UQ có index hỗ trợ không tạo lặp. FK không tự tạo index trong mọi trường hợp; thêm theo truy vấn cần dùng. Index phụ không phát sinh bảng hoặc cột. Đề xuất một initial-log filtered unique index nếu nhóm muốn chống log tạo lặp phải duyệt ở thiết kế; vòng này không tự thêm thành yêu cầu bắt buộc.

## 15. Nguồn xác minh kỹ thuật

- [Microsoft Learn: Indexes on computed columns](https://learn.microsoft.com/en-us/sql/relational-databases/indexes/indexes-on-computed-columns) — xác minh determinism, precision, kiểu kết quả và SET options ở giai đoạn DDL. Đây là cơ sở kỹ thuật, chưa là bằng chứng chạy Q02 trên SQL Server nhóm.
- [Microsoft Learn: Create filtered indexes](https://learn.microsoft.com/en-us/sql/relational-databases/indexes/create-filtered-indexes) — hai filtered UNIQUE hiện có áp lên cột thường, không thay bằng UNIQUE nullable thông thường.
- [Microsoft Learn: Unique constraints and CHECK constraints](https://learn.microsoft.com/en-us/sql/relational-databases/tables/unique-constraints-and-check-constraints) — NULL/UNKNOWN và ràng buộc miền.
