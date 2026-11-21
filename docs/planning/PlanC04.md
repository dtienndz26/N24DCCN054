# PHÂN CÔNG C04 — XÂY DỰNG CHỨC NĂNG QUẢN LÝ SHIPPER

**Dự án:** Courier Management System v1.3  
**Giai đoạn:** Stage 3 — Giao diện nền và CRUD  
**Mã công việc:** C04  
**Người phụ trách:** TV2  
**Công nghệ:** Java 21, Java Swing, Maven, JDBC, Microsoft SQL Server  
**Nhánh Git dự kiến:** `feature/c04-shipper-management`

## I. Mục tiêu của C04

Xây dựng chức năng quản lý nhân viên giao hàng (Shipper) cho hệ thống Courier Management System.

Sau khi hoàn thành C04, Admin phải có khả năng:

1. Xem danh sách Shipper được lưu trong SQL Server.
2. Tìm kiếm theo mã, họ tên và số điện thoại.
3. Lọc theo trạng thái làm việc.
4. Thêm Shipper mới.
5. Sửa thông tin Shipper.
6. Xem thông tin chi tiết.
7. Cho Shipper tạm nghỉ hoặc kích hoạt lại.
8. Xem số vận đơn Shipper đang phụ trách.
9. Xem số suất nhận đơn còn lại của Shipper.
10. Chặn những thay đổi vi phạm quy tắc nghiệp vụ.

**Yêu cầu quan trọng:** Mọi dữ liệu phải được đọc và lưu bằng SQL Server thật. Không sử dụng danh sách hard-code hoặc ArrayList làm nguồn dữ liệu chính.

## II. Phân biệt C04 với C05 và Điều phối

### 1. C04 — Quản lý hồ sơ Shipper

Tập trung vào:
- Thông tin cá nhân Shipper.
- Trạng thái làm việc.
- Giới hạn số đơn được phép nhận.
- Số đơn đang phụ trách.
- Khả năng nhận thêm đơn.

### 2. C05 — Quản lý phương tiện

Tập trung vào:
- Thêm/sửa/trạng thái phương tiện.
- Gán xe hiện tại cho Shipper.
- Đổi hoặc bỏ xe.
- Ngăn một xe được gán đồng thời cho hai Shipper.

Theo đặc tả, thao tác gán xe sẽ nằm trên ShipperPanel nhưng triển khai ở C05.

### 3. Giai đoạn Điều phối T01–T06

Tập trung vào:
- Phân công một vận đơn cho Shipper.
- Kiểm tra xe, tải trọng và số suất còn lại.
- Tạo/cập nhật assignment.
- Bỏ phân công.
- Phối hợp cập nhật trạng thái vận đơn và tracking.

**Trong C04 tuyệt đối chưa viết chức năng phân công vận đơn.**

---

## III. Cấu trúc bảng `shippers`

Cần đọc kỹ `docs/design/data-dictionary.md` và đối chiếu với `sql/01_schema.sql`.

Bảng `dbo.shippers` gồm 7 cột:

| Cột SQL Server | Kiểu dữ liệu | Ý nghĩa |
|---|---|---|
| `shipper_id` | `INT IDENTITY`, PK | ID Shipper, tự tăng |
| `name` | `NVARCHAR(100)` | Họ và tên |
| `phone` | `VARCHAR(20)` | Số điện thoại |
| `service_area` | `NVARCHAR(100) NULL` | Khu vực phụ trách |
| `work_status` | `VARCHAR(16)` | Trạng thái làm việc |
| `max_active_shipments` | `INT` | Số đơn tối đa được nhận |
| `vehicle_id` | `INT NULL`, FK | Xe hiện tại của Shipper |

Các điểm cần ghi nhớ:

- `shipper_id` được SQL Server sinh tự động.
- UI hiển thị mã Shipper theo quy tắc `SP` + ID. Ví dụ ID 5 hiển thị `SP5`.
- Không tạo cột `shipper_code`.
- `service_area` có thể để trống.
- `vehicle_id` có thể NULL.
- `max_active_shipments` phải lớn hơn hoặc bằng 1.
- Không có cột lưu số đơn đang nhận.
- Không thêm `active_shipments_count` hoặc `remaining_capacity` vào bảng.
- Không thêm bảng `employees`.

### Trạng thái làm việc

Sử dụng đúng hai mã:

| Mã lưu trong SQL | Hiển thị trên giao diện |
|---|---|
| `ACTIVE` | Hoạt động |
| `ON_LEAVE` | Tạm nghỉ |

Không lưu trực tiếp chuỗi "Hoạt động" hoặc "Tạm nghỉ" vào cột `work_status`.

Tái sử dụng enum `ShipperWorkStatus` chung của dự án nếu đã có. Không tự tạo enum trùng tại UI hoặc DAO.

---

## IV. Các quy tắc nghiệp vụ bắt buộc

### Quy tắc 1 — Số đơn đang nhận là dữ liệu tính toán

Số vận đơn đang phụ trách phải được tính bằng số assignment của Shipper có trạng thái `ACTIVE`.

Ví dụ:

Shipper SP5 có:
- Giới hạn tối đa: 5 đơn.
- Đang phụ trách: 2 đơn ACTIVE.

Khi đó:
- `activeCount = 2`
- `remainingSlots = 5 - 2 = 3`

Hệ thống hiển thị SP5 còn 3 suất trống.

Không lưu `activeCount` hoặc `remainingSlots` vào database.

### Quy tắc 2 — Không giảm giới hạn dưới số đơn đang nhận

Ví dụ SP5 đang có 3 assignment ACTIVE.

- Đổi giới hạn từ 5 xuống 4: Cho phép.
- Đổi từ 5 xuống 3: Cho phép.
- Đổi từ 5 xuống 2: Từ chối.

Service phải kiểm tra lại số assignment ACTIVE trong transaction trước khi cập nhật.

Không chỉ kiểm tra bằng giá trị đã hiển thị trên JTable, vì dữ liệu có thể thay đổi trong lúc người dùng mở form.

### Quy tắc 3 — Không cho Shipper tạm nghỉ khi đang nhận đơn

Ví dụ:

SP3 đang ACTIVE và có 2 vận đơn chưa kết thúc.

Admin nhấn "Tạm nghỉ".

Hệ thống phải từ chối và thông báo rõ, chẳng hạn:

"Shipper đang phụ trách 2 vận đơn. Cần xử lý các phân công hiện tại trước khi chuyển sang Tạm nghỉ."

Nếu không có assignment ACTIVE, cho phép chuyển sang `ON_LEAVE`.

### Quy tắc 4 — Shipper tạm nghỉ không được nhận phân công mới

Shipper có trạng thái `ON_LEAVE` không đủ điều kiện nhận đơn.

Trong C04, Service quản lý trạng thái này. Khi đến giai đoạn Điều phối, DispatchService sẽ kiểm tra trạng thái trước khi tạo assignment.

Chưa cần xây dựng DispatchService trong C04.

### Quy tắc 5 — Khu vực phụ trách chỉ để tham khảo

`service_area` là thông tin giúp Admin cân nhắc khi điều phối.

Ví dụ Shipper SP4 có `service_area = "Vũng Tàu"`.

Điều này không có nghĩa phần mềm tự động chặn mọi đơn ngoài Vũng Tàu.

Không lập trình kiểm tra địa chỉ giao hàng theo service_area trong C04.

### Quy tắc 6 — Không cho cập nhật chồng dữ liệu cũ

Khi Admin mở form sửa Shipper, hệ thống phải giữ snapshot của thông tin ban đầu.

Khi bấm Lưu:
1. Service mở transaction.
2. Đọc lại Shipper dưới khóa phù hợp.
3. So sánh dữ liệu hiện tại với snapshot.
4. Nếu hồ sơ đã thay đổi, trả lỗi `STALE_DATA`.
5. Không ghi đè thông tin mới hơn.
6. Chỉ UPDATE nếu dữ liệu vẫn hợp lệ.

Áp dụng tương tự khi thay đổi `work_status`.

### Quy tắc 7 — Không tự xóa lịch sử

Trong phạm vi C04 đề xuất:
- Chưa triển khai nút Xóa vật lý.
- Sử dụng "Tạm nghỉ" để tạm ngừng phân công.
- Không DELETE các assignment hoặc dữ liệu lịch sử.

Hợp đồng D06 có đề xuất `deleteUnused`, nhưng đây là phần cần phê duyệt riêng nếu triển khai.

---

## V. Thiết kế giao diện ShipperPanel

Class dự kiến:

`src/main/java/com/courier/ui/ShipperPanel.java`

Giao diện phải phù hợp với phong cách Classic Swing hiện tại.

Không thiết kế lại toàn bộ MainFrame.

### 1. Khu vực tiêu đề

Hiển thị:

**QUẢN LÝ SHIPPER**

### 2. Khu vực tìm kiếm

Bao gồm:
- Ô nhập mã Shipper / tên / số điện thoại.
- Bộ lọc trạng thái.
- Nút Tìm kiếm.
- Nút Làm mới.

Bộ lọc:
- Tất cả.
- Hoạt động.
- Tạm nghỉ.

Tìm kiếm nên không phân biệt chữ hoa/chữ thường và hỗ trợ tên tiếng Việt không dấu, tương tự CustomerPanel đã hoàn thiện.

### 3. Bảng danh sách Shipper

JTable đề xuất gồm:

| Cột hiển thị | Ý nghĩa |
|---|---|
| Mã SP | SP1, SP2, SP3... |
| Họ và tên | Tên Shipper |
| Số điện thoại | SĐT liên hệ |
| Khu vực | service_area |
| Trạng thái | Hoạt động / Tạm nghỉ |
| Giới hạn đơn | max_active_shipments |
| Đang nhận | Số assignment ACTIVE |
| Còn trống | max - activeCount |
| Phương tiện | Xe hiện tại, nếu có |

Nếu bảng quá rộng, có thể chuyển thông tin phương tiện và số suất sang dialog chi tiết, nhưng không được bỏ các thông tin nghiệp vụ quan trọng.

### 4. Các nút chức năng

- Thêm.
- Sửa.
- Xem chi tiết.
- Tạm nghỉ / Kích hoạt lại.
- Tìm kiếm.
- Làm mới.

Nút trạng thái thay đổi nhãn theo Shipper được chọn.

Ví dụ:
- Chọn SP2 đang ACTIVE → hiển thị "Tạm nghỉ".
- Chọn SP3 đang ON_LEAVE → hiển thị "Kích hoạt lại".

Cần có hộp thoại xác nhận trước khi đổi trạng thái.

### 5. Form Thêm Shipper

Các trường:
- Họ và tên.
- Số điện thoại.
- Khu vực phụ trách (tùy chọn).
- Số đơn tối đa.

ID tự sinh, không cho Admin nhập.

Trạng thái mặc định cần được đối chiếu với schema và quy tắc tạo mới. Đề xuất tạo Shipper ở trạng thái `ACTIVE` nếu chưa có quyết định khác.

**Không cho gán xe trong form tạo Shipper tại C04.** Chức năng này thực hiện ở C05.

### 6. Form Sửa Shipper

Cho phép sửa:
- Họ tên.
- Số điện thoại.
- Khu vực phụ trách.
- Giới hạn đơn.

Không cho sửa trực tiếp:
- shipper_id.
- work_status.
- vehicle_id.
- Số đơn đang nhận.

Trạng thái phải đổi bằng lệnh riêng.

### 7. Chi tiết Shipper

Hiển thị thông tin hồ sơ và dữ liệu tính toán:
- ID/mã Shipper.
- Họ tên, SĐT, khu vực.
- Trạng thái.
- Giới hạn số đơn.
- Số đơn ACTIVE.
- Số suất còn trống.
- Xe hiện tại nếu có.

Theo đặc tả v1.3, có thể xem danh sách vận đơn đang nhận qua các assignment ACTIVE; đây chỉ là chức năng đọc, không cho tạo hoặc đóng phân công tại C04.

---

## VI. Kiến trúc Java cần triển khai

Áp dụng kiến trúc:

**ShipperPanel → ShipperService → ShipperDAO → SQL Server**

Đây là phần bắt buộc để thể hiện phân chia trách nhiệm trong OOP.

### 1. Model

Dự kiến:

`com.courier.model.Employee`

`com.courier.model.Shipper`

Thiết kế OOP đã định hướng:

- `Employee` là abstract class, chứa thuộc tính chung như ID, họ tên, số điện thoại.
- `Shipper` kế thừa `Employee`, chứa khu vực, trạng thái, giới hạn nhận đơn và xe hiện tại.

Không tạo bảng `employees` trong SQL Server.

Model Shipper không được tự lưu bộ đếm activeCount làm nguồn dữ liệu cố định.

Một phương thức nghiệp vụ có thể có:

`canReceiveMore(int activeCount)`

Dùng để thể hiện quy tắc số đơn tối đa ở mức đối tượng. Tuy nhiên, Service phải lấy activeCount từ database; không được tin vào bộ đếm cũ trên giao diện.

### 2. ShipperDAO

Dự kiến:

`com.courier.dao.ShipperDAO`

Phương thức cần có, tùy cách tổ chức code:

- `search(...)`
- `findById(...)`
- `lockById(...)`
- `insert(...)`
- `updateProfile(...)`
- `setWorkStatus(...)`

Cần có truy vấn đọc số assignment ACTIVE của Shipper. Có thể đặt ở AssignmentDAO hoặc một helper truy vấn hợp lý, không tự xây dựng cả module điều phối.

Quy tắc:
- Sử dụng PreparedStatement.
- Truy vấn SQL Server đúng schema.
- DAO không tự quyết định quy tắc nghỉ hoặc số đơn tối đa.
- DAO không tự mở/commit/rollback/đóng Connection do Service truyền vào.
- Đóng ResultSet và PreparedStatement.
- Giữ nguyên nguyên nhân SQLException.
- Không thêm bảng/cột.

### 3. ShipperService

Dự kiến:

`com.courier.service.ShipperService`

API ở mức thiết kế:

- `search(keyword, status, session)`
- `getById(shipperId, session)`
- `create(draft, session)`
- `update(shipperId, draft, expectedOriginal, session)`
- `setWorkStatus(shipperId, newStatus, expectedOriginal, session)`

Chữ ký Java chính xác có thể thống nhất sau khi khảo sát source.

Service chịu trách nhiệm:
- Validation.
- Kiểm tra phiên Admin và trạng thái Admin trong database.
- Chuẩn hóa các trường.
- Điều phối transaction.
- Kiểm tra maxActiveShipments.
- Kiểm tra assignment ACTIVE trước khi cho nghỉ.
- Phát hiện STALE_DATA.
- Trả lỗi nghiệp vụ dễ hiểu.

Không được chuyển logic kiểm tra trạng thái hoặc số suất nhận vào JButton của ShipperPanel.

### 4. Validation

Dựa vào Data Dictionary:

| Trường | Yêu cầu |
|---|---|
| name | Bắt buộc, không chỉ chứa khoảng trắng, tối đa 100 ký tự |
| phone | Bắt buộc, định dạng hợp lệ, tối đa 20 ký tự |
| service_area | Tùy chọn, tối đa 100 ký tự, rỗng → NULL |
| max_active_shipments | Số nguyên từ 1 trở lên |
| work_status | ACTIVE hoặc ON_LEAVE |
| vehicle_id | NULL được phép; chưa sửa trong C04 |

Định dạng SĐT cụ thể cần thống nhất với TV1. Có thể ưu tiên quy tắc đã triển khai trong CustomerService để giao diện đồng nhất, nhưng không tự ý thêm ràng buộc UNIQUE cho phone.

---

## VII. Tích hợp với MainFrame

MainFrame đã có menu "Shipper" trong CardLayout.

Khi C04 hoàn thiện, cần thay placeholder bằng ShipperPanel thật.

Tuy nhiên, `MainFrame.java` thuộc TV1.

Vì vậy:
- TV2 triển khai ShipperPanel.
- TV2 thông báo constructor/API cần truyền từ MainFrame.
- TV1 phối hợp sửa đoạn tích hợp MainFrame, hoặc đồng ý cho TV2 thay đổi tối thiểu qua PR.

Không tự thiết kế lại MainFrame, LoginFrame, CustomerPanel hoặc DashboardPanel.

Áp dụng SwingWorker cho mọi thao tác truy cập SQL Server. Không chạy JDBC trên EDT.

Chỉ tải lần đầu khi ShipperPanel thực sự được hiển thị; tránh lỗi tải dữ liệu ở card còn ẩn đã gặp trong C03.

---

## VIII. Phân chia C04 thành bốn bước

Đây là các mốc nội bộ đề xuất để dễ triển khai và nghiệm thu; không phải mã nhiệm vụ mới trong Implementation Plan.

### C04.1 — Khảo sát read-only

TV2 cần:
- Clone hoặc cập nhật project từ `develop` mới nhất.
- Kiểm tra cấu trúc package và các class đang có.
- Đọc Implementation Plan, D04, D06, Class Ownership, schema.
- Đọc CustomerDAO, CustomerService và CustomerPanel để tham khảo.
- Kiểm tra các enum dùng chung.
- Kiểm tra dữ liệu và quan hệ shippers/vehicles/assignments.
- Chạy Maven Verify.
- Đọc dữ liệu SQL Server mà chưa sửa.

**Bàn giao:** Báo cáo hiện trạng, file cần tạo/sửa, các điểm chưa thống nhất. Chưa viết code.

### C04.2 — Model, DAO và Service

TV2 triển khai:
- Employee, Shipper nếu chưa có.
- ShipperDAO.
- ShipperService.
- Các class nhỏ phục vụ validation hoặc kết quả truy vấn khi thực sự cần.
- Kiểm thử Service/DAO.

**Bàn giao:** Build PASS, validation PASS, kiểm tra status/max đơn, transaction và STALE_DATA.

Chưa sửa giao diện trong lượt này.

### C04.3 — Giao diện ShipperPanel

TV2 triển khai:
- Danh sách từ SQL Server.
- Tìm kiếm/lọc.
- Thêm/sửa/xem chi tiết.
- Tạm nghỉ/kích hoạt lại.
- Số đơn đang nhận/số suất còn lại.
- SwingWorker và xử lý lỗi.
- Tích hợp MainFrame với TV1.

**Bàn giao:** GUI chạy đúng trên ứng dụng, điều hướng ổn định.

### C04.4 — Kiểm thử SQL Server thật

Kiểm thử các thao tác ghi và tính bền vững trên database test riêng.

**Bàn giao:** Báo cáo test case PASS/FAIL, số bản ghi trước/sau, ảnh giao diện và các giới hạn chưa kiểm thử.

Không tự ghi dữ liệu thử vào database phát triển chung hoặc database B04 gốc nếu chưa được cho phép.

---

## IX. Các trường hợp kiểm thử bắt buộc

| ID | Trường hợp | Kết quả mong muốn |
|---|---|---|
| C04-T01 | Đọc danh sách Shipper | Hiển thị đúng dữ liệu SQL |
| C04-T02 | Tìm theo SP, tên, SĐT | Trả đúng kết quả |
| C04-T03 | Lọc ACTIVE/ON_LEAVE | Trả đúng trạng thái |
| C04-T04 | Thêm Shipper hợp lệ | INSERT thành công |
| C04-T05 | Nhập tên rỗng | Từ chối |
| C04-T06 | Nhập SĐT sai | Từ chối |
| C04-T07 | maxActiveShipments = 0 | Từ chối |
| C04-T08 | Khu vực bỏ trống | Lưu NULL hợp lệ |
| C04-T09 | Sửa hồ sơ | UPDATE đúng ID |
| C04-T10 | activeCount = 2, max mới = 1 | Từ chối |
| C04-T11 | activeCount = 2, max mới = 2 | Cho phép |
| C04-T12 | Có assignment ACTIVE, chuyển ON_LEAVE | Từ chối |
| C04-T13 | Không có ACTIVE, chuyển ON_LEAVE | Thành công |
| C04-T14 | Chuyển ON_LEAVE → ACTIVE | Thành công |
| C04-T15 | Hai thao tác dùng snapshot cũ | STALE_DATA, không ghi đè |
| C04-T16 | Admin inactive hoặc logout | Từ chối thao tác |
| C04-T17 | Lỗi sau DML | Rollback |
| C04-T18 | Đóng và mở lại ứng dụng | Dữ liệu vẫn tồn tại |
| C04-T19 | Sắp xếp JTable rồi sửa SP | Đúng shipper_id |
| C04-T20 | Chuyển Dashboard ↔ Shipper | Không crash, không tải sai |

Các trường hợp liên quan đến assignment ACTIVE phải được kiểm thử với dữ liệu hợp lệ trong database test.

Không được tuyên bố PASS quy tắc giới hạn nhận đơn chỉ vì hiện tại database có 0 assignment ACTIVE.

---

## X. Các quy tắc kỹ thuật

1. Java 21, Maven và Microsoft SQL Server theo cấu hình dự án hiện tại.
2. Chỉ một loại tài khoản Admin.
3. UI không chứa SQL.
4. SQL dùng PreparedStatement.
5. Service chịu validation và transaction.
6. Không thêm bảng thứ 10 hoặc cột mới.
7. Không triển khai DispatchService trong C04.
8. Không triển khai VehicleService hoặc VehiclePanel trong C04.
9. Không thêm chức năng xóa vật lý nếu chưa được duyệt.
10. Không sửa code của TV1, TV3 hoặc TV4 ngoài phần tích hợp đã thống nhất.
11. Không commit password, connection secret, file database hoặc cấu hình local.
12. Không thêm framework, ORM hoặc class không cần thiết.

## XI. Quy trình Git

TV2 làm việc trên nhánh riêng tạo từ `develop` mới nhất.

Quy trình:

1. `git fetch origin`
2. `git switch develop`
3. `git pull --ff-only origin develop`
4. `git switch -c feature/c04-shipper-management`
5. Triển khai và kiểm thử.
6. Commit những file thuộc phạm vi C04.
7. Push nhánh feature lên GitHub.
8. Tạo Pull Request vào `develop`.
9. Kiểm tra Files changed, build/test và conflict trước khi merge.

Nếu đang có thay đổi chưa commit, cần xử lý và bảo toàn trước khi chuyển nhánh. Không dùng reset/clean để xóa công việc.

Theo Git Workflow của nhóm, không bắt buộc peer review; người tạo PR được phép tự merge khi đủ điều kiện và quy tắc repository cho phép.

## XII. Tiêu chí nghiệm thu C04

Chỉ đánh dấu C04 hoàn thành khi:

- ShipperPanel sử dụng SQL Server thật.
- CRUD cốt lõi hoạt động.
- Tìm kiếm và lọc đúng.
- Trạng thái ACTIVE/ON_LEAVE đúng.
- Không cho nghỉ khi đang có assignment ACTIVE.
- Không cho giảm maxActiveShipments dưới activeCount.
- Số đơn đang nhận được tính từ assignments, không lưu riêng.
- STALE_DATA và rollback được xử lý.
- Giao diện không treo EDT.
- Đăng nhập/đăng xuất và 9 menu không bị ảnh hưởng.
- Maven Verify PASS.
- Kiểm thử ghi thật trên database test riêng PASS.
- Có báo cáo test case và danh sách file thay đổi.
- PR vào develop không chứa code ngoài C04.

**Mục tiêu cuối:** Admin có thể quản lý Shipper từ giao diện Java Swing, dữ liệu được lưu bền vững trong SQL Server, những quy tắc trạng thái và giới hạn nhận đơn được kiểm soát tại Service, và mã nguồn sẵn sàng để tích hợp chức năng gán xe ở C05.