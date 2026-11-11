# MÔ HÌNH QUAN HỆ — COURIER MANAGEMENT SYSTEM (D03)

> **Nguồn:** Đặc tả v1.3 (SQL Server), các mục 6, 6.3, 6.4, 8.3, 8.4, 8.5
> **Người soạn:** TV4 | **Trạng thái:** Bản nháp chờ nhóm review và đối chiếu với ERD Peter Chen (D02)
> Các chỗ ghi **(đề xuất)** là nội dung v1.3 chưa quy định chính xác, cần nhóm chốt.

---

## 1. Lược đồ quan hệ (9 bảng)

Ký hiệu: **PK** khóa chính, **FK** khóa ngoại, **U** unique, **NN** not null, **NULL** cho phép rỗng.

```text
ADMINS(admin_id PK, username U NN, password_hash NN, is_active NN)

CUSTOMERS(customer_id PK, name NN, phone NN, email NULL,
          address NN, is_active NN, created_at NN)

VEHICLES(vehicle_id PK, plate_number U NN, vehicle_type NN,
         capacity_kg NN, status NN)

SHIPPERS(shipper_id PK, name NN, phone NN, service_area NN,
         work_status NN, max_active_shipments NN,
         vehicle_id FK NULL -> VEHICLES.vehicle_id)

SERVICE_TYPES(service_type_id PK, service_code U NN, name U NN,
              base_fee NN, extra_kg_fee NN, surcharge_amount NN,
              surcharge_threshold_kg NULL, max_weight_kg NN, is_active NN)

SHIPMENTS(shipment_id PK, tracking_code U NN,
          sender_customer_id FK NN -> CUSTOMERS.customer_id,
          service_type_id FK NN -> SERVICE_TYPES.service_type_id,
          recipient_name NN, recipient_phone NN,
          pickup_address NN, delivery_address NN,
          goods_description NN, weight_kg NN,
          shipping_fee NN, cod_amount NN,
          status NN, notes NULL, created_at NN)

ASSIGNMENTS(assignment_id PK,
            shipment_id FK NN -> SHIPMENTS.shipment_id,
            shipper_id FK NN -> SHIPPERS.shipper_id,
            vehicle_id FK NN -> VEHICLES.vehicle_id,
            assigned_at NN, ended_at NULL,
            status NN, end_reason NULL,
            U(assignment_id, shipment_id))

TRACKING_LOGS(tracking_id PK,
              shipment_id FK NN -> SHIPMENTS.shipment_id,
              old_status NULL, new_status NN, note NULL, changed_at NN,
              admin_id FK NN -> ADMINS.admin_id)

PAYMENTS(payment_id PK,
         shipment_id FK NN -> SHIPMENTS.shipment_id,
         assignment_id FK NULL -> ASSIGNMENTS.assignment_id,
         transaction_type NN, amount NN, payment_method NN,
         reference_code NULL, recorded_at NN,
         admin_id FK NN -> ADMINS.admin_id,
         U(shipment_id, transaction_type),
         FK ghép (assignment_id, shipment_id)
             -> ASSIGNMENTS(assignment_id, shipment_id))
```

### Thứ tự tạo bảng (cho `01_schema.sql`)

`admins` → `customers` → `vehicles` → `service_types` → `shippers` → `shipments` → `assignments` → `tracking_logs` → `payments`

---

## 2. Bảng khóa ngoại

| Bảng con | Cột FK | Bảng cha | Cho NULL? |
|---|---|---|---|
| `shippers` | `vehicle_id` | `vehicles` | Có (shipper chưa có xe) |
| `shipments` | `sender_customer_id` | `customers` | Không |
| `shipments` | `service_type_id` | `service_types` | Không |
| `assignments` | `shipment_id` | `shipments` | Không |
| `assignments` | `shipper_id` | `shippers` | Không |
| `assignments` | `vehicle_id` | `vehicles` | Không |
| `tracking_logs` | `shipment_id` | `shipments` | Không |
| `tracking_logs` | `admin_id` | `admins` | Không |
| `payments` | `shipment_id` | `shipments` | Không |
| `payments` | `admin_id` | `admins` | Không |
| `payments` | `(assignment_id, shipment_id)` | `assignments(assignment_id, shipment_id)` | `assignment_id` NULL khi `SHIPPING_FEE` |

Chính sách xóa: không dùng `ON DELETE CASCADE`. Dữ liệu lịch sử không xóa, chỉ ngừng hoạt động (`is_active = 0`) hoặc đổi trạng thái.

---

## 3. Ràng buộc toàn vẹn

### 3.1. UNIQUE

| Bảng | Ràng buộc |
|---|---|
| `admins` | `username` |
| `vehicles` | `plate_number` |
| `service_types` | `service_code`, `name` |
| `shipments` | `tracking_code` |
| `assignments` | `(assignment_id, shipment_id)` (để làm đích cho FK ghép của `payments`) |
| `payments` | `(shipment_id, transaction_type)` |

`payments.reference_code` **không** UNIQUE, vì một lần nộp COD nhiều đơn có thể dùng chung mã.

### 3.2. Filtered unique index (SQL Server)

```sql
-- Mỗi vận đơn chỉ có tối đa một assignment ACTIVE
CREATE UNIQUE INDEX UX_assignments_one_active_shipment
    ON dbo.assignments (shipment_id) WHERE status = 'ACTIVE';

-- Mỗi xe chỉ thuộc tối đa một shipper hiện tại; nhiều shipper vehicle_id = NULL vẫn hợp lệ
CREATE UNIQUE INDEX UX_shippers_one_current_vehicle
    ON dbo.shippers (vehicle_id) WHERE vehicle_id IS NOT NULL;
```

### 3.3. CHECK

| Bảng | CHECK |
|---|---|
| `vehicles` | `capacity_kg > 0`; `status` thuộc miền trạng thái xe **(đề xuất)** |
| `shippers` | `max_active_shipments >= 1`; `work_status` thuộc Hoạt động/Tạm nghỉ **(đề xuất)** |
| `service_types` | `base_fee > 0`, `extra_kg_fee >= 0`, `surcharge_amount >= 0`, `max_weight_kg > 0`, `surcharge_threshold_kg IS NULL OR > 0` |
| `shipments` | `weight_kg > 0`, `shipping_fee > 0`, `cod_amount >= 0`; `status` thuộc 9 trạng thái |
| `assignments` | `status` thuộc `ACTIVE/CLOSED/COMPLETED`; `end_reason` thuộc `UNASSIGNED/CANCELED/DELIVERED/RETURNED`; ràng buộc vòng đời ở mục 3.4 |
| `tracking_logs` | `new_status` (và `old_status` nếu có) thuộc 9 trạng thái |
| `payments` | `amount > 0`; `transaction_type` thuộc 3 loại; `payment_method` thuộc `CASH/BANK_TRANSFER/E_WALLET`; `assignment_id` theo loại giao dịch (mục 3.5); `reference_code` bắt buộc khi `BANK_TRANSFER/E_WALLET` |

**Miền giá trị:**
- `shipments.status`: `CHO_PHAN_CONG`, `DA_PHAN_CONG`, `DA_LAY_HANG`, `DANG_GIAO`, `DA_GIAO`, `GIAO_THAT_BAI`, `CHO_HOAN_HANG`, `DA_HOAN_HANG`, `DA_HUY`
- `payments.transaction_type`: `SHIPPING_FEE`, `COD_COLLECTED`, `COD_REMITTED`

### 3.4. Vòng đời `assignments` (CHECK trong cùng bảng)

| `status` | `ended_at` | `end_reason` |
|---|---|---|
| `ACTIVE` | NULL | NULL |
| `CLOSED` | NOT NULL | `UNASSIGNED` hoặc `CANCELED` |
| `COMPLETED` | NOT NULL | `DELIVERED` hoặc `RETURNED` |

### 3.5. Ràng buộc `payments`

| `transaction_type` | `assignment_id` | `amount` |
|---|---|---|
| `SHIPPING_FEE` | NULL | = `shipments.shipping_fee` |
| `COD_COLLECTED` | NOT NULL | = `shipments.cod_amount` |
| `COD_REMITTED` | NOT NULL (cùng assignment với thu COD) | = số tiền COD đã thu |

### 3.6. Quy tắc DB **không** tự kiểm tra được (Service làm trong transaction)

- Assignment của COD phải có `end_reason = DELIVERED`.
- `COD_REMITTED` chỉ hợp lệ khi đã có `COD_COLLECTED` cùng `assignment_id`.
- `amount` khớp `shipping_fee` / `cod_amount` của đơn.
- Chuyển trạng thái hợp lệ; đồng bộ `shipments.status` với `assignments.status`.
- Shipper không vượt `max_active_shipments`; tổng tải xe không vượt `capacity_kg`.
- `recorded_at`, `changed_at`, `created_at`, `assigned_at`, `ended_at`: `DEFAULT SYSDATETIME()` do SQL Server sinh (`DATETIME2(0)`).

---

## 4. Bản số (min–max) và participation

| Quan hệ | Bản số | Participation |
|---|---|---|
| CUSTOMER — SHIPMENT | CUSTOMER `0..N`, SHIPMENT `1..1` | SHIPMENT toàn phần; CUSTOMER bộ phận |
| SERVICE_TYPE — SHIPMENT | SERVICE_TYPE `0..N`, SHIPMENT `1..1` | SHIPMENT toàn phần; SERVICE_TYPE bộ phận |
| SHIPMENT — ASSIGNMENT | SHIPMENT `0..N`, ASSIGNMENT `1..1` | ASSIGNMENT toàn phần; SHIPMENT bộ phận (tối đa 1 `ACTIVE`) |
| SHIPPER — ASSIGNMENT | SHIPPER `0..N`, ASSIGNMENT `1..1` | ASSIGNMENT toàn phần; SHIPPER bộ phận |
| VEHICLE — ASSIGNMENT | VEHICLE `0..N`, ASSIGNMENT `1..1` | ASSIGNMENT toàn phần; VEHICLE bộ phận |
| SHIPMENT — TRACKING_LOG | SHIPMENT `1..N`, LOG `1..1` | Cả hai toàn phần (đơn luôn có log tạo đơn) |
| SHIPMENT — PAYMENT | SHIPMENT `0..3`, PAYMENT `1..1` | PAYMENT toàn phần; SHIPMENT bộ phận |
| ASSIGNMENT — PAYMENT COD | ASSIGNMENT `0..2`, PAYMENT COD `1..1` | PAYMENT COD toàn phần; ASSIGNMENT bộ phận |
| SHIPPER — VEHICLE (hiện tại) | SHIPPER `0..1`, VEHICLE `0..1` | Cả hai bộ phận |
| ADMIN — TRACKING_LOG | ADMIN `0..N`, LOG `1..1` | LOG toàn phần; ADMIN bộ phận |
| ADMIN — PAYMENT | ADMIN `0..N`, PAYMENT `1..1` | PAYMENT toàn phần; ADMIN bộ phận |

Ghi chú: "SHIPMENT `0..3`" là tối đa 3 loại giao dịch toàn phần mỗi đơn. Riêng `SHIPPING_FEE` không gắn assignment, nên "ASSIGNMENT `0..2`" chỉ tính hai loại COD.

```mermaid
erDiagram
    CUSTOMERS ||--o{ SHIPMENTS : sends
    SERVICE_TYPES ||--o{ SHIPMENTS : uses
    SHIPMENTS ||--o{ ASSIGNMENTS : has
    SHIPPERS ||--o{ ASSIGNMENTS : receives
    VEHICLES ||--o{ ASSIGNMENTS : used_in
    SHIPMENTS ||--|{ TRACKING_LOGS : records
    SHIPMENTS ||--o{ PAYMENTS : has
    ASSIGNMENTS |o--o{ PAYMENTS : cod_reference
    SHIPPERS o|--o| VEHICLES : currently_uses
    ADMINS ||--o{ TRACKING_LOGS : updates
    ADMINS ||--o{ PAYMENTS : records
```

---

## 5. Chuẩn hóa đến 3NF

Tất cả bảng có PK đơn (một cột `IDENTITY`) nên **2NF** thỏa tự động (không có phụ thuộc một phần khóa). Phần dưới tập trung **1NF** và **3NF**.

| Bảng | Nhận xét |
|---|---|
| `admins` | Mọi thuộc tính phụ thuộc trực tiếp `admin_id`. Đạt 3NF. |
| `customers` | Thuộc tính nguyên tử, phụ thuộc `customer_id`. Đạt 3NF. |
| `vehicles` | `vehicle_type` và `capacity_kg` mô tả đúng chiếc xe; không có phụ thuộc bắc cầu. Đạt 3NF. |
| `shippers` | Chỉ lưu `vehicle_id` (FK), không chép biển số/tải trọng của xe. Đạt 3NF. |
| `service_types` | Mọi mức giá/ngưỡng phụ thuộc `service_type_id`. Đạt 3NF. |
| `shipments` | Không lưu tên shipper hay thông tin xe (lấy qua `assignments`). Việc lưu `recipient_*`, địa chỉ lấy/giao và `shipping_fee` là **dữ liệu lịch sử của từng lần gửi**, không phải dư thừa. Đạt 3NF. |
| `assignments` | Tách riêng để một đơn có nhiều lần phân công theo thời gian; `shipper_id`, `vehicle_id` là FK, không chép thông tin hồ sơ. Đạt 3NF. |
| `tracking_logs` | Mỗi sự kiện một dòng (1NF), thay vì nhét chuỗi lịch sử vào `shipments`. Đạt 3NF. |
| `payments` | **Không lưu `shipper_id`**: shipper suy ra qua `payments.assignment_id → assignments.shipper_id`. Nếu lưu thêm sẽ có phụ thuộc bắc cầu `payment_id → assignment_id → shipper_id`, dễ lệch dữ liệu. Đạt 3NF. |

### Dư thừa có chủ đích (cần giải thích khi bảo vệ)

1. `shipments.shipping_fee`: phí đã chốt, không tính lại khi `service_types` đổi giá.
2. `payments.shipment_id` cùng `assignment_id`: `assignments` đã biết `shipment_id`, nhưng cột này cần có để tạo FK ghép, đảm bảo assignment thuộc đúng đơn của giao dịch.
3. `shippers.vehicle_id` (xe hiện tại) và `assignments.vehicle_id` (xe đã dùng trong lịch sử) là hai thông tin khác nhau về thời gian.

---

## 6. Điểm cần nhóm chốt

1. Giá trị mã cho `vehicles.vehicle_type` (đề xuất `MOTORBIKE`, `VAN`, `TRUCK`, để `VehicleFactory` chọn subclass) và `vehicles.status` (đề xuất `ACTIVE`, `MAINTENANCE`, `INACTIVE`).
2. Giá trị mã cho `shippers.work_status` (đề xuất `ACTIVE`, `ON_LEAVE`).
3. Cột `note` của `tracking_logs` dùng chung cho lý do giao thất bại và lý do bỏ phân công.
4. Kiểu dữ liệu và độ dài `NVARCHAR(n)` cụ thể (làm ở D04 từ điển dữ liệu).
5. Đối chiếu lại với ERD Peter Chen khi D02 hoàn thành.
