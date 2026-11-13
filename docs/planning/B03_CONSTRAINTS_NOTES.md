# B03 — Ràng buộc và index SQL Server

Ngày thực hiện: **12/11/2026**. Phạm vi: **B03, Implementation Plan v1.0 / Project Description v1.3**.

**Trạng thái: B03 đã hoàn thành và được chủ dự án chốt nghiệm thu ngày 12/11/2026.** Schema B02+B03 đã chạy thành công trên database thử nghiệm mới, tách biệt. Bộ kiểm thử đạt **153/153 ca: 45 hợp lệ, 108 bị từ chối đúng dự kiến; 0 FAIL; 0 transaction mở**. Chủ dự án đã chạy lại trong SSMS và xác nhận **153 PASS, 0 FAIL, 0 transaction mở**. Không thực hiện B04–B06.

## 1. Nguồn local và trạng thái trước khi sửa

- Làm trực tiếp trong `E:\Projects\Courier-Management-System`, không giải nén hoặc dùng schema từ ZIP.
- Nhánh lúc bắt đầu triển khai B03: `feature/b03-db-constraints`; HEAD lúc bắt đầu: `7ba491e`, `Merge pull request #8 from dtienndz26/feature/b02-sql-schema`.
- Ban đầu không có file tracked bị sửa. Có sẵn file untracked `docs/planning/CLASS_OWNERSHIP.md`; giữ nguyên.
- `sql/01_schema.sql` local ban đầu dài 7.875 byte, gồm 9 bảng, 71 cột, 9 IDENTITY, 11 DEFAULT và 1 computed column; chưa có PK/FK/UQ/CHECK/index B03.
- Đã đối chiếu Project Description v1.3, `Planning_v1.md`, `decisions.md`, `data-dictionary.md`, `business-rules.md`, `relational-model.md`, `api-contracts.md`, schema và `sql/B02_SCHEMA_NOTES.md`.
- Ghi chú B02 còn mô tả lần soạn từ ZIP và chưa kiểm thử. Đây là thông tin lịch sử; xác nhận mới của chủ dự án rằng B02 đã chạy trong SSMS trên `CourierManagementDB` là bối cảnh hiện hành. Không chỉnh lại báo cáo B02.
- Không fetch/pull để suy đoán phiên bản remote; “bản local mới nhất” ở đây là working tree trực tiếp của nhánh trên tại lúc thực hiện.
- Không reset, clean, checkout, stage, commit, push hoặc merge Git.

## 2. File bàn giao và bảo toàn B02

| File | Thay đổi |
|---|---|
| [sql/01_schema.sql](../../sql/01_schema.sql) | Giữ nguyên khai báo 9 bảng; thêm ràng buộc/index sau CREATE TABLE, trước COMMIT trong cùng transaction |
| [sql/tests/b03_constraints_tests.sql](../../sql/tests/b03_constraints_tests.sql) | Bộ kiểm thử độc lập cho database thử nghiệm trống |
| [B03_CONSTRAINTS_NOTES.md](B03_CONSTRAINTS_NOTES.md) | Báo cáo, kết quả, hướng dẫn và giới hạn xác minh |

Đã so sánh tất cả khối `CREATE TABLE` với baseline B02 tại commit `7ba491e` (`HEAD` lúc bắt đầu triển khai), bỏ qua comment: **giống hệt nhau**. Tên/thứ tự cột, kiểu/độ dài/precision/scale, NULL, IDENTITY, DEFAULT và biểu thức computed không đổi. Chỉ sửa các comment/thông báo trạng thái liên quan B03 và bổ sung DDL ràng buộc/index.

| Bảng | Số cột | PK |
|---|---:|---|
| admins | 4 | admin_id |
| customers | 7 | customer_id |
| vehicles | 5 | vehicle_id |
| service_types | 9 | service_type_id |
| shippers | 7 | shipper_id |
| shipments | 15 | shipment_id |
| assignments | 8 | assignment_id |
| tracking_logs | 7 | tracking_id |
| payments | 9 | payment_id |
| **Tổng** | **71** | **9 PRIMARY KEY** |

Schema là **script cài mới**, không phải migration cho database B02 hiện có. Các ALTER TABLE chỉ bổ sung constraint vào bảng vừa tạo trong cùng lần chạy. Script vẫn từ chối database hệ thống, transaction có sẵn hoặc đối tượng dự án trùng tên; không tự chuyển/tạo database, không DROP hay bỏ qua từng bảng.

## 3. Khóa chính, UNIQUE và FK

Tên PK: `PK_<table>` trên ID của từng bảng.

| UNIQUE constraint | Khóa |
|---|---|
| UQ_admins_username | admins(username) |
| UQ_vehicles_plate_number | vehicles(plate_number) |
| UQ_service_types_service_code | service_types(service_code) |
| UQ_service_types_name | service_types(name) |
| UQ_shipments_tracking_code | shipments(tracking_code), computed, UNIQUE thông thường |
| UQ_assignments_assignment_shipment | assignments(assignment_id, shipment_id) |
| UQ_payments_shipment_type | payments(shipment_id, transaction_type) |

Có **7 UNIQUE constraint**. Không đặt UNIQUE cho số điện thoại khách hàng hoặc `payments.reference_code`. Không lưu thêm mã KH/SP/XE.

| FOREIGN KEY | Bảng con → bảng cha |
|---|---|
| FK_shippers_vehicle | shippers.vehicle_id → vehicles.vehicle_id |
| FK_shipments_customer | shipments.sender_customer_id → customers.customer_id |
| FK_shipments_service_type | shipments.service_type_id → service_types.service_type_id |
| FK_assignments_shipment | assignments.shipment_id → shipments.shipment_id |
| FK_assignments_shipper | assignments.shipper_id → shippers.shipper_id |
| FK_assignments_vehicle | assignments.vehicle_id → vehicles.vehicle_id |
| FK_tracking_logs_shipment | tracking_logs.shipment_id → shipments.shipment_id |
| FK_tracking_logs_admin | tracking_logs.admin_id → admins.admin_id |
| FK_payments_shipment | payments.shipment_id → shipments.shipment_id |
| FK_payments_admin | payments.admin_id → admins.admin_id |
| FK_payments_assignment_shipment | payments(assignment_id, shipment_id) → assignments(assignment_id, shipment_id) |

Cả **11 FK** đều khai rõ `ON DELETE NO ACTION ON UPDATE NO ACTION`, tạo với `WITH CHECK`. Không thêm FK riêng `payments.assignment_id` vì FK ghép đã bảo vệ và D03 xác nhận không cần trùng lặp.

FK ghép bỏ qua việc kiểm tra cặp khi `assignment_id=NULL`; CHECK chỉ cho phép điều này với SHIPPING_FEE. FK riêng `payments.shipment_id` vẫn chặn phí trỏ đến đơn không tồn tại. UQ ghép assignments là khóa hỗ trợ FK, dù assignment_id đã có PK; không coi đây là khóa nghiệp vụ mới.

## 4. CHECK và xử lý NULL/UNKNOWN

Có **28 CHECK constraint**; các CHECK nhiều cột được gộp theo một bất biến, không cần một CHECK riêng cho mỗi biểu thức.

| Nhóm / tên CHECK | Điều được bảo vệ |
|---|---|
| CK_customers_required_text | name, phone, address không rỗng hoặc chỉ có dấu cách |
| CK_shippers_required_text | name, phone không rỗng hoặc chỉ có dấu cách |
| CK_shipments_required_text | recipient_name, recipient_phone, pickup_address, delivery_address, goods_description không rỗng hoặc chỉ có dấu cách |
| CK_vehicles_type / capacity / status | MOTORBIKE/VAN/TRUCK; capacity_kg > 0; ACTIVE/MAINTENANCE/INACTIVE |
| CK_shippers_work_status / max_active | ACTIVE/ON_LEAVE; max_active_shipments >= 1 |
| CK_service_types_code | STANDARD/EXPRESS/SAME_DAY |
| CK_service_types_base_fee / extra_fee / surcharge | base_fee > 0; extra_kg_fee, surcharge_amount >= 0 |
| CK_service_types_threshold / max_weight | threshold NULL hoặc > 0; max_weight_kg > 0 |
| CK_shipments_weight / shipping_fee / cod_amount | weight_kg > 0; shipping_fee > 0; cod_amount >= 0 |
| CK_shipments_status | Đúng tập 9 trạng thái đã chốt |
| CK_assignments_lifecycle | ACTIVE: thời điểm/lý do kết thúc NULL; CLOSED: UNASSIGNED/CANCELED; COMPLETED: DELIVERED/RETURNED; các nhánh kết thúc bắt buộc đủ thời điểm và lý do |
| CK_assignments_time | ended_at NULL hoặc >= assigned_at; cho phép bằng nhau |
| CK_tracking_logs_old_status / new_status | Miền 9 trạng thái; old_status có thể NULL |
| CK_tracking_logs_event | old_status NULL chỉ khi new_status=CHO_PHAN_CONG; nếu old_status có giá trị thì phải khác new_status |
| CK_payments_transaction_type / amount / method | Ba loại giao dịch; amount > 0; CASH/BANK_TRANSFER/E_WALLET |
| CK_payments_assignment | SHIPPING_FEE bắt buộc assignment NULL; cả hai loại COD bắt buộc NOT NULL |
| CK_payments_reference | CASH không bắt buộc mã; chuyển khoản/ví phải có mã sau LTRIM/RTRIM không rỗng |

Các tên rút gọn trong bảng dùng cùng tiền tố của tên đầu nhóm; tên đầy đủ nằm trong schema.

Những điểm tránh UNKNOWN:

- Nhánh CLOSED và COMPLETED kiểm tra **`end_reason IS NOT NULL`** trước/đồng thời với `IN`, cùng `ended_at IS NOT NULL`. Dùng `IN` đơn thuần sẽ không chặn NULL đúng cách.
- Mã tham chiếu dùng `NULLIF(LTRIM(RTRIM(reference_code)),N'') IS NOT NULL`, nên NULL, chuỗi rỗng và toàn dấu cách đều bị từ chối với BANK_TRANSFER/E_WALLET.
- Log chuyển trạng thái có nhánh `old_status IS NOT NULL` rõ ràng; không để `old_status <> new_status` với NULL làm lọt log tạo sai trạng thái.
- Các cột tiền/khối lượng/mã bắt buộc vẫn giữ NOT NULL từ B02. Ngưỡng phụ phí và thời điểm kết thúc cho phép NULL đúng ngữ nghĩa đã chốt.

So sánh chuỗi theo collation sẵn có của database; không tự đổi collation/cấu trúc cột. Service vẫn chuẩn hóa mã, trim chuỗi, kiểm tra điện thoại/email và các dạng whitespace/định dạng ngoài phạm vi LTRIM/RTRIM của CHECK đã chốt. Không hard-code bảng giá hoặc buộc cấu hình EXPRESS bằng công thức SQL mới.

## 5. Hai filtered unique index và tám index phụ

| Index | Khóa / bộ lọc |
|---|---|
| UX_assignments_active_shipment | UNIQUE (shipment_id) WHERE status='ACTIVE' |
| UX_shippers_current_vehicle | UNIQUE (vehicle_id) WHERE vehicle_id IS NOT NULL |
| IX_shipments_status_created | (status, created_at) |
| IX_assignments_shipper_status | (shipper_id, status) |
| IX_assignments_vehicle_status | (vehicle_id, status) |
| IX_tracking_logs_timeline | (shipment_id, changed_at, tracking_id) |
| IX_tracking_logs_status_changed | (new_status, changed_at) |
| IX_payments_type_recorded | (transaction_type, recorded_at) |
| IX_payments_assignment_type | (assignment_id, transaction_type) |
| IX_customers_phone | (phone), không UNIQUE |

Tổng **26 index** trên 9 bảng: 9 hỗ trợ PK + 7 hỗ trợ UQ + 2 filtered UNIQUE + 8 index phụ. Đã đọc metadata thực tế để kiểm tra tên, thứ tự khóa, uniqueness và filter. Không thêm initial-log filtered index vì D04 chưa chốt yêu cầu đó.

## 6. Kiểm thử thực tế và bằng chứng

Môi trường chạy ngày 12/11/2026:

- SQL Server local default instance, kết nối `localhost` bằng Windows Authentication qua `sqlcmd`; ProductVersion **17.0.1000.7**.
- Database thử nghiệm mới tạo: **`CourierManagement_B03_Test_20261112_01`**, collation **Vietnamese_CI_AS**, compatibility level **170**.
- `01_schema.sql`: chạy thành công, thông báo `B02+B03: Da tao 9 bang / 71 cot cung rang buoc va index. Khong co du lieu mau B04.`
- Metadata: 9 bảng/71 cột, 9 IDENTITY của bảng người dùng, 11 DEFAULT, 1 computed, 9 PK, 7 UQ, 11 FK, 28 CHECK, 2 filtered UNIQUE, 8 index phụ. FK/CHECK đều enabled/trusted, mọi FK NO ACTION.
- Computed `tracking_code`: `varchar(20)`, `is_nullable=1`, `is_persisted=0`, `IsDeterministic=1`, `IsPrecise=1`; đã tạo UNIQUE thành công. Metadata nullable=1 không đổi quyết định Q02/N*: giá trị sinh từ ID NOT NULL. Ca ID 2000000000 cho đúng `VD2000000000`.

Kết quả cuối của script:

```text
total_cases passed failed open_transactions
153         153    0      0
PASS: B03 constraints; all test rows rolled back; no open transaction.
```

| Nhóm ca | Nội dung kiểm tra |
|---|---|
| PK | INSERT trùng ID của cả 9 bảng, dùng IDENTITY_INSERT có bật/tắt trong TRY/CATCH |
| UQ | Trùng username, biển số, code/name dịch vụ, cả ba loại payment; tracking_code kiểm tra UNIQUE bằng metadata và biểu thức sinh mã; UQ ghép assignments được FK sử dụng |
| FK | Tất cả FK đơn với ID không tồn tại; FK ghép với assignment không tồn tại hoặc hai ID tồn tại nhưng khác shipment, cho cả COD_COLLECTED và COD_REMITTED |
| NO ACTION | Xóa customer có đơn, xóa assignment có COD, đổi shipment của assignment đã được COD tham chiếu đều bị chặn |
| Filtered index | Chặn INSERT/UPDATE trùng ACTIVE; nhiều lịch sử đóng hợp lệ; đóng rồi phân công mới; chặn INSERT/UPDATE cùng xe hiện tại; nhiều NULL và bàn giao xe hợp lệ |
| CHECK số/enum | Giá trị âm/0, biên hợp lệ, ba code dịch vụ, loại/trạng thái xe, shipper, 9 trạng thái đơn, mã payment/log sai |
| CHECK liên cột | Đủ bốn cặp kết thúc assignment; NULL lý do/thời điểm; cặp trạng thái/lý do sai; thời điểm đảo; log tạo sai, old=new |
| CHECK payment | Phí có assignment, COD thiếu assignment; mã tham chiếu NULL/rỗng/toàn dấu cách bị chặn; CASH tùy chọn mã, chuyển khoản/ví hợp lệ, reference lặp được chấp nhận |
| B02 | DEFAULT, computed ID lớn; khai báo cột được đối chiếu tĩnh nguyên vẹn với HEAD |

Mỗi ca tạo dữ liệu phụ thuộc hợp lệ riêng trong transaction; cờ fixture_ready phân biệt lỗi chuẩn bị dữ liệu với lỗi đang kiểm tra. Lỗi được bắt **bên trong batch động** để truyền kết quả về đúng; sau đó luôn rollback và mới lưu kết quả vào biến bảng. Không tạo procedure, trigger hay bảng test thường trú. `XACT_ABORT OFF` chỉ dùng trong bộ kiểm thử để chủ động xử lý lỗi dự kiến; khôi phục trạng thái ban đầu khi chạy xong. Schema vẫn dùng XACT_ABORT ON.

Ca âm chỉ PASS khi đúng mã lỗi (547 cho FK/CHECK, 2627 cho PK/UQ, 2601 cho filtered UNIQUE) và tên ràng buộc/index dự kiến. Riêng mã transaction_type không hợp lệ đồng thời vi phạm CHECK miền và CHECK điều kiện assignment, nên chấp nhận lỗi CHECK thuộc nhóm `CK_payments_`. Nếu dữ liệu sai được chấp nhận, lỗi khác xuất hiện hoặc fixture thất bại, ca đó FAIL và cuối script THROW 51004; `sqlcmd -b` trả lỗi. Lỗi dự kiến không bị phát lại thành lỗi toàn script.

Trong quá trình hoàn thiện bộ kiểm thử đã sửa hai vấn đề của chính bộ chạy: giới hạn đếm IDENTITY vào bảng người dùng (loại bảng nội bộ SQL Server) và bắt lỗi trong batch động để OUTPUT không mất khi THROW. Số liệu 153/153 ở trên là lần chạy sau các sửa này.

Không kết nối ghi, DROP hay dựng lại `CourierManagementDB`. Database thử nghiệm được giữ lại để chủ dự án kiểm tra, chỉ chứa schema; các IDENTITY có thể tăng dù dữ liệu rollback. Không reseed và không yêu cầu ID liên tục. Dữ liệu test và hash giả chỉ nằm trong transaction rollback, không phải seed B04 hoặc tài khoản đăng nhập demo.

### 6.1. Xác nhận nghiệm thu của chủ dự án

Ngày **12/11/2026**, chủ dự án xác nhận đã chạy lại bộ kiểm thử trong SSMS theo hướng dẫn trên database thử nghiệm `CourierManagement_B03_Test_20261112_01`, với kết quả:

| Nội dung | Kết quả được chủ dự án xác nhận |
|---|---|
| Ca PASS | 153 |
| Ca FAIL | 0 |
| Transaction còn mở | 0 |
| Quyết định | **Chốt nghiệm thu B03** |

Đây là kết quả chạy lại do chủ dự án báo cáo, bổ sung cho lần kiểm thử qua `sqlcmd` ở trên; không phải một lần chạy SQL mới trong lượt cập nhật báo cáo này. Phạm vi nghiệm thu là schema/ràng buộc/index B03, bảo toàn cấu trúc B02; các giới hạn ở mục 8 vẫn giữ nguyên.

Lúc cập nhật biên bản, working tree local đang ở nhánh `develop`, HEAD `c792200` (`add class structure`), không có thay đổi chưa commit trước khi sửa. Lượt cập nhật này chỉ sửa báo cáo, không đổi nhánh, không chạy SQL hoặc tác động `CourierManagementDB`, không commit/push Git và chưa bắt đầu B04–B06.

## 7. Chạy lại trong SSMS

1. Kết nối SQL Server local. Tạo **một database mới** có tên dạng `CourierManagement_B03_Test_<hậu_tố_mới>`, ví dụ `CourierManagement_B03_Test_Review01`. Không dùng `CourierManagementDB`.
2. Mở cửa sổ query mới, chọn database thử nghiệm trống ở danh sách database. Chạy **toàn bộ** `sql/01_schema.sql` một lần. File không có GO và không tự chọn database.
3. Trong database thử nghiệm đó, chạy **toàn bộ** `sql/tests/b03_constraints_tests.sql`. Không chạy từng ca tách rời vì chúng dùng dữ liệu/biến của bộ chạy.
4. Xem bảng kết quả: tất cả PASS; tổng `153 / 153 / 0 / 0`; cuối Messages có thông báo PASS và dữ liệu đã rollback. Nếu có FAIL, xem `label`, `expected_error`, `actual_error`, `expected_object`, `detail`.
5. Có thể chạy lại riêng bộ test trên database thử nghiệm đã dựng schema và không có dữ liệu. Không chạy lại schema trên đó: schema sẽ từ chối vì bảng đã tồn tại. Để thử cài mới, tạo database thử nghiệm khác; không cần DROP database nào.

Tùy chọn chạy bằng terminal từ thư mục project, với tên database thử nghiệm đã tự tạo:

```powershell
sqlcmd -S localhost -E -C -d CourierManagement_B03_Test_Review01 -b -i sql/01_schema.sql
sqlcmd -S localhost -E -C -d CourierManagement_B03_Test_Review01 -b -i sql/tests/b03_constraints_tests.sql
```

`-E` dùng Windows Authentication; `-C` dành cho kết nối local/lab có chứng chỉ tự ký. Mỗi file thiết lập các SET option cần thiết cho computed/filtered index. Không thêm cấu hình JDBC trong B03.

Bộ test tự chặn database không theo tiền tố thử nghiệm, database có dữ liệu và cửa sổ có transaction mở. Dùng cửa sổ mới để tránh thiết lập phiên khác ảnh hưởng kiểm thử.

## 8. Ranh giới và điểm chưa xác minh

Các constraint/index chỉ bảo vệ miền dữ liệu, từng dòng, tính duy nhất và tham chiếu. Những điều sau vẫn thuộc Service/transaction Java theo D03/D04/D06:

- Thu COD chỉ sau DA_GIAO và assignment COMPLETED/DELIVERED; thu trước nộp; số tiền bằng phí/COD đã chốt; hai payment COD cùng assignment giao thành công.
- Tất cả đơn trong lượt nộp COD cùng shipper, toàn phần và commit/rollback cả lượt.
- Tổng tải xe, số đơn ACTIVE, xe hiện tại khớp xe lúc phân công, trạng thái khả dụng và hạn chế loại xe/dịch vụ.
- Ma trận chuyển trạng thái, tối đa ba lần thất bại, giữ đúng lịch sử, có đủ log đầu tiên và log khớp trạng thái đơn.
- Bất biến lịch sử không sửa/xóa qua ứng dụng, nguồn thời gian SQL Server, đồng bộ timestamp nhiều bảng và UTC+7 khi demo.

Chưa kiểm thử Java/JDBC, cạnh tranh nhiều kết nối, hiệu năng index, luồng end-to-end hay chạy lại trên máy thành viên khác/phiên bản SQL Server cũ. B03 không xác nhận hoàn thành các phần này và không triển khai B04–B06. Cú pháp hướng SQL Server 2012+ được giữ, nhưng kết quả thực tế ở đây chỉ xác minh trên phiên bản **17.0.1000.7** nêu trên. Chưa kiểm tra riêng múi giờ cấu hình SQL Server; timestamp/default B02 không bị thay đổi.

## 9. Nguồn kỹ thuật đối chiếu

- [Microsoft Learn — UNIQUE và CHECK](https://learn.microsoft.com/en-us/sql/relational-databases/tables/unique-constraints-and-check-constraints): CHECK có thể chấp nhận UNKNOWN; đây là lý do các nhánh nullable dùng IS NULL/IS NOT NULL rõ ràng.
- [Microsoft Learn — Indexes on computed columns](https://learn.microsoft.com/en-us/sql/relational-databases/indexes/indexes-on-computed-columns): tính xác định, độ chính xác và SET option khi tạo/ghi dữ liệu có computed index.
- [Microsoft Learn — Create filtered indexes](https://learn.microsoft.com/en-us/sql/relational-databases/indexes/create-filtered-indexes): bộ lọc áp dụng cho hai index trên cột thường; tracking_code dùng UNIQUE không filtered.

Các nguồn trên giải thích cơ chế SQL Server; thiết kế nghiệp vụ vẫn theo tài liệu local đã chốt và xác nhận của chủ dự án.
