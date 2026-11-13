# D03 — ERD Peter Chen → Mô hình quan hệ (9 bảng)

> **Trạng thái D03:** Bản mô hình quan hệ cập nhật để duyệt ngày 11/11/2026; D02 đã được chấp thuận, Q01–Q06 đã chốt. **Chưa phải** DDL đã chạy.  
> **Nguồn nghiệp vụ:** Đặc tả Courier Management System **v1.3** (Mục 5–8).  
> Chi tiết cột/type/NULL xem `../design/data-dictionary.md`; quy ước xem `../design/decisions.md`.

## 1. Phân biệt ERD Chen và mô hình quan hệ

- **Peter Chen (khái niệm):** hình chữ nhật là *thực thể*, hình thoi là *mối liên kết*, hình bầu dục là *thuộc tính*, thuộc tính khóa chính được gạch dưới. Nhãn `(min,max)` ở phía **thực thể** cho biết mỗi thể hiện thực thể đó tham gia bao nhiêu lần vào liên kết.
- **Mô hình quan hệ (logic/SQL):** chuyển thực thể và liên kết sang **9 bảng** với PK/FK. `ASSIGNMENTS` và `PAYMENTS` là thực thể nghiệp vụ có bản ghi và thời điểm riêng, không bị thay bằng một đường nối đơn giản.
- `Shipment — Assignment` là quan hệ 1:N **trong toàn bộ lịch sử**; ràng buộc "tối đa một ACTIVE" là **ràng buộc theo trạng thái/thời điểm**, không thể diễn tả hết bằng đường 1:N tĩnh.

## 2. Danh sách quan hệ logic

```text
ADMINS(
    admin_id PK, username UQ, password_hash, is_active)

CUSTOMERS(
    customer_id PK, name, phone, email?, address, is_active, created_at)

VEHICLES(
    vehicle_id PK, plate_number UQ, vehicle_type, capacity_kg, status)

SHIPPERS(
    shipper_id PK, name, phone, service_area?, work_status,
    max_active_shipments, vehicle_id? FK -> VEHICLES.vehicle_id)

SERVICE_TYPES(
    service_type_id PK, service_code UQ, name UQ, base_fee,
    extra_kg_fee, surcharge_amount, surcharge_threshold_kg?,
    max_weight_kg, is_active)

SHIPMENTS(
    shipment_id PK, tracking_code UQ [computed từ shipment_id theo Q02 đã duyệt],
    sender_customer_id FK -> CUSTOMERS.customer_id,
    recipient_name, recipient_phone, pickup_address, delivery_address,
    goods_description, weight_kg, service_type_id FK -> SERVICE_TYPES.service_type_id,
    shipping_fee, cod_amount, status, notes?, created_at)

ASSIGNMENTS(
    assignment_id PK, shipment_id FK -> SHIPMENTS.shipment_id,
    shipper_id FK -> SHIPPERS.shipper_id, vehicle_id FK -> VEHICLES.vehicle_id,
    assigned_at, ended_at?, status, end_reason?,
    UQ(assignment_id, shipment_id),
    UNIQUE FILTERED (shipment_id) WHERE status = 'ACTIVE')

TRACKING_LOGS(
    tracking_id PK, shipment_id FK -> SHIPMENTS.shipment_id,
    old_status?, new_status, note?, changed_at,
    admin_id FK -> ADMINS.admin_id)

PAYMENTS(
    payment_id PK, shipment_id FK -> SHIPMENTS.shipment_id,
    assignment_id? FK -> ASSIGNMENTS.assignment_id,
    transaction_type, amount, payment_method, reference_code?, recorded_at,
    admin_id FK -> ADMINS.admin_id,
    UQ(shipment_id, transaction_type),
    composite FK (assignment_id,shipment_id)
       -> ASSIGNMENTS(assignment_id,shipment_id))
```

`?` = nullable. `UQ` = duy nhất. Một FK riêng tới `assignments.assignment_id` là **không bắt buộc** khi đã có composite FK cùng `shipment_id`; vẫn giữ FK riêng từ `payments.shipment_id` đến `shipments` cho giao dịch phí không có assignment. Không cần tạo hai FK trùng ý nghĩa.

## 3. Ma trận cardinality / participation cho Chen

**Cách đọc:** Ở cột "Phía A", `(0,N)` nghĩa là *một thể hiện A* có thể tham gia 0 đến nhiều lần liên kết; `(1,1)` nghĩa là phải tham gia đúng một lần. `TOTAL` nếu tối thiểu ≥ 1; `PARTIAL` nếu tối thiểu = 0.

| # | Liên kết (động từ) | Phía A | Phía B | Kiểu khái quát | Hiện thực trong SQL |
|---|---|---|---|---|---|
| 1 | CUSTOMER **gửi hàng** SHIPMENT | Customer `(0,N)` PARTIAL | Shipment `(1,1)` TOTAL | 1:N | `shipments.sender_customer_id NOT NULL` |
| 2 | SERVICE_TYPE **cung cấp** SHIPMENT | ServiceType `(0,N)` PARTIAL | Shipment `(1,1)` TOTAL | 1:N | `shipments.service_type_id NOT NULL` |
| 3 | SHIPMENT **có phân công** ASSIGNMENT | Shipment `(0,N)` PARTIAL | Assignment `(1,1)` TOTAL | 1:N | `assignments.shipment_id NOT NULL` |
| 4 | SHIPPER **nhận giao** ASSIGNMENT | Shipper `(0,N)` PARTIAL | Assignment `(1,1)` TOTAL | 1:N | `assignments.shipper_id NOT NULL` |
| 5 | VEHICLE **được dùng** ASSIGNMENT | Vehicle `(0,N)` PARTIAL | Assignment `(1,1)` TOTAL | 1:N | `assignments.vehicle_id NOT NULL` |
| 6 | SHIPMENT **ghi lịch sử** TRACKING_LOG | Shipment `(1,N)` TOTAL **sau tạo thành công** | TrackingLog `(1,1)` TOTAL | 1:N | FK + transaction tạo đơn kèm log đầu tiên |
| 7 | SHIPMENT **phát sinh** PAYMENT | Shipment `(0,3)` PARTIAL | Payment `(1,1)` TOTAL | 1:N, có giới hạn | `payments.shipment_id`, UQ `(shipment_id, transaction_type)` |
| 8 | ASSIGNMENT **gắn COD** PAYMENT-COD | Assignment `(0,2)` PARTIAL | Payment-COD `(1,1)` TOTAL | 1:N có điều kiện | Chỉ COD yêu cầu FK assignment; phải là `DELIVERED` |
| 9 | SHIPPER **dùng xe** VEHICLE (hiện tại) | Shipper `(0,1)` PARTIAL | Vehicle `(0,1)` PARTIAL | 1:1 tùy chọn | `shippers.vehicle_id` NULL + UNIQUE FILTERED |
| 10 | ADMIN **cập nhật** TRACKING_LOG | Admin `(0,N)` PARTIAL | TrackingLog `(1,1)` TOTAL | 1:N | `tracking_logs.admin_id NOT NULL` |
| 11 | ADMIN **xác nhận** PAYMENT | Admin `(0,N)` PARTIAL | Payment `(1,1)` TOTAL | 1:N | `payments.admin_id NOT NULL` |

**Lưu ý Chen:** PAYMENT-COD là *tập con theo điều kiện `transaction_type IN ('COD_COLLECTED','COD_REMITTED')`*, không phải thực thể/bảng mới. Đường `Assignment — Payment` được chú thích "chỉ giao dịch COD"; payment `SHIPPING_FEE` **không** tham gia quan hệ này. Vì quan hệ có điều kiện, dùng ghi chú cạnh hình thoi và CHECK/Service trong mô hình logic là chính xác hơn cố áp bản số 1:N vô điều kiện lên toàn bảng Payment.

## 4. Sơ đồ logic 9 bảng (Mermaid trên GitHub)

```mermaid
erDiagram
  ADMINS ||--o{ TRACKING_LOGS : "cap_nhat"
  ADMINS ||--o{ PAYMENTS : "xac_nhan"
  CUSTOMERS ||--o{ SHIPMENTS : "gui_hang"
  SERVICE_TYPES ||--o{ SHIPMENTS : "cung_cap"
  SHIPMENTS ||--o{ ASSIGNMENTS : "co_phan_cong"
  SHIPPERS ||--o{ ASSIGNMENTS : "nhan_giao"
  VEHICLES ||--o{ ASSIGNMENTS : "duoc_dung"
  SHIPMENTS ||--|{ TRACKING_LOGS : "ghi_lich_su"
  SHIPMENTS ||--o{ PAYMENTS : "phat_sinh"
  ASSIGNMENTS |o--o{ PAYMENTS : "chi_COD"
  SHIPPERS o|--o| VEHICLES : "dung_hien_tai"
```

**Mermaid chỉ minh họa hướng nối.** Bảng ở Mục 3 và sơ đồ Chen `.drawio` là nguồn chính xác cho `(0,3)`, `(0,2)`, participation và quan hệ COD có điều kiện.

## 5. Các ràng buộc quan trọng phải hiện thực trong DDL + Service

| Điều kiện | DB hỗ trợ                                                      | Service/transaction |
|---|----------------------------------------------------------------|---|
| Không trùng tài khoản/biển số/mã đơn/mã dịch vụ | PK, UNIQUE                                                     | Chuẩn hóa và hiển thị lỗi dễ hiểu |
| Chỉ một assignment ACTIVE cho mỗi shipment | UNIQUE filtered index `shipment_id WHERE status='ACTIVE'`      | Chặn thao tác nhầm trạng thái |
| Một xe không gán đồng thời hai shipper hiện tại | UNIQUE filtered index `shippers.vehicle_id WHERE vehicle_id IS NOT NULL` | Không cho đổi xe khi shipper còn đơn ACTIVE |
| Assignment phải thuộc cùng shipment với payment COD | Composite FK qua `(assignment_id,shipment_id)`                 | Kiểm tra đúng assignment có `DELIVERED` |
| Mỗi đơn tối đa một payment của từng transaction_type | UNIQUE `(shipment_id,transaction_type)`                        | Kiểm tra đủ điều kiện và xử lý bấm đúp |
| Mã hợp lệ, dương tiền/cân nặng | CHECK/NOT NULL                                                 | Validate ở Service + UI |
| Không nộp COD trước thu; số tiền thu/nộp đúng COD đã chốt | Không thực hiện được chỉ với CHECK một bảng                    | `PaymentService` cùng transaction, khóa/đọc lại |
| Shipper không quá số đơn, xe không quá tải | Không phải CHECK một dòng                                      | `DispatchService` khóa phù hợp shipper/xe, đếm/tổng lại ACTIVE |
| Mỗi lần chuyển có một log, mọi đơn mới có log đầu tiên | Không đảm bảo chỉ bằng FK                                      | Ghi cùng transaction, chỉ `TrackingService` ghi log |

Không lưu số đơn hiện tại, tổng tải, `cod_remaining`, `delivered_at` thành cột mới. Những dữ liệu này suy ra từ bản ghi gốc để bớt sai lệch.

## 6. Ghi chú về 3NF — không khẳng định quá mức

- Hồ sơ Customer/Shipper/Vehicle/ServiceType tách riêng; shipment dùng FK, không chép lịch sử shipper vào shipment. `tracking_logs` lưu từng sự kiện thay vì danh sách trạng thái trong một ô.
- `shipments.shipping_fee` là **giá đã chốt theo thời điểm tạo/sửa hợp lệ**, không phải bản sao phải cập nhật từ giá hiện hành của `service_types`.
- `shippers.vehicle_id` biểu diễn **xe hiện tại**; `assignments.vehicle_id` biểu diễn **xe đã dùng lúc phân công**, nên không thể thay một bên bằng bên còn lại.
- `payments` cố ý chứa cả `shipment_id` và (với COD) `assignment_id`, dù `assignment_id` xác định `shipment_id` qua `assignments`. Đây là **dư thừa có kiểm soát** để cho phép cùng bảng ghi phí (không có assignment) và COD, đồng thời áp composite FK chống gắn nhầm đơn. **Không nên tuyên bố máy móc rằng cả 9 bảng đều chuẩn 3NF tuyệt đối** khi chưa chứng minh các phụ thuộc hàm; ghi rõ ngoại lệ thiết kế có chủ đích.

## 7. Những gì KHÔNG làm trong Giai đoạn 1

- Không viết `sql/01_schema.sql` hoàn chỉnh hay chạy DDL (thuộc Giai đoạn 2).
- Không tự thay đổi giá, ngưỡng kg, số lần giao thất bại, dòng tiền COD, giới hạn một vai trò Admin.
- Không thêm bảng `payment_batches`, `cod_reconciliations`, `employees`, `recipients`, `vehicle_subtypes`.

## 8. Checklist nghiệm thu D02–D03

- [x] D02 đã chấp thuận: có **đủ 9 thực thể** và 11 mối liên kết khái niệm đã liệt kê; `Payment-COD` là phạm vi điều kiện, không phải bảng thứ 10.
- [x] Mỗi liên kết có min–max ở **cả hai phía**; kiểm tra `TOTAL/PARTIAL`.
- [ ] Khóa chính gạch chân ở sơ đồ thuộc tính; đầy đủ PK/FK trong mô hình quan hệ.
- [ ] Assignment lịch sử khác Assignment ACTIVE; báo cáo COD gắn đúng assignment DELIVERED.
- [x] Q01–Q06 đã được chủ dự án duyệt; không mở lại việc sinh mã/kiểu dữ liệu/service_area/batch cùng shipper.
- [ ] Chủ dự án duyệt riêng nội dung D03 cập nhật và phần phân tích chuẩn hóa bên dưới.

## 9. Phụ thuộc hàm và chuẩn hóa — phần bổ sung D03

FD (Functional Dependency — phụ thuộc hàm) X→Y nghĩa một giá trị X xác định duy nhất Y trong phạm vi quan hệ đang xét. Candidate key (khóa ứng viên) là tập tối thiểu xác định toàn bộ dòng. Superkey (siêu khóa) có thể chứa thuộc tính thừa. Đạt 3NF cần xét mọi FD liên quan, không chỉ nhìn khóa IDENTITY.

| Quan hệ | Khóa ứng viên/chính và FD điển hình | Nhận xét |
|---|---|---|
| admins | admin_id hoặc username → password_hash,is_active | Thuộc tính hồ sơ phụ thuộc khóa |
| customers | customer_id → name,phone,email,address,is_active,created_at | Không tự coi phone là khóa vì không UNIQUE |
| vehicles | vehicle_id hoặc plate_number → vehicle_type,capacity_kg,status | Đã tách hồ sơ xe khỏi assignment |
| shippers | shipper_id → name,phone,service_area,work_status,max_active_shipments,vehicle_id | vehicle_id nullable và unique có điều kiện không là khóa ứng viên toàn bảng |
| service_types | service_type_id hoặc service_code hoặc name → cấu hình giá | Các mã/tên UNIQUE là khóa ứng viên, không phải bắc cầu sai chỉ vì có nhiều khóa |
| shipments | shipment_id ↔ tracking_code; mỗi khóa → payload giao dịch | service_type_id không tự xác định shipping_fee vì có weight và thời điểm chốt; không tính lại phí cũ |
| assignments | assignment_id → shipment_id,shipper_id,vehicle_id,assigned_at,ended_at,status,end_reason | UQ(assignment_id,shipment_id) là superkey bổ trợ FK, không là khóa ứng viên tối thiểu vì assignment_id đã đủ |
| tracking_logs | tracking_id → shipment_id,old_status,new_status,note,changed_at,admin_id | shipment_id không xác định một sự kiện duy nhất |
| payments | payment_id hoặc (shipment_id,transaction_type) → dữ liệu payment | Không dùng reference_code làm khóa vì được phép lặp |

1NF: dữ liệu nguyên tử theo mô hình, không lưu danh sách shipper/log/payment trong một ô. 2NF/3NF của các bảng hồ sơ và shipment dựa trên các FD vừa nêu, không lưu thuộc tính hồ sơ hiện hành trùng trên bảng giao dịch.

**Ngoại lệ phải trình bày rõ:** trên các assignment đã đóng, end_reason xác định status (UNASSIGNED/CANCELED→CLOSED; DELIVERED/RETURNED→COMPLETED); đây là dư thừa phân loại không khóa. Giữ hai cột theo baseline và filtered index ACTIVE, dùng CHECK kết hợp bảo vệ đồng bộ. Không tuyên bố assignments 3NF thuần túy chỉ vì có PK đơn. Chưa tự tách bảng mã hoặc xóa status để đạt một tiêu chí học thuật.

Ở phần COD của payments có phụ thuộc có điều kiện assignment_id→shipment_id qua thực thể assignment; hai loại COD còn phải cùng amount. Giữ shipment_id nhằm dùng chung bảng phí/COD, UNIQUE theo đơn+loại và FK ghép. Với NULL và ràng buộc theo loại, không áp máy móc phép chứng minh FD cổ điển cho toàn bảng; đây là dư thừa được công bố/kiểm soát, không khẳng định BCNF. Nếu giảng viên yêu cầu 3NF tuyệt đối cho mọi phần, cần một quyết định riêng trước thay schema; số 9 bảng không tự là lý do tuyên bố sai về chuẩn hóa.

Địa chỉ/recipient/phí chốt là dữ liệu của **giao dịch** khác ngữ nghĩa hồ sơ hiện tại, không là lý do tự loại các cột này. Assignment.vehicle_id là xe đã gán khi giao; shipper.vehicle_id là xe hiện tại, không thay thế nhau.

## 10. Ràng buộc chuyển tiếp tới thiết kế vật lý

- Mọi FK NO ACTION, không cascade xóa lịch sử. Không có API DELETE shipment/assignment/log/payment.
- FK ghép COD chỉ chứng minh cùng đơn; status DELIVERED, amount đúng, có thu trước nộp và cùng assignment của hai payment vẫn do Service kiểm tra dưới khóa.
- Một shipment có tối thiểu 1 log sau commit, nhưng FK một chiều không tự cưỡng chế được; tạo shipment+log cùng transaction.
- CHECK assignments phải có end_reason IS NOT NULL trên mọi nhánh kết thúc; tránh chấp nhận UNKNOWN. Mọi miền mã đồng bộ enum/CHECK, dùng CANCELED chính xác.
- Tải/suất là aggregate nhiều dòng; hai unique filtered index không thay giao thức khóa cha trong api-contracts.md.
- tracking_code là computed theo Q02, không nhận trong INSERT/UPDATE payload; xác minh chỉ mục UNIQUE thường ở B02–B03, không chọn UUID hoặc chèn NULL để vá mã.
- Ngày giao/hoàn cho báo cáo lấy logs.changed_at; assignment.end_reason/shipper_id dùng quy trách nhiệm. Khuyến nghị kỹ thuật: Khi kết thúc assignment và ghi tracking log trong cùng transaction, sử dụng một giá trị thời điểm lấy từ SQL Server để bảo đảm nhất quán, đặc biệt tại thời điểm chuyển ngày.

