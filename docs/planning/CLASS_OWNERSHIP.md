# CLASS OWNERSHIP & PACKAGE STRUCTURE

> **Mục đích:** Mỗi thành viên biết **class mình sở hữu**, **class phải tái sử dụng**, **ai cần phối hợp trước khi sửa** và **thời điểm tạo class**. Đây là bản đồ tổ chức mã nguồn, không phải bằng chứng các class đã được lập trình.

## 1. Căn cứ và thứ tự ưu tiên

1. `docs/specifications/Courier_Management_System_Project_Description_v1.3_SQLServer.md` — phạm vi và nghiệp vụ.
2. `docs/design/decisions.md`, `docs/design/business-rules.md` — các quyết định đã chốt.
3. `docs/erd/relational-model.md`, `docs/design/data-dictionary.md` — cấu trúc đúng **9 bảng, 71 cột**.
4. D05 UML (file draw.io và tài liệu `class-diagram.md`), `docs/design/api-contracts.md` — lớp, quan hệ và hợp đồng nghiệp vụ.
5. `docs/planning/Planning_v1.md` — người phụ trách theo **Implementation Plan v1.0**.

**Lưu ý về tài liệu cũ:** `docs/specifications/Phan_CongViec.md` là bản phân công theo **v1.2**, có điểm khác với Implementation Plan v1.0/v1.3 (đặc biệt `ReportPanel`). Trong tài liệu này, **TV4 sở hữu `ReportPanel` và `ReportService`, TV1 phối hợp Dashboard/hiển thị** theo kế hoạch mới hơn. Không dùng tài liệu v1.2 để âm thầm đổi owner.

**Nguyên tắc khi gặp mâu thuẫn:** Không tự đổi API, bảng, cột hay enum. Ghi vấn đề vào PR/Issue để cả nhóm quyết định và cập nhật tài liệu liên quan.

## 2. Hiện trạng mã nguồn đã quan sát

Nguồn đối chiếu: bản ZIP `Projects(1).zip` do chủ dự án cung cấp (snapshot trước khi tích hợp B02 trên GitHub) và cập nhật tiến độ trực tiếp từ chủ dự án.

| File Java trong snapshot | Package | Tình trạng | Owner |
|---|---|---|---|
| `Main.java` | `com.courier` | **Đã có** | TV1 |
| `LoginFrame.java` | `com.courier.ui` | **Đã có**, UI nền | TV1 |
| `MainFrame.java` | `com.courier.ui` | **Đã có**, menu/CardLayout | TV1 |
| `CustomerPanel.java` | `com.courier.ui` | **Đã có**, dữ liệu mẫu trong bộ nhớ | TV1 |
| `DashboardPanel.java` | `com.courier.ui` | **Đã có**, số liệu minh họa | TV1 |

Các thư mục `model`, `dao`, `service`, `strategy`, `factory`, `config`, `util` trong snapshot chủ yếu có `.gitkeep`; **không có nghĩa các class được liệt kê ở phần sau đã tồn tại**. B01 và B02 được chủ dự án xác nhận hoàn thành; B03 đang là công việc tiếp theo. Snapshot ZIP có thể cũ hơn trạng thái local/GitHub mới nhất, vì vậy trước khi code phải kiểm tra `git status` và cây `src` thực tế.

**Chú ý riêng `CustomerPanel`:** Trong snapshot, file `CustomerPanel.java` chứa **nested class** `Customer` và `CustomerDialog` phục vụ màn hình demo. Nested class `CustomerPanel.Customer` **không trùng tên định danh đầy đủ (FQN)** với model chung `com.courier.model.Customer`, nhưng tạo ra **hai cách biểu diễn cùng nghiệp vụ**. Khi làm C03/B05, **TV1 chuyển màn hình sang dùng `com.courier.model.Customer`**, không để class lồng trở thành model nghiệp vụ song song; tách `CustomerDialog` thành file riêng chỉ khi thực sự cần, không bắt buộc.

## 3. Quy tắc package và đặt tên

- Package gốc **duy nhất:** `com.courier`.
- Mỗi class public có **một tên định danh đầy đủ (package + tên class)** thống nhất; không tạo nhiều bản `Shipment`, `Customer`, `Assignment`, `Payment` ở package khác nhau.
- Model dùng chung trong `com.courier.model`; enum trong `com.courier.model.enums` khi thực hiện B06.
- Không chuyển các file Swing **đang tồn tại** khỏi `com.courier.ui` chỉ để làm đẹp cây thư mục. Có thể tách `ui.frame`, `ui.panel`, `ui.dialog` ở giai đoạn thích hợp **sau khi cả nhóm thống nhất** và cập nhật import; không làm khi B03 chỉ sửa SQL.
- Tên class Java: `PascalCase`; tên phương thức/thuộc tính: `camelCase`; package: chữ thường; enum constant: `UPPER_SNAKE_CASE`.
- SQL chỉ ở lớp JDBC DAO; UI **không gọi SQL/DAO trực tiếp**, không chứa `Connection`/`ResultSet`; Service điều phối nghiệp vụ và transaction.
- Không tạo model/bảng tương ứng với `Employee` hay các subclass của `Vehicle`; kế thừa là thiết kế Java, vẫn dùng **9 bảng SQL**.

## 4. Cây package mục tiêu (chưa phải cây file đã tồn tại)

> Ký hiệu: `[TVx]` là **owner chính**; `[dự kiến]` là file chưa được xác nhận có trong source hiện tại. Các lớp `DAO` liệt kê theo **trách nhiệm logic**; quyết định class DAO trực tiếp hay interface + JDBC implementation xem Mục 10.

```text
src/main/java/com/courier/
├── Main.java                                   [TV1 | đã có]
├── ui/
│   ├── LoginFrame.java                         [TV1 | đã có]
│   ├── MainFrame.java                          [TV1 | đã có]
│   ├── DashboardPanel.java                     [TV1 | đã có]
│   ├── CustomerPanel.java                      [TV1 | đã có]
│   ├── BaseManagementPanel.java                [TV1 | dự kiến, nếu dùng]
│   ├── ShipperPanel.java                       [TV2 | dự kiến]
│   ├── VehiclePanel.java                       [TV2 | dự kiến]
│   ├── DispatchPanel.java                      [TV2 | dự kiến]
│   ├── ShipmentPanel.java                      [TV3 | dự kiến]
│   ├── ShipmentFormDialog.java                 [TV3 | dự kiến]
│   ├── ShipmentDetailDialog.java               [TV3 | dự kiến]
│   ├── TrackingPanel.java                      [TV4 | dự kiến]
│   ├── PaymentPanel.java                       [TV4 | dự kiến]
│   └── ReportPanel.java                        [TV4 | dự kiến]
├── model/
│   ├── Admin.java                              [TV1 | dự kiến]
│   ├── Customer.java                           [TV1 | dự kiến]
│   ├── Employee.java                           [TV2 | dự kiến, abstract]
│   ├── Shipper.java                            [TV2 | dự kiến]
│   ├── Vehicle.java                            [TV2 | dự kiến, abstract]
│   ├── Motorbike.java                          [TV2 | dự kiến]
│   ├── Van.java                                [TV2 | dự kiến]
│   ├── Truck.java                              [TV2 | dự kiến]
│   ├── Assignment.java                         [TV2 | dự kiến]
│   ├── ServiceType.java                        [TV3 | dự kiến]
│   ├── Shipment.java                           [TV3 | dự kiến]
│   ├── TrackingLog.java                        [TV4 | dự kiến]
│   ├── Payment.java                            [TV4 | dự kiến]
│   └── enums/                                 [TV1 tạo theo B06, cả nhóm chốt mã]
│       ├── ShipmentStatus.java
│       ├── AssignmentStatus.java
│       ├── AssignmentEndReason.java
│       ├── VehicleType.java
│       ├── VehicleStatus.java
│       ├── ShipperWorkStatus.java
│       ├── ServiceCode.java
│       ├── TransactionType.java
│       └── PaymentMethodCode.java
├── dao/                                       [mỗi DAO có một owner; xem Mục 6]
│   ├── AdminDAO.java                           [TV1 | dự kiến]
│   ├── CustomerDAO.java                        [TV1 | dự kiến]
│   ├── ShipperDAO.java                         [TV2 | dự kiến]
│   ├── VehicleDAO.java                         [TV2 | dự kiến]
│   ├── AssignmentDAO.java                      [TV2 | dự kiến]
│   ├── ServiceTypeDAO.java                     [TV3 | dự kiến]
│   ├── ShipmentDAO.java                        [TV3 | dự kiến]
│   ├── TrackingLogDAO.java                     [TV4 | dự kiến]
│   ├── PaymentDAO.java                         [TV4 | dự kiến]
│   └── ReportDAO.java                          [TV4 | dự kiến, truy vấn chỉ đọc]
├── service/
│   ├── AuthenticationService.java              [TV1 | dự kiến]
│   ├── CustomerService.java                    [TV1 | dự kiến]
│   ├── ShipperService.java                     [TV2 | dự kiến]
│   ├── VehicleService.java                     [TV2 | dự kiến]
│   ├── DispatchService.java                    [TV2 | dự kiến]
│   ├── ShipmentService.java                    [TV3 | dự kiến]
│   ├── TrackingService.java                    [TV4 | dự kiến]
│   ├── PaymentService.java                     [TV4 | dự kiến]
│   └── ReportService.java                      [TV4 | dự kiến]
├── strategy/
│   ├── ShippingFeeStrategy.java                [TV3 | dự kiến, interface]
│   ├── StandardFeeStrategy.java                [TV3 | dự kiến]
│   ├── ExpressFeeStrategy.java                 [TV3 | dự kiến]
│   └── SameDayFeeStrategy.java                 [TV3 | dự kiến]
├── factory/
│   ├── VehicleFactory.java                     [TV2 | dự kiến]
│   ├── ShippingFeeStrategyFactory.java         [TV3 | dự kiến]
│   └── PaymentMethodFactory.java               [TV4 | dự kiến]
├── payment/
│   ├── PaymentMethod.java                      [TV4 | dự kiến, interface]
│   ├── CashPayment.java                        [TV4 | dự kiến]
│   ├── BankTransferPayment.java                [TV4 | dự kiến]
│   └── EWalletPayment.java                     [TV4 | dự kiến]
├── config/
│   └── ConnectionFactory.java                  [TV1 | dự kiến, B05]
└── util/                                      [dùng chung; chỉ tạo helper cần thiết]
```

**Ghi chú:** `ReportDAO` là **lớp đọc dữ liệu từ các bảng hiện có**, **không phải bảng SQL thứ 10**. `ServiceType` có DAO và Model nhưng **không tạo menu dịch vụ thứ 10**. Các View/Command/DTO và `AdminSession` chỉ được tạo khi hợp đồng D06/luồng UI thật sự cần, không phát sinh một class cho mọi nút hoặc mọi trường.

## 5. Bảng phân công trách nhiệm chính (owner)

| Thành viên | Phân hệ/UI | Model chính | Service chính | DAO chính | Pattern/phần dùng chung |
|---|---|---|---|---|---|
| **TV1 — Nền tảng & Customer** | Main, Login, MainFrame, Dashboard, Customer | Admin, Customer | AuthenticationService, CustomerService | AdminDAO, CustomerDAO | ConnectionFactory, BaseManagementPanel (nếu sử dụng), tích hợp UI, enum do cả nhóm chốt |
| **TV2 — Shipper/Vehicle/Dispatch** | ShipperPanel, VehiclePanel, DispatchPanel | Employee, Shipper, Vehicle, Motorbike, Van, Truck, Assignment | ShipperService, VehicleService, DispatchService | ShipperDAO, VehicleDAO, AssignmentDAO | VehicleFactory, kiểm tra tải/suất/phân công |
| **TV3 — Shipment/Pricing** | ShipmentPanel, ShipmentFormDialog, ShipmentDetailDialog | ServiceType, Shipment | ShipmentService | ServiceTypeDAO, ShipmentDAO | ShippingFeeStrategy và 3 implementation, ShippingFeeStrategyFactory |
| **TV4 — Tracking/Payment/Report** | TrackingPanel, PaymentPanel, ReportPanel | TrackingLog, Payment | TrackingService, PaymentService, ReportService | TrackingLogDAO, PaymentDAO, ReportDAO | PaymentMethod và 3 implementation, PaymentMethodFactory, đối soát COD |

**Một file = một owner chính**; thành viên khác vẫn có thể sửa thông qua PR có phối hợp, không có nghĩa cấm hỗ trợ. Họ tên thành viên có thể được bổ sung sau; không tự suy ra danh tính TV1–TV4 từ lịch sử Git.

### 5.1. Phân quyền theo 9 menu

| Menu | Panel | Owner | Người cần phối hợp |
|---|---|---|---|
| Dashboard | DashboardPanel | TV1 | TV4 (dữ liệu báo cáo/COD) |
| Khách hàng | CustomerPanel | TV1 | TV3 (chọn người gửi) |
| Shipper | ShipperPanel | TV2 | TV4 (lịch sử giao/COD) |
| Phương tiện | VehiclePanel | TV2 | TV3 (trọng lượng/dịch vụ) |
| Vận đơn | ShipmentPanel | TV3 | TV1 (Customer), TV4 (Tracking) |
| Điều phối | DispatchPanel | TV2 | TV3 (Shipment), TV4 (Tracking) |
| Theo dõi | TrackingPanel | TV4 | TV2 (Assignment), TV3 (Shipment) |
| Thanh toán/COD | PaymentPanel | TV4 | TV2 (assignment DELIVERED), TV1 (hiển thị tổng hợp) |
| Báo cáo | ReportPanel | TV4 | TV1 (khung UI/Dashboard), TV2–3 (dữ liệu chuyên môn) |

`LoginFrame` và `MainFrame` thuộc TV1 nhưng **không tính thành menu thứ 10/11**.

## 6. Danh sách class theo package — tránh trùng trách nhiệm

### 6.1. Model

| Class | Owner | Vai trò | Quy tắc dùng chung |
|---|---|---|---|
| `Admin` | TV1 | Thông tin Admin để xác thực | Không đưa `passwordHash` vào View/Session gửi cho UI |
| `Customer` | TV1 | Hồ sơ người gửi | Chỉ dùng `com.courier.model.Customer` cho nghiệp vụ |
| `Employee` | TV2 | Lớp trừu tượng chung | **Không tạo bảng `employees`**, không gộp với `Admin` |
| `Shipper` | TV2 | Kế thừa Employee, trạng thái/suất/xe hiện tại | Không tự lưu bộ đếm ACTIVE làm nguồn sự thật |
| `Vehicle` | TV2 | Lớp trừu tượng kiểm tra kiện hàng | Phụ thuộc dữ liệu dịch vụ đã được tải; không truy vấn DB |
| `Motorbike`, `Van`, `Truck` | TV2 | Kế thừa Vehicle/đa hình | Cùng ánh xạ bảng `vehicles` |
| `Assignment` | TV2 | Lịch sử phân công shipper/xe/đơn | ACTIVE/CLOSED/COMPLETED phải đồng bộ DB |
| `ServiceType` | TV3 | Cấu hình dịch vụ/giá | Giá từ DB, không hard-code song song trong UI |
| `Shipment` | TV3 | Vận đơn/trạng thái/fee snapshot | `trackingCode` đọc từ computed column; không tự sửa mã |
| `TrackingLog` | TV4 | Bản ghi chuyển trạng thái | Chỉ một nguồn ghi tracking |
| `Payment` | TV4 | Bản ghi SHIPPING_FEE/COD | Không nhầm với interface `PaymentMethod` |

### 6.2. Service — nguồn logic nghiệp vụ

| Class | Owner | Trách nhiệm độc quyền | Phụ thuộc chính |
|---|---|---|---|
| `AuthenticationService` | TV1 | Xác thực Admin, trả kết quả phiên an toàn | AdminDAO |
| `CustomerService` | TV1 | CRUD/ngừng hoạt động, hạn chế khi có vận đơn | CustomerDAO, ShipmentDAO |
| `ShipperService` | TV2 | Hồ sơ/gán xe/trạng thái/suất nhận | ShipperDAO, VehicleDAO, AssignmentDAO |
| `VehicleService` | TV2 | Hồ sơ/đổi trạng thái, điều kiện còn assignment | VehicleDAO, ShipperDAO, AssignmentDAO |
| `DispatchService` | TV2 | Phân công/bỏ gán, tải/suất, transaction | ShipmentDAO, ShipperDAO, VehicleDAO, AssignmentDAO, TrackingService |
| `ShipmentService` | TV3 | Tạo/sửa/hủy/preview phí, phí chốt, log khởi tạo | ShipmentDAO, CustomerDAO, ServiceTypeDAO, Strategy, TrackingService |
| `TrackingService` | TV4 | **Nguồn duy nhất** xét transition và ghi tracking log | ShipmentDAO, AssignmentDAO, TrackingLogDAO |
| `PaymentService` | TV4 | Thu phí, thu COD, nộp COD, ghi nhận phương thức | PaymentDAO, AssignmentDAO, ShipmentDAO, PaymentMethod |
| `ReportService` | TV4 | Số liệu Dashboard/Report, COD đúng kỳ ghi nhận | ReportDAO; phối hợp TV1 |

**Quy tắc cứng:** `ShipmentService` và `DispatchService` **không tự INSERT `tracking_logs`**; gọi helper nội bộ của `TrackingService` **trong cùng JDBC Connection/transaction**. Các DAO không tự `commit()` khi Service quản lý transaction. `ReportService` không tạo công thức COD thứ hai khác với `PaymentService`.

### 6.3. DAO — một đầu mối SQL cho từng nhóm bảng

| DAO logic | Owner | Bảng chính / mục đích |
|---|---|---|
| `AdminDAO` | TV1 | `admins` / truy vấn tài khoản |
| `CustomerDAO` | TV1 | `customers` / CRUD, tìm kiếm |
| `ShipperDAO` | TV2 | `shippers` / cập nhật hồ sơ/xe |
| `VehicleDAO` | TV2 | `vehicles` / hồ sơ, tổng tải đang dùng |
| `AssignmentDAO` | TV2 | `assignments` / tạo, đóng và đọc phân công |
| `ServiceTypeDAO` | TV3 | `service_types` / đọc cấu hình giá |
| `ShipmentDAO` | TV3 | `shipments` / CRUD theo trạng thái và truy vấn |
| `TrackingLogDAO` | TV4 | `tracking_logs` / thêm, đọc lịch sử, đếm thất bại |
| `PaymentDAO` | TV4 | `payments` / giao dịch thu/nộp và truy vấn COD |
| `ReportDAO` | TV4 | JOIN/aggregate **chỉ đọc** từ các bảng hiện có |

Mỗi DAO phải có **một hợp đồng nhất quán** và **một người sở hữu chính**. Có thể SELECT/JOIN sang bảng khác để phục vụ nghiệp vụ, nhưng không nhân bản class cùng chức năng dưới tên `DispatchShipmentDAO`, `CodPaymentDAO`... khi chưa có quyết định thiết kế.

### 6.4. Factory, Strategy, PaymentMethod

| Nhóm class | Owner | Trách nhiệm |
|---|---|---|
| `VehicleFactory` | TV2 | Tạo đúng `Vehicle` subtype theo `VehicleType` |
| `ShippingFeeStrategy` + `StandardFeeStrategy` + `ExpressFeeStrategy` + `SameDayFeeStrategy` | TV3 | Tính phí theo `ServiceType` từ DB, không chứa SQL |
| `ShippingFeeStrategyFactory` | TV3 | Chọn strategy theo `ServiceCode` |
| `PaymentMethod` + `CashPayment` + `BankTransferPayment` + `EWalletPayment` | TV4 | Validate dữ liệu phương thức ghi nhận thủ công, **không kết nối ngân hàng** |
| `PaymentMethodFactory` | TV4 | Chọn implementation theo `PaymentMethodCode` |

## 7. Enum dùng chung — chỉ tạo một bộ tại B06

**Owner kỹ thuật đề xuất:** TV1 tạo **một lần** tại `com.courier.model.enums` trong **B06**; **TV2–TV4 cùng kiểm tra tập mã** trước khi merge. Đây là quy tắc tổ chức mã nguồn, không tự thay đổi thứ tự B01 → B02 → B03 → B04 → B05 → B06.

| Enum | Mã thống nhất | Module sử dụng |
|---|---|---|
| `ShipmentStatus` | `CHO_PHAN_CONG`, `DA_PHAN_CONG`, `DA_LAY_HANG`, `DANG_GIAO`, `DA_GIAO`, `GIAO_THAT_BAI`, `CHO_HOAN_HANG`, `DA_HOAN_HANG`, `DA_HUY` | TV2/3/4 |
| `AssignmentStatus` | `ACTIVE`, `CLOSED`, `COMPLETED` | TV2/4 |
| `AssignmentEndReason` | `UNASSIGNED`, `CANCELED`, `DELIVERED`, `RETURNED` | TV2/4 |
| `VehicleType` | `MOTORBIKE`, `VAN`, `TRUCK` | TV2/3 |
| `VehicleStatus` | `ACTIVE`, `MAINTENANCE`, `INACTIVE` | TV2 |
| `ShipperWorkStatus` | `ACTIVE`, `ON_LEAVE` | TV2 |
| `ServiceCode` | `STANDARD`, `EXPRESS`, `SAME_DAY` | TV3/2 |
| `TransactionType` | `SHIPPING_FEE`, `COD_COLLECTED`, `COD_REMITTED` | TV4 |
| `PaymentMethodCode` | `CASH`, `BANK_TRANSFER`, `E_WALLET` | TV4 |

**Cấm:** Tạo `ShipmentStatus` riêng trong `ui`, `service`, `dao`; dùng mã khác như `CANCELLED` thay cho `AssignmentEndReason.CANCELED`; dùng chuỗi tiếng Việt để lưu mã trạng thái ở SQL. Nhãn tiếng Việt chỉ dùng cho UI.

## 8. Các phụ thuộc bắt buộc giữa thành viên

| Trường hợp | Người gọi → class cần dùng | Owner cần phối hợp | Giao ước |
|---|---|---|---|
| Đăng nhập | LoginFrame → AuthenticationService → AdminDAO | TV1 | UI không nhận hash mật khẩu |
| Tạo đơn | ShipmentService → CustomerDAO/ServiceTypeDAO | TV3 ↔ TV1 | Người gửi còn hoạt động, giá lấy từ DB |
| Tạo đơn + log | ShipmentService → TrackingService | TV3 ↔ TV4 | **INSERT đơn + log trong 1 transaction** |
| Chọn xe khi phân công | DispatchService → ShipmentDAO | TV2 ↔ TV3 | Dùng trọng lượng + loại dịch vụ đã chốt trên đơn |
| Phân công + log | DispatchService → TrackingService | TV2 ↔ TV4 | **INSERT assignment + đổi trạng thái + log trong 1 transaction** |
| Kết thúc giao | TrackingService → AssignmentDAO | TV4 ↔ TV2 | Đóng đúng assignment `DELIVERED`/`RETURNED` |
| Thu/nộp COD | PaymentService → AssignmentDAO | TV4 ↔ TV2 | COD gắn assignment giao thành công đúng shipment |
| Dashboard và Báo cáo | DashboardPanel/ReportPanel → ReportService/ReportDAO | TV1 ↔ TV4 | Dùng một định nghĩa doanh thu/COD; COD không phải doanh thu |

**Q06:** Khi xác nhận nhiều `COD_REMITTED`, toàn bộ đơn thuộc **cùng một shipper**, mỗi đơn nộp toàn phần, mọi dòng trong **một transaction**. `payments.recorded_at` do SQL Server ghi, báo cáo kỳ thu theo `COD_COLLECTED.recorded_at`.

**Giao thức về API:** Không gọi trực tiếp `Jdbc...DAO` từ UI. Khi cần dùng method chưa có, người phụ trách gửi yêu cầu tới owner với tên method, tham số, kiểu trả về và điều kiện lỗi; owner thống nhất chữ ký trước khi code. Những thay đổi public API phải cập nhật `docs/design/api-contracts.md`.

## 9. Nguồn sự thật của dữ liệu và phạm vi bảng

| Bảng SQL | Model Java liên quan | Owner chính phần Java | Người phối hợp DB |
|---|---|---|---|
| `admins` | `Admin` | TV1 | TV1 |
| `customers` | `Customer` | TV1 | TV3 |
| `vehicles` | `Vehicle`, `Motorbike`, `Van`, `Truck` | TV2 | TV2 |
| `shippers` | `Shipper` (kế thừa `Employee`) | TV2 | TV2 |
| `service_types` | `ServiceType` | TV3 | TV3 |
| `shipments` | `Shipment` | TV3 | TV3/TV4 |
| `assignments` | `Assignment` | TV2 | TV2/TV4 |
| `tracking_logs` | `TrackingLog` | TV4 | TV4/TV3 |
| `payments` | `Payment` | TV4 | TV4/TV1 |

`Employee`, `ReportDAO`, các DTO, Strategy, Factory và PaymentMethod **không tạo bảng mới**. `trackingCode` là computed column sinh từ `shipment_id`; UI không nhập hoặc tự cập nhật nó.

## 10. Điểm cần chốt trước khi triển khai DAO (không chặn B03)

D05 mô tả kiến trúc **DAO interface + lớp `Jdbc...DAO`**. Trong khi đó, D06 cho phép cách gọn hơn: **DAO là class JDBC thông thường**, chỉ có interface khi thật sự cần. Đây là khác biệt **về chi tiết triển khai**, không phải khác biệt nghiệp vụ hay bảng SQL.

**Đề xuất quản lý thống nhất:**

1. Trước khi B05 mở rộng nhiều DAO, cả nhóm chọn **một** trong hai cách:
   - **Cách A (theo sơ đồ D05):** `dao/CustomerDAO.java` là interface, `dao/jdbc/JdbcCustomerDAO.java` là implementation; áp dụng cùng nguyên tắc cho các DAO khác cần interface.
   - **Cách B (tinh gọn theo D06):** `dao/CustomerDAO.java` là class dùng JDBC trực tiếp; không đồng thời tạo thêm `JdbcCustomerDAO` không cần thiết.
2. Với cách nào, **TV1 vẫn sở hữu CustomerDAO**, TV2 sở hữu AssignmentDAO, TV3 sở hữu ShipmentDAO, TV4 sở hữu TrackingLogDAO/PaymentDAO/ReportDAO. Không có hai owner cho cùng thao tác.
3. Ghi lựa chọn vào `docs/design/decisions.md` (quyết định kỹ thuật) và đồng bộ D05/D06 **trước khi cả nhóm triển khai DAO song song**. Chưa tự coi một phương án là đã được phê duyệt.

**Cũng cần thống nhất:** `AuthenticationService.login()` trả `AdminSession` không chứa hash (theo định hướng D05) hay kiểu kết quả an toàn tương đương; nếu D06 cũ còn ghi `Admin`, phải cập nhật một lần trước khi viết Login thật. Không tạo hai hợp đồng đăng nhập cùng tồn tại.

## 11. Quy trình Git và đổi class dùng chung

Nhóm đã chốt Git Workflow mới trong D01: **`feature/*`, `fix/*`, `docs/*` → PR vào `develop` → PR phát hành `develop` vào `main`**. Không push thẳng `main`/`develop`. Tác giả PR **được tự merge** sau khi kiểm tra đạt; **không bắt buộc peer review**.

1. **Trước khi viết:** `git pull --ff-only origin develop`; tạo nhánh riêng từ `develop` mới nhất, không làm trên `docs/stage-1-design`.
2. **Trước khi tạo class:** tìm tên class đã có bằng IDE hoặc `find src/main/java -name '*.java'`; xem class owner ở tài liệu này.
3. **Nếu class thuộc người khác:** gửi yêu cầu cho owner; thống nhất signature và hành vi trước khi sửa. Chỉ một PR chủ trì sửa class đó trong cùng một khoảng tích hợp nếu có thể.
4. **PR nhỏ, theo module:** mô tả file thay đổi, phụ thuộc và cách chạy/test; không đưa mật khẩu hoặc `config.properties` thật lên Git.
5. **Trước khi merge:** chạy Maven Verify trong IntelliJ, kiểm tra import/class trùng, xem `git diff`, kiểm thử đúng/sai phù hợp. Với SQL, kiểm tra trên database thử nghiệm; không tự xóa database đã sử dụng.
6. **Sau merge:** thông báo các thay đổi tên class/API/enum cho nhóm; các thành viên cập nhật `develop` trước khi tiếp tục.

**Gợi ý nhánh theo module:** `feature/customer-crud` (TV1), `feature/shipper-vehicle-dispatch` (TV2), `feature/shipment-pricing` (TV3), `feature/tracking-cod-report` (TV4). Đây là ví dụ, không bắt buộc mỗi người chỉ có một nhánh trong cả đồ án.

### 11.1. Mẫu yêu cầu thay đổi class dùng chung

```text
Class/FQN: com.courier.model.Shipment
Owner: TV3
Người đề xuất: TV2
Mục đích: DispatchService cần đọc cân nặng và ServiceCode
Thay đổi API mong muốn: [method + tham số + kiểu trả về]
Có ảnh hưởng DB/enum/UI không?: [có/không]
Kiểm thử dự kiến: [tình huống]
PR/Issue: [link]
```

## 12. Thời điểm thực hiện và điều kiện bàn giao

| Giai đoạn | Class/việc liên quan | Quy tắc |
|---|---|---|
| **B03 — hiện tại** | Constraint/index trong `sql/01_schema.sql` | **Chỉ làm SQL**; tài liệu này không cho phép tự tạo Java model/DAO khi đang B03 |
| B04 | `sql/02_sample_data.sql` | Seed dữ liệu, không tạo CRUD Java |
| B05 | `ConnectionFactory`, `Customer` Model và `CustomerDAO` minh họa | TV1 triển khai đúng một bộ; có thể thử đọc dữ liệu thật |
| B06 | Package chuẩn, chín enum dùng chung | TV1 tạo một lần theo chốt của cả nhóm; build không trùng |
| Giai đoạn 3 | UI/Login và CRUD Customer/Shipper/Vehicle | Giữ UI đã có, nối Service/DAO thật; loại bỏ dữ liệu mock khi chức năng hoàn thiện |
| Giai đoạn 4 | Shipment, ServiceType, Strategy, dialog | TV3 chủ trì, TV4 phối hợp log tạo đơn |
| Giai đoạn 5 | Dispatch, Tracking, Vehicle policies | TV2/TV4 phối hợp transaction |
| Giai đoạn 6 | PaymentMethod, PaymentService, Report | TV4 chủ trì, TV1 phối hợp Dashboard/UI |

**Một class chỉ được coi là DONE khi:** có file thật trong repo, biên dịch được, có test/kiểm tra theo chức năng, không trùng FQN/chức năng, API đã được thống nhất, PR đã merge vào `develop`. **Không đánh dấu DONE chỉ vì class nằm trong cây dự kiến.**

## 13. Checklist chốt tài liệu trước khi cả nhóm code song song

- [ ] TV1–TV4 xem và xác nhận owner cho từng class/menu.
- [ ] Chốt `ReportPanel` thuộc TV4 (theo Implementation Plan v1.0) và trách nhiệm hỗ trợ của TV1.
- [ ] Bảo đảm source Java hiện tại không bị di chuyển, xóa hoặc tạo lại ngoài phạm vi từng giai đoạn.
- [ ] Chốt ở thời điểm B05: DAO interface + JDBC implementation **hay** class JDBC đơn giản; cập nhật D05/D06 cùng lúc.
- [ ] Chốt hợp đồng AuthenticationService → kiểu kết quả phiên không lộ password hash.
- [ ] B06 dùng một package enum chung, một owner tạo file, cả nhóm xác nhận giá trị.
- [ ] Mỗi người biết phải yêu cầu API của owner nào trước khi sửa class dùng chung.
- [ ] Lưu tài liệu tại `docs/planning/CLASS_OWNERSHIP.md` và đưa qua PR vào `develop`.

---

**Ghi chú quản trị:** Tài liệu này **không sửa mã nguồn, DDL, cấu trúc database hay lịch sử Git**. Các đường dẫn class chưa có là **kế hoạch**, không phải minh chứng đã triển khai. Khi nhóm thay đổi quyền sở hữu, ghi ngày/chủ thể và đồng bộ với Implementation Plan, UML và API Contracts.
