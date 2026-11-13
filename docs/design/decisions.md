# D01 — Quyết định thiết kế và phạm vi (Courier v1.3)

> **Trạng thái:** **Q01–Q06 đã được chủ dự án phê duyệt ngày 11/11/2026**; D01 chờ lưu phiên bản chính thức vào repository để nghiệm thu. Ngày soạn gốc: 08/11/2026.  
> **Nguồn ưu tiên:** `Courier_Management_System_Project_Description_v1.3_SQLServer.md` (sau đây gọi là *Đặc tả v1.3*).  
> **Nguyên tắc:** Không đổi nghiệp vụ đã chốt; không thêm bảng thứ 10 hoặc luồng phức tạp.

## A. Điều đã nêu rõ trong đặc tả v1.3 — giữ nguyên

| ID | Quy tắc | Nguồn v1.3 | Hệ quả thiết kế |
|---|---|---|---|
| R01 | Java Swing + JDBC + Microsoft SQL Server; nhóm 4, chỉ loại tài khoản Admin | 0.1, 1.4 | Không thêm phân quyền đa vai trò hay ứng dụng riêng cho shipper |
| R02 | 9 menu và 9 bảng (`admins`, `customers`, `shippers`, `vehicles`, `service_types`, `shipments`, `assignments`, `tracking_logs`, `payments`) | 0.1, 6 | Không tạo thêm bảng cho đối soát, dòng lịch sử hay Java subtype |
| R03 | Mỗi đơn có một người gửi; người nhận nhập theo đơn | 5.3, 5.6 | FK `sender_customer_id`, không tạo bảng recipients |
| R04 | Tên/SĐT người gửi JOIN từ hồ sơ hiện tại; `pickup_address` giữ riêng trên đơn | 2.2 | Không thêm snapshot người gửi |
| R05 | Chỉ đổi thông tin đơn khi `CHO_PHAN_CONG`; nếu đang `DA_PHAN_CONG` phải bỏ gán; không đổi người gửi sau tạo | 5.6 | Cấm sửa/hủy sau khi lấy hàng |
| R06 | Tính phí qua Standard / Express / Same-day Strategy; giá/ngưỡng từ `service_types`; phí chốt lưu ở đơn | 5.6, 7.4 | Không tạo bảng giá thứ hai; không tính lại đơn cũ |
| R07 | Phí vận chuyển > 0; không có miễn phí/hoàn phí trong MVP | 5.6, 5.9 | `shipping_fee > 0`, `base_fee > 0` |
| R08 | Xe máy nhận tối đa 20 kg/kiện; truck không nhận SAME_DAY; tổng tải các assignment ACTIVE không vượt capacity | 5.5, 7.2 | `Vehicle.supportsShipment`; tổng tải kiểm tra trong `DispatchService` |
| R09 | Shipper dùng 0..1 xe hiện tại; xe có 0..1 shipper hiện tại | 5.4, 6.4 | `shippers.vehicle_id` nullable + UNIQUE filtered |
| R10 | Một đơn có nhiều assignment lịch sử nhưng tối đa một ACTIVE | 5.7, 6.4 | UNIQUE filtered trên `assignments.shipment_id` WHERE ACTIVE |
| R11 | Giao lại sau thất bại trên **cùng assignment/shipper/xe**, tối đa 3 lần ghi nhận giao thất bại | 5.8 | Không thêm assignment mới cho mỗi lần thử |
| R12 | Vận đơn kết thúc: `DA_GIAO` -> `COMPLETED/DELIVERED`; `DA_HOAN_HANG` -> `COMPLETED/RETURNED`; hủy -> `CLOSED/CANCELED` (khi đã phân công) | 5.8 | Đóng assignment + thay trạng thái + ghi tracking trong một transaction |
| R13 | Tracking do Admin cập nhật; sự kiện tạo đơn có `old_status=NULL`, `new_status=CHO_PHAN_CONG` | 5.6, 5.8 | Mỗi đơn có ít nhất một log sau khi tạo thành công |
| R14 | Thanh toán có 3 mã: CASH, BANK_TRANSFER, E_WALLET (ghi nhận thủ công) | 5.9 | Chuyển khoản/ví cần `reference_code` không rỗng |
| R15 | COD người nhận trả **cho shipper**; shipper bàn giao chi nhánh; không xử lý COD chuyển thẳng về chi nhánh | 5.9 | Giữ một mô hình công nợ shipper, không thêm luồng đối soát riêng |
| R16 | Mỗi đơn nhiều nhất một payment mỗi loại SHIPPING_FEE / COD_COLLECTED / COD_REMITTED, toàn phần | 5.9, 6.3 | UNIQUE `(shipment_id, transaction_type)`; không có trả từng phần |
| R17 | Payment COD phải gắn đúng assignment DELIVERED; hai bản ghi COD cùng assignment; fee không cần assignment | 5.9, 6.3 | Composite FK `(assignment_id, shipment_id)`; kiểm tra DELIVERED bằng Service |
| R18 | `recorded_at` do SQL Server ghi, theo giờ VN ở môi trường demo; đối soát lọc theo ngày ghi nhận `COD_COLLECTED`, tiền nộp tính đến lúc xem | 2.2, 3.3, 5.9 | Không cho Admin sửa mốc ngày; báo cáo nộp chậm vẫn quy kỳ thu cũ |
| R19 | Đơn DA_GIAO, COD >0 nhưng chưa có COD_COLLECTED phải liệt kê riêng | 5.9, 5.10 | Không nhầm số dư COD = 0 với đã thu/đã nộp |
| R20 | Giao dịch tiền đã xác nhận không sửa/xóa trong MVP; có hộp thoại xác nhận trước lưu | 5.9 | UI chỉ xác nhận, lịch sử không sửa |
| R21 | UI -> Service -> DAO -> SQL Server; transaction nhiều bảng dùng chung Connection | 3.2, 7.5 | DAO không tự commit trong transaction do Service quản lý |
| R22 | State Pattern và View/Stored Procedure/Trigger không bắt buộc | 0.2, 7.7, 8.14 | Enum + `TrackingService`; không tự thêm pattern |

## B. Bộ mã dùng chung (mức mã hóa thiết kế — **đề xuất**, trừ mã đã ghi cụ thể trong v1.3)

| Lĩnh vực | Giá trị dùng thống nhất | Mức chắc chắn |
|---|---|---|
| `ShipmentStatus` | `CHO_PHAN_CONG`, `DA_PHAN_CONG`, `DA_LAY_HANG`, `DANG_GIAO`, `DA_GIAO`, `GIAO_THAT_BAI`, `CHO_HOAN_HANG`, `DA_HOAN_HANG`, `DA_HUY` | **Đã xác định** ở 5.8 |
| `AssignmentStatus` | `ACTIVE`, `CLOSED`, `COMPLETED` | **Đã xác định** ở 5.8 |
| `AssignmentEndReason` | `UNASSIGNED`, `CANCELED`, `DELIVERED`, `RETURNED` | **Đã xác định** ở 5.8 |
| `TransactionType` | `SHIPPING_FEE`, `COD_COLLECTED`, `COD_REMITTED` | **Đã xác định** ở 5.9 |
| `PaymentMethodCode` | `CASH`, `BANK_TRANSFER`, `E_WALLET` | **Đã xác định** ở 5.9 |
| `ServiceCode` | `STANDARD`, `EXPRESS`, `SAME_DAY` | **Đã xác định** ở 5.6 |
| `VehicleType` | `MOTORBIKE`, `VAN`, `TRUCK` | **Đề xuất mã**, loại xe đã xác định ở 5.5 |
| `VehicleStatus` | `ACTIVE`, `MAINTENANCE`, `INACTIVE` | **Đề xuất mã**, ý nghĩa đã xác định ở 5.5 |
| `ShipperWorkStatus` | `ACTIVE`, `ON_LEAVE` | **Đề xuất mã**, ý nghĩa đã xác định ở 5.4 |

**Quy tắc ưu tiên:** Java enum và SQL CHECK phải có cùng tập mã; không lưu chuỗi tiếng Việt làm mã trạng thái trong DB. UI dịch mã sang nhãn tiếng Việt.

## C. Ma trận vòng đời vận đơn — assignment (đã có trong v1.3)

| Shipment | Assignment đang hiệu lực | Kết thúc assignment |
|---|---|---|
| `CHO_PHAN_CONG` | 0 | Assignment trước có thể `CLOSED/UNASSIGNED` |
| `DA_PHAN_CONG`, `DA_LAY_HANG`, `DANG_GIAO` | Đúng 1 `ACTIVE` | Chưa có |
| `GIAO_THAT_BAI`, `CHO_HOAN_HANG` | Đúng 1 `ACTIVE` | Chưa có; tiếp tục chiếm suất và tải |
| `DA_GIAO` | 0 | `COMPLETED/DELIVERED` |
| `DA_HOAN_HANG` | 0 | `COMPLETED/RETURNED` |
| `DA_HUY` | 0 | `CLOSED/CANCELED` nếu đã phân công |

- `ACTIVE`: `ended_at IS NULL AND end_reason IS NULL`.
- `CLOSED`: `ended_at IS NOT NULL`; `end_reason IN (UNASSIGNED,CANCELED)`.
- `COMPLETED`: `ended_at IS NOT NULL`; `end_reason IN (DELIVERED,RETURNED)`.
- Chính sách chuyển trạng thái là nguồn tập trung tại `TrackingService`; `ShipmentService`/`DispatchService` không tự tạo bảng chuyển riêng.

### Chuyển trạng thái và màn hình sở hữu

| Từ | Sang | Màn hình gọi thao tác |
|---|---|---|
| `CHO_PHAN_CONG` | `DA_PHAN_CONG` | Dispatch |
| `CHO_PHAN_CONG` | `DA_HUY` | Shipment |
| `DA_PHAN_CONG` | `DA_LAY_HANG` | Tracking |
| `DA_PHAN_CONG` | `CHO_PHAN_CONG` | Dispatch (bỏ gán) |
| `DA_PHAN_CONG` | `DA_HUY` | Shipment |
| `DA_LAY_HANG` | `DANG_GIAO` | Tracking |
| `DANG_GIAO` | `DA_GIAO` / `GIAO_THAT_BAI` | Tracking |
| `GIAO_THAT_BAI` | `DANG_GIAO` (nếu số thất bại <3) / `CHO_HOAN_HANG` | Tracking |
| `CHO_HOAN_HANG` | `DA_HOAN_HANG` | Tracking |

## D. Quyết định triển khai Q01–Q06 (đã duyệt ngày 11/11/2026)

| ID | Quyết định được phê duyệt | Mức ưu tiên | Trạng thái và lưu ý triển khai |
|---|---|---|---|
| Q01 | Mã xe/shipper/khách hàng trong UI hiển thị từ ID (`XE12`, `SP5`, `KH7`); không lưu thêm cột mã nghiệp vụ | Thấp | **ĐÃ DUYỆT**; chỉ `shipments` có cột `tracking_code` |
| Q02 | `tracking_code` của shipments được tính tự động từ `shipment_id` (computed column `VD` + mã số) thay vì cho nhập tay; xác minh cú pháp SQL Server khi viết DDL | Trung bình | **ĐÃ DUYỆT về nguyên tắc**; kiểm thử cú pháp/khả năng tạo chỉ mục UNIQUE ở B02–B03 trước khi chốt DDL |
| Q03 | Dùng kiểu dữ liệu, độ dài `NVARCHAR`/`VARCHAR`, NULL và index phụ trong `data-dictionary.md` làm baseline cho `01_schema.sql` | Trung bình | **ĐÃ DUYỆT**; chỉ điều chỉnh khi phát hiện vấn đề kỹ thuật và cập nhật lại tài liệu |
| Q04 | Một role Admin, seed một tài khoản demo dùng mật khẩu đã băm; không làm màn hình tạo tài khoản Admin | Thấp | **ĐÃ DUYỆT**; không commit mật khẩu DB/secrets; tránh dùng mật khẩu demo thật trong môi trường khác |
| Q05 | `service_area` là trường tùy chọn, chỉ để tham khảo | Thấp | **ĐÃ DUYỆT**; không chặn tự động phân công theo khu vực trong MVP |
| Q06 | Phí/COD dùng một phương thức xác nhận trên form; các giao dịch `COD_REMITTED` trong một lượt chọn phải cùng shipper | Trung bình | **ĐÃ DUYỆT**; mỗi vận đơn nộp toàn phần, tất cả các dòng cùng lượt nằm trong một transaction |

> **Biên bản quyết định:** Chủ dự án xác nhận chốt **toàn bộ Q01–Q06 ngày 11/11/2026**. Đây là các lựa chọn triển khai chính thức để viết DDL và Service theo v1.3. Việc xác minh kỹ thuật ở B02–B03 không làm thay đổi quyết định về nghiệp vụ; nếu phải đổi cách triển khai, cập nhật tài liệu và thống nhất lại trước khi merge.

## E. Quy tắc tránh tự mở rộng

- Không thêm `employees`, `vehicle_subtypes`, `recipients`, `cod_reconciliations`, `payment_batches`, `shipment_statuses` thành bảng mới.
- Không thêm `cod_status`, `active_shipments_count`, `remaining_capacity`, `delivered_at` vào DB chỉ để hiển thị báo cáo: suy ra bằng truy vấn.
- Không thêm chuyển shipper sau khi lấy hàng, COD trả trực tiếp chi nhánh, hoàn phí/hoàn COD, nộp COD từng phần, GPS hoặc kiểm tra hạn giao Same-day.
- Nếu bất kỳ thành viên cần đổi schema hoặc mã enum, phải gửi PR kèm cập nhật tài liệu liên quan và test.


## F. Git Workflow chính thức của nhóm (cập nhật sau bản Implementation Plan v1.0)

- `main`: phiên bản ổn định để demo/bàn giao.
- `develop`: nhánh tích hợp và kiểm thử của nhóm.
- `feature/*`, `fix/*`, `docs/*`: nhánh để triển khai tính năng, sửa lỗi, viết tài liệu, tạo từ `develop` mới nhất.
- Quy trình: **tạo nhánh từ `develop` → commit/push → Pull Request vào `develop` → người tạo PR kiểm tra build, chạy chức năng, kiểm tra xung đột và có thể tự merge nếu quy tắc repository cho phép**. Không yêu cầu reviewer hay approval chéo.
- Sau khi phiên bản tích hợp đã kiểm thử đạt, tạo PR từ `develop` vào `main`. Không push trực tiếp lên `main`/`develop`; không commit secrets.
- Mục này **thay thế quy ước cũ tại Mục 5 trong Implementation Plan v1.0** (PR vào `main`, bắt buộc review). Các giai đoạn D01–D06 và B01–B06 của kế hoạch vẫn giữ nguyên.

## G. Trạng thái nghiệm thu D01

- [x] Xác nhận phạm vi và quy tắc nguồn R01–R22 theo đặc tả v1.3.
- [x] Chủ dự án chốt Q01–Q06 (11/11/2026).
- [x] Ghi nhận Git Workflow `feature/*` → `develop` → `main` không bắt buộc reviewer.
- [ ] Lưu file `docs/design/decisions.md` phiên bản này trên GitHub theo nhánh `docs/*`, PR vào `develop` và merge thành công.
- [ ] Đánh dấu D01 Done trên bảng tiến độ sau khi file chính thức có trong `develop`.
