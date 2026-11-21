# PHÂN CÔNG C05 — XÂY DỰNG CHỨC NĂNG QUẢN LÝ PHƯƠNG TIỆN

**Dự án:** Courier Management System v1.3\
**Giai đoạn:** Stage 3 — Giao diện nền và CRUD\
**Mã công việc:** C05\
**Người phụ trách:** TV2; TV1 phối hợp tích hợp `MainFrame`\
**Công nghệ:** Java 21, Java Swing, Maven, JDBC, Microsoft SQL Server\
**Nhánh PR dự kiến:** `feature/c05-vehicle-final` → `develop`\
**Trạng thái:** KẾ HOẠCH ĐỀ XUẤT — chưa phải kết quả nghiệm thu\
**Nguồn đối chiếu:** `PlanC04.md`, Implementation Plan v1.0, đặc tả v1.3 (mục 5.4–5.5), D04 Data Dictionary, D06 API Contracts, `sql/01_schema.sql`.

> **Quyết định đã chốt:** Hoàn thiện, kiểm thử và merge C05 độc lập trước. Hai file `DispatchService.java` và `DispatchPanel.java` TV2 mới thêm sẽ được đưa vào một lượt tích hợp/PR **riêng** sau khi C05 đã có trên `develop`.
>
> **Lưu ý:** Các bản `VehicleService`, `VehicleDAO` và `VehiclePanel` đã chia sẻ trước đây chỉ là nguồn tham khảo; C05.1 phải đối chiếu lại source thực tế mới nhất. Không mặc nhiên coi bất kỳ ca kiểm thử C05 nào là PASS.

---

## I. Mục tiêu của C05

Xây dựng và hoàn thiện **quản lý phương tiện** trên cơ sở code TV2 đã có, không viết lại từ đầu khi không cần thiết.

Admin có thể:

1. Xem danh sách xe từ SQL Server thật.
2. Tìm theo mã hiển thị `XE` + ID hoặc biển số; lọc theo trạng thái.
3. Thêm phương tiện thuộc `MOTORBIKE`, `VAN`, `TRUCK`.
4. Sửa thông tin xe, xem chi tiết, chuyển trạng thái hợp lệ.
5. Biết Shipper hiện tại đang dùng xe, hoặc xe chưa gán cho ai.
6. Gán, đổi, bỏ xe hiện tại của Shipper tại **ShipperPanel**.
7. Không gán cùng một xe cho hai Shipper đồng thời.
8. Không đổi/bỏ xe của Shipper đang có assignment `ACTIVE`.
9. Không chuyển xe đang có assignment `ACTIVE` sang bảo trì/ngừng dùng.
10. Không sửa mất lịch sử xe trên assignment đã có.
11. Thể hiện OOP qua `Vehicle` và các lớp con, `VehicleFactory`.
12. Chạy ổn cùng C03/C04 đã merge vào `develop`.

**Yêu cầu nền:** SQL Server là nguồn dữ liệu chính; không hard-code ArrayList giả lập DB; không thêm bảng/cột vào thiết kế 9 bảng, 71 cột đã chốt.

## II. Phân biệt C04, C05 và Điều phối

### 1. C04 — đã nghiệm thu

Quản lý hồ sơ Shipper, `work_status`, `max_active_shipments`, số assignment ACTIVE, suất còn lại và xem danh sách đơn đang nhận (chỉ đọc). **Không** thực hiện gán/đổi/bỏ phương tiện.

### 2. C05 — đúng phạm vi

- CRUD và tra cứu `vehicles`.
- Trạng thái `ACTIVE`, `MAINTENANCE`, `INACTIVE`.
- Tính xe khả dụng, xem Shipper hiện tại.
- Gán/đổi/bỏ xe bằng cách cập nhật **`shippers.vehicle_id`** theo quy tắc.
- Truy vấn `assignments` ACTIVE để bảo vệ cập nhật; không viết nghiệp vụ phân công.
- `Vehicle` → `Motorbike`/`Van`/`Truck`, Factory và kiểm tra quy tắc loại xe.

### 3. Dispatch T01–T06 — để sau C05

Tạo/đóng assignment, đổi trạng thái Shipment, Tracking, chọn Shipper/xe cho đơn mới, kiểm tra tổng tải/suất tại thời điểm phân công. Các file `DispatchService.java`, `DispatchPanel.java` và interface tích hợp còn thiếu thuộc **PR Dispatch riêng**, không phải phụ thuộc bắt buộc C05.

**Điểm then chốt:** `shippers.vehicle_id` lưu xe hiện tại; `assignments.vehicle_id` lưu **xe lịch sử** của lần phân công. C05 chỉ thay liên kết hiện tại, tuyệt đối không tự sửa hàng loạt assignment cũ.

### 4. Xóa vật lý xe

Đặc tả v1.3 yêu cầu không xóa xe có lịch sử giao hàng, ưu tiên trạng thái **Ngừng sử dụng**. Source tham khảo có `deleteUnused` và nút "Xóa xe chưa dùng"; đây **không phải chức năng bắt buộc của C05**. Mặc định đề xuất **không đưa nút xóa vật lý vào bản nghiệm thu**, trừ khi nhóm phê duyệt chính sách riêng và kiểm thử đầy đủ xe chưa từng có liên kết hiện tại/lịch sử.

---

## III. Cấu trúc dữ liệu và enum

### 1. Bảng `dbo.vehicles` — đúng 5 cột

| Cột | Kiểu SQL Server | Ý nghĩa/quy tắc |
|---|---|---|
| `vehicle_id` | `INT IDENTITY(1,1)`, PK | ID tự sinh; mã UI `XE` + ID |
| `plate_number` | `VARCHAR(20)` NOT NULL | UNIQUE; trim và uppercase |
| `vehicle_type` | `VARCHAR(16)` NOT NULL | `MOTORBIKE` / `VAN` / `TRUCK` |
| `capacity_kg` | `DECIMAL(8,2)` NOT NULL | `> 0` |
| `status` | `VARCHAR(16)` NOT NULL | `ACTIVE` / `MAINTENANCE` / `INACTIVE` |

Không tạo `vehicle_code`, `current_shipper_id`, `active_load_kg`, `available` hoặc bảng riêng cho loại xe.

### 2. Quan hệ liên quan

- `dbo.shippers.vehicle_id`: nullable FK đến `vehicles(vehicle_id)` và **unique filtered index** khi khác NULL. Một Shipper có tối đa một xe hiện tại; một xe không được gán đồng thời cho hai Shipper.
- `dbo.assignments.vehicle_id`: FK bắt buộc, lưu xe **tại thời điểm phân công**. Không tự thay đổi khi Shipper đổi xe.
- `dbo.assignments.status = 'ACTIVE'`: dùng để đọc phân công chưa kết thúc. Khi cần tải trọng, JOIN `shipments.weight_kg`.

### 3. Enum

| Enum | Giá trị | Nhãn UI |
|---|---|---|
| `VehicleType` | `MOTORBIKE`, `VAN`, `TRUCK` | Xe máy, Xe van, Xe tải |
| `VehicleStatus` | `ACTIVE`, `MAINTENANCE`, `INACTIVE` | Hoạt động, Bảo trì, Ngừng sử dụng |
| `ShipperWorkStatus` | `ACTIVE`, `ON_LEAVE` | Hoạt động, Tạm nghỉ |

Không lưu nhãn tiếng Việt vào trường enum; không tạo enum trùng trong Panel.

---

## IV. Quy tắc nghiệp vụ bắt buộc

### Quy tắc 1 — Biển số hợp lệ và duy nhất

Biển số bắt buộc, không toàn khoảng trắng, tối đa 20 ký tự; chuẩn hóa `trim()` và `uppercase` nhất quán trước khi lưu. Kiểm tra trùng ở Service để báo lỗi tốt, **SQL UNIQUE** là chốt cuối khi hai yêu cầu chạy đồng thời. Không áp regex biển số quá chặt khi chưa có quy định cụ thể trong đặc tả.

### Quy tắc 2 — Tải trọng hợp lệ

`capacity_kg > 0` và phải nằm trong miền `DECIMAL(8,2)`. Java dùng `BigDecimal`, không dùng `double`. Từ chối nhập không phải số, 0, âm, quá miền SQL hoặc độ chính xác chưa được chấp nhận; không tự âm thầm làm tròn.

### Quy tắc 3 — Trạng thái phương tiện

Xe `MAINTENANCE` hoặc `INACTIVE` không thể tham gia **phân công mới**. Nếu xe có bất kỳ assignment `ACTIVE`, **không cho** chuyển xe sang `MAINTENANCE` hoặc `INACTIVE`. Service phải kiểm tra lại trong transaction, không chỉ dùng dữ liệu đã hiển thị.

### Quy tắc 4 — Gán xe hiện tại không trùng

Xe A đang là `vehicle_id` của SP1 thì không thể gán cho SP2. Xe đã bỏ gán hợp lệ có thể được người khác dùng. Service kiểm tra tính khả dụng; filtered unique index ngăn cuộc đua hai giao dịch.

### Quy tắc 5 — Xe được gán phải khả dụng

Đề xuất gán xe khi xe tồn tại, có `status = ACTIVE` và không thuộc Shipper khác. Một Shipper `ON_LEAVE` không mặc nhiên bị cấm **lưu xe hiện tại**, vì `ON_LEAVE` chỉ chặn **nhận phân công mới** theo đặc tả; không tự thêm hạn chế ngoài nghiệp vụ.

### Quy tắc 6 — Chặn đổi/bỏ xe khi Shipper có assignment ACTIVE

Nếu SP1 còn assignment `ACTIVE`, từ chối đổi xe A → B hoặc bỏ A → NULL. Nếu không còn ACTIVE, cho phép theo ràng buộc khác. Không tự đóng assignment để đổi xe, không chỉ tin vào bộ đếm của JTable.

### Quy tắc 7 — Không làm sai lịch sử

Đổi Shipper từ xe A sang B chỉ cập nhật `shippers.vehicle_id`; các assignment lịch sử từng dùng A phải giữ `assignments.vehicle_id = A`. Không xóa xe đã có lịch sử giao hàng.

### Quy tắc 8 — Quy tắc sửa loại/tải trọng khi có ACTIVE

Không cho thay đổi loại xe hoặc tải trọng theo cách tạo mâu thuẫn với các assignment ACTIVE. Theo baseline code tham khảo, nếu có ACTIVE thì chặn đổi loại/tải trọng; đây là chính sách an toàn được đề xuất giữ để dễ nghiệm thu. Nếu nhóm muốn nới lỏng, phải chứng minh tổng tải và tính hợp lệ của tất cả đơn ACTIVE vẫn đúng.

### Quy tắc 9 — Tổng tải ACTIVE

Theo đặc tả, tổng `SUM(shipments.weight_kg)` của assignments `ACTIVE` gắn với xe không vượt `capacity_kg`. C05 phải đọc/kiểm tra tải hiện tại khi cập nhật xe. **Kiểm tra tải khi thêm một assignment mới** sẽ do Dispatch thực hiện trong transaction ở giai đoạn sau.

### Quy tắc 10 — Đa hình theo loại xe

| Loại | Điều kiện `supportsShipment` theo v1.3 |
|---|---|
| `MOTORBIKE` | Một kiện `<= 20 kg` và không quá `capacity_kg` thực tế |
| `VAN` | Không vượt `capacity_kg` thực tế |
| `TRUCK` | Không vượt `capacity_kg`; **không nhận dịch vụ `SAME_DAY`** |

Phải thể hiện hành vi OOP qua `Vehicle.supportsShipment(Shipment)` hoặc hợp đồng nhất quán đã chốt với TV3. **Nếu `Shipment` chính thức chưa có trên develop**, không tạo `Shipment` giả trùng class/package trong mã nguồn chính chỉ để compile; ghi rõ phần phụ thuộc và kiểm thử logic có thể thử độc lập. Dispatch sẽ dùng lại quy tắc này khi phân công.

### Quy tắc 11 — Bảo vệ cập nhật chồng (`STALE_DATA`)

Khi mở form, giữ snapshot ban đầu. Trong transaction, đọc lại có khóa phù hợp, so sánh snapshot; nếu bản ghi đã đổi thì trả `STALE_DATA`, không ghi đè. Áp dụng cho sửa xe, đổi trạng thái và đổi xe hiện tại của Shipper theo mức phù hợp. Đây là đề xuất kỹ thuật nhất quán với C04, **không yêu cầu thêm cột rowversion**.

### Quy tắc 12 — An toàn giao dịch và AdminSession

Service xác thực phiên Admin và trạng thái Admin còn hoạt động, kiểm tra dữ liệu, thực thi DML dưới **một transaction**, commit/rollback chính xác. DAO không tự commit trên connection do Service quản lý. Nếu ghi đã commit nhưng refresh GUI lỗi, thông báo **đã lưu, chưa tải lại** thay vì báo ghi thất bại hoặc tự thử INSERT lần hai.

---
## V. Thiết kế giao diện C05

Phong cách **Classic Swing** đã duyệt: giao diện đơn giản, tiêu đề dễ đọc, nút đủ lớn; không sửa thiết kế tổng thể của `MainFrame`.

### 1. `VehiclePanel` — quản lý phương tiện

**Tiêu đề:** QUẢN LÝ PHƯƠNG TIỆN.

**Khu vực tìm kiếm/lọc:**
- Nhập mã hiển thị `XE1` hoặc biển số; tìm kiếm không phân biệt chữ hoa/chữ thường.
- Lọc trạng thái: Tất cả / Hoạt động / Bảo trì / Ngừng sử dụng.
- Lọc loại xe tùy khả năng UI; không bắt buộc làm phức tạp.
- Nút Tìm kiếm và Làm mới.

**Bảng danh sách (`JTable`):**

| Cột | Nội dung |
|---|---|
| Mã xe | `XE` + `vehicle_id` |
| Biển số | `plate_number` |
| Loại xe | `MOTORBIKE`, `VAN`, `TRUCK` (hiển thị nhãn tiếng Việt được) |
| Tải trọng (kg) | `capacity_kg` |
| Trạng thái | Hoạt động/Bảo trì/Ngừng sử dụng |
| Shipper đang dùng | Đọc từ `shippers.vehicle_id`, trống thì "Chưa gán" |

Nếu bảng quá rộng, có thể chuyển cột Shipper sang cửa sổ chi tiết nhưng **không được bỏ khả năng xem** người đang dùng xe.

**Nút chức năng:** Thêm, Sửa, Xem chi tiết, Đổi trạng thái, Tìm kiếm, Làm mới. Nút Xóa vật lý không thuộc tiêu chí bắt buộc; xem mục II.4.

**Form Thêm:** Biển số, loại xe, tải trọng; ID tự sinh. Trạng thái mặc định `ACTIVE` là đề xuất cần đối chiếu DDL và chính sách tạo mới. Không gán Shipper tại form này.

**Form Sửa:** Biển số, loại xe, tải trọng; thông báo rõ nếu bị chặn do assignment ACTIVE, trùng biển số hoặc dữ liệu đã thay đổi. Trạng thái nên có thao tác riêng hoặc cùng hợp đồng Service bảo đảm kiểm tra tương đương.

**Chi tiết:** Hiển thị đủ năm trường xe và Shipper đang dùng; có thể hiển thị tổng tải ACTIVE dạng chỉ đọc nếu DAO sẵn có.

### 2. `ShipperPanel` — gán, đổi hoặc bỏ phương tiện

Bổ sung **tối thiểu** trên màn hình Shipper đã hoàn thành C04:

- Chọn đúng Shipper theo `shipper_id`.
- Nút **Gán / Đổi phương tiện**; combo xe `ACTIVE` còn khả dụng, hiển thị biển số và tải trọng.
- Nút **Bỏ phương tiện**; đặt `vehicle_id = NULL` khi không có assignment ACTIVE.
- Hộp thoại xác nhận trước khi đổi/bỏ; làm mới phần xe sau commit.
- Thông báo rõ nếu xe đã được gán cho người khác hoặc Shipper còn assignment ACTIVE.

**Không sửa lại** phần tên/SĐT/khu vực, trạng thái Shipper, số đơn đang nhận hoặc danh sách đơn ACTIVE trừ thay đổi thật sự cần cho tích hợp C05.

### 3. Các yêu cầu Swing

1. Không gọi JDBC trên **Event Dispatch Thread (EDT)**; dùng `SwingWorker` hay cách tương đương.
2. Cập nhật Swing component trên EDT sau khi worker hoàn thành.
3. Không nhầm `vehicle_id`/`shipper_id` khi JTable được sort/filter (`convertRowIndexToModel` hoặc giữ khóa model).
4. Khi kết quả tác vụ cũ trở về muộn, không ghi đè dữ liệu mới hoặc hiện dialog trên panel đã không còn hợp lệ.
5. Phân biệt lỗi ghi với lỗi refresh sau ghi.
6. Không thêm framework/UI thư viện mới chỉ để làm màn hình này.

---

## VI. Kiến trúc Java cần triển khai

Đường đi:

`VehiclePanel / ShipperPanel → VehicleService / ShipperService → VehicleDAO / ShipperDAO → SQL Server`

### 1. Model kế thừa và Factory

| Class | Trách nhiệm |
|---|---|
| `Vehicle` | Dữ liệu chung: ID, biển số, tải trọng, trạng thái; hành vi chung |
| `Motorbike` | Override điều kiện kiện `<= 20 kg` |
| `Van` | Thừa hưởng quy tắc tải thông thường nếu đủ |
| `Truck` | Override điều kiện cấm dịch vụ `SAME_DAY` |
| `VehicleFactory` | Tạo đúng subclass từ `VehicleType` |

Bốn class Vehicle cùng ánh xạ vào một bảng `dbo.vehicles`, không thêm bảng `motorbikes/vans/trucks`.

### 2. `VehicleDAO`

Nhóm phương thức cần có (tên/chữ ký chính thức phải dựa vào code thật):

- `findAll`, `search`, `findById`, `lockById`.
- `insert`, `updateProfile`, `setStatus`.
- Truy vấn Shipper đang dùng xe (`findCurrentShipper` hoặc JOIN).
- `hasActiveAssignments` và `activeWeight`.
- Truy vấn xe có thể gán: `status = ACTIVE`, chưa được Shipper khác sử dụng.

**Quy tắc DAO:** `PreparedStatement` cho dữ liệu truyền vào; tên bảng/cột đúng SQL Server; đóng ResultSet/PreparedStatement; DAO dùng `Connection` do Service cung cấp trong transaction; không quyết định nghiệp vụ và không tự commit.

### 3. `VehicleService`

API **đề xuất để đối chiếu**, không buộc tạo thêm DTO/interface phức tạp:

- `search(keyword, status, session)` hoặc `list(session)`.
- `getById(vehicleId, session)`.
- `create(plate, type, capacity, session)`.
- `update(vehicleId, draft, expectedOriginal, session)`.
- `setStatus(vehicleId, newStatus, expectedOriginal, session)`.
- `listAvailable(session)`.

**Service chịu trách nhiệm:** kiểm tra AdminSession, validate biển số/BigDecimal/enum, chuẩn hóa, khóa/snapshot, status/tải/assignment, transaction, phân biệt lỗi nghiệp vụ/SQL.

### 4. Gán xe qua `ShipperService` hiện có

Theo D06, ưu tiên đặt API gán xe tại `ShipperService` hoặc service nghiệp vụ dùng chung **đã thống nhất**, không viết hai nơi cùng cập nhật một quan hệ.

Ví dụ hợp đồng:

- `assignVehicle(shipperId, vehicleId, expectedOriginal, session)`.
- `changeVehicle(shipperId, vehicleId, expectedOriginal, session)`.
- `unassignVehicle(shipperId, expectedOriginal, session)`.

Có thể gộp thành một method nhận `vehicleId` nullable nếu dễ kiểm thử hơn. Trong một transaction: khóa/đọc lại Shipper, xe, người đang dùng xe, assignment ACTIVE → validate → UPDATE `shippers.vehicle_id` → commit/rollback. **Không UPDATE `assignments.vehicle_id`.**

### 5. `ServiceSupport`, Assignment và source ngoài phạm vi

- Bản `VehicleService` từng chia sẻ có gọi `ServiceSupport`. Chỉ chuyển class đó sang PR nếu thật sự cần, đã rà cơ chế connection, rollback và AdminSession. Tránh tạo abstraction trùng với C04.
- `AssignmentDAO`/`Assignment.java`: **không đưa vào C05** nếu C05 chỉ cần đọc assignment ACTIVE qua SQL của DAO. Phương thức tạo/đóng assignment thuộc Điều phối.
- Tuyệt đối **không** mang `DispatchService.java`, `DispatchPanel.java` hoặc package `integration` chỉ để Dispatch compile.
- Tái sử dụng các enum, `Shipper`, `AdminSession` và phần C04 **mới nhất** trên develop, không chép phiên bản C04 cũ vào PR.

### 6. Những điểm cần xác minh trong source TV2

Các bản source tham khảo trước đó có `VehicleService.list/create/update/deleteUnused`; `VehiclePanel` gọi Service đồng bộ trong event UI, chưa thấy tìm/lọc hoặc xem Shipper hiện tại; `VehicleDAO` đã có SQL `hasActiveAssignments` và `activeWeight`. **Đây không phải kết luận về source mới nhất**. C05.1 phải kiểm chứng từng điểm bằng diff và test, sau đó chỉ sửa phần chưa đạt.

---

## VII. Tích hợp với MainFrame và C04

- `MainFrame` do TV1 sở hữu; thay đúng placeholder menu **Phương tiện** bằng `VehiclePanel` thật. Đọc constructor thực tế trước khi sửa; truyền phiên Admin/dependency cần thiết.
- Không sửa `LoginFrame`, `CustomerPanel`, `DashboardPanel` hoặc thiết kế khung cửa sổ.
- `ShipperPanel` đã merge C04: chỉ bổ sung UI gán/đổi/bỏ xe và lời gọi Service tương ứng; giữ nguyên các chức năng C04 đã nghiệm thu.
- Tránh khởi tạo worker/truy vấn lặp nhiều lần khi đổi CardLayout.
- Chạy hồi quy Login → Customer → Shipper → Vehicle và chuyển giữa 9 menu; không để chức năng C05 làm sai dữ liệu C04.

---

## VIII. Phân chia C05 thành bốn bước

Các mã C05.1–C05.4 là **mốc thực hiện nội bộ** để kiểm soát chất lượng, không phải nhiệm vụ mới trong Implementation Plan v1.0.

### C05.1 — Khảo sát source read-only

TV2 hoặc người rà soát cần:

1. Xác nhận `develop` mới nhất đã có C04 và chạy thành công.
2. Kiểm tra `review/c04-c05`, `origin/feature/c05-vehicle-management`, các file chưa commit và hai commit Dispatch mới; **không reset/clean/force**.
3. Đọc D04, D06, đặc tả v1.3, `sql/01_schema.sql`, index trên `shippers.vehicle_id`.
4. Đọc toàn bộ `Vehicle`, subclass, Factory, DAO, Service, Panel, `ServiceSupport` và caller.
5. Đọc `ShipperDAO`, `ShipperService`, `ShipperPanel` hiện trên `develop`, không lấy hợp đồng C04 cũ làm chuẩn.
6. Kiểm tra model `Shipment` đã có chưa; nếu chưa, xác định phụ thuộc của `supportsShipment` với TV3.
7. Xác định file thực sự thuộc C05, những file trùng C04 cũ và code Dispatch cần loại.
8. Rà trạng thái, gán xe, transaction, xác thực Admin, stale data, UI thread và thao tác xóa.
9. Chạy Maven Verify trên bản source thích hợp; báo FAIL nếu lỗi và ghi nguyên nhân.
10. Lập ma trận **đã làm / thiếu / sai / chưa xác nhận** và phương án sửa từng file.

**Bàn giao:** Báo cáo rà soát + danh sách file C05 dự kiến; **chưa tự viết lại source, chưa merge Git**.

### C05.2 — Hoàn thiện Model, DAO và Service

- Kiểm thử hoặc hoàn thiện phân cấp Vehicle và Factory.
- Chuẩn hóa biển số, validate `capacity_kg`/enum và SQL UNIQUE.
- Bổ sung AdminSession cho API đọc/ghi theo chính sách dự án.
- Chặn đổi trạng thái/loại/tải khi còn assignment ACTIVE.
- Đọc Shipper hiện tại, danh sách xe khả dụng; triển khai gán/đổi/bỏ xe với transaction.
- Xử lý `STALE_DATA`, cạnh tranh gán một xe, lỗi SQL/rollback.
- Test Service/DAO; không phải xây UI ở mốc này.

**Bàn giao:** Maven compile/verify phù hợp, smoke Service/JDBC có dữ liệu có ACTIVE, kết quả valid/invalid/rollback rõ ràng.

### C05.3 — Hoàn thiện giao diện và tích hợp

- Hoàn thiện VehiclePanel: danh sách/tìm/lọc/thêm/sửa/chi tiết/trạng thái/Shipper hiện tại.
- Bổ sung nút gán/đổi/bỏ xe vào ShipperPanel đã có C04.
- Dùng SwingWorker, xử lý thông báo, refresh, sorting và session đúng.
- Tích hợp VehiclePanel vào MainFrame tối thiểu cùng TV1.
- Chạy GUI thủ công; không làm hỏng C03/C04.

**Bàn giao:** Giao diện Classic Swing được kiểm tra và duyệt; không treo UI, dữ liệu thật, lỗi rõ ràng.

### C05.4 — Kiểm thử SQL Server thật, nghiệm thu và PR

- Chuẩn bị DB test C05 **riêng**, từ schema/seed chính thức; không chạm DB phát triển hoặc database B04 gốc.
- Tạo fixture có xe ACTIVE/MAINTENANCE/INACTIVE, shipper có/không xe, assignment ACTIVE/CLOSED/COMPLETED và lịch sử.
- Chạy đầy đủ C05-T01–T32, phân biệt GUI/manual, offline smoke và JDBC thật.
- Đối chiếu trước/sau các bảng; xác minh lịch sử không đổi.
- Chạy Maven Verify, smoke riêng, `git diff --check`; test hồi quy Login/Customer/Shipper.
- Tạo PR độc lập từ `origin/develop` **đã có C04**. Chỉ stage file C05, kiểm tra `Files changed`.
- Ghi kết quả và giới hạn trong **mô tả PR**; không bắt buộc tạo file nghiệm thu riêng nếu nhóm không muốn.
- Merge khi đủ điều kiện, sau đó chạy chương trình trên `develop` mới và xác nhận C05 đã tích hợp.

**Bàn giao:** PR C05 độc lập, đủ bằng chứng kiểm thử; không chứa Dispatch hoặc bản C04 cũ.

---
## IX. Các trường hợp kiểm thử bắt buộc C05

**Các ID C05-T01–T32 dưới đây được đề xuất mới theo kế hoạch này**, không phải test case đã PASS hoặc test case có sẵn trong PlanC04. Mỗi ca cần ghi kết quả `PASS / FAIL / BLOCKED / NOT RUN` kèm bằng chứng phù hợp. Không tự đánh PASS nếu chỉ có dữ liệu thử bằng 0 assignment ACTIVE.

| ID | Trường hợp | Kết quả mong muốn |
|---|---|---|
| **C05-T01** | Đọc danh sách phương tiện | Dữ liệu đúng từ `dbo.vehicles` SQL Server |
| **C05-T02** | Tìm xe theo mã XE, biển số; khác hoa/thường | Kết quả đúng xe |
| **C05-T03** | Lọc `ACTIVE`, `MAINTENANCE`, `INACTIVE` | Kết quả đúng bộ lọc |
| **C05-T04** | Thêm xe hợp lệ mỗi loại MOTORBIKE/VAN/TRUCK | INSERT thành công, ID tự sinh, Factory đúng subclass |
| **C05-T05** | Biển số trống hoặc chỉ có khoảng trắng | Từ chối, không ghi DB |
| **C05-T06** | Biển số có khoảng trắng đầu/cuối, chữ thường | Chuẩn hóa trim/uppercase nhất quán |
| **C05-T07** | Trùng biển số khi thêm/sửa | Từ chối, SQL UNIQUE vẫn bảo vệ |
| **C05-T08** | Tải trọng 0 hoặc âm | Từ chối |
| **C05-T09** | Tải trọng không phải số, vượt DECIMAL(8,2) hoặc sai precision/scale | Từ chối, không tự làm tròn sai |
| **C05-T10** | Type/status null hoặc không hợp lệ ở Service | Từ chối rõ ràng, không phá DB |
| **C05-T11** | Sửa biển số/loại/tải trọng hợp lệ (không ACTIVE) | UPDATE đúng `vehicle_id` |
| **C05-T12** | Xem chi tiết xe đang có/chưa có Shipper | Hiển thị đúng người dùng hoặc "Chưa gán" |
| **C05-T13** | Xe không có assignment ACTIVE, ACTIVE → MAINTENANCE | Thành công |
| **C05-T14** | Xe không có ACTIVE, chuyển INACTIVE rồi kích hoạt lại | Thành công theo mã trạng thái |
| **C05-T15** | Xe có assignment ACTIVE, đổi MAINTENANCE/INACTIVE | Từ chối, vẫn trạng thái cũ |
| **C05-T16** | Xe có ACTIVE, sửa loại/tải trọng trái quy tắc | Từ chối, không tạo bất nhất |
| **C05-T17** | SP chưa có xe, gán xe ACTIVE chưa ai dùng | `shippers.vehicle_id` đúng; vehicle không bị nhân đôi |
| **C05-T18** | Xe đang thuộc SP1, cố gán tiếp SP2 | Từ chối; giữ liên kết SP1 |
| **C05-T19** | Cố gán xe MAINTENANCE hoặc INACTIVE | Từ chối |
| **C05-T20** | SP có assignment ACTIVE, thử đổi A → B | Từ chối; giữ xe A |
| **C05-T21** | SP có assignment ACTIVE, thử bỏ A → NULL | Từ chối |
| **C05-T22** | SP không có ACTIVE, đổi A → B | Thành công, xe A được giải phóng |
| **C05-T23** | SP không có ACTIVE, bỏ xe | `shippers.vehicle_id = NULL` |
| **C05-T24** | Hai phiên đồng thời gán cùng một xe cho hai SP | Tối đa một thành công; filtered UNIQUE bảo vệ |
| **C05-T25** | Hai form sửa xe dùng snapshot cũ | `STALE_DATA`, không ghi đè dữ liệu mới |
| **C05-T26** | Admin đã logout hoặc inactive | Service từ chối thao tác được bảo vệ |
| **C05-T27** | Gây lỗi có kiểm soát giữa giao dịch gán/đổi/ghi | Rollback, không lưu nửa chừng |
| **C05-T28** | Đổi xe sau khi assignment cũ đã kết thúc | `assignments.vehicle_id` lịch sử giữ nguyên |
| **C05-T29** | Đóng/mở lại ứng dụng hoặc Connection mới | Dữ liệu đã commit vẫn tồn tại |
| **C05-T30** | Sắp xếp JTable rồi sửa xe/gán xe cho SP | Tác động đúng `vehicle_id`/`shipper_id` |
| **C05-T31** | Chuyển Dashboard ↔ Shipper ↔ Vehicle, JDBC chậm | UI không treo, không tải nhầm, session còn hợp lệ |
| **C05-T32** | Kiểm tra quy tắc theo loại xe và tổng tải ACTIVE | MOTORBIKE >20kg từ chối; VAN theo capacity; TRUCK từ chối SAME_DAY; tải tính đúng |

**Ghi chú bắt buộc:** C05-T32 kiểm tra *model/hợp đồng và truy vấn*; tạo assignment mới và cập nhật Shipment/Tracking là việc của Dispatch, phải có test tích hợp riêng khi Dispatch sẵn sàng. Nếu model Shipment chính thức chưa có, ghi rõ ca nào đang `BLOCKED`/được phê duyệt hoãn, không tự gọi C05-T32 là PASS toàn phần.

**Bốn trường hợp bổ sung nên thử nếu có thời gian:**

- Ghi DB đã commit nhưng refresh GUI thất bại: báo rõ đã lưu, không tự ghi lần hai.
- Dùng xe từng có assignment CLOSED/COMPLETED: không xóa lịch sử, không xóa xe đã dùng.
- Hai giao dịch trạng thái/assignment tranh chấp trên cùng xe: sẽ kiểm tra tích hợp khi Dispatch có API chính thức.
- Thay đổi tìm kiếm/lọc trong lúc worker chưa kết thúc: kết quả cũ không ghi đè bộ lọc mới.

**Phân lớp bằng chứng:**

- **Offline/unit/service smoke:** validation, phân cấp OOP, lỗi xung đột giả lập, UI headless.
- **JDBC SQL thật:** UNIQUE, FK, transaction, tải ACTIVE, history, cập nhật xe thật.
- **GUI thủ công:** hiển thị, điều hướng, sort, phản hồi, thông báo lỗi và xác nhận.
- **Maven Verify:** build và những test Maven thực sự được cấu hình chạy; test `main()` phải chạy riêng.

---

## X. Các quy tắc kỹ thuật

1. Java 21, Maven, JDBC Microsoft SQL Server theo cấu hình dự án.
2. Chỉ một vai trò **Admin**; dùng phiên và kiểm tra Admin như C01/C04.
3. UI không viết SQL, DAO không hiển thị `JOptionPane`, Service kiểm tra nghiệp vụ.
4. Tất cả SQL có dữ liệu đầu vào dùng `PreparedStatement`.
5. Mọi giao dịch liên bảng dùng chung `Connection` và `commit/rollback` đúng nơi.
6. Không thêm bảng thứ 10 hoặc cột mới vào 9 bảng/71 cột đã chốt.
7. Không thêm cột `current_shipper_id` vào `vehicles`; liên kết xe hiện tại là `shippers.vehicle_id`.
8. Không sửa/làm mất `assignments.vehicle_id` lịch sử.
9. Không triển khai tạo/đóng assignment, Tracking hoặc Dispatch trong C05.
10. Không đưa bản C04 cũ trở lại `develop` khi tách PR C05.
11. Không xóa vật lý phương tiện đã sử dụng; không thêm nút xóa nếu chưa chốt.
12. Không sửa class TV1/TV3/TV4 ngoài điểm tích hợp tối thiểu đã thống nhất.
13. Không tạo framework, ORM, controller tầng thừa hoặc interface khó dùng trong MVP.
14. Test trên DB riêng có thể dựng lại từ DDL và seed, không ghi dữ liệu thử lên DB dùng chung.
15. Không commit `config.properties`, password, JDBC auth DLL hay file DB local.
16. Trong chương trình test `main()`, log tiếng Việt **không dấu**; Swing dùng tiếng Việt dễ hiểu.
17. Không diễn giải một lần Maven BUILD SUCCESS thành JDBC smoke PASS nếu chưa chạy test SQL thật.
18. Phân biệt lỗi P0/P1 chặn nghiệm thu với cải tiến UI nhỏ có thể ghi vào PR.

---

## XI. Quy trình Git — áp dụng đúng trạng thái repository hiện tại

### 1. Hiện trạng đã xác nhận từ Git Bash

- C04 đã merge vào `develop`, chạy chương trình tích hợp PASS.
- Thư mục chính `E:/Projects/Courier-Management-System` đang giữ `review/c04-c05`; có các thay đổi C04 chưa commit được khôi phục bằng stash, cần bảo toàn.
- `origin/feature/c05-vehicle-management` của TV2 có cả lịch sử C04 cũ, source Vehicle và hai commit mới `2aae424`, `fd97c2c` bổ sung Dispatch.
- Không được merge nguyên nhánh C05 cũ vào develop; không force-push hoặc xóa commit của TV2.
- `E:/Projects/Courier-C04-Final` là worktree riêng từng dùng cho C04; không cần đụng tới khi bắt đầu C05.

### 2. Tạo nhánh C05 sạch sau C05.1

**Chỉ chạy khi đã xong rà soát read-only, đã kiểm tra tên nhánh/worktree chưa tồn tại:**

```bash
cd "E:/Projects/Courier-Management-System"
git fetch origin
git status -sb
git worktree list
git branch --list feature/c05-vehicle-final
git worktree add -b feature/c05-vehicle-final ../Courier-C05-Final origin/develop
```

`git worktree add` giữ nguyên file chưa commit của nhánh review trong thư mục chính; source chưa commit không tự sao chép sang worktree mới.

### 3. Chuyển đúng code C05 sang nhánh mới

**File mới dự kiến**, phải rà soát phụ thuộc khi chuyển:

- `src/main/java/com/courier/model/Vehicle.java`
- `.../model/Motorbike.java`, `Van.java`, `Truck.java`
- `.../factory/VehicleFactory.java`
- `.../dao/VehicleDAO.java`
- `.../service/VehicleService.java`
- `.../ui/VehiclePanel.java`
- `.../service/ServiceSupport.java` **chỉ nếu thực sự cần và đã kiểm tra**.
- Các smoke test C05 mới, nếu có.

**File trên develop cần chỉnh nhỏ, tuyệt đối không copy đè toàn bộ từ nhánh TV2 cũ:**

- `ShipperDAO.java`, `ShipperService.java`, `ShipperPanel.java` — chỉ bổ sung gán/đổi/bỏ xe.
- `MainFrame.java` — chỉ tích hợp VehiclePanel và dependency/session cần thiết.

**Không đưa vào PR C05:** `DispatchService.java`, `DispatchPanel.java`, `AssignmentDAO.java`, `Assignment.java` nếu không thật sự cần cho Vehicle, package `integration` của Dispatch; không đổi SQL schema hay các class C04 không liên quan.

**Quan trọng về Git diff:** `git diff origin/develop...origin/feature/c05-vehicle-management` có thể liệt kê ShipperDAO/Employee/ShipperPanel như file A vì so từ merge-base cũ. **Điều đó không có nghĩa develop chưa có C04.** Trước khi chép file, so với phiên bản `develop` thật và áp dụng từng thay đổi tối thiểu.

### 4. Rà soát, commit và PR

1. `mvn clean verify` trên worktree C05 riêng; chạy smoke Service/UI/JDBC theo cấu hình.
2. Test DB C05 với xe đang gán/ACTIVE/historical, cả tình huống sai và rollback.
3. Kiểm tra `git diff --check`, `git diff --cached --name-only`, `git diff --cached --stat`, `git status -sb`.
4. Stage **đích danh** file thuộc C05, không `git add -A` khi chưa kiểm tra.
5. Commit prefix theo Git Workflow (`feat`, `fix`, `refactor`), push nhánh `feature/c05-vehicle-final`.
6. Tạo PR: **base `develop`**, compare `feature/c05-vehicle-final`.
7. Kiểm tra `Files changed`, build/test, xung đột, bí mật cấu hình và những file ngoài phạm vi.
8. Nhóm không bắt buộc peer review; tác giả có thể tự merge **sau khi** mọi điều kiện đạt.
9. Sau merge, cập nhật `develop` an toàn và chạy thử MainFrame/Vehicle/Shipper.
10. Sau khi C05 hoàn tất mới bắt đầu branch/PR **Dispatch** trên nền develop đã có C04 + C05.

**Không thực hiện:** `reset --hard`, `clean -fd`, `pull` trực tiếp trên review branch đang bẩn, xóa worktree, `stash drop`, force-push hoặc merge tự động khi chưa có yêu cầu.

---

## XII. Tiêu chí nghiệm thu C05

Chỉ đánh dấu **C05 HOÀN THÀNH** khi:

- [ ] `VehiclePanel` sử dụng SQL Server thật, đầy đủ danh sách/tìm/lọc/thêm/sửa/trạng thái/chi tiết.
- [ ] Biển số được chuẩn hóa và không trùng; tải trọng `DECIMAL(8,2)` hợp lệ.
- [ ] Mã `XE` suy từ ID, không có cột dư; enum đúng mã D04.
- [ ] Phân cấp `Vehicle` → `Motorbike`/`Van`/`Truck` và Factory có kiểm thử OOP phù hợp.
- [ ] Xem được xe đang thuộc Shipper nào và xe chưa gán.
- [ ] Gán/đổi/bỏ xe từ `ShipperPanel` được lưu vào `shippers.vehicle_id` đúng quy tắc.
- [ ] Một xe không gán cho hai Shipper đồng thời, có cả bảo vệ SQL unique filtered.
- [ ] Không đổi/bỏ xe khi Shipper còn assignment ACTIVE.
- [ ] Không chuyển xe sang bảo trì/ngừng dùng khi còn assignment ACTIVE.
- [ ] Không sửa lịch sử `assignments.vehicle_id` và không xóa xe đã có lịch sử.
- [ ] Đã xác thực AdminSession, bảo vệ dữ liệu chồng và rollback transaction.
- [ ] JDBC không treo EDT, không nhầm `vehicle_id`/`shipper_id` sau khi sort/filter JTable.
- [ ] C05-T01–T32 có kết quả nghiệm thu minh bạch; mọi P0/P1 đã xử lý, các trường hợp phụ thuộc giai đoạn sau được ghi riêng và chấp thuận nếu có.
- [ ] Maven Verify, smoke Service/UI và kiểm thử SQL Server thật PASS trên nhánh C05 độc lập.
- [ ] Login/Customer/Shipper/Vehicle và MainFrame được kiểm thử hồi quy.
- [ ] PR `feature/c05-vehicle-final` → `develop` không mang Dispatch, C04 cũ hoặc secrets.
- [ ] Đã merge vào develop và chạy chương trình sau merge thành công.

**Mục tiêu cuối:** Admin có thể quản lý hồ sơ xe và xe hiện tại của Shipper bằng Java Swing, SQL Server giữ dữ liệu bền vững và lịch sử giao hàng, OOP minh bạch, sẵn sàng triển khai Điều phối ở bước tiếp theo.

---

## Phụ lục A — Fixture SQL Server test tối thiểu

Tạo DB C05 riêng từ script schema và seed chính thức:

- Ít nhất 6 xe đủ ba loại và ba trạng thái, gồm xe đang được dùng và xe chưa dùng.
- Ít nhất 4 Shipper: chưa có xe, có xe không có ACTIVE, có xe với 1–2 assignment ACTIVE, một người để thử gán trùng.
- Có assignment `ACTIVE`, `CLOSED`, `COMPLETED` và shipment khối lượng/dịch vụ phù hợp.
- Có xe từng dùng trong assignment đã đóng nhưng không còn là xe hiện tại.
- Có hai phiên thử gán cùng xe, thay đổi snapshot để test STALE_DATA và unique filtered.
- Kiểm tra trước/sau các bảng `assignments`, `shipments`, `tracking_logs` để đảm bảo C05 không sửa lịch sử.

**Không tuyên bố PASS** bài chặn status/đổi xe nếu dữ liệu chỉ có 0 assignment ACTIVE.

## Phụ lục B — Các điểm ưu tiên rà soát

| Ưu tiên | Hạng mục cần xác minh | Phương pháp |
|---|---|---|
| P1 | Có API/UI gán, đổi, bỏ xe hay chưa | Đọc ShipperService/Panel trên develop, test GUI |
| P1 | VehicleService có bảo vệ AdminSession, stale snapshot | Service smoke với logout/inactive/two snapshots |
| P1 | Chặn thay đổi khi có assignment ACTIVE | DB test có assignment ACTIVE thật |
| P1 | Gán trùng cùng xe ở hai phiên | Transaction + unique filtered test |
| P1 | PR có code C04 cũ/Dispatch không | So Files changed theo develop mới |
| P2 | VehiclePanel truy vấn trên EDT | Test thao tác khi DB phản hồi chậm |
| P2 | Tìm/lọc và xem Shipper hiện tại | Đối chiếu UI với đặc tả v1.3 |
| P2 | Trạng thái ghi thành công nhưng refresh thất bại | Mô phỏng lỗi refresh |
| P2 | Nút xóa vật lý chưa có chính sách rõ | Đối chiếu lịch sử và quyết định nhóm |
| P2 | Contract `supportsShipment(Shipment)` phụ thuộc TV3 | Đọc model/API thực tế, không tạo class trùng |
| P3 | Tính nhất quán font/nút/nhãn XE | Rà giao diện Classic Swing |

**Quy tắc review:** Chỉ kết luận lỗi sau khi đọc đúng source hiện hành và có bằng chứng test. Phân biệt yêu cầu cứng của v1.3 với đề xuất chất lượng như STALE_DATA, SwingWorker, hạn chế xóa vật lý.
