# COURIER MANAGEMENT SYSTEM
## Kế hoạch phân công công việc cho nhóm 4 thành viên

> **Phiên bản kế hoạch:** 1.0 — lập theo **Project Description v1.2 / SQL Server**  
> **Ngày lập:** 03/11/2026  
> **Đồ án:** Kết thúc học phần Lập trình hướng đối tượng (OOP) + Cơ sở dữ liệu (Database)  
> **Công nghệ chính thức:** **Java + Java Swing + JDBC + Microsoft SQL Server (T-SQL)**  
> **Quy mô:** 4 thành viên; **một loại tài khoản Admin**  
> **Phạm vi:** 9 phân hệ nghiệp vụ, 9 bảng dữ liệu dự kiến; không mở rộng vai trò hoặc tích hợp thanh toán thật.

**Tài liệu gốc để đối chiếu:** `Courier_Management_System_Project_Description_v1.2_SQLServer.md`. Nếu có khác biệt về nghiệp vụ, ưu tiên xác nhận lại với cả nhóm và cập nhật cả hai tài liệu. Những công thức tính phí, giới hạn trọng lượng và số lần giao thất bại trong v1.2 là **quy ước mô phỏng cần nhóm phê duyệt**, không phải quy định thực tế của hãng chuyển phát.

---

## 1. Nguyên tắc chia công việc

1. **Chia theo chức năng hoàn chỉnh (vertical slice):** Người phụ trách chính chịu trách nhiệm từ `JPanel/JDialog` → `Service` → `DAO` → SQL Server → kiểm thử, thay vì một người chỉ làm UI và một người chỉ làm Database.
2. **Mỗi phần chỉ có một người chịu trách nhiệm chính (owner)**, nhưng code phải được người khác review trước khi merge.
3. **Database là tài sản chung:** Cả nhóm thiết kế ERD/9 bảng; mọi thay đổi schema phải thống nhất qua Pull Request (PR). Không chia thành 4 cơ sở dữ liệu riêng.
4. **Không viết trùng nghiệp vụ:** Một nơi quyết định cách tính phí, một nơi quyết định trạng thái hợp lệ, một nơi ghi tracking, một nơi tính đối soát COD.
5. **Không giao việc theo tên cá nhân khi chưa được nhóm xác nhận:** Điền tên thật vào bảng phân công sau cuộc họp đầu tiên.
6. **Giữ phạm vi v1.2:** 9 phân hệ; 9 bảng `admins`, `customers`, `shippers`, `vehicles`, `service_types`, `shipments`, `assignments`, `tracking_logs`, `payments`.

### 1.1. Bảng phân công nhanh

| Thành viên | Họ tên (nhóm điền) | Cụm chức năng phụ trách | Bảng DB chủ trì | Trọng tâm OOP/Database |
|---|---|---|---|---|
| **TV1** | `[Họ và tên]` | Nền tảng ứng dụng, đăng nhập, Dashboard, Khách hàng, **Báo cáo** | `admins`, `customers`; truy vấn báo cáo từ các bảng khác | `BaseManagementPanel`, Swing, JDBC cấu hình chung, `JOIN/GROUP BY/SUM` |
| **TV2** | `[Họ và tên]` | Shipper, Phương tiện, **Điều phối** | `shippers`, `vehicles`, `assignments` | `Employee → Shipper`, `Vehicle → Motorbike/Van/Truck`, transaction, filtered unique index |
| **TV3** | `[Họ và tên]` | Vận đơn, Loại dịch vụ, **Tính phí** | `shipments`, `service_types` | Strategy, Factory, đa hình, dữ liệu `DECIMAL`/`BigDecimal` |
| **TV4** | `[Họ và tên]` | **Tracking**, thu phí, thu/nộp COD, **Đối soát** | `tracking_logs`, `payments` | `PaymentMethod` interface, trạng thái, transaction, composite FK |

**Thay đổi so với bảng gợi ý trong đặc tả v1.2:** Chuyển **`ReportPanel` sang TV1** để giảm tải cho TV4. TV4 **cung cấp và kiểm thử dữ liệu đối soát COD**, TV1 hiển thị các chỉ số đó trên màn hình Báo cáo tổng hợp. Hai người sử dụng cùng quy tắc tính, không tạo hai công thức khác nhau.

### 1.2. Phân bổ 9 phân hệ

| Phân hệ | Người chịu trách nhiệm chính | Phối hợp |
|---|---|---|
| 1. Dashboard | TV1 | TV3: số liệu vận đơn; TV4: phí/COD |
| 2. Quản lý khách hàng | TV1 | TV3: chọn khách hàng gửi khi tạo đơn |
| 3. Quản lý shipper | TV2 | TV4: dữ liệu shipper trong lịch sử/COD |
| 4. Quản lý phương tiện | TV2 | TV3: quy tắc giới hạn hàng hóa/dịch vụ |
| 5. Quản lý vận đơn | TV3 | TV1: khách hàng; TV2: phân công; TV4: trạng thái, thanh toán |
| 6. Điều phối | TV2 | TV3: trạng thái/trọng lượng; TV4: tracking/đóng phân công |
| 7. Theo dõi vận đơn | TV4 | TV2: `assignments`; TV3: `shipments` |
| 8. Thanh toán/COD | TV4 | TV2: assignment đã giao thành công; TV1: báo cáo |
| 9. Báo cáo thống kê | TV1 | TV2: shipper; TV3: vận đơn; TV4: COD |

**Chức năng nền tảng không tính vào 9 menu:** `LoginFrame`, `MainFrame`, `DBConnection`, cấu trúc dự án và cấu hình chạy — TV1 chủ trì, cả nhóm sử dụng.

---

## 2. Thành viên 1 — Nền tảng, Khách hàng, Dashboard và Báo cáo

### 2.1. Phạm vi công việc

| Mã | Công việc cụ thể | Sản phẩm |
|---|---|---|
| TV1-01 | Dựng project Java, package thống nhất, cấu hình Maven/Gradle nếu nhóm chọn, kết nối JDBC SQL Server qua `mssql-jdbc` | Project chạy được và `DBConnection`/connection provider dùng chung |
| TV1-02 | Tạo `LoginFrame`, xử lý đăng nhập/đăng xuất, xác thực mật khẩu băm (ví dụ BCrypt) | Đăng nhập đúng/sai có thông báo phù hợp |
| TV1-03 | Tạo `MainFrame` bằng `BorderLayout`, sidebar 9 menu, `CardLayout` chuyển Panel | Khung ứng dụng và điều hướng ổn định |
| TV1-04 | Thiết kế `BaseManagementPanel` **chỉ cho CRUD tương đồng**: bảng, lọc, nút chung và phần mở rộng hợp lý | TV1/TV2 dùng chung, tránh lớp cha quá phức tạp |
| TV1-05 | CRUD `customers`: thêm, sửa, xem, tìm kiếm, vô hiệu hóa/kích hoạt lại; xác thực trường | `CustomerPanel` + `CustomerService` + `CustomerDAO`/JDBC |
| TV1-06 | Dashboard: đơn mới hôm nay, đang giao, đã giao hôm nay, tổng phí **đã thực thu**, đơn cần xử lý | `DashboardPanel`, truy vấn số liệu thực |
| TV1-07 | `ReportPanel`: báo cáo vận đơn, hiệu suất shipper, phí vận chuyển, tổng hợp COD/đối soát | `ReportService`/DAO và các bảng `JTable` |
| TV1-08 | Dựng menu mở màn hình chi tiết từ báo cáo, hiển thị lỗi hợp lý, refresh sau thay đổi | Hoàn thiện điều hướng xuyên module |

### 2.2. Class/nhóm file chủ trì

- UI: `LoginFrame`, `MainFrame`, `BaseManagementPanel`, `CustomerPanel`, `DashboardPanel`, `ReportPanel`.
- Model: `Admin`, `Customer`.
- Service: `AuthenticationService`, `CustomerService`, `ReportService`, service/query Dashboard tùy thiết kế.
- DAO: `AdminDAO`, `CustomerDAO`, truy vấn thống kê hoặc `ReportDAO`.
- Dùng chung: lớp tạo `Connection`, nạp cấu hình, định dạng lỗi chung; không hard-code mật khẩu SQL Server.

### 2.3. Kiến thức cần thể hiện

- OOP: kế thừa trong `BaseManagementPanel`, đóng gói dữ liệu, tách UI/Service/DAO, xử lý exception.
- Database: `SELECT`, `INSERT`, `UPDATE`, `JOIN`, `LEFT JOIN`, `COUNT`, `SUM`, `GROUP BY`, lọc khoảng ngày; kết nối JDBC với `PreparedStatement`.
- **Quy tắc báo cáo:** `COD_COLLECTED` không phải doanh thu phí vận chuyển. Số liệu COD lấy từ cùng phép tính/DAO đã được TV4 kiểm chứng.

### 2.4. Điều kiện nghiệm thu

- [ ] Đăng nhập Admin thành công; mật khẩu sai không mở `MainFrame`.
- [ ] 9 mục menu chuyển đúng Panel, không tạo nhiều `MainFrame`.
- [ ] CRUD khách hàng, kiểm tra dữ liệu rỗng/sai, không xóa mất lịch sử vận đơn.
- [ ] Dashboard lấy dữ liệu SQL Server, không sử dụng số giả hard-code.
- [ ] Báo cáo thay đổi đúng theo bộ lọc ngày; phí đã thu và COD không bị cộng lẫn.
- [ ] `ReportPanel` gọi hợp đồng dữ liệu COD do TV4 cung cấp, không tự viết lại quy tắc đối soát.

---

## 3. Thành viên 2 — Shipper, Phương tiện và Điều phối

### 3.1. Phạm vi công việc

| Mã | Công việc cụ thể | Sản phẩm |
|---|---|---|
| TV2-01 | CRUD `shippers`: hồ sơ, trạng thái Hoạt động/Tạm nghỉ, khu vực, số đơn tối đa | `ShipperPanel`, `ShipperService`, DAO |
| TV2-02 | CRUD `vehicles`: biển số duy nhất, loại xe, tải trọng, trạng thái | `VehiclePanel`, `VehicleService`, DAO |
| TV2-03 | Gán/đổi xe cho shipper khi hợp lệ; không gán một xe cho hai shipper đang sử dụng | Quy tắc liên kết `shippers.vehicle_id` |
| TV2-04 | Thiết kế `Employee` trừu tượng và `Shipper`; `Vehicle` trừu tượng với `Motorbike/Van/Truck` có hành vi kiểm tra phù hợp | Class diagram + class Java có lý do kế thừa |
| TV2-05 | `DispatchPanel`: danh sách đơn chờ phân công, shipper/xe phù hợp, phân công và bỏ phân công trước lấy hàng | Màn hình điều phối hoạt động |
| TV2-06 | Kiểm tra tại Service: đơn chưa có phân công hiệu lực, shipper hoạt động, xe hợp lệ, số đơn chưa vượt giới hạn, tổng tải trọng mô phỏng | `DispatchService` có validation |
| TV2-07 | Ghi `assignments` + cập nhật `shipments.status` + tạo `tracking_logs` trong **cùng một transaction** | Lịch sử phân công nhất quán, rollback được |
| TV2-08 | Tạo/kiểm thử ràng buộc tối đa 1 assignment `ACTIVE` cho mỗi đơn và mỗi xe tối đa 1 shipper hiện tại | Script/index cho SQL Server, test vi phạm |

### 3.2. Class/nhóm file chủ trì

- UI: `ShipperPanel`, `VehiclePanel`, `DispatchPanel`.
- Model: `Employee`, `Shipper`, `Vehicle`, `Motorbike`, `Van`, `Truck`, `Assignment`.
- Service: `ShipperService`, `VehicleService`, `DispatchService`.
- DAO: `ShipperDAO`, `VehicleDAO`, `AssignmentDAO`.
- Database: `shippers`, `vehicles`, `assignments`, quan hệ với `shipments`.

### 3.3. Quy tắc SQL Server cần chứng minh

- Dùng **filtered unique index** cho `assignments(shipment_id) WHERE status = 'ACTIVE'` để ngăn hai phân công hiệu lực trên một đơn.
- Dùng **filtered unique index** trên `shippers(vehicle_id) WHERE vehicle_id IS NOT NULL` để nhiều shipper có thể chưa có xe nhưng một xe không được cấp đồng thời cho hai người.
- Một transaction phải kiểm tra và ghi dữ liệu an toàn; không chỉ dựa vào nút bị ẩn trên Swing.
- Các cột tiền/trọng lượng dùng kiểu phù hợp trong SQL Server, khóa ngoại không được tham chiếu bản ghi không tồn tại.

### 3.4. Điều kiện nghiệm thu

- [ ] Tạo/sửa/tìm shipper và phương tiện; không trùng biển số.
- [ ] Xe bảo trì hoặc ngừng sử dụng không thể nhận phân công mới.
- [ ] Không giao đơn cho shipper tạm nghỉ, quá giới hạn số đơn hoặc quá tải trọng.
- [ ] Gán đúng một xe cho tối đa một shipper ở một thời điểm.
- [ ] Không có hai assignment `ACTIVE` trên cùng vận đơn, kể cả khi thử thao tác trùng.
- [ ] Bỏ phân công giữ bản ghi lịch sử, trả vận đơn về `CHO_PHAN_CONG`.
- [ ] Khi có lỗi ở giữa transaction, không lưu trạng thái/phân công dở dang.

---

## 4. Thành viên 3 — Vận đơn, Dịch vụ và Strategy tính phí

### 4.1. Phạm vi công việc

| Mã | Công việc cụ thể | Sản phẩm |
|---|---|---|
| TV3-01 | Quản lý bảng dịch vụ `service_types` (dữ liệu cấu hình dùng trong tính phí; không bắt buộc tạo menu thứ 10) | `ServiceType` + DAO + dữ liệu mẫu |
| TV3-02 | `ShipmentPanel`: tìm kiếm, lọc, tạo/sửa/hủy và xem chi tiết đơn | Màn hình vận đơn |
| TV3-03 | `ShipmentFormDialog`: chọn người gửi, nhập người nhận, địa chỉ, cân nặng, loại dịch vụ, COD; xem phí dự kiến | Form tạo/sửa vận đơn |
| TV3-04 | `ShipmentDetailDialog`: 4 tab Thông tin, Phân công, Lịch sử, Thanh toán | Dialog chi tiết đọc dữ liệu từ các module |
| TV3-05 | Strategy tính phí: `ShippingFeeStrategy` + Standard/Express/Same-day với **hành vi thực sự khác nhau** | Interface và 3 class cài đặt |
| TV3-06 | Factory chọn đúng Strategy theo `service_code`, tham số giá/ngưỡng lấy từ `service_types` | `ShippingFeeStrategyFactory` |
| TV3-07 | Service tính lại phí trước khi lưu; dùng `BigDecimal` và lưu phí đã chốt trong `shipments.shipping_fee` | `ShipmentService`, không phụ thuộc phí tính ở UI |
| TV3-08 | Tạo vận đơn + log `CHO_PHAN_CONG` trong cùng transaction; hủy bằng trạng thái, không DELETE vật lý | `ShipmentDAO`, phối hợp `TrackingLogDAO` |
| TV3-09 | Kiểm tra điều kiện sửa/hủy theo trạng thái và không thay đổi phí đơn cũ khi bảng giá đổi | Bộ test nghiệp vụ vận đơn |

### 4.2. Class/nhóm file chủ trì

- UI: `ShipmentPanel`, `ShipmentFormDialog`, `ShipmentDetailDialog`.
- Model: `Shipment`, `ServiceType`.
- Service/Pattern: `ShipmentService`, `ShippingFeeStrategy`, `StandardFeeStrategy`, `ExpressFeeStrategy`, `SameDayFeeStrategy`, `ShippingFeeStrategyFactory`.
- DAO: `ShipmentDAO`, `ServiceTypeDAO`.
- Database: `shipments`, `service_types`, tham chiếu `customers`, `tracking_logs`, `assignments`, `payments` qua interface.

### 4.3. Các ca tính phí bắt buộc (theo mô phỏng v1.2, cần chốt thông số trước code)

| Ca kiểm thử | Kết quả dự kiến |
|---|---:|
| Standard, 2 kg | 30.000 VND |
| Express, 2 kg | 45.000 VND |
| Express, 4 kg | 75.000 VND |
| Same-day, 2 kg | 85.000 VND |
| Same-day, 6 kg | Từ chối vì quá giới hạn dịch vụ |

Các chính sách này là **mô phỏng của đặc tả v1.2**, không phải giá thị trường; thay đổi phải được cả nhóm đồng ý. Đặc biệt, không viết công thức giá riêng vào Stored Function SQL Server rồi để Java dùng một công thức khác.

### 4.4. Điều kiện nghiệm thu

- [ ] Tạo đơn hợp lệ và đọc lại từ SQL Server được, mã đơn không trùng.
- [ ] Không lưu đơn có cân nặng âm/0 hoặc COD âm.
- [ ] Thay đổi dịch vụ/cân nặng làm phí dự kiến thay đổi; `ShipmentService` tự tính lại trước khi lưu.
- [ ] Kiểm thử 5 ca tính phí đạt; tiền dùng `BigDecimal`/`DECIMAL`.
- [ ] Đơn cũ vẫn giữ phí đã chốt nếu bảng giá cấu hình thay đổi.
- [ ] Tạo vận đơn và tracking ban đầu trong cùng transaction, rollback được.
- [ ] Sửa/hủy tuân thủ trạng thái, hủy không làm mất lịch sử.
- [ ] Dialog hiển thị được thông tin phân công/tracking/thanh toán từ các module khác.

---

## 5. Thành viên 4 — Tracking, Thanh toán và Đối soát COD

### 5.1. Phạm vi công việc

| Mã | Công việc cụ thể | Sản phẩm |
|---|---|---|
| TV4-01 | Thống nhất `ShipmentStatus` và **một nguồn kiểm tra chuyển trạng thái**; mặc định dùng enum + Service (State Pattern đầy đủ là tùy chọn) | `ShipmentStatus`, `TrackingService` |
| TV4-02 | `TrackingPanel`: tra cứu mã đơn, timeline và cập nhật trạng thái hợp lệ; bắt buộc lý do khi giao thất bại | Màn hình Tracking |
| TV4-03 | Lưu `tracking_logs` khi chuyển trạng thái; giới hạn thất bại 3 lần (nếu nhóm thông qua quy ước mô phỏng) | `TrackingLogDAO` + test chuyển trạng thái |
| TV4-04 | Khi đơn kết thúc, đóng đúng assignment: `COMPLETED / DELIVERED` với đơn giao thành công hoặc lý do kết thúc tương ứng | Phối hợp `AssignmentDAO` của TV2 |
| TV4-05 | `PaymentMethod` interface + `CashPayment`, `BankTransferPayment`, `EWalletPayment`; chỉ **ghi nhận thủ công**, không gọi ngân hàng thật | Các class OOP thanh toán |
| TV4-06 | `PaymentPanel` gồm 3 tab: Phí vận chuyển; Thu COD; Đối soát COD | Giao diện nghiệp vụ tiền |
| TV4-07 | Ghi `SHIPPING_FEE` chỉ khi đủ điều kiện; ghi `COD_COLLECTED` khi `DA_GIAO` và COD dương | `PaymentService`, `PaymentDAO` |
| TV4-08 | Ghi `COD_REMITTED` **toàn phần theo từng vận đơn** sau thu COD; chống ghi trùng, hỗ trợ chọn nhiều đơn trong một transaction | Quy trình ghi nhận nộp COD |
| TV4-09 | Liên kết các giao dịch COD với đúng `assignment_id` đã `DELIVERED` (không suy đoán shipper từ xe hiện tại) | Logic và ràng buộc Payment–Assignment |
| TV4-10 | Truy vấn đối soát **theo shipper và ngày thu COD**: đã thu, đã nộp tính đến thời điểm xem, còn phải nộp | Hàm/truy vấn báo cáo COD cho TV1 dùng |

### 5.2. Class/nhóm file chủ trì

- UI: `TrackingPanel`, `PaymentPanel`.
- Model: `TrackingLog`, `Payment`, `ShipmentStatus` và các kiểu trạng thái/giao dịch.
- Service/Pattern: `TrackingService`, `PaymentService`, `PaymentMethod`, `CashPayment`, `BankTransferPayment`, `EWalletPayment`; Factory cho PaymentMethod nếu cần.
- DAO: `TrackingLogDAO`, `PaymentDAO`.
- Database: `tracking_logs`, `payments`, FK đến `shipments`, `admins`, `assignments`.

### 5.3. Những quy tắc COD phải giữ chính xác

- **Phí vận chuyển** (`SHIPPING_FEE`) là khoản thu dịch vụ, **COD không phải doanh thu phí**.
- **COD đã thu** (`COD_COLLECTED`) chỉ được ghi sau khi đơn `DA_GIAO`, có `cod_amount > 0` và xác định được assignment kết thúc với `end_reason='DELIVERED'`.
- **COD đã nộp** (`COD_REMITTED`) chỉ phát sinh khi có `COD_COLLECTED` trên đúng vận đơn, đúng assignment, cùng số tiền (không nộp từng phần ở v1.2).
- **Không ghi trùng:** Mỗi vận đơn có tối đa 1 dòng mỗi loại giao dịch `SHIPPING_FEE`, `COD_COLLECTED`, `COD_REMITTED`.
- **Đối soát theo ngày thu COD:** Lọc kỳ bằng `COD_COLLECTED.recorded_at`; tiền đã nộp được cộng **đến thời điểm xem báo cáo**, dù thực tế nộp hôm sau.
- **Liên kết khóa:** `payments(assignment_id, shipment_id)` phải đúng `assignments(assignment_id, shipment_id)` đối với giao dịch COD. Cần composite FK/UNIQUE tương ứng theo SQL Server v1.2.
- **Không làm:** Hoàn tiền, chuyển COD từ công ty về người gửi, thanh toán online thực, nộp COD từng phần hoặc sổ kế toán nhiều kỳ.

### 5.4. Điều kiện nghiệm thu

- [ ] Tracking không cho nhảy cóc trạng thái; ghi đầy đủ thời điểm và lý do.
- [ ] Giao thành công đóng đúng assignment `DELIVERED`; đơn hoàn/hủy đóng theo lý do tương ứng.
- [ ] Chặn thu COD trước khi giao thành công, khi COD bằng 0 hoặc khi không tìm thấy assignment `DELIVERED`.
- [ ] Không cho thu/nộp COD trùng; nộp phải bằng khoản đã thu.
- [ ] Nếu đơn từng gán SP001 rồi chuyển SP002 giao thành công, COD phải thuộc SP002.
- [ ] Thu ngày 28, nộp ngày 29: lọc kỳ thu ngày 28 vẫn hiển thị đã nộp; số dư không âm.
- [ ] `COD còn phải nộp = COD đã thu - COD đã nộp`; TV1 dùng đúng truy vấn đã được kiểm thử.
- [ ] Có `PaymentMethod` interface và ba cách kiểm tra dữ liệu khác nhau phù hợp phương thức thanh toán.

---

## 6. Công việc thiết kế chung — BẮT BUỘC trước khi code tính năng

**Không chia ERD thành bốn bản riêng.** Tất cả phải thống nhất một ERD, một schema và một bộ quy tắc trạng thái.

| Mã | Nội dung | Chủ trì đề xuất | Người duyệt | Đầu ra |
|---|---|---|---|---|
| CH-01 | Rà soát bản v1.2, phân biệt yêu cầu đã chốt và quy ước mô phỏng | TV3 (nghiệp vụ vận đơn) | Cả nhóm | Danh sách quy tắc cuối cùng |
| CH-02 | Vẽ ERD Peter Chen: thực thể, thuộc tính, khóa, min–max/participation | TV2 (quan hệ phân công) | Cả nhóm | `docs/erd-chen.*` |
| CH-03 | Chuyển ERD thành 9 bảng, mô hình quan hệ, giải thích 3NF | TV1 (tích hợp schema) | Cả nhóm | `docs/relational-model.md` |
| CH-04 | Chốt kiểu cột, PK/FK, CHECK, UNIQUE, filtered indexes và composite FK SQL Server | TV2 + TV4 | Cả nhóm | `sql/01_schema.sql` |
| CH-05 | Vẽ UML Class Diagram và kiến trúc UI → Service → DAO | TV3 (OOP) | Cả nhóm | `docs/class-diagram.*` |
| CH-06 | Định nghĩa enum, trạng thái, DTO/hợp đồng phương thức Service/DAO | TV4 (Tracking) | Cả nhóm | `docs/api-contracts.md` |
| CH-07 | Dữ liệu mẫu có khách hàng, shipper, xe, dịch vụ, đơn và thanh toán giả lập | TV1 tích hợp; mỗi TV đóng góp dữ liệu module | Cả nhóm | `sql/02_sample_data.sql` |
| CH-08 | Chốt luồng demo thành công/thất bại và danh sách lỗi để thử | TV4 tổng hợp; tất cả góp ca | Cả nhóm | `docs/test-cases.md` |

**Phân công chủ trì chỉ là đầu mối làm bản nháp; mọi người cùng chịu trách nhiệm tính chính xác của ERD, sơ đồ class và bảng DB.** Không tự thay đổi các quy tắc đã được chốt trong v1.2.

### 6.1. Quy ước SQL Server

- **Dùng SQL Server/T-SQL**, không nộp script cú pháp của hệ quản trị khác.
- Cân nhắc `INT IDENTITY(1,1)` cho PK tự tăng; `NVARCHAR` cho tiếng Việt; `DECIMAL` cho tiền/cân nặng; `DATETIME2` cho thời gian; `BIT` cho giá trị đúng/sai.
- Sử dụng `FOREIGN KEY`, `UNIQUE`, `CHECK`, `DEFAULT`, **unique filtered index** và composite FK khi cần.
- Một bộ script `01_schema.sql` có thứ tự tạo bảng/phụ thuộc phù hợp; không tạo trùng constraint/index.
- DAO dùng `PreparedStatement` và `Connection` của Microsoft JDBC Driver; transaction liên module dùng **cùng một Connection**, có `commit`/`rollback` rõ ràng.
- Nếu môn Database yêu cầu `VIEW`, Stored Procedure, Trigger: phân chia bổ sung sau khi hỏi giảng viên; **không** dùng Trigger ghi log trùng với Service và không nhân đôi công thức tính phí.

---

## 7. Hợp đồng giữa các module và điểm bàn giao

| Nguồn → Đích | Cần cung cấp / thống nhất | Hạn chốt gợi ý |
|---|---|---|
| **TV1 → Cả nhóm** | Cấu trúc project, `DBConnection`, cách load config, `MainFrame` có điểm gắn Panel, lớp CRUD cơ sở | Trước khi các Panel riêng được ghép |
| **TV1 → TV3** | `CustomerService`/DAO để chọn người gửi còn hoạt động | Trước khi hoàn thiện form tạo đơn |
| **TV3 → TV2** | `Shipment`, trạng thái, cân nặng, mã dịch vụ; cách cập nhật trạng thái qua DAO/Service | Trước khi viết điều phối |
| **TV4 → TV2 & TV3** | `ShipmentStatus`, quy tắc chuyển trạng thái và cách ghi `TrackingLog` qua DAO dùng chung | Trước khi tạo đơn/phân công có log |
| **TV2 → TV4** | `AssignmentDAO` tra assignment ACTIVE; thao tác đóng assignment và tra assignment `DELIVERED` | Trước khi hoàn thiện Tracking/COD |
| **TV3 → TV4** | Phí đã chốt `shipping_fee`, COD `cod_amount`, kết quả trạng thái vận đơn | Trước khi viết thanh toán |
| **TV4 → TV1** | Truy vấn/service dữ liệu COD theo shipper/ngày thu; định nghĩa các khoản `COLLECTED`/`REMITTED` | Trước khi làm báo cáo COD |
| **Cả nhóm → Cả nhóm** | Đổi bảng/cột, kiểu dữ liệu, enum, signature API phải thông báo qua PR | Ngay khi phát sinh |

### 7.1. Nguyên tắc phân định trách nhiệm trong transaction

- **Tạo đơn:** TV3 làm chủ nghiệp vụ; gọi thành phần ghi log của TV4 trong cùng transaction.
- **Phân công/bỏ phân công:** TV2 làm chủ nghiệp vụ; ghi log bằng DAO/hợp đồng do TV4 cung cấp, cùng transaction.
- **Chuyển trạng thái/đóng assignment:** TV4 làm chủ nghiệp vụ; sử dụng `AssignmentDAO`/hợp đồng do TV2 cung cấp, cùng transaction.
- **Ghi nhận phí/COD:** TV4 làm chủ nghiệp vụ và transaction cho `payments`.
- **Thống kê:** TV1 hiển thị báo cáo; TV4 cung cấp cách truy vấn/kiểm thử đối soát COD. Tuyệt đối không nhầm COD với doanh thu phí.

**Lưu ý:** Người gọi nghiệp vụ quản lý transaction ở tầng Service; DAO nhận/được cung cấp cùng kết nối để không tự commit riêng làm mất tính nguyên tử. Tên method thực tế phải chốt tại `docs/api-contracts.md` trước khi code.

---

## 8. Kế hoạch thực hiện tham khảo 7 tuần

> Đây là **khung tham khảo**, không phải hạn nộp đã xác nhận. Có thể co giãn nhưng **giữ thứ tự phụ thuộc**.

| Tuần | TV1 | TV2 | TV3 | TV4 | Mốc nghiệm thu chung |
|---|---|---|---|---|---|
| **1** | Khung kiến trúc, phác ERD/chuẩn hóa | Quan hệ Ship/Vehicle/Assignment, quy tắc phân công | Quy trình vận đơn, công thức tính phí, UML | Quy tắc tracking, COD, hợp đồng liên module | Chốt bản thiết kế + hợp đồng API |
| **2** | Repo, JDBC SQL Server, schema tích hợp, dữ liệu mẫu | Model/DAO Shipper–Vehicle–Assignment, filtered index | Model/DAO Shipment–ServiceType; Strategy cơ bản | Model/DAO Tracking–Payment, composite FK | Chạy được schema, kết nối, dữ liệu mẫu |
| **3** | Login, MainFrame, Customer CRUD, BaseManagementPanel | Shipper/Vehicle CRUD, kế thừa | Strategy/Factory và form vận đơn | `ShipmentStatus`, TrackingService nền tảng | CRUD cơ bản + fee tests chạy |
| **4** | Dashboard khung + kiểm thử đăng nhập | Dispatch + transaction | Tạo/sửa/hủy/xem chi tiết Shipment | Tracking + log + đóng assignment | Demo tạo → phân công → tracking |
| **5** | Dashboard dùng dữ liệu thật, tích hợp giao diện | Sửa lỗi Dispatch, kiểm thử tải/xe | Đồng bộ detail dialog và các trạng thái | Thu phí, `COD_COLLECTED`, PaymentMethod | **Luồng giao thành công end-to-end** |
| **6** | `ReportPanel` hoàn chỉnh, hiệu suất/thu phí/COD | Test phân công lại, transaction, constraint | Test giá trị biên và phí đã chốt | `COD_REMITTED`, đối soát theo shipper/ngày | Đủ 9 module, COD khớp dữ liệu DB |
| **7** | README, kiểm tra giao diện, báo cáo chung | Kiểm thử xe/shipper/phân công, minh chứng OOP | Kiểm thử vận đơn/phí, UML cuối | Kiểm thử tracking/thu-nộp COD, demo B/C | Hoàn thiện và tập bảo vệ |

**Mốc ưu tiên:** Cuối tuần 5 phải chạy được `Khách hàng → Tạo đơn → Phân công → Đã lấy hàng → Đang giao → Đã giao → Thu COD`. Đối soát nộp COD và báo cáo đầy đủ hoàn thiện tuần 6.

### 8.1. Phụ thuộc theo thứ tự

```mermaid
flowchart TD
    A["Chốt yêu cầu v1.2"] --> B["ERD + 9 bảng SQL Server"]
    A --> C["UML + API contracts"]
    B --> D["JDBC + DAO + dữ liệu mẫu"]
    C --> D
    D --> E["Customer / Shipper / Vehicle CRUD"]
    D --> F["Shipment + Strategy tính phí"]
    E --> G["Dispatch"]
    F --> G
    G --> H["Tracking + hoàn tất giao"]
    H --> I["Thu COD + nộp COD"]
    I --> J["Đối soát + Reports"]
    J --> K["Kiểm thử tích hợp + demo + báo cáo"]
```

Các thành viên vẫn **làm song song** những phần không phụ thuộc trực tiếp, nhưng phải có bản contract chung sớm để không chờ nhau quá lâu.

---

## 9. Quy ước GitHub và quản lý công việc

### 9.1. Cấu trúc thư mục đề xuất

```text
courier-management/
  sql/
    01_schema.sql
    02_sample_data.sql
    03_optional_objects.sql      # view/procedure/trigger nếu bắt buộc
  src/
    main/
      java/com/courier/
        model/
        dao/
        service/
        strategy/
        factory/
        ui/
          frame/
          panel/
          dialog/
        config/
        util/
  docs/
    project-description-v1.2.md
    team-assignment.md
    erd-chen.md
    relational-model.md
    class-diagram.md
    api-contracts.md
    test-cases.md
  README.md
```

Đường dẫn `src/main/java` là **gợi ý nếu nhóm dùng Maven/Gradle**; nếu dùng project Java thuần, thống nhất lại một cấu trúc khác nhưng giữ cách phân package.

### 9.2. Quy ước Git và Pull Request

1. Mỗi công việc có một issue/task, ví dụ `TV2-07 - transaction điều phối`.
2. Tạo nhánh theo chức năng: `feature/login`, `feature/shipper-crud`, `feature/shipment-fee`, `feature/cod-remittance`, `fix/dispatch-duplicate`.
3. Không commit mật khẩu SQL Server, connection string chứa thông tin nhạy cảm, file build, IDE cache lên GitHub.
4. Trước PR: code biên dịch, chạy kiểm thử liên quan, mô tả bảng/class sửa đổi và ảnh hưởng đến module khác.
5. Mỗi PR có **ít nhất một thành viên khác** xem; thay đổi `01_schema.sql`, enum, API cần thông báo cả nhóm.
6. Merge vào nhánh tích hợp `develop` (nếu nhóm dùng) rồi kiểm tra chung; chỉ merge `main` khi bản chạy ổn định. Nếu chọn workflow một nhánh chính, ghi rõ quy ước trong README.
7. Cập nhật tiến độ ngắn **2 lần/tuần**: hoàn thành, đang làm, gặp lỗi, thay đổi hợp đồng nào.

### 9.3. Definition of Done (Định nghĩa hoàn thành)

Một task chỉ được đánh dấu **Done** khi có đủ:

- [ ] Chức năng chạy đúng từ giao diện → Service → DAO → SQL Server.
- [ ] Có validation, xử lý lỗi và thông báo dễ hiểu.
- [ ] Không hard-code dữ liệu demo trong phần lấy dữ liệu nghiệp vụ.
- [ ] Có ít nhất một ca thành công và một ca thất bại (khi phù hợp).
- [ ] Không ghi trùng logic SQL/Service với module khác.
- [ ] Có mô tả cách thử, tên bảng/class thay đổi và người đã review PR.
- [ ] Thực hiện test tích hợp sau merge, không làm hỏng luồng giao hàng chính.

---

## 10. Kịch bản kiểm thử tích hợp và người chịu trách nhiệm

| Mã | Kịch bản | Người chủ trì | Người phối hợp | Kỳ vọng |
|---|---|---|---|---|
| INT-01 | Đăng nhập sai/đúng và mở các Panel | TV1 | Tất cả | Chỉ Admin hợp lệ truy cập |
| INT-02 | Tạo khách hàng → tạo đơn Express 2 kg | TV3 | TV1 | Phí mô phỏng 45.000; `shipments` và log được lưu |
| INT-03 | Phân công xe bảo trì hoặc vượt tải | TV2 | TV3 | Hệ thống từ chối, DB không có assignment dở dang |
| INT-04 | Phân công hợp lệ → tracking → hoàn tất | TV2 | TV4 | Trạng thái/log/assignment nhất quán |
| INT-05 | Giao thất bại → giao lại hoặc hoàn hàng | TV4 | TV2 | Chuyển trạng thái hợp lệ, giữ lý do |
| INT-06 | Thu phí, COD đã thu, COD đã nộp | TV4 | TV1 | Không thu/nộp trùng, không cộng COD vào doanh thu phí |
| INT-07 | Chuyển phân công SP001 → SP002 giao thành công | TV4 | TV2 | COD gắn `assignment_id` của SP002 |
| INT-08 | COD thu ngày 28, nộp ngày 29, lọc kỳ thu ngày 28 | TV4 | TV1 | Số đã nộp được tính đến thời điểm xem, số dư đúng |
| INT-09 | Cố tình gây lỗi ở giữa transaction tạo đơn/phân công | TV2/TV3 | TV4 | `ROLLBACK`, không có dữ liệu một phần |
| INT-10 | Báo cáo doanh thu phí, COD, số đơn theo ngày | TV1 | TV3/TV4 | Khớp truy vấn trực tiếp trên SQL Server |

### 10.1. Kịch bản demo tối thiểu khi bảo vệ

**Demo A — Giao thành công:** Đăng nhập → Khách hàng → Tạo vận đơn → Tính phí Strategy → Phân công shipper/xe → Tracking `DA_GIAO` → Thu phí/COD → Xác nhận COD đã nộp → Dashboard/Báo cáo.

**Demo B — Giao thất bại:** Chuyển `DANG_GIAO` → `GIAO_THAT_BAI` có lý do → giao lại hoặc chuyển hoàn hàng. Kiểm tra timeline.

**Demo C — Kiểm tra tính đúng đắn:** Phân công trùng/quá tải/xe bảo trì; COD trước khi giao hoặc nộp hai lần; gán lại shipper rồi đối soát. Kiểm tra rollback và SQL Server constraints.

---

## 11. Bảng theo dõi tiến độ (điền khi làm thực tế)

| Thành viên | Công việc tuần này | Trạng thái | PR/Issue | Trở ngại | Ngày kiểm thử |
|---|---|---|---|---|---|
| TV1 | | To do | | | |
| TV2 | | To do | | | |
| TV3 | | To do | | | |
| TV4 | | To do | | | |

**Trạng thái chuẩn:** `To do` → `Doing` → `In Review` → `Done`. Không đánh dấu `Done` chỉ vì code xong nhưng chưa thử SQL Server và chưa tích hợp.

---

## 12. Checklist trước khi nhóm bắt đầu lập trình

- [ ] Điền họ tên bốn thành viên, xác nhận người chịu trách nhiệm từng nhóm chức năng.
- [ ] Cả nhóm đọc bản Description **v1.2 / SQL Server** và thống nhất các quy tắc mô phỏng.
- [ ] Chốt **ERD Peter Chen**, mô hình quan hệ 9 bảng và tài liệu 3NF.
- [ ] Chốt bảng `payments.assignment_id`, composite FK và filtered unique indexes.
- [ ] Chốt enum/trạng thái, cách đóng assignment và thời điểm ghi nhận COD.
- [ ] Chốt cách giao tiếp UI–Service–DAO, người quản lý transaction, phương thức dùng chung.
- [ ] Chốt cách cấu hình SQL Server, Microsoft JDBC Driver và dữ liệu mẫu chung.
- [ ] Chốt công thức/giới hạn tính phí và quy tắc từng loại xe theo mô phỏng v1.2.
- [ ] Kiểm tra với giảng viên xem có **bắt buộc** View, Stored Procedure, Trigger hoặc pattern cụ thể không.
- [ ] Tạo GitHub repository, issues, nhánh, và quy tắc review PR.
- [ ] Bắt đầu bằng **một module CRUD hoàn chỉnh** làm khuôn mẫu cho cả nhóm (đề xuất Customer).

---

## 13. Những điều không được tự ý mở rộng

- Không tạo đăng nhập riêng cho shipper, khách hàng hay Dispatcher; một Admin quản lý toàn bộ.
- Không mở rộng thành hệ thống GPS, quản lý nhiều kho/chi nhánh, giao hàng theo tuyến hoặc thanh toán online thật.
- Không thêm bảng Database ngoài **9 bảng dự kiến** nếu chưa được cả nhóm xem xét và người phụ trách đặc tả xác nhận.
- Không triển khai công ty chi trả COD cho người gửi, hoàn tiền và công nợ nhiều kỳ.
- Không bắt buộc State Pattern đầy đủ hoặc các Stored Procedure/Trigger nếu không có yêu cầu môn học hay lợi ích rõ ràng.
- Không thay đổi mức giá mô phỏng, loại xe, giới hạn số lần giao thất bại mà không sửa tài liệu và ca kiểm thử liên quan.

**Tóm tắt phân công:** **TV1** làm nền tảng/khách hàng/Dashboard/**Reports**; **TV2** làm shipper/xe/**Dispatch**; **TV3** làm vận đơn/dịch vụ/**Strategy tính phí**; **TV4** làm **Tracking/Payment/COD/đối soát**. Bốn người cùng thiết kế ERD/UML/SQL Server, tích hợp theo hợp đồng chung và chịu trách nhiệm kiểm thử xuyên module.
