# COURIER MANAGEMENT SYSTEM
## Mô tả chi tiết đồ án (Project Description & Functional Overview)

> **Phiên bản tài liệu:** **1.3 — ĐẶC TẢ TINH GỌN / SQL SERVER** (giữ 9 phân hệ, 9 bảng; làm rõ nghiệp vụ, trạng thái, COD và ràng buộc triển khai)  
> **Ngày cập nhật:** 08/11/2026 (rà soát và đơn giản hóa từ v1.2)  
> **Loại đồ án:** Kết thúc học phần Lập trình hướng đối tượng (OOP) và Cơ sở dữ liệu (Database)  
> **Quy mô nhóm:** 4 sinh viên  
> **Công nghệ:** Java, Java Swing, JDBC, Microsoft SQL Server  
> **Đối tượng sử dụng:** Một loại người dùng là **Admin**, quản lý mọi nghiệp vụ

> **Cơ sở biên soạn:** Kế thừa bản mô tả thống nhất v1.0 và đối chiếu tài liệu Claude v1.1 (46 trang). Nội dung **người dùng đã quyết định** và **quy ước triển khai được làm rõ ở v1.3** được phân biệt tại Mục 0 và Mục 14; các công thức/giới hạn kỹ thuật vẫn là mô phỏng, không phải chính sách của đơn vị chuyển phát thật.

## 0. Kiểm soát phiên bản và quyết định thiết kế

| Phiên bản | Điểm nhấn | Trạng thái |
|---|---|---|
| 1.0 | Đặc tả 9 phân hệ/9 bảng; sau đó bổ sung COD đối soát và OOP theo Claude | Tài liệu nền |
| Claude 1.1 | Quy ước Git, lưu ý ràng buộc CSDL, chú ý đa hình thực chất, kế hoạch 7 tuần, ma trận rủi ro | Nguồn đối chiếu |
| **1.2 (SQL Server)** | Đồng bộ COD với lịch sử phân công, OOP và T-SQL (03/11/2026) | Tài liệu nền trực tiếp |
| **1.3 (SQL Server)** | Làm rõ dòng tiền và ngày COD, vòng đời assignment, báo cáo, transaction và kiểm thử; tránh thêm bảng/chức năng không cần thiết (08/11/2026) | **Bản rà soát để chốt ERD/UML và chuẩn bị lập trình** |

### 0.1. Những quyết định người dùng đã chốt

- **Java Swing + JDBC + Microsoft SQL Server**, nhóm 4 sinh viên, **chỉ Admin đăng nhập**.
- **9 phân hệ**: Dashboard, Khách hàng, Shipper, Phương tiện, Vận đơn, Điều phối, Theo dõi, Thanh toán/COD, Báo cáo.
- **9 bảng dự kiến**: `admins`, `customers`, `shippers`, `vehicles`, `service_types`, `shipments`, `assignments`, `tracking_logs`, `payments`.
- Giữ lịch sử phân công và tracking; COD **có thu, nộp và đối soát theo shipper/ngày**, không phải đối soát kế toán nhiều kỳ.
- Về OOP: ưu tiên `Employee → Shipper`, `Vehicle → Motorbike/Van/Truck`, `BaseManagementPanel → các Panel CRUD`; `PaymentMethod`, Strategy, DAO, Factory; State là tùy chọn.

### 0.2. Quy ước triển khai kế thừa và làm rõ ở bản 1.3

1. **Tính phí:** Ba chiến lược có quy tắc khác biệt thực sự (Standard theo kg; Express có phụ phí sau ngưỡng; Same-day có phụ phí ưu tiên và giới hạn trọng lượng). Các **con số cấu hình** nằm trong `service_types`, không hard-code bảng giá ở Java.
2. **Loại xe:** Giữ kế thừa `Vehicle`, xác định các quy tắc hỗ trợ vận đơn có ý nghĩa; không phát triển quản lý tuyến đường hay tính tải theo thể tích.
3. **COD:** Trong `payments`, thêm `assignment_id` (FK, nullable cho phí) để liên kết COD với **đúng lần phân công đã giao thành công**. Khi đối soát, xác định shipper bằng `assignments.shipper_id`, không lưu trùng `shipper_id` trong `payments`.
4. Mỗi vận đơn chỉ có tối đa **một giao dịch toàn phần cho từng loại** `SHIPPING_FEE`, `COD_COLLECTED`, `COD_REMITTED`; các thao tác nhiều dòng dùng transaction.
5. **State Pattern** không bắt buộc trong MVP: mặc định dùng `enum ShipmentStatus` và **một nguồn kiểm tra chuyển trạng thái**; chỉ mở rộng nếu có nhu cầu.
6. View/Stored Procedure/Trigger: chỉ thêm khi đề cương môn học yêu cầu hoặc có lý do rõ ràng, không để Java và Trigger cùng ghi `tracking_logs`.

### 0.3. Nguyên tắc đơn giản và hiệu quả của v1.3

- **Không mở rộng phạm vi đã chốt:** giữ 9 phân hệ, 9 bảng và một loại người dùng Admin; không làm hệ thống ngân hàng, GPS, kế toán hay quản lý tuyến đường.
- **Không phát sinh bảng/cột chỉ để làm đẹp kiến trúc:** trạng thái thu/nộp COD tính từ `payments`, số đơn đang nhận tính từ `assignments`; một lần nộp nhiều đơn vẫn ghi từng dòng `COD_REMITTED`, không cần bảng đợt đối soát.
- **Ưu tiên kiểm tra nhất quán:** một nguồn cho chuyển trạng thái, một nguồn tính phí Java Strategy, và transaction cho thao tác liên bảng.
- **Quy tắc mô phỏng rõ ràng:** giao lại dùng chính shipper/xe đang phụ trách; khu vực phụ trách chỉ để tham khảo; Same-day là loại dịch vụ có giá/giới hạn riêng, không cam kết kiểm tra hạn giao thực tế.
- **Thanh toán thủ công:** ba phương thức tiền mặt/chuyển khoản/ví chỉ là thông tin Admin xác nhận. Với `COD_COLLECTED`, người nhận thanh toán **cho shipper**, không chuyển trực tiếp cho chi nhánh trong MVP.
- **Không tự động thêm tính năng chỉnh sửa/hủy giao dịch tài chính đã xác nhận**; giao diện phải xác nhận rõ trước khi ghi.

> **Cách sử dụng tài liệu:** Các mục 5–8 là *baseline triển khai v1.3*. Các con số mô phỏng vẫn có thể được nhóm duyệt/tinh chỉnh trước khi triển khai; thay đổi quy tắc phải được phản ánh đồng thời ở schema, Service, kiểm thử và tài liệu.

---

## 1. Giới thiệu đồ án

### 1.1. Tên đề tài

- **Tên tiếng Anh:** Courier Management System
- **Tên tiếng Việt:** Hệ thống quản lý chuyển phát nhanh
- **Tên ứng dụng gợi ý:** SwiftShip (có thể thay đổi)

### 1.2. Bối cảnh

Một chi nhánh chuyển phát nhanh cần quản lý danh sách khách hàng gửi hàng, nhân viên giao hàng (shipper), phương tiện vận chuyển, vận đơn, việc phân công giao hàng, trạng thái xử lý và các khoản tiền liên quan.

Nếu quản lý thủ công bằng sổ sách hoặc bảng tính rời rạc, đơn vị dễ gặp các vấn đề: nhập lại thông tin khách hàng nhiều lần, khó biết đơn nào chưa được giao cho shipper, khó theo dõi trạng thái và lịch sử vận đơn, khó tổng hợp kết quả giao hàng hoặc số tiền đã thu.

Đồ án xây dựng **một ứng dụng desktop bằng Java Swing**, kết nối **Microsoft SQL Server qua JDBC**, giúp **Admin** thực hiện các tác vụ quản lý trên một giao diện thống nhất.

### 1.3. Mục tiêu

1. Quản lý tập trung thông tin khách hàng, shipper và phương tiện.
2. Tiếp nhận và tạo vận đơn, tự động tính phí vận chuyển theo loại dịch vụ.
3. Phân công vận đơn cho shipper/phương tiện và kiểm tra điều kiện nhận đơn.
4. Theo dõi quá trình xử lý vận đơn bằng trạng thái và nhật ký lịch sử.
5. Ghi nhận **phí vận chuyển đã thu**, **COD shipper đã thu**, **COD shipper đã nộp** và đối soát tiền thu hộ theo shipper/ngày (không tích hợp thanh toán thật).
6. Hiển thị Dashboard và báo cáo thống kê dựa trên dữ liệu thực tế từ Microsoft SQL Server.
7. Áp dụng có ý nghĩa kiến thức OOP, SQL, thiết kế dữ liệu quan hệ và kiến trúc ứng dụng.

### 1.4. Phạm vi triển khai

**Trong phạm vi:**

- Một chi nhánh chuyển phát nhanh được mô phỏng.
- **Một vai trò đăng nhập Admin**; có thể tạo một tài khoản mẫu ban đầu để demo, không phát triển giao diện quản lý vai trò/tài khoản phức tạp. Admin thao tác thay cho khách hàng/shipper.
- Chín phân hệ quản lý; một cửa sổ đăng nhập và một cửa sổ ứng dụng chính.
- Các dịch vụ **Standard, Express, Same-day**.
- Lưu lịch sử phân công và lịch sử trạng thái.
- Kiểm tra khả năng nhận đơn của shipper, phương tiện đang hoạt động và tải trọng trong mô hình giả lập.
- Ghi nhận các khoản **thu phí vận chuyển**, **thu COD**, **nộp COD** và tổng hợp đối soát theo shipper/ngày.
- Báo cáo đơn hàng, shipper, phí vận chuyển và **COD phải nộp/đã nộp/còn phải nộp**.

**Ngoài phạm vi (không làm trong phiên bản này):**

- Ứng dụng di động riêng cho shipper hoặc khách hàng.
- Nhiều loại tài khoản và hệ thống phân quyền nhiều vai trò.
- GPS, theo dõi vị trí thời gian thực, tối ưu tuyến đường bằng bản đồ.
- Tích hợp thanh toán ngân hàng, ví điện tử, SMS hoặc API vận chuyển thật.
- Quản lý nhiều chi nhánh/kho/trung tâm trung chuyển.
- **Ngoài phạm vi COD:** không quản lý việc công ty chuyển trả tiền cho người gửi, chia nhỏ khoản COD của một vận đơn, công nợ kế toán nhiều kỳ hay giao dịch ngân hàng/ví điện tử thật. **Có** ghi nhận shipper nộp COD và báo cáo đối soát đơn giản.

> **Nguyên tắc quan trọng:** Có thể thiết kế phần mềm tương đối đầy đủ nhưng không biến đồ án môn học thành một hệ thống logistics thực tế quá lớn. Ưu tiên tính đúng đắn của nghiệp vụ, cấu trúc Java OOP, dữ liệu quan hệ và khả năng demo.

---

## 2. Người sử dụng và quy tắc hoạt động chung

### 2.1. Người dùng duy nhất: Admin

Admin được phép:

- Đăng nhập/đăng xuất.
- Quản lý khách hàng, shipper và phương tiện.
- Tạo, sửa (trong điều kiện hợp lệ), hủy, tìm kiếm vận đơn.
- Phân công và bỏ phân công trước khi shipper lấy hàng.
- Cập nhật trạng thái vận đơn và ghi nhận lý do thất bại.
- Ghi nhận khoản phí vận chuyển, COD shipper đã thu và khoản COD shipper đã nộp; xem đối soát theo shipper/ngày.
- Xem Dashboard, lịch sử và các báo cáo.

**Customer** và **Shipper** là **đối tượng nghiệp vụ được quản lý**, không phải vai trò đăng nhập.

### 2.2. Các quy ước chung

- Mỗi hồ sơ và mỗi vận đơn có mã định danh duy nhất.
- **Không xóa vật lý vận đơn** đã tạo; việc dừng xử lý dùng trạng thái `DA_HUY` nếu đủ điều kiện.
- Khách hàng/shipper/phương tiện đã phát sinh lịch sử giao hàng không bị xóa tùy tiện; có thể chuyển sang ngừng hoạt động/sử dụng.
- Thông tin người nhận và địa chỉ lấy/giao hàng được lưu theo **từng vận đơn**. Tên/SĐT người gửi trong MVP lấy từ hồ sơ `customers` hiện tại (không lưu snapshot tên/SĐT), trong khi địa chỉ lấy hàng của đơn cũ không tự thay đổi.
- Các nghiệp vụ thay đổi nhiều bảng phải sử dụng **database transaction**: hoặc lưu thành công toàn bộ, hoặc hoàn tác toàn bộ.
- Admin chỉ được chọn trạng thái tiếp theo **hợp lệ**, không được chuyển trạng thái tùy ý.
- Các số liệu tổng hợp (số đơn đang nhận, COD phải nộp/đã nộp...) ưu tiên **tính từ dữ liệu gốc**, tránh lưu trùng gây sai lệch.
- Đối soát theo **ngày Admin ghi nhận shipper đã thu COD trên hệ thống** (`COD_COLLECTED.recorded_at`), không phải ngày shipper thực tế thu; tiền đã nộp của các đơn trong kỳ được tính đến thời điểm xem. Ngày nộp là `COD_REMITTED.recorded_at` và có thể khác ngày ghi nhận thu.

---

## 3. Công nghệ và kiến trúc hệ thống

| Thành phần | Công nghệ / định hướng |
|---|---|
| Ngôn ngữ | Java |
| Giao diện desktop | Java Swing |
| CSDL | Microsoft SQL Server |
| Kết nối CSDL | JDBC; dùng `PreparedStatement` cho SQL có tham số |
| Công cụ lập trình | IDE Java phù hợp với nhóm (NetBeans, IntelliJ IDEA hoặc Eclipse) |
| Kiến trúc | UI → Service → DAO/Repository → Microsoft SQL Server; Model dùng chung |
| Bố cục cửa sổ | `BorderLayout`, menu bên trái, nội dung dùng `CardLayout` |
| Hiển thị danh sách | `JTable` + `JScrollPane` |
| Form nhập | `JTextField`, `JTextArea`, `JComboBox`, `JSpinner` |
| Thông báo | `JOptionPane` |
| Cửa sổ chi tiết | `JDialog`, `JTabbedPane` |
| Bảo mật đăng nhập | Lưu mật khẩu dưới dạng **hash** phù hợp (ví dụ BCrypt), không lưu mật khẩu nguyên văn |
| Quản lý mã nguồn | Git + GitHub; mỗi module có nhánh riêng, tích hợp liên tục |

### 3.1. Cấu trúc cửa sổ

1. **`LoginFrame`**: nhập tài khoản, mật khẩu và xác thực Admin.
2. **`MainFrame`**: thanh tiêu đề, nút đăng xuất, menu trái, nội dung ở giữa.
3. Mỗi mục menu mở một `JPanel` khác nhau bằng `CardLayout`.
4. Những form tạo/sửa hoặc xem chi tiết có thể mở bằng `JDialog`.

**Menu chính gồm 9 mục:**

1. Dashboard
2. Khách hàng
3. Shipper
4. Phương tiện
5. Vận đơn
6. Điều phối
7. Theo dõi
8. Thanh toán / COD
9. Báo cáo

### 3.2. Kiến trúc phân lớp

```mermaid
flowchart TD
    A["Java Swing UI: Frame / Panel / Dialog"] --> B["Service: kiểm tra và xử lý nghiệp vụ"]
    B --> C["Model: Customer, Shipper, Vehicle, Shipment..."]
    B --> D["DAO / Repository: truy vấn và cập nhật dữ liệu"]
    D --> E[("Microsoft SQL Server Database")]
```

- **UI:** Chỉ nhận thao tác, hiển thị dữ liệu/thông báo; không viết SQL trực tiếp.
- **Model:** Biểu diễn đối tượng và trạng thái nghiệp vụ.
- **Service:** Xử lý tính phí, kiểm tra phân công, chuyển trạng thái, kiểm tra thanh toán.
- **DAO/Repository:** Thực thi câu lệnh SQL, ánh xạ dòng dữ liệu thành đối tượng Java.
- **Database:** Lưu trữ quan hệ, ràng buộc, lịch sử và dữ liệu thanh toán.

Đối với đồ án quy mô nhỏ, **không bắt buộc** tạo thêm một lớp Controller riêng cho mọi Panel. Quan trọng là không nhồi SQL và toàn bộ logic nghiệp vụ vào lớp giao diện.

### 3.3. Cấu hình Microsoft SQL Server và JDBC (điều chỉnh chính thức 03/11/2026)

- **Hệ quản trị dữ liệu:** Microsoft SQL Server (có thể sử dụng bản Express hoặc Developer cho môi trường học tập). **SQL Server Management Studio (SSMS)** chỉ là công cụ quản trị/truy vấn, không thay thế Database Engine.
- **Ngôn ngữ SQL:** T-SQL; các script `sql/01_schema.sql`, `02_sample_data.sql`, phần DAO và kiểm thử đều dùng cú pháp SQL Server.
- **Driver Java:** Microsoft JDBC Driver for SQL Server (`mssql-jdbc`) phù hợp với phiên bản Java của nhóm; cấu hình bằng Maven/Gradle hoặc thư viện `.jar` tương ứng.
- **Kết nối:** Xác định rõ tên instance SQL Server, cổng TCP và chế độ xác thực (SQL Server Authentication hoặc Windows Authentication). Không nhầm tên server trong SSMS với tên database.
- **Unicode:** Dùng `NVARCHAR` cho dữ liệu tiếng Việt, tham số JDBC dạng Unicode; chuỗi Unicode viết trực tiếp trong T-SQL có thể dùng tiền tố `N`, ví dụ `N'Đã giao'`.

**Ví dụ URL JDBC cho máy phát triển chạy SQL Server trên cổng 1433 (không chứa mật khẩu):**

```java
String url = "jdbc:sqlserver://localhost:1433;"
           + "databaseName=CourierManagementDB;"
           + "encrypt=true;trustServerCertificate=true";
// Chỉ dùng trustServerCertificate=true khi DEV/lab có chứng chỉ tự ký.
// Khi triển khai thực tế: encrypt=true và trustServerCertificate=false,
// cấu hình chứng chỉ TLS được tin cậy trên máy khách.
Connection conn = DriverManager.getConnection(url, dbUser, dbPassword);
```

`dbUser` và `dbPassword` phải đọc từ cấu hình riêng, không commit vào Git; ví dụ trên giả định SQL Server Authentication. Nếu nhóm dùng Windows Authentication, cần cấu hình driver và xác thực tích hợp tương ứng, không sao chép máy móc ví dụ tài khoản/mật khẩu.

**Thời gian trong MVP:** các cột giao dịch dùng `DATETIME2(0)`; thời điểm do SQL Server tự ghi bằng `SYSDATETIME()` tại lúc xác nhận, Admin không nhập ngày thu/nộp bằng tay. Các mốc `created_at`, `changed_at`, `assigned_at`, `ended_at`, `recorded_at` ưu tiên do SQL Server ghi, không nhận thời điểm tùy ý từ giao diện. Nhóm sử dụng SQL Server đặt theo giờ Việt Nam (UTC+7) khi demo; nếu chạy server ở múi giờ khác thì phải thống nhất cách quy đổi trước khi thống kê theo ngày.

**Quy ước kiểu dữ liệu SQL Server cho ERD → DDL:**

| Nhu cầu | Kiểu/cú pháp đề xuất |
|---|---|
| Mã định danh tự tăng | `INT IDENTITY(1,1)`; khóa chính `PRIMARY KEY` |
| Họ tên, địa chỉ, ghi chú tiếng Việt | `NVARCHAR(n)`; chuỗi T-SQL có tiền tố `N` khi cần |
| Mã trạng thái / mã dịch vụ | `VARCHAR(n)` hoặc `NVARCHAR(n)` theo quy ước chung |
| Giá tiền, tiền COD | `DECIMAL(12,0)`; Java dùng `BigDecimal` |
| Trọng lượng | `DECIMAL(8,2)` |
| Trạng thái đúng/sai | `BIT` với `DEFAULT (0)` hoặc `DEFAULT (1)` |
| Mốc thời gian giao dịch | `DATETIME2(0)` (hoặc độ chính xác phù hợp) |
| Chỉ một dòng còn hiệu lực | `CREATE UNIQUE INDEX ... WHERE ...` (filtered index) |

**Lưu ý tích hợp:** `GO` là bộ phân cách batch của công cụ như SSMS, không phải lệnh T-SQL hợp lệ qua `PreparedStatement`. Transaction trong JDBC sử dụng `setAutoCommit(false)`, `commit()` và `rollback()` trên **cùng một `Connection`** cho tất cả DAO liên quan.

---

## 4. Quy trình nghiệp vụ tổng quát

Ví dụ: Khách hàng Nguyễn Văn An gửi một kiện hàng nặng 2 kg cho Trần Minh Bình, dùng dịch vụ Express và COD 250.000 VNĐ.

| Bước | Hành động của Admin | Kết quả trong hệ thống |
|---|---|---|
| 1 | Đăng nhập | Mở MainFrame / Dashboard |
| 2 | Tìm hoặc tạo khách hàng gửi | Có hồ sơ người gửi |
| 3 | Tạo vận đơn, nhập người nhận, địa chỉ, trọng lượng, dịch vụ, COD | Tính phí tự động, lưu vận đơn ở trạng thái Chờ phân công |
| 4 | Chọn shipper/phương tiện phù hợp, nhấn Phân công | Tạo lịch sử phân công, trạng thái Đã phân công |
| 5 | Cập nhật Đã lấy hàng | Tạo sự kiện tracking |
| 6 | Ghi nhận phí vận chuyển đã thu (nếu thực tế đã thu) | Lưu giao dịch phí |
| 7 | Cập nhật Đang giao | Tạo sự kiện tracking |
| 8 | Nhận kết quả từ shipper, cập nhật Đã giao | Đơn hoàn thành, phân công được đóng |
| 9 | Nếu có COD: xác nhận shipper đã thu đủ COD | Lưu giao dịch `COD_COLLECTED` gắn với shipper phụ trách |
| 10 | Admin xác nhận các đơn COD shipper đã nộp về chi nhánh | Lưu `COD_REMITTED` cho từng đơn đã chọn; không nộp từng phần |
| 11 | Xem báo cáo đối soát COD theo shipper/ngày | Tính COD đã thu, đã nộp và còn phải nộp |
| 12 | Mở Dashboard/Báo cáo | Các chỉ số tự tổng hợp từ CSDL |

Nếu giao thất bại, Admin ghi nhận lý do, quyết định giao lại (trong giới hạn) hoặc chuyển sang quy trình hoàn hàng.

```mermaid
flowchart TD
    A["Tạo vận đơn"] --> B["Chờ phân công"]
    B --> C["Phân công shipper"]
    C --> D["Đã lấy hàng"]
    D --> E["Đang giao"]
    E --> F{"Kết quả giao"}
    F -->|Thành công| G["Đã giao"]
    F -->|Thất bại| H["Giao thất bại"]
    H -->|Được phép giao lại| E
    H -->|Không giao lại| I["Chờ hoàn hàng"]
    I --> J["Đã hoàn hàng"]
    G --> K["Ghi nhận COD đã thu (nếu có)"]
    K --> M["Ghi nhận shipper nộp COD và đối soát"]
    B -->|Hủy trước khi lấy| L["Đã hủy"]
    C -->|Hủy trước khi lấy| L
```

---

## 5. Đặc tả chi tiết các phân hệ

### 5.1. Đăng nhập — `LoginFrame` (chức năng nền tảng, không tính vào 9 mục menu)

**Mục đích:** Chỉ cho Admin hợp lệ truy cập ứng dụng.

**Trường trên form:**

- `username`: `JTextField`, bắt buộc.
- `password`: `JPasswordField`, bắt buộc.

**Nút và hành vi:**

| Nút | Xử lý |
|---|---|
| Đăng nhập | Kiểm tra rỗng → truy vấn Admin → xác minh mật khẩu đã băm → mở MainFrame nếu đúng |
| Thoát | Đóng chương trình |
| Hiện/ẩn mật khẩu (tùy chọn) | Đổi cách hiển thị ký tự ở ô mật khẩu |

**Điều kiện:** Thông tin đăng nhập đúng và Admin còn hoạt động. Nếu sai, thông báo chung, không tiết lộ tài khoản có tồn tại hay không.

**Bảng liên quan:** `admins`.

---

### 5.2. Module 1 — Dashboard (`DashboardPanel`)

**Mục đích:** Cung cấp một cái nhìn nhanh về tình hình xử lý vận đơn.

**Dữ liệu hiển thị:**

- Số vận đơn **được tạo hôm nay**.
- Số vận đơn **đang giao tại thời điểm xem**.
- Số vận đơn **giao thành công hôm nay**.
- Tổng **phí vận chuyển đã thu hôm nay**.
- Bảng nhỏ các đơn **chờ phân công** và **giao thất bại cần xử lý**.

**Tương tác:**

| Chức năng | Cách hoạt động |
|---|---|
| Xem Dashboard | Chạy truy vấn tổng hợp và hiển thị các ô KPI |
| Làm mới | Chạy lại các truy vấn và cập nhật số liệu |
| Mở đơn cần xử lý | Chọn dòng → mở chi tiết vận đơn |

**Quy tắc:** Đơn tạo hôm nay dùng `shipments.created_at`; đang giao dùng `shipments.status = DANG_GIAO`; giao thành công hôm nay dùng log `new_status = DA_GIAO` và `changed_at`; phí thu hôm nay dùng `SHIPPING_FEE.recorded_at`. Các bộ lọc ngày theo giờ Việt Nam trong MVP. **Không cộng COD vào doanh thu phí vận chuyển**.

**Bảng liên quan:** `shipments`, `tracking_logs`, `payments`.

---

### 5.3. Module 2 — Quản lý khách hàng (`CustomerPanel`)

**Mục đích:** Lưu hồ sơ **khách hàng gửi hàng** để tái sử dụng khi tạo đơn.

**Các trường:** Mã khách hàng (tự sinh), họ tên, số điện thoại, email, địa chỉ mặc định, trạng thái hoạt động, ngày tạo.

**Chức năng và cách xử lý:**

| Chức năng | Admin thao tác | Hệ thống xử lý |
|---|---|---|
| Thêm | Nhập form → Lưu | Kiểm tra dữ liệu; tạo bản ghi |
| Xem | Mở màn hình | Đọc `customers`, hiển thị `JTable` |
| Sửa | Chọn dòng → chỉnh sửa → Lưu | Kiểm tra và cập nhật bản ghi |
| Xóa / ngừng sử dụng | Chọn khách hàng → xác nhận | Nếu đã có vận đơn thì giữ lịch sử và chuyển ngừng hoạt động |
| Tìm kiếm | Nhập mã, tên hoặc SĐT | Truy vấn có điều kiện |
| Làm mới | Nhấn Làm mới | Tải lại bảng, xóa lựa chọn |
| Kích hoạt lại | Chọn khách hàng ngừng hoạt động | Cập nhật trạng thái hoạt động |

**Quy tắc:**

- Họ tên, số điện thoại và địa chỉ là bắt buộc.
- Kiểm tra định dạng số điện thoại, email nếu có.
- Khách hàng ngừng hoạt động không được chọn cho vận đơn mới.
- Thay đổi địa chỉ khách hàng **không làm thay đổi** địa chỉ đã lưu trên vận đơn cũ.
- Người nhận được nhập trực tiếp ở mỗi vận đơn; **không bắt buộc có tài khoản/hồ sơ khách hàng**.

**Bảng liên quan:** `customers`, tham chiếu `shipments`.

---

### 5.4. Module 3 — Quản lý shipper (`ShipperPanel`)

**Mục đích:** Quản lý nhân viên giao hàng và khả năng nhận nhiệm vụ.

**Các trường:** Mã shipper, họ tên, điện thoại, khu vực phụ trách, trạng thái Hoạt động/Tạm nghỉ, số đơn tối đa, phương tiện đang sử dụng (có thể để trống).

**Thông tin chỉ đọc được tính tự động:** Số vận đơn đang phụ trách; số đơn có thể nhận thêm.

**Chức năng:**

| Chức năng | Cách hoạt động |
|---|---|
| Thêm/Sửa | Nhập hoặc cập nhật hồ sơ, kiểm tra thông tin, lưu Microsoft SQL Server |
| Tìm kiếm / lọc | Lọc theo tên, SĐT, mã, trạng thái |
| Gán hoặc đổi phương tiện | Chọn xe còn khả dụng; bảo đảm không gán trùng xe |
| Xem đơn đang nhận | Truy vấn các `assignments` đang hiệu lực của shipper |
| Tạm nghỉ / kích hoạt lại | Đổi trạng thái theo quy tắc nghiệp vụ |
| Xóa / ngừng sử dụng | Không xóa lịch sử đã liên kết với đơn hàng |

**Quy tắc:**

- Shipper ở trạng thái Tạm nghỉ không được nhận **phân công mới**.
- Số đơn đang phụ trách được **tính**, không cho Admin sửa trực tiếp.
- Không phân công quá `max_active_shipments`.
- Trong v1.3, một shipper dùng tối đa một phương tiện hiện tại; một phương tiện không được đồng thời gán cho hai shipper.
- Không đổi xe/cho nghỉ nếu shipper đang có phân công chưa kết thúc; phải xử lý các đơn trước.
- Không giảm số đơn tối đa xuống dưới số đơn đang phụ trách.
- `service_area` là thông tin tham khảo để Admin điều phối, **không tự động chặn** phân công theo địa chỉ trong MVP.
- Số đơn đang phụ trách = số assignment `ACTIVE`; trạng thái giao thất bại/chờ hoàn vẫn giữ assignment `ACTIVE` cho đến khi hoàn tất.

**Bảng liên quan:** `shippers`, `vehicles`, `assignments`, `shipments`.

---

### 5.5. Module 4 — Quản lý phương tiện (`VehiclePanel`)

**Mục đích:** Lưu và quản lý các phương tiện giao hàng.

**Các trường:** Mã xe, biển số, loại xe (xe máy/xe van/xe tải), tải trọng tối đa (kg), trạng thái (Hoạt động/Bảo trì/Ngừng sử dụng), shipper đang dùng (chỉ đọc).

**Chức năng:** Thêm, sửa, tìm kiếm, lọc trạng thái, ngừng sử dụng; xem người đang dùng xe.

**Quy tắc:**

- Biển số không được trùng; tải trọng phải lớn hơn 0.
- Xe Bảo trì hoặc Ngừng sử dụng không được tham gia phân công mới.
- Không đổi trạng thái xe thành Bảo trì/Ngừng sử dụng khi vẫn có phân công đang hiệu lực.
- Không xóa xe đã có lịch sử giao hàng.
- **Quy ước mô phỏng tải trọng:** Tổng trọng lượng các vận đơn có assignment **`ACTIVE`** đang gắn với xe không vượt quá `capacity_kg`. Quy tắc này không mô phỏng các chuyến xe/bốc dỡ thực tế.
- **Quy tắc theo loại xe (baseline v1.3):** Xe máy nhận kiện **≤ 20 kg**; xe van nhận kiện tối đa bằng `capacity_kg`; xe tải nhận kiện tối đa bằng `capacity_kg` nhưng **không nhận dịch vụ Same-day** (chính sách mô phỏng để phân biệt luồng giao tiêu chuẩn/ưu tiên). Tất cả vẫn bị giới hạn bởi `capacity_kg` thực tế và số đơn đang gán. Đây **không** phải luật vận tải áp dụng ngoài đời.
- Các quy tắc này được thực thi thông qua `Vehicle.supportsShipment(Shipment)`; `Motorbike` và `Truck` ghi đè để kiểm tra điều kiện riêng, còn `Van` có thể kế thừa hành vi kiểm tra tải thông thường. Không tạo subclass chỉ để trả về một tên loại xe.
- Chức năng **gán xe** thực hiện tại ShipperPanel; VehiclePanel chủ yếu quản lý hồ sơ và trạng thái, để tránh hai điểm cập nhật không nhất quán.

**Bảng liên quan:** `vehicles`, `shippers`, `assignments`, `shipments`.

---

### 5.6. Module 5 — Quản lý vận đơn (`ShipmentPanel`)

**Mục đích:** Tiếp nhận, tra cứu và quản lý thông tin đơn chuyển phát — **module trung tâm**.

#### 5.6.1. Danh sách vận đơn

`JTable` có thể hiển thị: mã vận đơn, ngày tạo, người gửi, người nhận, điện thoại nhận, địa chỉ giao, loại dịch vụ, trọng lượng, phí vận chuyển, trạng thái.

**Bộ lọc:** Mã vận đơn, người nhận, trạng thái, từ ngày–đến ngày.

**Nút chính:** Tạo đơn, Xem chi tiết, Sửa, Hủy đơn, Tìm kiếm, Làm mới.

#### 5.6.2. Form tạo/sửa vận đơn

| Nhóm | Trường |
|---|---|
| Người gửi | Chọn khách hàng từ `customers`; tên/SĐT tự điền |
| Địa chỉ lấy hàng | Mặc định từ khách hàng, được chỉnh sửa riêng cho đơn |
| Người nhận | Họ tên, điện thoại, địa chỉ giao hàng |
| Kiện hàng | Mô tả hàng hóa, trọng lượng (kg), ghi chú |
| Dịch vụ | Standard / Express / Same-day |
| Tiền | Tiền COD (cho phép 0), phí vận chuyển (tự tính) |
| Hệ thống | Mã vận đơn, ngày tạo, trạng thái ban đầu |

**Quy trình Tạo đơn:**

1. Admin chọn người gửi, nhập thông tin người nhận và kiện hàng.
2. Chọn **dịch vụ đang hoạt động** (`service_types.is_active = 1`); hệ thống tự tính phí khi trọng lượng/dịch vụ thay đổi.
3. Nhấn Lưu; Service kiểm tra các trường bắt buộc, số tiền không âm và trọng lượng dương.
4. Service tính lại phí ở phía nghiệp vụ trước khi lưu, không chỉ tin vào giá trị trên UI.
5. Tạo mã vận đơn duy nhất (gợi ý: `VD` + mã số từ `shipment_id IDENTITY`, không dùng `COUNT(*) + 1`); lưu `shipments`, thêm lịch sử ban đầu `old_status = NULL`, `new_status = CHO_PHAN_CONG` trong `tracking_logs` **cùng một transaction**.
6. Hiển thị đơn mới ở trạng thái `CHO_PHAN_CONG`.

**Bảng giá mô phỏng v1.3 — minh họa Strategy có hành vi khác nhau, không phải giá thị trường:**

| Dịch vụ | `base_fee` (1 kg đầu) | `extra_kg_fee` (mỗi kg vượt 1, làm tròn lên) | Quy tắc riêng | Giới hạn cân nặng |
|---|---:|---:|---|---:|
| **Standard** | 25.000 VNĐ | 5.000 VNĐ | Không thu phụ phí đặc biệt | 30 kg |
| **Express** | 35.000 VNĐ | 10.000 VNĐ | Cộng 10.000 VNĐ **nếu trọng lượng > 3 kg** | 20 kg |
| **Same-day** | 50.000 VNĐ | 15.000 VNĐ | Cộng cố định 20.000 VNĐ cho dịch vụ ưu tiên trong ngày | 5 kg |

**Định nghĩa chung:** `extraUnits = max(0, ceil(weightKg − 1))` với cân nặng tính bằng kg. Các mức giới hạn và phụ phí chỉ là **chính sách mô phỏng của bài tập**.

**Công thức theo Strategy:**

```text
Standard:
    fee = base_fee + extraUnits * extra_kg_fee

Express:
    fee = base_fee + extraUnits * extra_kg_fee
          + (weightKg > surcharge_threshold_kg ? surcharge_amount : 0)

Same-day:
    nếu weightKg > max_weight_kg => từ chối chọn dịch vụ
    fee = base_fee + extraUnits * extra_kg_fee + surcharge_amount
```

`max_weight_kg` áp dụng cho **cả ba dịch vụ** trước khi tính phí. Để không viết hai bảng giá, `base_fee`, `extra_kg_fee`, `surcharge_amount`, `surcharge_threshold_kg`, `max_weight_kg` lấy từ **chính bảng `service_types`**; Java Strategy quyết định **cách áp dụng quy tắc**, chứ không lưu lại tiền cố định. `service_code` (STANDARD/EXPRESS/SAME_DAY) là khóa nghiệp vụ ổn định để Factory chọn đúng chiến lược.

**Ví dụ kiểm tra (không có phí phụ thu ngoài công thức nêu trên):**

| Vận đơn | Cách tính | Phí |
|---|---|---:|
| Standard 2 kg | 25.000 + 1 × 5.000 | **30.000 VNĐ** |
| Express 2 kg | 35.000 + 1 × 10.000 (chưa vượt 3 kg) | **45.000 VNĐ** |
| Express 4 kg | 35.000 + 3 × 10.000 + 10.000 | **75.000 VNĐ** |
| Same-day 2 kg | 50.000 + 1 × 15.000 + 20.000 | **85.000 VNĐ** |
| Same-day 6 kg | Không đủ điều kiện dịch vụ | **Từ chối** |

Các phép tính tiền sử dụng `BigDecimal` ở Java; `DECIMAL` ở Microsoft SQL Server. Quy tắc làm tròn cân nặng áp dụng thống nhất ở Service, **không để Swing tự quyết định phí cuối cùng**.

**Quan trọng:** Lưu **phí đã chốt** trong `shipments.shipping_fee`. Nếu cấu hình `service_types` thay đổi, phí của vận đơn cũ **không** được tính lại tự động. Khi sửa vận đơn chưa phân công và thay đổi cân nặng/dịch vụ, tính lại phí trước khi lưu. Trong MVP, mọi dịch vụ có thu phí phải có `base_fee > 0` và `shipping_fee > 0`; không triển khai trường hợp miễn phí vận chuyển.

**Phạm vi dịch vụ:** tên Same-day biểu thị công thức phí và giới hạn 5 kg trong mô phỏng; hệ thống **không** tự kiểm tra giao đúng trong ngày.

#### 5.6.3. Điều kiện sửa, hủy

| Trạng thái | Sửa thông tin chính? | Hủy? |
|---|---|---|
| `CHO_PHAN_CONG` | Có | Có |
| `DA_PHAN_CONG` | Bỏ phân công trước rồi sửa | Có, đồng thời đóng phân công |
| `DA_LAY_HANG` | Không | Không |
| `DANG_GIAO` | Không | Không |
| `GIAO_THAT_BAI` | Không | Không |
| `CHO_HOAN_HANG` | Không | Không |
| `DA_GIAO`, `DA_HOAN_HANG`, `DA_HUY` | Không | Không |

Chỉ cho sửa **người nhận, địa chỉ lấy/giao, mô tả hàng, cân nặng, dịch vụ, COD và ghi chú** khi đơn ở `CHO_PHAN_CONG` (hoặc đã bỏ phân công hợp lệ). Không cho sửa `shipment_id`, `tracking_code`, `created_at`. Người gửi đã chọn không được đổi sau khi tạo trong MVP để đơn giản hóa lịch sử.

Hủy đơn chỉ **đổi trạng thái**, ghi lịch sử; không DELETE bản ghi vận đơn. Nếu đang `DA_PHAN_CONG`, thao tác hủy **đóng assignment với `CANCELED`** và ghi log trong cùng transaction, không yêu cầu Admin bỏ phân công trước.

#### 5.6.4. Cửa sổ chi tiết vận đơn (`ShipmentDetailDialog`)

Dùng `JTabbedPane` với 4 tab:

1. **Thông tin:** Người gửi/nhận, kiện hàng, dịch vụ, phí, COD, trạng thái.
2. **Phân công:** Shipper, phương tiện, thời gian, lịch sử.
3. **Lịch sử:** Timeline các trạng thái/ghi chú.
4. **Thanh toán:** Phí đã thu, COD đã thu, COD đã nộp và khoản COD còn phải nộp.

Cho phép mở tới màn hình Điều phối hoặc Theo dõi với mã đơn đang chọn; tránh trùng lặp logic cập nhật ở nhiều nơi.

**Bảng liên quan:** `customers`, `service_types`, `shipments`, `assignments`, `tracking_logs`, `payments`.

---

### 5.7. Module 6 — Điều phối giao hàng (`DispatchPanel`)

**Mục đích:** Chọn shipper/phương tiện phù hợp cho vận đơn; ghi nhận lịch sử phân công.

**Giao diện đề xuất:**

- **Tab Chưa phân công:** Bảng đơn `CHO_PHAN_CONG` và bảng shipper khả dụng.
- **Tab Đã phân công:** Bảng đơn `DA_PHAN_CONG` để xem/bỏ phân công trước khi lấy hàng.
- Khu vực chi tiết lựa chọn: mã đơn, shipper, xe, số đơn hiện tại, tải trọng còn lại, ghi chú.

**Nút:** Phân công, Bỏ phân công, Xem chi tiết, Lọc shipper, Làm mới.

#### Điều kiện khi nhấn "Phân công"

1. Vận đơn đang ở trạng thái `CHO_PHAN_CONG`.
2. Chưa có phân công đang hiệu lực.
3. Shipper đang Hoạt động.
4. Shipper đã có phương tiện hợp lệ.
5. Xe đang Hoạt động.
6. Số đơn hiện tại **chưa đạt** giới hạn.
7. Tổng trọng lượng các đơn chưa kết thúc sau khi nhận thêm **không vượt** tải trọng mô phỏng.
8. Những dữ liệu này được **kiểm tra lại tại Service/Database khi lưu**, không chỉ dựa vào danh sách đã hiện trên UI.
9. Trong **cùng transaction**, `DispatchService` khóa/đồng bộ phù hợp trên shipper, xe và vận đơn liên quan, rồi tính lại số đơn `ACTIVE` và tổng tải trước khi thêm assignment. Unique filtered index chặn hai assignment `ACTIVE` cho **cùng đơn** nhưng không tự chặn vượt giới hạn của **shipper/xe**.

**Sau khi thành công:**

- Tạo bản ghi mới tại `assignments` (lưu shipper và xe đã chọn).
- Đổi `shipments.status` thành `DA_PHAN_CONG`.
- Ghi `tracking_logs` sự kiện phân công.
- Commit transaction và làm mới các bảng.

#### Bỏ phân công

Chỉ cho phép với đơn `DA_PHAN_CONG` chưa lấy hàng. Admin nhập lý do; hệ thống:

- Đóng phân công đang hiệu lực (`ended_at` được ghi, `end_reason = UNASSIGNED`, `status = CLOSED`); lý do Admin nhập lưu vào `tracking_logs.note`.
- Đưa vận đơn về `CHO_PHAN_CONG`.
- Ghi `tracking_logs` và cập nhật giao diện.

**Lịch sử phân công được giữ lại**, cho phép một vận đơn có nhiều lần phân công theo thời gian nhưng **tối đa một lần đang hiệu lực**. Không đổi shipper/xe **sau khi đã lấy hàng** trong MVP; nếu giao thất bại và giao lại, tiếp tục dùng assignment `ACTIVE` cũ.

**Bảng liên quan:** `shipments`, `shippers`, `vehicles`, `assignments`, `tracking_logs`.

---

### 5.8. Module 7 — Theo dõi vận đơn (`TrackingPanel`)

**Mục đích:** Tra cứu quá trình xử lý và cập nhật các trạng thái nghiệp vụ.

**Trường trên màn hình:**

- Mã vận đơn cần tra cứu.
- Thông tin tóm tắt: người nhận, shipper, trạng thái hiện tại.
- Timeline/`JTable`: thời gian, trạng thái trước, trạng thái sau, ghi chú.
- `JComboBox` **chỉ chứa trạng thái tiếp theo hợp lệ**.
- Ô lý do giao thất bại (bắt buộc khi chọn Giao thất bại).
- Ô ghi chú bổ sung.

**Nút:** Tra cứu, Cập nhật trạng thái, Xem chi tiết, Làm mới.

#### Bộ trạng thái thống nhất

| Mã trạng thái | Hiển thị |
|---|---|
| `CHO_PHAN_CONG` | Chờ phân công |
| `DA_PHAN_CONG` | Đã phân công |
| `DA_LAY_HANG` | Đã lấy hàng |
| `DANG_GIAO` | Đang giao |
| `DA_GIAO` | Đã giao |
| `GIAO_THAT_BAI` | Giao thất bại |
| `CHO_HOAN_HANG` | Chờ hoàn hàng |
| `DA_HOAN_HANG` | Đã hoàn hàng |
| `DA_HUY` | Đã hủy |

#### Các bước chuyển được phép

| Từ trạng thái | Sang trạng thái |
|---|---|
| Chờ phân công | Đã phân công (qua Điều phối); Đã hủy (qua Vận đơn) |
| Đã phân công | Đã lấy hàng; Chờ phân công (bỏ phân công); Đã hủy |
| Đã lấy hàng | Đang giao |
| Đang giao | Đã giao; Giao thất bại |
| Giao thất bại | Đang giao (giao lại); Chờ hoàn hàng |
| Chờ hoàn hàng | Đã hoàn hàng |
| Đã giao / Đã hoàn hàng / Đã hủy | Trạng thái kết thúc, không chuyển tiếp thông thường |

#### Xử lý thất bại và giao lại

Lý do có thể gồm: không liên lạc được, người nhận vắng nhà, từ chối nhận, sai địa chỉ, lý do khác.

**Quy tắc mô phỏng v1.3:** Tối đa **3 lần ghi nhận giao thất bại** cho một vận đơn. Nếu đạt giới hạn, không cho chuyển lại Đang giao; chỉ cho xử lý hoàn hàng. Số lần thất bại được **tính từ nhật ký trạng thái**, tránh thêm bảng không cần thiết.

Khi giao lại, **chính shipper/xe đang được phân công** tiếp tục giao. Không tạo assignment mới cho một lần thử lại; một đơn chỉ đổi shipper trước khi lấy hàng. `TrackingPanel` không cung cấp nút hủy/bỏ phân công: hai thao tác đó thuộc `ShipmentPanel`/`DispatchPanel`, nhưng đều gọi chung quy tắc chuyển trạng thái.

Khi chuyển trạng thái:

1. Service kiểm tra trạng thái hiện tại từ CSDL.
2. Kiểm tra chuyển tiếp hợp lệ.
3. Cập nhật `shipments` và thêm `tracking_logs` trong một transaction.
4. Nếu kết thúc bằng Đã giao hoặc Đã hoàn hàng, đóng phân công đang hiệu lực.
5. Làm mới Timeline và số đơn đang nhận của shipper.

**Bất biến trạng thái Shipment – Assignment (phải kiểm tra khi cập nhật):**

| Trạng thái vận đơn | Assignment tương ứng |
|---|---|
| `CHO_PHAN_CONG`, `DA_HUY` | Không có assignment `ACTIVE` |
| `DA_PHAN_CONG`, `DA_LAY_HANG`, `DANG_GIAO`, `GIAO_THAT_BAI`, `CHO_HOAN_HANG` | Có đúng một assignment `ACTIVE` |
| `DA_GIAO` | Không có `ACTIVE`; assignment hoàn tất là `COMPLETED / DELIVERED` |
| `DA_HOAN_HANG` | Không có `ACTIVE`; assignment hoàn tất là `COMPLETED / RETURNED` |

**Quy ước vòng đời `assignments`:** `ACTIVE` có `ended_at = NULL`, `end_reason = NULL`; `CLOSED` có `ended_at` và `end_reason` là `UNASSIGNED` hoặc `CANCELED`; `COMPLETED` có `ended_at` và `end_reason` là `DELIVERED` hoặc `RETURNED`. Khi ghi `DA_GIAO`, phải hoàn tất assignment **trong cùng transaction** trước khi cho phép xác nhận thu COD. Khi đang `GIAO_THAT_BAI` hoặc `CHO_HOAN_HANG`, assignment vẫn `ACTIVE` và tiếp tục chiếm suất/tải mô phỏng.

**Không có GPS:** Tracking chỉ là lịch sử nghiệp vụ do Admin cập nhật.

**Bảng liên quan:** `shipments`, `tracking_logs`, `assignments`, `shippers`.

---

### 5.9. Module 8 — Thanh toán, COD và đối soát (`PaymentPanel`) — **theo định hướng Claude**

**Mục đích:** Ghi nhận thanh toán phí vận chuyển, tiền COD shipper đã thu từ người nhận và **khoản COD shipper đã nộp về chi nhánh**. Hệ thống tổng hợp đối soát theo **shipper và ngày Admin ghi nhận thu COD** (`COD_COLLECTED.recorded_at`), không cần cổng thanh toán thực hoặc hệ thống kế toán.

#### Phân biệt đúng các khoản tiền

- **Shipping Fee — Phí vận chuyển:** Khoản thu cho dịch vụ giao hàng; **chỉ khoản phí đã thu** được đưa vào chỉ số doanh thu phí vận chuyển của đồ án.
- **COD — Cash on Delivery (thu hộ):** Tiền hàng shipper thu từ người nhận thay người gửi. **Không phải doanh thu phí vận chuyển**.
- **COD phải nộp:** Tổng tiền COD shipper đã xác nhận thu, tính theo các vận đơn được phân công cho shipper đó.
- **COD đã nộp:** Tổng các khoản COD Admin đã xác nhận shipper bàn giao về chi nhánh.
- **COD còn phải nộp:** `COD đã thu - COD đã nộp`. Đây là số tiền cần bàn giao, **không phải công nợ khách hàng**.

#### Phương thức thanh toán (`PaymentMethod`)

Ba phương thức được Admin **ghi nhận thủ công**:

| Mã | Hiển thị | Thông tin kèm theo |
|---|---|---|
| `CASH` | Tiền mặt | Không yêu cầu mã tham chiếu |
| `BANK_TRANSFER` | Chuyển khoản | Nhập mã tham chiếu/giao dịch do Admin xác nhận |
| `E_WALLET` | Ví điện tử | Nhập mã tham chiếu/giao dịch do Admin xác nhận |

**Không** kết nối ngân hàng, ví điện tử, webhook hoặc API thanh toán thật. Lựa chọn phương thức chỉ phản ánh thông tin Admin ghi nhận; ứng dụng không xác minh việc chuyển tiền qua hệ thống ngoài.

**Quy ước người nhận tiền để không sai công nợ:**

| Giao dịch | Bên thanh toán | Bên nhận tiền trong mô phỏng |
|---|---|---|
| `SHIPPING_FEE` | Khách hàng gửi | Chi nhánh (Admin ghi nhận) |
| `COD_COLLECTED` | Người nhận hàng | **Shipper** (tiền mặt hoặc chuyển vào tài khoản/ví của shipper) |
| `COD_REMITTED` | Shipper | Chi nhánh |

Vì vậy, cả ba phương thức đều chỉ là **cách chuyển tiền**, không thay đổi quy tắc COD shipper phải nộp. **Không hỗ trợ tình huống người nhận chuyển COD trực tiếp vào tài khoản chi nhánh** ở MVP; tránh phát sinh quy trình đối soát thứ hai. Với chuyển khoản/ví, Admin nhập mã tham chiếu không rỗng; tiền mặt không bắt buộc mã. Khi nộp nhiều đơn bằng một lần chuyển khoản, các bản ghi `COD_REMITTED` có thể dùng **cùng mã tham chiếu**: không đặt UNIQUE cho `reference_code`.

`PaymentMethod` có thể là interface với các lớp `CashPayment`, `BankTransferPayment`, `EWalletPayment` để kiểm tra trường thông tin phù hợp; xem Mục 7.

#### Quy ước nghiệp vụ baseline v1.3

1. Người gửi chịu phí vận chuyển; Admin ghi nhận **thu phí** cho vận đơn có trạng thái hiện tại `DA_LAY_HANG`, `DANG_GIAO`, `GIAO_THAT_BAI`, `CHO_HOAN_HANG`, `DA_GIAO` hoặc `DA_HOAN_HANG`, nếu chưa thu. Không có hủy sau khi lấy hàng, và **không hoàn phí trong MVP**.
2. COD chỉ được ghi nhận **sau khi vận đơn `DA_GIAO`**, `cod_amount > 0`, và chưa có giao dịch thu COD.
3. Khi thu COD, phần mềm xác định **assignment đã giao thành công** (`assignments.end_reason = DELIVERED`) của vận đơn, ghi `payments.assignment_id` tham chiếu assignment này. Khi đối soát, shipper được suy ra bằng `assignments.shipper_id`, không dùng `shippers.vehicle_id` hiện tại hay lấy shipper qua một bản phân công cũ bất kỳ.
4. Admin chỉ được ghi nhận **nộp COD** cho một vận đơn đã có `COD_COLLECTED` nhưng chưa có `COD_REMITTED`.
5. **Mỗi vận đơn chỉ có một giao dịch toàn phần mỗi loại**: `SHIPPING_FEE`, `COD_COLLECTED`, `COD_REMITTED`. Không nộp COD từng phần trên cùng một đơn ở v1.3.
6. Khi xác nhận nộp nhiều vận đơn cùng lúc, hệ thống lưu **một giao dịch `COD_REMITTED` cho từng vận đơn được chọn** trong một transaction; tổng nộp là tổng COD của các vận đơn đó. Không cần mã lô/bảng lô đối soát; có thể dùng cùng `reference_code` cho các dòng thuộc một lần nộp.
7. Trước khi lưu, hiển thị hộp thoại xác nhận **đơn, shipper (nếu COD), loại tiền, số tiền, phương thức**. Giao dịch đã xác nhận **không sửa/xóa** trong MVP; nếu nhập sai phải xử lý ngoài hệ thống demo.
8. Các giá trị tiền lưu kiểu **DECIMAL**; điều kiện hợp lệ, chống ghi trùng được kiểm tra lại ở Service/Database, không chỉ vô hiệu hóa nút ở UI. `recorded_at` do SQL Server tạo khi xác nhận, **không nhập tay**; quy ước giờ Việt Nam như Mục 3.3.

#### Giao diện đề xuất: ba tab `JTabbedPane`

**Tab 1 — Phí vận chuyển**

- `JTable`: Mã đơn, người gửi, phí phải thu, trạng thái Chưa thu/Đã thu, phương thức, ngày thu.
- Bộ lọc: mã đơn, trạng thái thu phí.
- Form ghi nhận: mã đơn, số tiền phí (chỉ đọc), `JComboBox` phương thức, mã tham chiếu nếu cần.
- **Nút Xác nhận đã thu phí:** Kiểm tra đủ điều kiện rồi ghi `payments.transaction_type = SHIPPING_FEE`.
- **Nút Xem lịch sử / Làm mới.**

**Tab 2 — Thu COD**

- `JTable`: Mã đơn, shipper hoàn tất giao, COD phải thu, trạng thái vận đơn, COD Chưa ghi nhận/Đã thu, ngày ghi nhận.
- Chỉ cho thu COD với đơn `DA_GIAO` có COD > 0.
- Admin chọn phương thức **người nhận đã trả cho shipper**, nhập mã tham chiếu (bắt buộc với chuyển khoản/ví), rồi nhấn **Xác nhận shipper đã thu COD**.
- Service lưu `COD_COLLECTED` cùng `shipment_id`, **`assignment_id` của lần giao thành công**, tiền COD, phương thức và thời điểm; từ assignment đó JOIN ra shipper để đối soát.

**Tab 3 — Đối soát COD**

- Bộ lọc: **shipper**, **từ ngày–đến ngày Admin ghi nhận thu COD**; nút **Xem đối soát**.
- Bảng vận đơn COD đã thu: Mã đơn, ngày COD được ghi nhận, shipper, COD đã thu, COD đã nộp, còn phải nộp, ngày nộp (nếu có).
- Các ô tổng: **COD đã xác nhận thu**, **COD đã nộp**, **COD còn phải nộp**. Các đơn `DA_GIAO` có COD > 0 nhưng **chưa có `COD_COLLECTED`** phải nằm trong danh sách "Chưa xác nhận thu COD" riêng; không coi số dư 0 là đã hoàn tất đối soát.
- Admin đánh dấu 1 hoặc nhiều vận đơn đã thu COD nhưng chưa nộp, chọn phương thức bàn giao (tiền mặt/chuyển khoản/ví điện tử), và nhấn **Xác nhận COD đã nộp**.
- Hệ thống chỉ chấp nhận vận đơn có `COD_COLLECTED`; `COD_REMITTED` lưu **cùng `assignment_id`** và số tiền với bản ghi thu COD tương ứng. Mỗi vận đơn tạo **một** bản ghi `COD_REMITTED`, không tạo thêm bảng `cod_reconciliations`.
- Để báo cáo không lệch khi có phân công lại trước khi lấy hàng, **mọi bản ghi COD phải gắn với lần phân công đã hoàn tất giao thành công**, không lấy shipper đang dùng xe ở thời điểm xem báo cáo.

**Quy tắc chọn khoảng ngày:** Ngày lọc trong tab này là **ngày Admin ghi nhận shipper đã thu COD** (`COD_COLLECTED.recorded_at`), không phải ngày shipper thực tế thu tiền. Tổng đã nộp phản ánh khoản nộp **tính đến thời điểm xem báo cáo** cho những vận đơn thuộc kỳ thu đó, dù ngày nộp khác ngày ghi nhận thu. Giao diện cần hiển thị rõ quy ước này.

#### Ví dụ đối soát theo shipper/ngày

Giả sử ngày 28/10, shipper A có ba vận đơn COD đã thu:

| Đơn | COD đã thu | COD đã nộp | Còn phải nộp |
|---|---:|---:|---:|
| VD101 | 350.000 VNĐ | 350.000 VNĐ | 0 |
| VD102 | 250.000 VNĐ | 250.000 VNĐ | 0 |
| VD103 | 200.000 VNĐ | 0 | 200.000 VNĐ |
| **Tổng** | **800.000 VNĐ** | **600.000 VNĐ** | **200.000 VNĐ** |

Mỗi khoản nộp được xác nhận theo **toàn bộ COD của một vận đơn**. Báo cáo nhóm theo shipper và ngày Admin ghi nhận thu COD tạo ra số phải nộp/đã nộp/còn phải nộp, không cần sổ nợ phức tạp.

Vận đơn VD101 nếu có **phí vận chuyển 45.000 VNĐ** và **COD 350.000 VNĐ** thì **doanh thu phí đã thu chỉ là 45.000 VNĐ**; COD không được cộng vào doanh thu.

#### Nút và điều kiện xử lý

| Nút | Điều kiện | Kết quả Database |
|---|---|---|
| Xác nhận thu phí | Đơn có một trong các trạng thái cho phép ở quy tắc 1, chưa thu phí | Thêm `SHIPPING_FEE` |
| Xác nhận COD đã thu | Đơn `DA_GIAO`, COD > 0, chưa thu COD | Thêm `COD_COLLECTED` với `assignment_id` của lần giao thành công |
| Xác nhận COD đã nộp | COD đã thu, chưa nộp, cùng assignment đã giao thành công | Thêm `COD_REMITTED` cho từng vận đơn đã chọn |
| Xem đối soát | Shipper và khoảng ngày hợp lệ | Truy vấn tổng hợp không sửa dữ liệu |
| Xem lịch sử / Làm mới | Theo vận đơn hoặc bộ lọc | Truy vấn bản ghi trong `payments` |

#### Những phần KHÔNG làm

- Không thực hiện thanh toán điện tử thật, không gọi API ngân hàng/ví.
- Không quản lý **công ty chuyển trả COD cho người gửi** hoặc kế toán công nợ người gửi.
- Không nộp COD một phần của một vận đơn; không chia nhỏ/hoàn tiền/hủy chứng từ phức tạp.
- Không quản lý nhiều chi nhánh, tài khoản shipper hoặc quy trình phê duyệt kế toán.
- Không tạo bảng đối soát thứ 10; vẫn giữ **9 bảng dữ liệu dự kiến**.

**Bảng liên quan:** `payments`, `shipments`, `assignments`, `shippers`, `admins`. Mô hình `payments` dự kiến có `transaction_type`, `payment_method`, `shipment_id`, `assignment_id` (nullable với phí), `reference_code` và `recorded_at` (xem Mục 6).

### 5.10. Module 9 — Báo cáo và thống kê (`ReportPanel`)

**Mục đích:** Tổng hợp hoạt động từ CSDL để Admin đánh giá kết quả.

**Bộ lọc:** Từ ngày, đến ngày; có kiểm tra `từ ngày ≤ đến ngày`. Hiển thị các tab bằng `JTabbedPane`. Quy ước dùng **ngày theo giờ Việt Nam** và khoảng `[từ ngày 00:00, ngày sau đến ngày 00:00)` để bao gồm toàn bộ ngày kết thúc.

**Báo cáo chính:**

| Báo cáo | Dữ liệu |
|---|---|
| Vận đơn | Số đơn tạo mới, đơn đã giao, đang xử lý, đã hủy, đã hoàn hàng |
| Hiệu suất shipper | Số vận đơn giao thành công, số vận đơn hoàn hàng, tỷ lệ thành công |
| Phí vận chuyển | Tổng **phí đã thu** theo ngày/tháng/dịch vụ |
| COD và đối soát | COD đã ghi nhận thu, đã nộp, còn phải nộp theo shipper/ngày Admin ghi nhận thu COD; thêm các đơn đã giao nhưng chưa ghi nhận thu |

**Cách hoạt động:**

1. Admin chọn khoảng ngày và tab báo cáo.
2. Nhấn **Xem báo cáo**.
3. Service/DAO dùng `WHERE`, `JOIN`, `COUNT`, `SUM`, `GROUP BY`, `ORDER BY` để tổng hợp dữ liệu.
4. Hiển thị dưới dạng `JTable`; biểu đồ chỉ là tùy chọn mở rộng.

**Quy tắc:**

- Đơn giao lại nhiều lần vẫn chỉ được đếm là **một vận đơn** khi báo cáo số đơn.
- Xác định rõ mốc ngày của từng chỉ số: **ngày tạo**, **ngày hoàn tất**, hoặc **ngày thu tiền**.
- Tỷ lệ giao thành công = số đơn đã giao / (số đơn đã giao + số đơn hoàn hàng) × 100%; mẫu số bằng 0 thì hiển thị "Chưa có dữ liệu". Với báo cáo **theo shipper**, đếm theo assignment `COMPLETED / DELIVERED` hoặc `COMPLETED / RETURNED`, không đếm shipper từng được phân công nhưng đã bỏ gán.
- Doanh thu phí vận chuyển chỉ tính các khoản `SHIPPING_FEE` đã ghi nhận thu, **không cộng COD**.
- Báo cáo COD **có** khoản shipper đã nộp và còn phải nộp; **không** bao gồm việc công ty chuyển trả cho người gửi. Lọc theo ngày **Admin ghi nhận thu COD**; số đã nộp tính đến thời điểm xem. Đơn đã giao có COD > 0 nhưng chưa xác nhận thu được liệt kê **riêng**, không cộng vào số đã thu hoặc coi là đã đối soát.
- Ngày giao thành công/hoàn hàng lấy từ `tracking_logs.changed_at` tại sự kiện `new_status = DA_GIAO` / `DA_HOAN_HANG` (không thêm cột thời điểm hoàn thành vào `shipments` trong MVP).

**Bảng liên quan:** `shipments`, `shippers`, `assignments`, `tracking_logs`, `service_types`, `payments`.

---

## 6. Danh sách 9 bảng Database dự kiến

> Đây là **mô hình dữ liệu sơ bộ theo phạm vi đã chốt**, chưa thay thế cho ERD cuối cùng, mô hình quan hệ chuẩn hóa hoặc mã SQL triển khai.

| Bảng | Thuộc tính gợi ý | Vai trò |
|---|---|---|
| `admins` | `admin_id` (PK), `username`, `password_hash`, `is_active` | Đăng nhập Admin |
| `customers` | `customer_id` (PK), `name`, `phone`, `email`, `address`, `is_active`, `created_at` | Khách hàng gửi |
| `shippers` | `shipper_id` (PK), `name`, `phone`, `service_area`, `work_status`, `max_active_shipments`, `vehicle_id` (FK, có thể NULL) | Nhân viên giao hàng và phương tiện hiện tại |
| `vehicles` | `vehicle_id` (PK), `plate_number`, `vehicle_type`, `capacity_kg`, `status` | Phương tiện |
| `service_types` | `service_type_id` (PK), `service_code` (UNIQUE), `name`, `base_fee`, `extra_kg_fee`, `surcharge_amount`, `surcharge_threshold_kg` (nullable), `max_weight_kg`, `is_active` | Dịch vụ và bảng giá |
| `shipments` | `shipment_id` (PK), `tracking_code` (unique), `sender_customer_id` (FK), `recipient_name`, `recipient_phone`, `pickup_address`, `delivery_address`, `goods_description`, `weight_kg`, `service_type_id` (FK), `shipping_fee`, `cod_amount`, `status`, `notes`, `created_at` | Vận đơn |
| `assignments` | `assignment_id` (PK), `shipment_id` (FK), `shipper_id` (FK), `vehicle_id` (FK), `assigned_at`, `ended_at`, `status`, `end_reason` | Lịch sử phân công |
| `tracking_logs` | `tracking_id` (PK), `shipment_id` (FK), `old_status`, `new_status`, `note`, `changed_at`, `admin_id` (FK) | Nhật ký trạng thái |
| `payments` | `payment_id` (PK), `shipment_id` (FK), `assignment_id` (FK, **NULL nếu SHIPPING_FEE**), `transaction_type`, `amount`, `payment_method`, `reference_code` (nullable cho tiền mặt), `recorded_at`, `admin_id` (FK) | Thu phí, COD đã thu, COD shipper đã nộp (theo từng đơn); `recorded_at` do DB sinh, `reference_code` có thể lặp khi nộp nhiều đơn |

### 6.1. Các quan hệ quan trọng

- **CUSTOMER (1) — (N) SHIPMENT:** Một khách hàng gửi nhiều đơn; mỗi đơn có một khách hàng gửi.
- **SERVICE_TYPE (1) — (N) SHIPMENT:** Mỗi đơn dùng một loại dịch vụ.
- **SHIPMENT (1) — (N) ASSIGNMENT:** Một đơn có thể được phân công lại qua thời gian; tối đa một phân công hiệu lực.
- **SHIPPER (1) — (N) ASSIGNMENT:** Một shipper thực hiện nhiều lần phân công.
- **VEHICLE (1) — (N) ASSIGNMENT:** Một phương tiện có thể được dùng trong nhiều lần phân công theo thời gian.
- **SHIPMENT (1) — (N) TRACKING_LOG:** Một đơn có nhiều sự kiện trạng thái.
- **SHIPMENT (1) — (N) PAYMENT:** Mỗi đơn có tối đa ba loại giao dịch toàn phần `SHIPPING_FEE`, `COD_COLLECTED`, `COD_REMITTED` (nếu phát sinh).
- **ASSIGNMENT (1) — (0..2) PAYMENT COD:** Một assignment giao thành công có tối đa hai dòng COD (thu và nộp); `SHIPPING_FEE` không tham chiếu assignment. Mỗi payment COD phải thuộc đúng một assignment `DELIVERED`; shipper xác định qua `assignments.shipper_id`.
- **SHIPPER (0..1) — (0..1) VEHICLE** ở **liên kết sử dụng hiện tại**: shipper có thể chưa có xe; mỗi xe tối đa một shipper hiện tại.

```mermaid
erDiagram
    CUSTOMERS ||--o{ SHIPMENTS : sends
    SERVICE_TYPES ||--o{ SHIPMENTS : uses
    SHIPMENTS ||--o{ ASSIGNMENTS : has
    SHIPPERS ||--o{ ASSIGNMENTS : receives
    VEHICLES ||--o{ ASSIGNMENTS : used_in
    SHIPMENTS ||--|{ TRACKING_LOGS : records
    SHIPMENTS ||--o{ PAYMENTS : has
    ASSIGNMENTS |o--o{ PAYMENTS : delivery_cod_reference
    SHIPPERS o|--o| VEHICLES : currently_uses
    ADMINS ||--o{ TRACKING_LOGS : updates
    ADMINS ||--o{ PAYMENTS : records
```

**Ghi chú sơ đồ:** Mermaid chỉ thể hiện bản số tổng quát cho `ASSIGNMENTS — PAYMENTS`; ràng buộc cụ thể **tối đa hai payment COD trên mỗi assignment giao thành công** được thể hiện ở Mục 6.1/6.3 và UNIQUE của `payments`. ERD Peter Chen cuối cùng phải thể hiện min–max chính xác.

### 6.2. Các ràng buộc dữ liệu cần chú ý

- Khóa chính và khóa ngoại đúng quan hệ, không để xuất hiện bản ghi mồ côi.
- `tracking_code`, `username`, `plate_number` là duy nhất.
- `weight_kg > 0`, `capacity_kg > 0`, `base_fee > 0`, `shipping_fee > 0`, `cod_amount >= 0`; `max_active_shipments >= 1`.
- Tiền sử dụng kiểu **DECIMAL**, không dùng `float/double` để lưu khoản thu.
- `service_type_id` của đơn phải trỏ tới loại dịch vụ tồn tại; ngừng dịch vụ không xóa lịch sử đơn cũ.
- Chỉ **một phân công đang hiệu lực cho mỗi đơn**; kiểm tra bằng nghiệp vụ và transaction/thiết kế DB phù hợp.
- `shippers.vehicle_id` nếu có thì phải duy nhất cho các gán xe hiện tại.
- Chỉ cho ghi nhận **một giao dịch toàn phần trên mỗi vận đơn cho từng loại** `SHIPPING_FEE`, `COD_COLLECTED`, `COD_REMITTED`; nộp COD chỉ sau khi đã có thu COD và cùng `assignment_id`, số tiền.
- `payments.assignment_id` là **NULL** cho phí vận chuyển và **NOT NULL** cho hai loại COD. Assignment tham chiếu phải thuộc chính `payments.shipment_id`, trạng thái đã kết thúc thành công (`end_reason = DELIVERED`). Khi đã có COD, không sửa `shipper_id` của assignment lịch sử. `recorded_at` do SQL Server tự ghi.
- Trong mọi giao dịch, `amount > 0`. Với phí, `amount = shipments.shipping_fee`; với hai loại COD, `amount = shipments.cod_amount`. Mã phương thức thuộc `CASH / BANK_TRANSFER / E_WALLET`; mã tham chiếu bắt buộc với chuyển khoản/ví nhưng **có thể trùng** giữa các dòng nộp COD cùng lần. Ràng buộc đối chiếu nhiều bảng được Service kiểm tra trong transaction; `CHECK` đơn thuần không tham chiếu bảng khác.
- Miền giá trị trạng thái và loại giao dịch phải được kiểm soát thống nhất bằng Java enum và `CHECK` tại SQL Server (tối thiểu với `shipments.status`, `assignments.status`, `assignments.end_reason`, `payments.transaction_type`, `payments.payment_method`).
- Khi đổi trạng thái đơn hoặc phân công, cập nhật `shipments`, `assignments`, `tracking_logs` phải nhất quán.

**Chưa chốt ở bước này:** Kiểu dữ liệu SQL chính xác, tên constraint, chi tiết index và các quy tắc chuẩn hóa cuối cùng. Những nội dung này sẽ được xác định ở bước ERD → mô hình quan hệ → DDL Microsoft SQL Server. Quy tắc sinh mã đơn dùng `IDENTITY` làm số gốc; không thêm bảng cấp mã riêng.

### 6.3. Thiết kế giao dịch COD liên kết với lịch sử phân công (quy ước v1.3)

**Vấn đề cần giải:** Vận đơn VD001 có thể từng gán cho SP001, sau đó bỏ gán rồi phân công lại SP002. Khi SP002 giao thành công, khoản COD phải quy về **SP002**, dù sau này shipper đổi xe hoặc có nhiều assignment lịch sử.

**Giải pháp:** `payments.assignment_id` tham chiếu **một** dòng `assignments` đã kết thúc với `end_reason = DELIVERED`. `payments.shipment_id` luôn phải trùng `assignments.shipment_id`. Như vậy truy vấn đối soát luôn JOIN `payments → assignments → shippers`, không phải đoán shipper từ assignment mới nhất.

```mermaid
flowchart LR
    S["SHIPMENTS: VD001"] --> A1["ASSIGNMENTS: A01, SP001, UNASSIGNED"]
    S --> A2["ASSIGNMENTS: A02, SP002, DELIVERED"]
    A2 --> C["PAYMENTS: COD_COLLECTED"]
    A2 --> R["PAYMENTS: COD_REMITTED"]
    A2 --> H["SHIPPERS: SP002"]
```

**Các giao dịch và điều kiện bắt buộc:**

| `transaction_type` | `shipment_id` | `assignment_id` | Điều kiện | Số tiền |
|---|---|---|---|---|
| `SHIPPING_FEE` | Bắt buộc | `NULL` | Đơn đã lấy hàng; chưa có phí đã thu | Bằng phí đã chốt |
| `COD_COLLECTED` | Bắt buộc | FK bắt buộc | Đơn đã giao; assignment giao thành công; chưa ghi COD | Bằng `cod_amount` |
| `COD_REMITTED` | Bắt buộc | Cùng FK với `COD_COLLECTED` | Đã ghi nhận thu COD; chưa nộp | Bằng COD đã thu |

**Bảo vệ dữ liệu đa lớp:**

1. Khóa `UNIQUE (shipment_id, transaction_type)` ngăn hai khoản cùng loại trên một vận đơn trong mô hình **mỗi loại chỉ ghi nhận một lần toàn phần**.
2. `assignments` có thêm `UNIQUE (assignment_id, shipment_id)` và `payments` có **composite FK** `(assignment_id, shipment_id) → assignments(assignment_id, shipment_id)` để bảo đảm assignment thuộc đúng đơn. Khi `assignment_id IS NULL`, FK ghép không áp dụng, phù hợp giao dịch thu phí.
3. **CHECK** trên SQL Server có thể yêu cầu giao dịch phí có `assignment_id IS NULL`, hai loại COD có `assignment_id IS NOT NULL`, `amount > 0`. Khi `WITH CHECK`, SQL Server kiểm tra dữ liệu hiện có trước khi tin cậy ràng buộc. Ràng buộc `CHECK` không thay thế kiểm tra giữa nhiều bảng ở Service.
4. Kiểm tra `end_reason = DELIVERED`, có giao dịch thu COD trước khi nộp, và so khớp số tiền với đơn **phải làm trong `PaymentService` với transaction và khóa dữ liệu cần thiết**; FK/CHECK không tự làm được điều này. Chặn bấm xác nhận hai lần bằng `UNIQUE (shipment_id, transaction_type)` và xử lý lỗi insert trùng.
5. Bản ghi `payments` và `assignments` là lịch sử, không xóa/sửa tùy tiện sau khi đã có giao dịch.

**SQL minh họa quy tắc duy nhất (chưa phải toàn bộ `01_schema.sql`):**

```sql
-- T-SQL / Microsoft SQL Server. Chạy sau khi đã tạo hai bảng và các cột.
ALTER TABLE dbo.assignments
    ADD CONSTRAINT UQ_assignments_assignment_shipment
        UNIQUE (assignment_id, shipment_id);

ALTER TABLE dbo.payments
    ADD CONSTRAINT UQ_payments_shipment_type
        UNIQUE (shipment_id, transaction_type);

ALTER TABLE dbo.payments
    ADD CONSTRAINT FK_payments_assignment_shipment
        FOREIGN KEY (assignment_id, shipment_id)
        REFERENCES dbo.assignments (assignment_id, shipment_id);
```

**Ý nghĩa:** Khóa ngoại ghép bảo vệ sự liên kết giữa giao dịch COD và đúng vận đơn của lần phân công; khi `assignment_id` là `NULL` (thu phí) khóa ngoại ghép không áp dụng. SQL Server vẫn yêu cầu `payment.shipment_id` có FK riêng về `shipments` và các cột FK có kiểu tương thích.

> Lưu ý: đoạn trên chỉ chạy **sau khi** các bảng đã có cột và kiểu dữ liệu tương thích. Các index/constraint cần được tích hợp **một lần** vào `01_schema.sql` cuối cùng, tránh tạo trùng lúc khởi tạo.

### 6.4. Ràng buộc phân công còn hiệu lực và gán xe

- Một vận đơn có thể có nhiều assignment lịch sử nhưng **tối đa một assignment `ACTIVE`**. SQL Server hỗ trợ **unique filtered index (chỉ mục duy nhất có điều kiện)** trực tiếp trên `shipment_id` với điều kiện `status = 'ACTIVE'`; các assignment đã đóng không bị ràng buộc này giới hạn.
- `shippers.vehicle_id` có thể `NULL`. Để cho phép **nhiều shipper chưa được gán xe** nhưng mỗi xe chỉ được gán cho tối đa một shipper, dùng **unique filtered index** `WHERE vehicle_id IS NOT NULL` (không dùng `UNIQUE(vehicle_id)` thông thường vì SQL Server xử lý `NULL` khác cơ chế cho phép nhiều `NULL` của MySQL: một unique index thông thường trên một cột nullable không thay thế được filtered index).
- Thao tác gán/bỏ gán cần cùng transaction: đọc, kiểm tra xe/shipper/số đơn/trọng lượng, khóa những dòng liên quan nếu cần, thêm hoặc đóng assignment, đổi trạng thái đơn và tạo tracking.
- Khi `DA_GIAO`, assignment giao hàng chuyển sang `COMPLETED`, `end_reason='DELIVERED'`; khi `DA_HOAN_HANG` là `COMPLETED / RETURNED`; khi bỏ gán là `CLOSED / UNASSIGNED`; khi hủy sau phân công là `CLOSED / CANCELED`. Trạng thái `GIAO_THAT_BAI` và `CHO_HOAN_HANG` vẫn giữ assignment `ACTIVE`. **Không** coi assignment `COMPLETED` là còn hiệu lực.

**SQL minh họa (T-SQL / SQL Server; không cần cột sinh tự động):**

```sql
-- Mỗi vận đơn chỉ có tối đa một lần phân công ACTIVE.
CREATE UNIQUE INDEX UX_assignments_one_active_shipment
    ON dbo.assignments (shipment_id)
    WHERE status = 'ACTIVE';

-- Mỗi xe đang được sử dụng bởi tối đa một shipper.
-- Nhiều shipper có vehicle_id = NULL vẫn hợp lệ.
CREATE UNIQUE INDEX UX_shippers_one_current_vehicle
    ON dbo.shippers (vehicle_id)
    WHERE vehicle_id IS NOT NULL;
```

Đây là **chỉ mục duy nhất có bộ lọc** của SQL Server, không phải `UNIQUE CONSTRAINT` thuần túy. Cần tạo sau khi bảng đã tồn tại, dữ liệu không vi phạm và cột `status` có kiểu hỗ trợ lọc; đặt chỉ mục trong `01_schema.sql` đúng thứ tự. Các quy tắc số đơn/tải trọng vẫn được Service kiểm tra bằng transaction và khóa phù hợp.

---

## 7. Thiết kế OOP: kế thừa, interface và Design Pattern — **định hướng Claude đã được chốt**

> Mục tiêu: Thể hiện **Encapsulation (đóng gói), Inheritance (kế thừa), Polymorphism (đa hình), Abstraction (trừu tượng)** bằng các lớp có vai trò thực tế; không tạo nhiều tầng kiến trúc chỉ để đủ thuật ngữ. Tên lớp/phương thức dưới đây là thiết kế định hướng, sẽ chốt chính thức khi vẽ UML Class Diagram.

### 7.1. Các class nghiệp vụ chính (Model/Entity)

`Admin`, `Customer`, `Employee`, `Shipper`, `Vehicle`, `Motorbike`, `Truck`, `Van`, `Shipment`, `Assignment`, `TrackingLog`, `Payment`, `ServiceType`.

**Chú ý:** Đây là danh sách **class Java**, **không phải danh sách bảng SQL**. `Employee`, `Motorbike`, `Truck`, `Van` có thể được ánh xạ về **hai bảng sẵn có** `shippers` và `vehicles`, không cần thêm các bảng `employees`, `motorbikes`, `trucks` hay `vans`.

| Lớp | Trách nhiệm |
|---|---|
| `Employee` (abstract) | Thuộc tính/hành vi chung của nhân viên như mã định danh, họ tên, số điện thoại |
| `Shipper extends Employee` | Khu vực, trạng thái, số đơn tối đa và năng lực nhận việc |
| `Vehicle` (abstract) | Biển số, tải trọng, trạng thái, giao diện/hành vi chung của phương tiện |
| `Motorbike`, `Truck`, `Van` | `supportsShipment(...)` theo chính sách mô phỏng: xe máy có giới hạn 20 kg/kiện; xe tải không nhận Same-day; xe van theo tải trọng cấu hình |
| `Shipment` | Vận đơn, trọng lượng, trạng thái, số phí đã chốt và COD |
| `Assignment` | Liên kết đơn, shipper, phương tiện và thời điểm phân công |
| `Payment` | Một giao dịch thu phí, thu COD hoặc nộp COD |
| `TrackingLog` | Một lần chuyển trạng thái được ghi lại |

Bản v1.3 **định nghĩa hành vi khác nhau** cho `Motorbike` và `Truck`, còn `Van` có thể dùng `supportsShipment(...)` từ `Vehicle`. Các ngưỡng là **quy ước mô phỏng**, được kiểm tra trong `DispatchService` và class phương tiện; không tạo lớp con rỗng chỉ để chấm điểm kế thừa.

### 7.2. Kế thừa (Inheritance) — Ba nhóm đã chọn

**Nhóm A — Kế thừa nhân viên:**

```mermaid
classDiagram
    class Employee {
        <<abstract>>
        -String name
        -String phone
        +getName()
        +getPhone()
    }
    class Shipper {
        -String serviceArea
        -int maxActiveShipments
        +canReceiveMore()
    }
    Employee <|-- Shipper
```

- `Employee` là kiểu trừu tượng mô tả thông tin chung.
- `Shipper` là đối tượng nghiệp vụ thực tế, có thêm trạng thái hoạt động và giới hạn đơn.
- Không có tài khoản đăng nhập riêng cho shipper; **chỉ Admin đăng nhập**.
- Có thể lưu `Shipper` trong bảng `shippers` và ánh xạ các thuộc tính kế thừa khi truy vấn.

**Nhóm B — Kế thừa phương tiện:**

```mermaid
classDiagram
    class Vehicle {
        <<abstract>>
        -String plateNumber
        -BigDecimal capacityKg
        +isAvailable()
        +supportsShipment(shipment)
    }
    Vehicle <|-- Motorbike
    Vehicle <|-- Truck
    Vehicle <|-- Van
```

- **`Motorbike` override** `supportsShipment(...)`: kiểm tra `weight_kg <= min(capacity_kg, 20 kg)`, ngoài kiểm tra xe hoạt động và tải tổng.
- **`Truck` override**: kiểm tra `weight_kg <= capacity_kg` và `service_code != SAME_DAY` (chính sách mô phỏng; khác với việc tính phí Same-day).
- **`Van`**: có thể dùng logic mặc định của `Vehicle` (kiểm tra tải xe hợp lệ), không cần override chỉ để trả về `true` tương tự.
- **`DispatchService` vẫn phải kiểm tra tổng trọng lượng các assignment ACTIVE**, khả năng nhận đơn của shipper và xe được gán. Class `Vehicle` kiểm tra mức **phù hợp của một kiện**; không thay thế transaction phân công.
- Các lớp đọc/ghi chung bảng `vehicles`; `vehicle_type` giúp `VehicleFactory` tạo đúng subclass. **Không phát sinh thêm bảng**. Quy tắc phân biệt loại xe được nêu ở Mục 5.5 và có test case ở Mục 11.

**Nhóm C — Kế thừa giao diện Swing:**

```mermaid
classDiagram
    JPanel <|-- BaseManagementPanel
    BaseManagementPanel <|-- CustomerPanel
    BaseManagementPanel <|-- ShipperPanel
    BaseManagementPanel <|-- VehiclePanel
```

- `BaseManagementPanel` chứa cấu trúc dùng chung: ô tìm kiếm, `JTable`, nút Thêm/Sửa/Xóa/Làm mới, các hook xử lý cơ bản.
- Các Panel con khai báo cột, form dữ liệu và các hành vi riêng.
- `ShipmentPanel`, `DispatchPanel`, `TrackingPanel` không cần kế thừa lớp này vì nghiệp vụ khác biệt; tránh lạm dụng kế thừa UI.

### 7.3. Interface cho thanh toán — `PaymentMethod`

**Mục đích:** Thể hiện **Abstraction + Polymorphism** khi nhập và xác nhận thông tin phương thức thanh toán. Các lớp này **không thực hiện chuyển tiền thật**.

```mermaid
classDiagram
    class PaymentMethod {
        <<interface>>
        +getCode()
        +validateReference(referenceCode)
    }
    PaymentMethod <|.. CashPayment
    PaymentMethod <|.. BankTransferPayment
    PaymentMethod <|.. EWalletPayment
```

| Lớp | Hành vi dự kiến |
|---|---|
| `CashPayment` | Không cần mã tham chiếu; hiển thị Tiền mặt |
| `BankTransferPayment` | Kiểm tra mã tham chiếu được nhập (theo quy tắc form nội bộ), hiển thị Chuyển khoản |
| `EWalletPayment` | Kiểm tra mã tham chiếu được nhập (theo quy tắc form nội bộ), hiển thị Ví điện tử |

`PaymentService` nhận `PaymentMethod` khi xác nhận `SHIPPING_FEE`, `COD_COLLECTED` hoặc `COD_REMITTED`; dùng cùng một giao diện gọi phương thức kiểm tra. `payments.payment_method` lưu mã `CASH` / `BANK_TRANSFER` / `E_WALLET` và có thể lưu `reference_code`.

**Phân biệt:** `PaymentMethod` là chiến lược/thông tin **phương thức thanh toán**; `Payment` là bản ghi **giao dịch**, không phải cùng một đối tượng.

### 7.4. Strategy Pattern — Chiến lược tính phí (chốt làm trong MVP)

**Vấn đề tránh được:** Nếu Standard, Express, Same-day đều dùng một công thức duy nhất và chỉ thay con số, việc tạo ba class `calculateFee()` chỉ để minh chứng đa hình là **hình thức**. V1.3 khắc phục bằng **ba quy tắc khác nhau thật sự** ở Mục 5.6.2.

```mermaid
classDiagram
    class ShippingFeeStrategy {
        <<interface>>
        +calculateFee(weightKg, rateConfig) BigDecimal
    }
    ShippingFeeStrategy <|.. StandardFeeStrategy
    ShippingFeeStrategy <|.. ExpressFeeStrategy
    ShippingFeeStrategy <|.. SameDayFeeStrategy
```

| Class | Hành vi tính phí/kiểm tra | Dữ liệu lấy từ DB |
|---|---|---|
| `StandardFeeStrategy` | Phí nền + tiền kg vượt | `base_fee`, `extra_kg_fee`, `max_weight_kg` |
| `ExpressFeeStrategy` | Tương tự Standard, **thêm phụ phí khi quá ngưỡng** | Thêm `surcharge_threshold_kg`, `surcharge_amount` |
| `SameDayFeeStrategy` | Phí nền + kg vượt + **phụ phí cố định**, bắt buộc trong giới hạn kg thấp | Thêm `surcharge_amount`, `max_weight_kg` |

**Luồng thực hiện:** `ShipmentService` lấy `ServiceType` từ DAO → `ShippingFeeStrategyFactory` chọn Strategy theo `service_code` → Strategy kiểm tra trọng lượng và tính phí bằng `BigDecimal` → Service lưu phí chốt trong `shipments.shipping_fee`.

**Quy tắc nhất quán:** Mọi mức giá và ngưỡng cấu hình đọc từ **một bảng `service_types`**. Java chỉ chứa quy tắc áp dụng giá; không hard-code giá VNĐ hoặc tính một bản nữa trong Stored Function. Mức `max_weight_kg` và quy tắc kg làm tròn áp dụng nhất quán. Nếu thiếu cấu hình/sai `service_code`, không tự đặt giá mặc định mà trả lỗi rõ ràng.

**Minh chứng OOP:** Cùng `ShippingFeeStrategy strategy`, gọi `strategy.calculateFee(weight, rate)` có kết quả khác nhau do hành vi của object triển khai, không phải vì `if` trong UI.

### 7.5. DAO Pattern — Đối tượng truy cập dữ liệu (ưu tiên bắt buộc)

- Giao diện như `CustomerDAO`, `ShipmentDAO`, `PaymentDAO` mô tả các thao tác đọc/ghi.
- Lớp triển khai như `JdbcCustomerDAO`, `JdbcShipmentDAO`, `JdbcPaymentDAO` dùng JDBC/`PreparedStatement`.
- Các `Service` gọi DAO; các `JPanel` không có SQL.
- Với transaction liên quan nhiều DAO, Service phối hợp chúng trong **cùng một `Connection`/transaction**; không để mỗi DAO tự commit riêng.

Nhóm có thể triển khai interface DAO cho những module trọng tâm trước; không bắt buộc tạo nhiều interface vô nghĩa cho lớp không có khả năng thay thế.

### 7.6. Factory Pattern — Tạo đối tượng theo loại (ưu tiên thứ hai)

- `ShippingFeeStrategyFactory` nhận mã loại dịch vụ rồi trả về đúng `ShippingFeeStrategy`.
- `PaymentMethodFactory` trả về `CashPayment`, `BankTransferPayment` hoặc `EWalletPayment`.
- `VehicleFactory` đọc `vehicle_type` và khởi tạo `Motorbike`/`Truck`/`Van` từ dữ liệu `vehicles`, để hành vi `supportsShipment(...)` đúng với subclass.

**Chọn 1–2 factory có ích thực tế là đủ.** Factory hỗ trợ quản lý việc tạo đối tượng; không thay thế Strategy hay DAO.

### 7.7. State Pattern — Mẫu trạng thái (tùy chọn nâng cao)

Claude gợi ý State Pattern để điều khiển vòng đời vận đơn. Đồ án v1.3 có `tracking_logs` và bộ quy tắc chuyển trạng thái ở Mục 5.8.

- **Cách khởi đầu:** `enum ShipmentStatus` và `TrackingService.canTransition(old, new)`.
- **Nếu còn thời gian:** Chuyển sang State Pattern với từng lớp trạng thái để thể hiện hành vi phức tạp hơn.
- Không cần tạo một class cho từng trạng thái chỉ để tăng số lượng pattern.
- **Tránh đồng thời đặt hai nguồn quy tắc chuyển trạng thái** không đồng bộ ở enum và State.

### 7.8. Các Service chính và trách nhiệm

| Class | Trách nhiệm |
|---|---|
| `AuthenticationService` | Xác thực Admin |
| `CustomerService` | Quản lý khách hàng và kiểm tra dữ liệu |
| `ShipperService` | Quản lý shipper, phương tiện hiện tại, giới hạn |
| `VehicleService` | Quản lý phương tiện/trạng thái |
| `ShipmentService` | Tạo/sửa/hủy vận đơn, phối hợp tính phí Strategy |
| `DispatchService` | Kiểm tra điều kiện phân công; tạo/đóng `Assignment` |
| `TrackingService` | Kiểm tra trạng thái hợp lệ, lưu lịch sử |
| `PaymentService` | Ghi nhận phí, thu COD, nộp COD và đối soát |
| `ReportService` | Tổng hợp số liệu hoạt động và COD |

### 7.9. Bảng đối chiếu kiến thức OOP

| Kiến thức OOP | Minh chứng trong đồ án |
|---|---|
| Encapsulation — Đóng gói | `private`, kiểm tra bất biến/điều kiện thay đổi trong Model hoặc Service |
| Inheritance — Kế thừa | `Employee → Shipper`, `Vehicle → Motorbike/Truck/Van`, `BaseManagementPanel → các Panel CRUD` |
| Polymorphism — Đa hình | Strategy tính phí; `PaymentMethod` với ba cách kiểm tra dữ liệu |
| Abstraction — Trừu tượng | `Employee`, `Vehicle` (abstract); `ShippingFeeStrategy`, `PaymentMethod` (interface) |
| Collections | `List<Shipment>`, `List<Payment>` phục vụ bảng và báo cáo |
| Exception Handling | Lỗi nhập liệu, SQL, thao tác sai trạng thái, giao dịch bị trùng |
| Design Patterns | **DAO + Strategy** (trọng tâm); **Factory** (nên làm); **State** (nâng cao) |

> **Nguyên tắc:** Pattern là công cụ giải quyết bài toán, không phải mục tiêu phải dùng càng nhiều càng tốt. Để giảng viên chấm được OOP, nhóm cần có class diagram, ví dụ chạy được và lời giải thích vì sao chọn quan hệ kế thừa/giao diện đó.

### 7.10. Cấu trúc package và thư mục dự án (gợi ý)

```text
courier-management/
  sql/
    01_schema.sql
    02_sample_data.sql
    03_views.sql            # chỉ làm nếu cần
    04_procedures.sql       # tùy yêu cầu môn CSDL
    05_triggers.sql         # tùy yêu cầu môn CSDL
  src/com/courier/
    model/
    dao/
      jdbc/
    service/
    strategy/
    factory/
    ui/
      frame/
      panel/
      dialog/
    util/
    config/
  docs/
    ERD/
    UML/
  README.md
```

Không bắt buộc thêm thư mục `strategy/`, `factory/` nếu số lớp ít; có thể tổ chức theo module. Tránh để logic tính phí trùng ở Java Strategy và Microsoft SQL Server Stored Function; tránh để `TrackingService` và DB Trigger cùng ghi một sự kiện `TrackingLog`.

## 8. Kiến thức Cơ sở dữ liệu (Database) được áp dụng

> **Mục tiêu học thuật:** Bên cạnh các class Java và giao diện Swing, đồ án phải chứng minh được quá trình **phân tích yêu cầu dữ liệu → thiết kế ERD → chuyển sang mô hình quan hệ → chuẩn hóa → xây dựng ràng buộc → truy vấn SQL → bảo đảm toàn vẹn khi cập nhật**. Các ví dụ dưới đây sử dụng đúng phạm vi **9 bảng** tại Mục 6 và quy trình **thu COD, nộp COD và đối soát theo shipper/ngày** đã chốt.
>
> **Lưu ý:** Các tên cột, câu lệnh và sơ đồ trong chương này là **định hướng thiết kế**, chưa phải schema Microsoft SQL Server hoàn chỉnh; nhóm cần đối chiếu, hiệu chỉnh khi chốt ERD và tệp SQL triển khai.

### 8.1. Phân tích yêu cầu dữ liệu: Thực thể, thuộc tính và nghiệp vụ

**Kiến thức:** Xác định *entity* (thực thể), *attribute* (thuộc tính), khóa định danh và các quy tắc dữ liệu từ yêu cầu thực tế.

**Áp dụng trong đồ án:**

| Thực thể dự kiến | Dữ liệu tiêu biểu | Chức năng cần dữ liệu này |
|---|---|---|
| `admins` | Tài khoản, mật khẩu băm, trạng thái hoạt động | Đăng nhập, ghi nhận thao tác |
| `customers` | Mã khách hàng, tên, điện thoại, địa chỉ | Tạo và tra cứu người gửi |
| `shippers` | Mã shipper, trạng thái làm việc, giới hạn số đơn, xe đang sử dụng | Quản lý và điều phối |
| `vehicles` | Biển số, loại xe, tải trọng, trạng thái | Kiểm tra xe có thể giao hàng |
| `service_types` | Standard/Express/Same-day, mã dịch vụ ổn định, phí cơ bản, phí/kg, phụ phí/ngưỡng và cân nặng tối đa | Tính phí tự động |
| `shipments` | Mã vận đơn, người gửi/nhận, trọng lượng, phí, COD, trạng thái | Nghiệp vụ trung tâm |
| `assignments` | Đơn, shipper, xe, thời điểm phân công/kết thúc | Lưu lịch sử điều phối |
| `tracking_logs` | Trạng thái cũ/mới, thời điểm, ghi chú, Admin thao tác | Theo dõi hành trình |
| `payments` | Đơn, assignment giao thành công (với COD), loại khoản thu/nộp, số tiền, phương thức, thời điểm, mã tham chiếu | Thu phí, thu COD, nộp COD và đối soát |

**Ví dụ:** Thông tin của một *khách hàng gửi* được lưu ở `customers`, nhưng **tên/số điện thoại người nhận và địa chỉ giao cụ thể** cần lưu trong `shipments` vì mỗi lần gửi có thể đến một người nhận hoặc địa chỉ khác nhau. Trong bản MVP, tên/SĐT người gửi được JOIN từ hồ sơ khách hàng hiện tại; riêng địa chỉ lấy hàng đã được lưu tại vận đơn để giữ lịch sử.

### 8.2. ERD — Sơ đồ thực thể–liên kết (Entity–Relationship Diagram)

**Kiến thức:** Vẽ ERD theo ký pháp **Peter Chen**, thể hiện thực thể, thuộc tính, khóa và mối liên kết. Chỉ chuyển sang bảng Microsoft SQL Server sau khi logic mô hình khái niệm đã hợp lý.

**Áp dụng:** Làm rõ các mối liên kết như `CUSTOMER` gửi `SHIPMENT`, `SHIPMENT` có nhiều lần `ASSIGNMENT`, `SHIPMENT` có nhiều `TRACKING_LOG` và giao dịch `PAYMENT`.

**Sơ đồ quan hệ khái quát để định hướng (không thay cho bản Chen cuối cùng):**

```mermaid
erDiagram
    CUSTOMERS ||--o{ SHIPMENTS : sends
    SERVICE_TYPES ||--o{ SHIPMENTS : used_by
    SHIPMENTS ||--o{ ASSIGNMENTS : has
    SHIPPERS ||--o{ ASSIGNMENTS : receives
    VEHICLES ||--o{ ASSIGNMENTS : used_for
    SHIPMENTS ||--|{ TRACKING_LOGS : records
    SHIPMENTS ||--o{ PAYMENTS : has
    ASSIGNMENTS |o--o{ PAYMENTS : delivery_cod_reference
    SHIPPERS o|--o| VEHICLES : currently_uses
    ADMINS ||--o{ TRACKING_LOGS : updates
    ADMINS ||--o{ PAYMENTS : confirms
```

Khi vẽ ERD Chen, không tự động xem mọi bảng là một thực thể độc lập giống hệt nhau: cần phân tích `ASSIGNMENT` như một **lần phân công có thuộc tính và lịch sử riêng**, rồi lựa chọn cách thể hiện quan hệ phù hợp.

### 8.3. Cardinality và Participation — Bản số và ràng buộc tham gia

**Kiến thức:** Xác định quan hệ 1:1, 1:N, M:N; *cardinality/min–max* (bản số tối thiểu–tối đa); *total participation* (tham gia toàn phần) và *partial participation* (tham gia bộ phận).

| Quan hệ nghiệp vụ | Ràng buộc dự kiến | Giải thích |
|---|---|---|
| CUSTOMER — SHIPMENT | CUSTOMER `0..N`, SHIPMENT `1..1` | Khách hàng có thể chưa gửi đơn; mỗi đơn bắt buộc có đúng một người gửi |
| SERVICE_TYPE — SHIPMENT | SERVICE_TYPE `0..N`, SHIPMENT `1..1` | Một dịch vụ được dùng ở nhiều đơn; mỗi đơn chọn đúng một dịch vụ |
| SHIPMENT — ASSIGNMENT | SHIPMENT `0..N`, ASSIGNMENT `1..1` | Đơn có thể chưa gán hoặc từng phân công lại; mỗi lần phân công thuộc một đơn |
| SHIPPER — ASSIGNMENT | SHIPPER `0..N`, ASSIGNMENT `1..1` | Một shipper có thể nhận nhiều lần phân công |
| VEHICLE — ASSIGNMENT | VEHICLE `0..N`, ASSIGNMENT `1..1` | Một xe có thể được dùng ở nhiều lần phân công khác thời điểm |
| SHIPMENT — TRACKING_LOG | SHIPMENT `1..N` sau khi tạo thành công, TRACKING_LOG `1..1` | Mỗi đơn có ít nhất sự kiện tạo đơn; mỗi log thuộc một đơn |
| SHIPMENT — PAYMENT | SHIPMENT `0..3`, PAYMENT `1..1` | Trong MVP, mỗi đơn có tối đa ba giao dịch (thu phí, thu COD, nộp COD) |
| ASSIGNMENT — PAYMENT COD | ASSIGNMENT `0..2`, PAYMENT COD `1..1` | Chỉ hai giao dịch COD gắn với assignment giao thành công; `SHIPPING_FEE` không có assignment |
| SHIPPER — VEHICLE hiện tại | SHIPPER `0..1`, VEHICLE `0..1` | Liên kết tùy chọn mỗi phía; lịch sử xe giao lưu ở assignment |
| ADMIN — TRACKING_LOG | ADMIN `0..N`, TRACKING_LOG `1..1` | Mỗi log gắn Admin thực hiện; một Admin có thể tạo nhiều log |
| ADMIN — PAYMENT | ADMIN `0..N`, PAYMENT `1..1` | Mỗi giao dịch do một Admin xác nhận |

**Ràng buộc thời gian quan trọng:** Một vận đơn **được phép có nhiều bản ghi phân công trong lịch sử**, nhưng **tại cùng một thời điểm chỉ có tối đa một phân công đang hiệu lực**. Đây không phải chỉ là quan hệ 1:N thông thường, mà còn là quy tắc nghiệp vụ cần kiểm soát khi cập nhật.

Liên kết **shipper–phương tiện hiện tại** là tùy chọn 0..1 ở cả hai phía theo mô hình một xe/shipper hiện tại (xem Mục 6); lịch sử xe dùng khi giao vẫn lưu ở `assignments`.

### 8.4. Relational Model — Mô hình dữ liệu quan hệ

**Kiến thức:** Chuyển các thực thể và liên kết của ERD thành các quan hệ (bảng), thuộc tính, **Primary Key (PK — khóa chính)** và **Foreign Key (FK — khóa ngoại)**.

**Ví dụ:**

```text
CUSTOMERS(customer_id PK, name, phone, email, address, ...)
SHIPMENTS(shipment_id PK, tracking_code UNIQUE,
          sender_customer_id FK -> CUSTOMERS.customer_id,
          service_type_id FK -> SERVICE_TYPES.service_type_id,
          recipient_name, recipient_phone, weight_kg, status, ...)
ASSIGNMENTS(assignment_id PK,
            shipment_id FK -> SHIPMENTS.shipment_id,
            shipper_id FK -> SHIPPERS.shipper_id,
            vehicle_id FK -> VEHICLES.vehicle_id,
            assigned_at, ended_at, status, ...)
```

Không nên lưu trực tiếp *tên shipper hiện tại* làm dữ liệu liên kết duy nhất trong vận đơn: lịch sử phân công phải xác định được đúng nhân viên và phương tiện qua khóa ngoại.

### 8.5. Normalization — Chuẩn hóa dữ liệu (ưu tiên đến 3NF)

**Kiến thức:** Chuẩn hóa để giảm trùng lặp và tránh các bất thường khi thêm, sửa, xóa.

- **1NF — Dạng chuẩn thứ nhất:** Thuộc tính chứa giá trị nguyên tử phù hợp; không đặt một danh sách nhiều shipper trong một ô dữ liệu vận đơn.
- **2NF — Dạng chuẩn thứ hai:** Thuộc tính không khóa phụ thuộc đầy đủ vào khóa của quan hệ, không phụ thuộc một phần khóa ghép.
- **3NF — Dạng chuẩn thứ ba:** Tránh phụ thuộc bắc cầu của thuộc tính không khóa vào khóa; thông tin liên hệ shipper nằm ở bảng `shippers`, không lặp trên mỗi vận đơn như dữ liệu hồ sơ hiện thời.

**Ví dụ trước/sau chuẩn hóa:**

| Thiết kế không nên dùng | Thiết kế đề xuất |
|---|---|
| Mỗi dòng `shipments` chép lại SĐT và tên shipper | `assignments.shipper_id` tham chiếu `shippers` |
| Mỗi dòng `shipments` chép lại biển số và tải trọng của xe hiện tại | `assignments.vehicle_id` tham chiếu `vehicles` |
| Một cột chứa chuỗi tất cả lần đổi trạng thái | Một dòng `tracking_logs` cho mỗi sự kiện |

**Ngoại lệ có lý do:** `shipments` vẫn cần lưu **địa chỉ lấy/giao, thông tin người nhận và phí đã chốt theo từng lần gửi**. Đây là dữ liệu giao dịch lịch sử, không phải bản sao hồ sơ hiện tại cần xóa bỏ vì chuẩn hóa.

### 8.6. Keys & Constraints — Khóa và ràng buộc toàn vẹn

**Kiến thức:** `PRIMARY KEY`, `FOREIGN KEY`, `UNIQUE`, `NOT NULL`, `CHECK`, `DEFAULT` và chính sách khi sửa/xóa bản ghi được tham chiếu.

| Ràng buộc | Ví dụ áp dụng |
|---|---|
| PK | `shipment_id`, `assignment_id`, `payment_id` xác định duy nhất từng bản ghi |
| FK | `shipments.sender_customer_id` tham chiếu `customers.customer_id` |
| UNIQUE | `shipments.tracking_code`, `admins.username`, `vehicles.plate_number` |
| UNIQUE có điều kiện nghiệp vụ | Một xe không được gán đồng thời cho hai shipper hiện tại; cần thiết kế khóa/constraint phù hợp |
| NOT NULL | Người gửi, người nhận, địa chỉ giao, trọng lượng của vận đơn |
| CHECK | `weight_kg > 0`, `capacity_kg > 0`, `shipping_fee > 0`, `cod_amount >= 0` |
| DEFAULT | Trạng thái vận đơn ban đầu `CHO_PHAN_CONG`, trạng thái hồ sơ ban đầu theo quy tắc nhóm |
| FK khi xóa | Không cho xóa hồ sơ gây mất lịch sử vận đơn; ưu tiên ngừng hoạt động/soft delete |

**Những quy tắc không chỉ giải quyết bằng CHECK đơn giản:**
1. Chỉ một `assignment` đang hiệu lực cho mỗi `shipment`.
2. Mỗi vận đơn có tối đa **một giao dịch toàn phần của từng loại** `SHIPPING_FEE`, `COD_COLLECTED`, `COD_REMITTED` (có thể ràng buộc duy nhất theo cặp `(shipment_id, transaction_type)` với mô hình một lần/toàn phần).
3. `COD_REMITTED` chỉ hợp lệ nếu đã có `COD_COLLECTED` trên **cùng vận đơn và shipper**, số tiền bằng khoản đã thu; không được nộp COD trùng.
4. `payments.assignment_id` **NULL với phí vận chuyển**, **NOT NULL với thu/nộp COD**; shipper được suy ra qua `assignments.shipper_id`. Cần thêm composite FK và kiểm tra cùng shipment, xem Mục 6.3.

Cần kết hợp khóa/ràng buộc với kiểm tra tại Service, transaction và, khi cần, khóa dữ liệu để ngăn thao tác trùng, thay vì chỉ ẩn nút ở Swing.

### 8.7. SQL DDL — Định nghĩa cấu trúc cơ sở dữ liệu

**Kiến thức:** `CREATE DATABASE`, `CREATE TABLE`, `ALTER TABLE`, `DROP TABLE` (khi cần), định nghĩa kiểu dữ liệu và khóa.

**Ví dụ DDL minh họa bảng dịch vụ** (schema cuối cùng có thể bổ sung cột và ràng buộc):

```sql
-- T-SQL cho Microsoft SQL Server
CREATE TABLE dbo.service_types (
    service_type_id INT IDENTITY(1,1) NOT NULL
        CONSTRAINT PK_service_types PRIMARY KEY,
    service_code VARCHAR(20) NOT NULL
        CONSTRAINT UQ_service_types_code UNIQUE,
    name NVARCHAR(50) NOT NULL
        CONSTRAINT UQ_service_types_name UNIQUE,
    base_fee DECIMAL(12, 0) NOT NULL,
    extra_kg_fee DECIMAL(12, 0) NOT NULL,
    surcharge_amount DECIMAL(12, 0) NOT NULL
        CONSTRAINT DF_service_types_surcharge DEFAULT (0),
    surcharge_threshold_kg DECIMAL(8, 2) NULL,
    max_weight_kg DECIMAL(8, 2) NOT NULL,
    is_active BIT NOT NULL
        CONSTRAINT DF_service_types_active DEFAULT (1),
    CONSTRAINT CK_service_types_money CHECK (
        base_fee > 0 AND extra_kg_fee >= 0 AND surcharge_amount >= 0
    ),
    CONSTRAINT CK_service_types_threshold CHECK (
        surcharge_threshold_kg IS NULL OR surcharge_threshold_kg > 0
    ),
    CONSTRAINT CK_service_types_weight CHECK (max_weight_kg > 0)
);
```

Dùng `IDENTITY(1,1)` thay cho `AUTO_INCREMENT`, `BIT` thay kiểu boolean, `NVARCHAR` cho dữ liệu tiếng Việt, `DATETIME2` cho thời điểm và `DECIMAL` cho tiền. SQL Server không dùng `ENGINE=InnoDB`. Những cột ngày/giờ trong các bảng khác sẽ được xác định trong script đầy đủ. Trong SSMS có thể dùng `GO` để chia batch, nhưng **`GO` không phải câu lệnh T-SQL gửi trực tiếp qua JDBC**. Khi trình bày báo cáo, nhóm cần nộp script tạo **đúng 9 bảng**, không chỉ ví dụ rời rạc.

### 8.8. SQL DML / CRUD — Thêm, đọc, sửa, xóa dữ liệu

**Kiến thức:** `INSERT`, `SELECT`, `UPDATE`, `DELETE` kết hợp `WHERE`, `ORDER BY`, lọc theo từ khóa và thời gian.

| Lệnh SQL | Màn hình sử dụng | Ví dụ |
|---|---|---|
| `INSERT` | Khách hàng, Shipper, Vận đơn | Tạo hồ sơ, thêm vận đơn mới |
| `SELECT` | Tất cả danh sách `JTable` | Tải khách hàng, xe, vận đơn |
| `UPDATE` | Sửa hồ sơ, Tracking, Điều phối | Đổi trạng thái, cập nhật hồ sơ |
| `DELETE` | Chỉ một số hồ sơ chưa phát sinh nghiệp vụ | Xóa dữ liệu chưa có lịch sử cần giữ |
| `WHERE`, `ORDER BY` | Tìm kiếm, bộ lọc | Tra theo mã đơn, SĐT, ngày tạo |

**Ví dụ:** Nút **Tìm kiếm vận đơn** trên Swing đọc mã từ `JTextField` rồi gọi DAO chạy câu truy vấn có tham số. Nút **Hủy đơn** không dùng `DELETE FROM shipments`; chương trình `UPDATE` trạng thái sang `DA_HUY` và thêm một dòng lịch sử trạng thái.

### 8.9. SQL JOIN — Kết hợp dữ liệu nhiều bảng

**Kiến thức:** `INNER JOIN`, `LEFT JOIN` để lấy thông tin nghiệp vụ có khóa liên kết.

**Ví dụ:** Danh sách vận đơn cùng tên khách hàng gửi và tên dịch vụ:

```sql
SELECT s.tracking_code,
       c.name AS sender_name,
       st.name AS service_name,
       s.shipping_fee,
       s.status
FROM shipments AS s
JOIN customers AS c
  ON c.customer_id = s.sender_customer_id
JOIN service_types AS st
  ON st.service_type_id = s.service_type_id
ORDER BY s.created_at DESC;
```

**Ứng dụng khác:** Điều phối dùng `JOIN` vận đơn–phân công–shipper–xe; lịch sử dùng `JOIN` log–Admin; màn hình chi tiết đơn dùng `LEFT JOIN` nếu đơn chưa có shipper/phân công.

### 8.10. Aggregate Functions, GROUP BY, HAVING — Truy vấn thống kê

**Kiến thức:** `COUNT`, `SUM`, `AVG` (nếu cần), `GROUP BY`, `HAVING`, `ORDER BY` và lọc khoảng ngày.

**Ví dụ 1 — Đếm số vận đơn theo trạng thái:**

```sql
SELECT status, COUNT(*) AS total_shipments
FROM shipments
GROUP BY status
ORDER BY total_shipments DESC;
```

**Ví dụ 2 — Phí vận chuyển *đã thực thu* theo ngày:**

```sql
SELECT CAST(recorded_at AS DATE) AS collected_date,
       SUM(amount) AS total_collected_fee
FROM payments
WHERE transaction_type = 'SHIPPING_FEE'
GROUP BY CAST(recorded_at AS DATE)
ORDER BY collected_date;
```

**Ví dụ 3 — Tổng COD đã xác nhận thu:**

```sql
SELECT COALESCE(SUM(amount), 0) AS collected_cod
FROM payments
WHERE transaction_type = 'COD_COLLECTED';
```

**Ví dụ 4 — Đối soát COD theo shipper và ngày Admin ghi nhận thu COD:**

```sql
SELECT
    a.shipper_id,
    sh.name AS shipper_name,
    CAST(c.recorded_at AS DATE) AS cod_recorded_date,
    SUM(c.amount) AS cod_collected,
    SUM(COALESCE(r.amount, 0)) AS cod_remitted,
    SUM(c.amount - COALESCE(r.amount, 0)) AS cod_pending
FROM payments AS c
JOIN assignments AS a
  ON a.assignment_id = c.assignment_id
JOIN shippers AS sh
  ON sh.shipper_id = a.shipper_id
LEFT JOIN payments AS r
  ON r.shipment_id = c.shipment_id
 AND r.assignment_id = c.assignment_id
 AND r.transaction_type = 'COD_REMITTED'
WHERE c.transaction_type = 'COD_COLLECTED'
GROUP BY a.shipper_id, sh.name, CAST(c.recorded_at AS DATE)
ORDER BY cod_recorded_date, shipper_name;
```

Truy vấn giả định **mỗi vận đơn chỉ có một giao dịch `COD_COLLECTED` và một `COD_REMITTED`**, được bảo vệ bằng UNIQUE theo `(shipment_id, transaction_type)`. Như vậy `LEFT JOIN` không nhân bản khoản tiền. Lọc shipper và ngày **trên alias `c`**, dùng tham số `PreparedStatement` (ví dụ `c.recorded_at >= ? AND c.recorded_at < DATEADD(DAY, 1, ?)` để lấy đủ ngày kết thúc); kết quả `COD đã nộp` là tổng các khoản **đã ghi nhận tới thời điểm chạy truy vấn**, ngay cả khi ngày nộp khác ngày thu. Nếu cần báo cáo số nộp trong riêng từng ngày, đó là một chỉ số khác lọc `r.recorded_at`.

**Ví dụ kiểm soát lịch sử:** VD001 từng gán SP001 rồi bỏ gán **trước khi lấy hàng**, sau đó SP002 giao thành công. `COD_COLLECTED.assignment_id` và `COD_REMITTED.assignment_id` đều trỏ tới assignment của **SP002**; không gán doanh số COD cho SP001.

Các truy vấn này dùng cho Dashboard và Reports. **Không cộng COD vào doanh thu phí vận chuyển.** Khi thống kê theo kỳ, phải phân biệt **ngày tạo đơn, ngày giao thành công, ngày thu tiền và ngày nộp COD**, không trộn mốc thời gian.

### 8.11. Transaction và ACID — Giao dịch và tính toàn vẹn

**Kiến thức:** `BEGIN TRANSACTION`, `COMMIT`, `ROLLBACK` trong T-SQL (với JDBC là `setAutoCommit(false)` rồi `commit()`/`rollback()`); các thuộc tính **ACID**: Atomicity (nguyên tử), Consistency (nhất quán), Isolation (cô lập), Durability (bền vững).

**Ví dụ nghiệp vụ phân công:** Một lần phân công hợp lệ cần đồng thời (1) thêm `assignments`, (2) cập nhật trạng thái `shipments`, (3) thêm `tracking_logs`.

```mermaid
flowchart TD
    A["Bắt đầu transaction"] --> B["Kiểm tra và khóa dữ liệu liên quan"]
    B --> C["Thêm assignments"]
    C --> D["Cập nhật shipments"]
    D --> E["Thêm tracking_logs"]
    E --> F{"Tất cả thành công?"}
    F -->|Có| G["COMMIT"]
    F -->|Không| H["ROLLBACK"]
```

Nếu bước cập nhật trạng thái hoặc lưu lịch sử thất bại thì **không được để tồn tại phân công dở dang**. Trong JDBC, transaction dùng cùng `Connection` với `setAutoCommit(false)`, sau đó `commit()` hoặc `rollback()`. Trong script T-SQL, bắt đầu bằng `BEGIN TRANSACTION` (không dùng `START TRANSACTION` kiểu hệ CSDL khác).

**Lưu ý về tính đồng thời:** Kiểm tra "chưa có phân công đang hiệu lực" **trước** khi ghi chưa đủ nếu hai thao tác cùng chạy. Khi triển khai cần bảo đảm kiểm tra và ghi diễn ra an toàn trong transaction (ví dụ khóa dòng liên quan, ràng buộc dữ liệu và kiểm tra kết quả cập nhật). Dù ứng dụng chỉ có một loại tài khoản Admin, đây vẫn là nguyên tắc Database quan trọng.

### 8.12. Indexing — Chỉ mục và tối ưu truy vấn cơ bản

**Kiến thức:** Tạo index cho khóa truy vấn thường xuyên, hiểu đánh đổi giữa tốc độ đọc với chi phí ghi/cập nhật. Có thể dùng **Actual Execution Plan** trong SQL Server Management Studio (SSMS) hoặc `SET STATISTICS IO ON` để quan sát kế hoạch và chi phí truy vấn.

| Bảng / cột | Lý do |
|---|---|
| `shipments.tracking_code` (`UNIQUE`) | Tra cứu chính xác mã vận đơn |
| `shipments(status, created_at)` | Lọc trạng thái theo ngày |
| `customers.phone` | Tìm khách hàng theo số điện thoại |
| `assignments(shipment_id, status)` | Tìm phân công đang hiệu lực của một vận đơn |
| `tracking_logs(shipment_id, changed_at, tracking_id)` | Hiển thị timeline theo thời gian, dùng `tracking_id` để phân xử thứ tự khi cùng giây |
| `payments(transaction_type, recorded_at)` và `assignments(assignment_id, shipper_id)` | Lọc thu COD theo ngày và JOIN shipper qua assignment |
| `payments(shipment_id, transaction_type)` (`UNIQUE` trong v1.3) | Ngăn ghi nhận trùng phí/thu COD/nộp COD |
| `payments(assignment_id, transaction_type)` | Truy vấn thu/nộp COD từ lần phân công giao thành công |

Các index do `PRIMARY KEY` và `UNIQUE` tạo ra không cần tạo trùng. Với SQL Server, chỉ mục duy nhất có điều kiện (filtered unique index) đặc biệt hữu ích cho `assignments.status = ACTIVE` và `shippers.vehicle_id IS NOT NULL`. Với dữ liệu nhỏ của đồ án, nhóm chỉ cần chứng minh đã chọn index có lý do, không nhất thiết làm đánh giá hiệu năng phức tạp.

### 8.13. JDBC và PreparedStatement — Tích hợp Database với Java

**Kiến thức:** Kết nối Microsoft SQL Server qua JDBC với driver `mssql-jdbc`; dùng `Connection`, `PreparedStatement`, `ResultSet`, xử lý `SQLException` và quản lý tài nguyên.

**Dòng xử lý điển hình:**

```text
Admin bấm Tìm trên CustomerPanel
        ↓
CustomerService kiểm tra từ khóa
        ↓
CustomerDAO tạo PreparedStatement có tham số
        ↓
Microsoft SQL Server trả ResultSet
        ↓
DAO chuyển dữ liệu thành List<Customer>
        ↓
Swing cập nhật JTable
```

`PreparedStatement` tránh nối trực tiếp giá trị người dùng vào chuỗi SQL và giúp giảm rủi ro SQL Injection. Tài nguyên kết nối/truy vấn cần được đóng đúng cách; nên dùng `try-with-resources` cho thao tác độc lập và quản lý `Connection` theo phạm vi transaction cho nghiệp vụ liên bảng.

**Phân chia trách nhiệm:** Swing chỉ thu thập/hiển thị dữ liệu; `Service` xử lý quy tắc; `DAO` thực hiện SQL. Không đặt SQL trực tiếp trong sự kiện `JButton`.

### 8.14. Bảo mật cơ bản và các kỹ thuật mở rộng

**Bảo mật tối thiểu cần có:**

- Mật khẩu Admin lưu dạng **hash có salt** (ví dụ BCrypt), không lưu mật khẩu rõ.
- Thông tin truy cập Microsoft SQL Server không hard-code vào các class UI; tách cấu hình và không đưa bí mật thật lên kho mã nguồn công khai.
- Tài khoản kết nối Microsoft SQL Server chỉ cấp quyền cần thiết cho ứng dụng, tránh dùng tài khoản quản trị DB khi chạy phần mềm.
- Kiểm tra đầu vào ở cả Java và các ràng buộc DB để hạn chế dữ liệu sai.

**Có thể nghiên cứu nhưng không bắt buộc:**

| Chủ đề | Khi nào áp dụng |
|---|---|
| `VIEW` — Khung nhìn | Khi có truy vấn thống kê phức tạp được dùng lại nhiều lần |
| Stored Procedure — Thủ tục lưu trữ | Khi giảng viên yêu cầu hoặc muốn tập trung một số logic vào DB |
| Trigger — Bộ kích hoạt | Khi có yêu cầu ghi log tự động tại DB; tránh ghi log trùng với Service |
| EER — ER mở rộng | Khi cần tổng quát hóa/chuyên biệt hóa thực thể thật sự có ý nghĩa |
| Execution Plan / `SET STATISTICS IO`, tối ưu truy vấn | Khi cần chứng minh hiểu chỉ mục và hiệu năng |

Không cần cố triển khai tất cả những tính năng mở rộng này chỉ để tăng số lượng kỹ thuật.

**Bổ sung từ Claude v1.1:** Kiểm tra với giảng viên từ tuần 1 xem View/Stored Procedure/Trigger có bắt buộc không. Nếu phải có, ưu tiên **View** cho báo cáo truy vấn dùng lại, **Stored Procedure** cho thao tác DB rõ ràng (không tạo một công thức phí thứ hai), **Trigger** cho ràng buộc/log khác nghiệp vụ Java đã xử lý. **Không** đồng thời dùng Trigger và Service để ghi `tracking_logs` cho cùng một lần đổi trạng thái vì có thể sinh log trùng. EER chỉ dùng nếu mô hình cần chuyên biệt hóa thật; kế thừa class Java không bắt buộc kéo theo bảng subtype.

### 8.15. Bảng đối chiếu kiến thức Database với từng phân hệ

| Phân hệ | Kiến thức Database được thể hiện rõ nhất |
|---|---|
| Dashboard | `COUNT`, `SUM`, `GROUP BY`, lọc mốc thời gian |
| Khách hàng | CRUD, PK, `UNIQUE`/kiểm tra trùng, tìm kiếm, soft delete |
| Shipper | CRUD, FK tới phương tiện, truy vấn số đơn đang nhận |
| Phương tiện | FK, ràng buộc một xe/shipper hiện tại, trạng thái xe |
| Vận đơn | Nhiều FK, JOIN, CHECK, lưu phí đã chốt, transaction tạo đơn + log |
| Điều phối | Liên kết nhiều bảng, lịch sử phân công, transaction, kiểm soát đồng thời |
| Tracking | Quan hệ 1:N, lịch sử trạng thái, transaction, sắp xếp theo thời gian |
| Thanh toán/COD + đối soát | Thu phí, thu COD, nộp COD theo đơn, ràng buộc chống ghi trùng, `SUM`, `GROUP BY`, `LEFT JOIN` theo shipper/ngày |
| Báo cáo | JOIN, `GROUP BY`, `HAVING` (khi cần), `COUNT`, `SUM`, lọc kỳ |

### 8.16. Mức độ ưu tiên và minh chứng khi bảo vệ

| Mức | Kiến thức | Sản phẩm/minh chứng nên chuẩn bị |
|---|---|---|
| **Bắt buộc** | Phân tích thực thể, ERD, bản số, mô hình quan hệ, PK/FK, DDL/DML, CRUD, JOIN, JDBC | ERD Chen, sơ đồ quan hệ 9 bảng, tệp SQL và demo các màn hình |
| **Rất nên có** | Chuẩn hóa đến 3NF, CHECK/UNIQUE, GROUP BY/SUM/COUNT, transaction/ACID, index cơ bản | Bảng giải thích chuẩn hóa, báo cáo SQL, demo rollback/phân công lỗi |
| **Mở rộng** | VIEW, Stored Procedure, Trigger, tối ưu bằng Execution Plan, EER nâng cao | Chỉ bổ sung nếu nhóm còn thời gian hoặc giảng viên yêu cầu |

**Test case Database nên trình diễn:**

1. Tạo vận đơn: `shipments` và `tracking_logs` cùng được lưu; nếu lỗi giữa chừng thì rollback.
2. Phân công: không tạo hai phân công đang hiệu lực cho cùng một đơn; không cho gán xe bảo trì/quá tải.
3. Đổi trạng thái: chặn chuyển sai; mỗi lần chuyển hợp lệ có lịch sử.
4. Thu phí/COD: chỉ ghi nhận đúng điều kiện, không thu/nộp trùng; mỗi nộp COD có thu trước đó cùng đơn và shipper; COD không tính là doanh thu phí. Kiểm thử đơn `DA_GIAO` nhưng **chưa xác nhận thu COD** hiển thị riêng.
5. Ràng buộc: nhập trọng lượng âm hoặc tham chiếu khách hàng không tồn tại thì hệ thống/DB từ chối.
6. Thống kê: đối soát theo shipper/ngày Admin ghi nhận thu COD phải đúng `đã thu - đã nộp = còn phải nộp`; Dashboard và Báo cáo phải khớp Microsoft SQL Server.

**Kết luận cho môn Database:** Trọng tâm nên là **ERD → mô hình quan hệ 9 bảng → chuẩn hóa 3NF → khóa/ràng buộc → SQL JOIN và thống kê → transaction/ACID → JDBC**. Đây là nền tảng học thuật trực tiếp phục vụ đồ án; các tính năng Database nâng cao là tùy chọn.

---

## 9. Phân chia công việc nhóm 4 người (đề xuất)

| Thành viên | Phụ trách chính | Phối hợp |
|---|---|---|
| **Thành viên 1** | `LoginFrame`, `MainFrame`, `DashboardPanel`, `CustomerPanel` | `BaseManagementPanel` dùng chung, cấu trúc Swing, hỗ trợ báo cáo |
| **Thành viên 2** | `ShipperPanel`, `VehiclePanel`, `DispatchPanel` | Kế thừa `Employee/Vehicle`, các điều kiện phân công và sức chứa |
| **Thành viên 3** | `ShipmentPanel`, `ShipmentFormDialog`, `ShipmentDetailDialog`, Strategy tính phí | Phối hợp Factory chọn dịch vụ, dữ liệu bảng giá |
| **Thành viên 4** | `TrackingPanel`, `PaymentPanel`, `ReportPanel`, ghi nhận COD nộp và đối soát | Phối hợp `PaymentMethod`, bảng `payments`, lịch sử, thống kê |

**Nguyên tắc làm nhóm:**

1. Cả nhóm chốt ERD, tên bảng, class Model và quy tắc nghiệp vụ **trước** khi tách code.
2. Thống nhất tên các trạng thái và giao diện phương thức giữa module.
3. Mỗi người có phần Java Swing + xử lý OOP + truy vấn Database.
4. Chỉ định chủ sở hữu `ShipmentService`, `DispatchService`, `TrackingService`, `PaymentService` và DAO dùng chung; không tạo API trùng chức năng.
5. Tích hợp từng chức năng; phần báo cáo/Dashboard do thành viên 1 phối hợp thành viên 4 để cân bằng tải.
6. Review chéo thay đổi ảnh hưởng nhiều module.
7. Mỗi thành viên phải giải thích được các class, bảng và truy vấn mà phần mình sử dụng.

---

## 10. Dữ liệu minh họa dùng để demo

| Trường | Giá trị |
|---|---|
| Khách hàng gửi | Nguyễn Văn An — KH001 |
| Người nhận | Trần Minh Bình |
| Vận đơn | VD001 |
| Địa chỉ giao | 123 Nguyễn Trãi, TP.HCM |
| Kiện hàng | Quần áo, 2 kg |
| Dịch vụ | Express |
| Phí vận chuyển | 45.000 VNĐ (theo bảng giá giả lập) |
| COD | 250.000 VNĐ |
| COD đã nộp | Ban đầu 0 VNĐ; sau xác nhận nộp là 250.000 VNĐ |
| Phương thức | Tiền mặt / Chuyển khoản / Ví điện tử (ghi nhận thủ công) |
| Shipper | Lê Văn Cường — SP001 |
| Xe | XE001 — 59A-12345 |

### Demo A — Giao hàng thành công

Tạo khách hàng → tạo vận đơn → tính phí bằng Strategy → phân công → đã lấy hàng → ghi nhận thu phí (chọn phương thức) → đang giao → đã giao → ghi nhận shipper thu COD → xác nhận COD nộp về chi nhánh → xem đối soát và báo cáo.

**Kỳ vọng:** Trạng thái, lịch sử, phân công, phí đã thu, COD đã thu/đã nộp và số dư COD còn phải nộp nhất quán.

### Demo B — Giao thất bại / giao lại

Đơn chuyển từ Đang giao → Giao thất bại (có lý do) → Đang giao lần tiếp → Đã giao, hoặc Chờ hoàn hàng → Đã hoàn hàng.

**Kỳ vọng:** Lịch sử đầy đủ, không nhảy trạng thái sai, số lần thất bại được kiểm soát.

### Demo C — Kiểm tra nghiệp vụ

Thử phân công xe bảo trì, giao quá tải, giao đơn đã hủy, tạo vận đơn với trọng lượng âm, thu COD trước khi giao thành công, thu COD hai lần hoặc nộp COD hai lần.

**Kỳ vọng:** Chương trình từ chối và thông báo rõ nguyên nhân; dữ liệu không bị cập nhật một phần.

---

## 11. Kiểm thử và tiêu chí hoàn thành

### 11.1. Kiểm thử chức năng

- [ ] Admin đăng nhập đúng/sai và đăng xuất được.
- [ ] Thêm/sửa/tìm khách hàng, shipper, phương tiện và kiểm tra dữ liệu rỗng/sai.
- [ ] Không cho xóa dữ liệu đã có lịch sử cần bảo toàn.
- [ ] Tạo đơn, tính phí theo loại dịch vụ/trọng lượng và lưu phí đã chốt.
- [ ] Không cho sửa/hủy đơn sai trạng thái.
- [ ] Phân công hợp lệ; từ chối phân công sai (xe bảo trì, quá đơn, quá tải, phân công trùng).
- [ ] Bỏ phân công trước khi lấy hàng và giữ lịch sử.
- [ ] Cập nhật trạng thái đúng quy trình; có Timeline và lý do thất bại.
- [ ] Đóng phân công khi đơn kết thúc.
- [ ] Ghi nhận phí đã thu đúng điều kiện và không thu trùng.
- [ ] Ghi nhận COD **chỉ sau khi giao thành công**, không thu trùng; xác nhận nộp COD theo vận đơn, không nộp trùng.
- [ ] PaymentPanel có ba phương thức tiền mặt/chuyển khoản/ví điện tử (ghi nhận thủ công); có đối soát COD theo shipper/ngày.
- [ ] Dashboard và báo cáo đọc dữ liệu thực từ Microsoft SQL Server, phân biệt phí và COD; số COD đã thu, đã nộp, còn phải nộp khớp.
- [ ] Khi mất kết nối DB hoặc lỗi giữa transaction, dữ liệu không bị lưu dở dang.
- [ ] **Strategy:** Standard 2 kg = 30.000; Express 2 kg = 45.000; Express 4 kg = 75.000; Same-day 2 kg = 85.000; Same-day 6 kg bị từ chối.
- [ ] **Vehicle:** Xe máy từ chối kiện 21 kg (dù capacity lớn), xe tải từ chối Same-day, xe van/xe khác vẫn kiểm tra capacity và tổng tải của các đơn ACTIVE.
- [ ] **Chống gán COD sai:** Đơn phân cho SP001 rồi bỏ gán, phân lại SP002 và giao thành công; hai dòng COD liên kết đúng `assignment_id` của SP002.
- [ ] **COD:** Không thể tạo COD khi thiếu assignment `DELIVERED`, không thể nộp trước thu; chỉ được ghi mỗi loại một lần; khoản nộp bằng đúng COD đã thu.
- [ ] **Đối soát theo ngày:** Thu COD ngày 28 nhưng nộp ngày 29, báo cáo theo kỳ thu ngày 28 vẫn cộng khoản đã nộp đến thời điểm xem; COD không cộng doanh thu phí.
- [ ] **Ràng buộc DB:** Không lưu hai assignment `ACTIVE` cho cùng vận đơn; composite FK từ `payments` không cho tham chiếu assignment thuộc vận đơn khác.
- [ ] **Đồng thời:** Hai thao tác cùng phân công đơn khác nhau cho shipper chỉ còn 1 suất (hoặc xe gần hết tải) không thể làm vượt giới hạn.
- [ ] **COD đơn giản:** `COD_COLLECTED` ghi nhận tiền người nhận trả **cho shipper** (tiền mặt/chuyển khoản/ví); không đưa trường hợp chuyển trực tiếp về chi nhánh vào công nợ shipper.
- [ ] **COD chưa xác nhận:** Đơn `DA_GIAO`, COD > 0 nhưng chưa có `COD_COLLECTED` nằm ở danh sách chưa xác nhận; không hiển thị "đã hoàn tất đối soát".
- [ ] **Phí và giới hạn:** Kiểm thử cân nặng 1 kg, 1,01 kg, 3 kg, 3,01 kg, 5 kg, 5,01 kg; dịch vụ ngừng hoạt động không tạo đơn mới; mọi đơn có phí dương.
- [ ] **Lịch sử và thời gian:** Hủy trước lấy hàng đóng assignment đúng lý do; giao lại cùng assignment; timeline sắp `changed_at` rồi `tracking_id`; lọc ngày đúng biên cuối.
- [ ] **Mã tham chiếu:** Một lần nộp COD cho nhiều đơn có thể sử dụng cùng mã chuyển khoản; UNIQUE chỉ chống trùng theo `(shipment_id, transaction_type)`.
- [ ] **Hành vi giao diện:** Các truy vấn chậm không làm treo Swing; các nút thu/nộp có hộp xác nhận trước khi commit.

### 11.2. Tiêu chí học thuật OOP

- Có Class Diagram với trách nhiệm rõ ràng; phân biệt *kế thừa Java* và *bảng CSDL* (không tự thêm bảng cho `Employee`, `Motorbike`, `Van`, `Truck`).
- Thể hiện có lý do các tính chất đóng gói, kế thừa, trừu tượng và đa hình qua `Employee → Shipper`, `Vehicle → các loại xe`, `BaseManagementPanel → CRUD`, interface `PaymentMethod` và Strategy tính phí.
- Không đặt SQL trực tiếp trong các sự kiện `JButton`.
- Có xử lý exception, thông báo lỗi và validate dữ liệu.
- Dễ xác định đường đi của một thao tác: Swing → Service → DAO → Microsoft SQL Server; có DAO Pattern, Strategy và cân nhắc Factory/State theo phạm vi đã nêu.

### 11.3. Tiêu chí học thuật Database

- Có ERD, mô hình quan hệ, PK/FK, các quan hệ 1:N và quan hệ 0..1 phù hợp.
- Có chuẩn hóa và giải thích lý do lựa chọn cấu trúc bảng.
- Dùng các truy vấn `SELECT`, `INSERT`, `UPDATE`, `DELETE` phù hợp.
- Có `JOIN`, `GROUP BY`, `COUNT`, `SUM` cho báo cáo.
- Có transaction cho các nghiệp vụ cập nhật liên bảng.
- Có ràng buộc và kiểm thử tính toàn vẹn dữ liệu.

---

## 12. Sản phẩm bàn giao dự kiến

1. **Mã nguồn Java Swing**, tổ chức package rõ ràng.
2. **Tệp SQL** tạo schema, khóa, ràng buộc và dữ liệu mẫu.
3. **ERD** và mô hình quan hệ.
4. **UML Class Diagram** (có thể kèm Use Case và sơ đồ luồng nghiệp vụ).
5. **Báo cáo đồ án**: giới thiệu, phân tích yêu cầu, thiết kế, triển khai, kiểm thử, kết quả.
6. **Hướng dẫn chạy chương trình** và cấu hình Microsoft SQL Server/JDBC.
7. **Slide/demo bảo vệ** với ít nhất ba kịch bản minh họa ở Mục 10.

---

## 13. Thứ tự công việc tiếp theo và kế hoạch nhóm (tham khảo Claude)

### 13.1. Các bước thiết kế bắt buộc trước khi viết code

1. **Rà soát nghiệp vụ**: thống nhất quy tắc trạng thái, phân công, bảng giá, cách thu/nộp COD và mốc ngày khi đối soát.
2. **ERD (Peter Chen)**: chốt thực thể, thuộc tính, quan hệ, cardinality (bản số), participation (ràng buộc tham gia).
3. **Mô hình quan hệ**: từ ERD chốt **9 bảng**, PK/FK, kiểu dữ liệu, ràng buộc toàn vẹn, 3NF và các chỉ mục cần thiết.
4. **UML Class Diagram**: nêu rõ kế thừa `Employee`, `Vehicle`, `BaseManagementPanel`, interface `PaymentMethod`, Strategy, DAO và các Service.
5. **Giao diện Java Swing**: thống nhất `LoginFrame`, `MainFrame`, `CardLayout`, bảng/form và hợp đồng dữ liệu giữa Panel với Service.
6. **Phân công theo module và tích hợp liên tục**: mỗi người hiểu được luồng Swing → Service → DAO → Microsoft SQL Server.
7. **Kiểm thử/báo cáo**: dữ liệu mẫu, transaction, luồng giao hàng, đối soát COD, minh chứng OOP/Database.

### 13.2. Lộ trình tham khảo 7 tuần

| Tuần | Trọng tâm | Kết quả cần đạt |
|---|---|---|
| 1 | Chốt phạm vi, ERD sơ bộ, UML Class Diagram, quy tắc COD và phương thức thanh toán | Bản thiết kế ban đầu đủ để cả nhóm phối hợp |
| 2 | SQL 9 bảng, khóa/ràng buộc, dữ liệu mẫu, Model, DAO/JDBC | Chạy được Microsoft SQL Server và CRUD nền tảng |
| 3 | `LoginFrame`, `MainFrame`, `BaseManagementPanel`, CRUD khách hàng/shipper/xe | Giao diện chung và ba phân hệ quản lý chạy được |
| 4 | Vận đơn, tính phí Strategy/Factory, giao diện tạo/sửa/xem đơn | Tạo đơn có phí đúng và lưu vào Microsoft SQL Server |
| 5 | Điều phối, Tracking, `PaymentMethod`, ghi nhận phí/thu COD | Demo được luồng giao hàng từ đầu đến lúc thu COD |
| 6 | Ghi nhận COD nộp, đối soát theo shipper/ngày, Dashboard/Báo cáo, kiểm thử transaction | Đủ nghiệp vụ và báo cáo chính |
| 7 | Tích hợp, sửa lỗi, test case, kiểm tra 3NF/SQL, hoàn thiện README, báo cáo/slide | Bản demo ổn định và tài liệu bàn giao |

**Mốc ưu tiên:** Cuối tuần 5 phải chạy được luồng đơn hàng từ tạo → phân công → cập nhật trạng thái → ghi nhận COD. Phần nộp/đối soát hoàn thiện ở tuần 6. Lịch thực tế có thể điều chỉnh theo hạn nộp và trình độ nhóm; không coi 7 tuần là thời lượng bắt buộc.

### 13.3. Quy ước làm việc và tích hợp

- Sử dụng **Git/GitHub**, mỗi tính năng một nhánh, tích hợp bằng Pull Request thay vì sửa trực tiếp mã của nhau.
- Tên class `PascalCase`, biến/phương thức `camelCase`, bảng/cột SQL `snake_case`.
- Chốt mã trạng thái và tên các `enum`/phương thức Service/DAO trước khi chia code.
- Không thêm logic tính phí trùng giữa Java và Stored Function; không ghi `TrackingLog` trùng ở Service và Trigger.
- Tập hợp các tệp SQL theo mục đích: schema, sample data; view/procedure/trigger chỉ khi có lý do hoặc yêu cầu giảng viên.
- Khi demo, mỗi thành viên cần giải thích được **mối liên kết giữa OOP và Database** trong phần mình phụ trách.

### 13.4. Ma trận rủi ro và hành động phòng tránh (tiếp thu Claude v1.1)

| Rủi ro | Dấu hiệu | Hướng phòng tránh / kiểm tra |
|---|---|---|
| Code bị xung đột khi ghép nhóm | Tên Model/DAO không thống nhất | Chốt API và schema từ tuần 1–2; Pull Request có người review; module Customer CRUD làm khuôn mẫu |
| Thay đổi DB giữa chừng làm vỡ code | Thành viên thay tên cột không thông báo | Chỉ cập nhật `01_schema.sql` qua PR, cập nhật Model/DAO/test và README cùng lượt |
| Chiến lược tính phí bị lặp với SQL | Java/Stored Function cho kết quả khác | **Một nguồn nghiệp vụ tính phí trong Java**, các giá/ngưỡng đọc từ `service_types`; test các giá trị biên |
| Đối soát COD quy sai shipper | Đơn có lịch sử bỏ phân công/giao lại | `payments.assignment_id` gắn assignment `DELIVERED`; thử trường hợp chuyển SP001 → SP002 |
| Thu/nộp COD bị trùng | Bấm nhiều lần, mở nhiều cửa sổ | UNIQUE, transaction, khóa dữ liệu/kiểm tra lại trong Service; test cố ý thao tác lặp |
| Log trạng thái bị nhân đôi | Service và Trigger cùng ghi | Chỉ **một nơi** tạo log; demo cập nhật trạng thái rồi đối chiếu số dòng |
| Xe bị dùng quá tải/gán trùng | Hai lần phân công gần nhau | UNIQUE assignment ACTIVE; khóa/transaction tại Dispatch; kiểm tra tải tổng |
| Báo cáo COD sai kỳ | Ngày nộp khác ngày thu | Lọc theo **ngày thu**, nộp lũy kế đến thời điểm xem; ghi rõ chú thích trên giao diện |
| Thành viên không hiểu phần của mình | Không trình bày được Class/SQL | Mỗi người demo module và giải thích trách nhiệm OOP/DB; review chéo hằng tuần |
| Vỡ tiến độ cuối kỳ | Nhiều tính năng chưa tích hợp đến tuần 5 | Mỗi tuần có sản phẩm chạy được; ưu tiên luồng chính, sau đó đối soát, báo cáo và polish |

### 13.5. Quy ước repo và quản lý công việc

```text
courier-management/
  sql/
    01_schema.sql
    02_sample_data.sql
    03_optional_views_procedures_triggers.sql  # chỉ khi đề cương yêu cầu
  src/com/courier/
    model/ dao/ service/ strategy/ factory/ ui/ util/ config/
  docs/
    erd/ uml/ test-cases/ report/
  config.example.properties
  README.md
```

- Git: nhánh `feature/<ten-module>`, tích hợp vào `main` qua Pull Request và một người xem trước khi merge.
- Quy ước đặt tên: class `PascalCase`, phương thức/biến `camelCase`, bảng/cột SQL `snake_case`, mã enum trạng thái viết `UPPER_SNAKE_CASE`.
- Không commit mật khẩu Microsoft SQL Server thật; cấu hình mỗi thành viên lấy từ `config.example.properties`.
- Cả nhóm dùng chung `02_sample_data.sql` để kiểm thử các kịch bản Demo A/B/C.
- Bảng công việc `To do → Doing → Done`, họp ngắn 2 lần/tuần; ưu tiên tích hợp end-to-end sớm.

---

## 14. Những điều đã chốt và những điều còn có thể tinh chỉnh

### Đã chốt

- Đề tài **Courier Management System**.
- **Java Swing + Microsoft SQL Server + JDBC**, nhóm **4 người**.
- **Một loại tài khoản Admin** điều hành toàn bộ hệ thống.
- **9 mục chức năng chính**: Dashboard, Khách hàng, Shipper, Phương tiện, Vận đơn, Điều phối, Theo dõi, Thanh toán/COD, Báo cáo.
- **9 bảng dữ liệu dự kiến**: `admins`, `customers`, `shippers`, `vehicles`, `service_types`, `shipments`, `assignments`, `tracking_logs`, `payments`.
- **Giữ lịch sử phân công và Tracking**; không chuyển sang phương án rút gọn 7 bảng.
- **Thanh toán/COD theo Claude:** Tiền mặt, chuyển khoản, ví điện tử (chỉ ghi nhận); ghi nhận thu phí, COD đã thu, COD shipper đã nộp; đối soát theo shipper/ngày bằng bảng `payments`.
- **OOP theo Claude, có quy tắc mô phỏng v1.3:** Kế thừa `Employee → Shipper`, `Vehicle → Motorbike/Truck/Van`, `BaseManagementPanel → các Panel CRUD`; `PaymentMethod` interface; **Strategy tính phí thật sự khác nhau**; DAO và Factory; State tùy chọn.
- **Đối soát COD đúng lần giao:** `payments.assignment_id` trỏ tới assignment `DELIVERED`; shipper được JOIN qua `assignments.shipper_id`, không nhân đôi cột shipper trong payments.
- **Dữ liệu giá duy nhất:** `service_types` là nguồn các con số cấu hình; `shipping_fee` của mỗi vận đơn là giá đã chốt.
- **Quản lý nhóm:** Làm module Customer CRUD làm mẫu, Git PR, thống nhất script `01_schema.sql` và dữ liệu demo từ đầu.

### Đề xuất cần xác nhận khi thiết kế ERD/triển khai

- **Con số mô phỏng v1.3** của phụ phí/ngưỡng cân nặng có được cả nhóm duyệt không; hiện **không thêm phụ phí khoảng cách/khu vực**.
- Giới hạn 3 lần giao thất bại có phù hợp đề bài giảng viên không.
- Mức kiểm tra tải trọng/số đơn tối đa cho từng shipper; có duyệt chính sách xe tải không nhận Same-day trong bài mô phỏng không.
- Điều kiện thu phí và ngày COD đã được làm rõ ở Mục 5.9; nhóm chỉ cần xác nhận các quy tắc mô phỏng này khi chốt đặc tả.
- Thiết kế SQL cuối cùng (bao gồm composite FK COD và UNIQUE assignment ACTIVE), phiên bản Microsoft SQL Server và tên các class/phương thức.
- Thời gian thực hiện và phân công thực tế cho từng thành viên; yêu cầu bắt buộc về View/Procedure/Trigger từ giảng viên.

> **Tóm tắt:** Đồ án là hệ thống quản lý chuyển phát nhanh **một Admin** bằng **Java Swing + SQL Server/JDBC**, với **9 phân hệ và 9 bảng dữ liệu dự kiến**. Quy trình: **khách hàng → vận đơn → điều phối → tracking → thu phí/thu COD/nộp COD → đối soát theo shipper/ngày → báo cáo**. Thiết kế OOP áp dụng kế thừa, interface, Strategy, DAO và Factory có chọn lọc. **Không** xây dựng ứng dụng đa vai trò, thanh toán trực tuyến thật hoặc kế toán hoàn trả người gửi.

---

## PHỤ LỤC A. Ma trận quyết định thiết kế và tiêu chí bàn giao v1.3

| Quyết định | Trạng thái | Minh chứng để khóa thiết kế |
|---|---|---|
| Java Swing + SQL Server/JDBC, 1 Admin, 4 thành viên | **Người dùng đã chốt** | UI/kiến trúc Mục 3 |
| 9 phân hệ, 9 bảng dự kiến | **Người dùng đã chốt phạm vi** | Mục 5 và 6; số bảng có thể rà lại khi chuẩn hóa, không tự tăng |
| Thu phí, thu COD, nộp COD và đối soát theo shipper/ngày | **Người dùng đã chốt nghiệp vụ** | Mục 5.9, 6.3, 8.10; test nộp khác ngày thu |
| `payments.assignment_id` thay cho `payments.shipper_id` | **Đề xuất kỹ thuật v1.3** | Composite FK, query JOIN, test đổi shipper |
| Ba Strategy có công thức khác biệt (cấu hình ở DB) | **Đề xuất kỹ thuật v1.3** | 5 case tính phí và Class Diagram |
| `Motorbike` giới hạn 20kg; `Truck` không nhận Same-day | **Quy tắc mô phỏng v1.3, cần nhóm duyệt** | Test phân công và method override |
| `BaseManagementPanel`, `Employee/Shipper`, `Vehicle/subclasses`, `PaymentMethod` | **Người dùng đã chọn hướng OOP** | UML Class Diagram và demo đa hình |
| Strategy + DAO + Factory, State không bắt buộc | **Phạm vi v1.3** | Demo tạo đơn và thanh toán, giải thích pattern |
| VIEW/Procedure/Trigger | **Phụ thuộc giảng viên** | Chỉ thêm nếu đề cương bắt buộc hoặc có use case hợp lý |

**Definition of Done (tiêu chí hoàn thành để bắt đầu lập trình):**

1. Cả nhóm duyệt các hàng **cần nhóm duyệt** và lưu quyết định vào README/docs; chưa duyệt thì không hard-code vào phần triển khai.
2. ERD Peter Chen chỉ rõ các liên kết khách hàng–vận đơn, dịch vụ–vận đơn, vận đơn–assignment, assignment–shipper/xe, vận đơn–tracking, giao dịch–vận đơn và COD–assignment.
3. Có mô hình quan hệ đúng 9 bảng dự kiến, PK/FK, kiểm chứng 3NF; DDL chạy được trên phiên bản Microsoft SQL Server nhóm cài.
4. UML minh chứng kế thừa/đa hình/abstraction và **mỗi class chịu một trách nhiệm rõ ràng**.
5. Có tối thiểu 3 kịch bản tích hợp: giao thành công + thu/nộp COD; giao thất bại/giao lại; dữ liệu không hợp lệ/rollback/đối soát sai shipper.
6. Đảm bảo **không trùng nguồn logic**: chiến lược Java tính phí, `TrackingService` ghi lịch sử, Database dùng khóa/ràng buộc làm lớp bảo vệ.

> **Tài liệu này là đặc tả chức năng và kiến trúc ở mức chuẩn bị thiết kế.** Đây chưa phải ERD Chen hoàn chỉnh, DDL Microsoft SQL Server chạy được hoặc UML Class Diagram cuối cùng. Những sản phẩm này là đầu ra tiếp theo; không nên xem sơ đồ Mermaid định hướng là sơ đồ thiết kế cuối cùng.


---

## PHỤ LỤC B. Checklist chuyển đổi sang SQL Server (03/11/2026)

- [ ] Cài đặt/kiểm tra **SQL Server Database Engine**; dùng SSMS kết nối và chạy thử T-SQL.
- [ ] Thống nhất tên instance, cổng TCP, kiểu xác thực của nhóm và cấu hình JDBC tương ứng.
- [ ] Dùng **Microsoft JDBC Driver for SQL Server** tương thích Java của nhóm.
- [ ] DDL có `IDENTITY`, `NVARCHAR`, `BIT`, `DATETIME2`, `DECIMAL`, PK/FK/CHECK/DEFAULT/UNIQUE.
- [ ] Thay mọi truy vấn `DATE(datetime)` kiểu MySQL bằng `CAST(datetime AS DATE)` hoặc cú pháp T-SQL phù hợp.
- [ ] Kiểm chứng hai **unique filtered indexes**: mỗi đơn chỉ một phân công `ACTIVE`, mỗi xe hiện tại chỉ thuộc một shipper.
- [ ] Kiểm thử FK ghép `(assignment_id, shipment_id)` của thanh toán COD bằng tình huống cố tình gán assignment không cùng shipment.
- [ ] Đảm bảo `GO` chỉ xuất hiện trong script chạy bằng công cụ hỗ trợ phân batch, không gửi qua JDBC.
- [ ] Kiểm tra biểu diễn tiếng Việt với `NVARCHAR`, `N'...'` trong script và `PreparedStatement` trong Java.
- [ ] Xác nhận transaction/rollback chạy chính xác ở thao tác điều phối, tracking và ghi nhận nhiều COD nộp.
- [ ] Chỉ sử dụng `trustServerCertificate=true` cho môi trường lab/DEV với chứng chỉ tự ký; không đưa mật khẩu thật vào mã nguồn/Git.

**Nguồn tra cứu kỹ thuật:** Microsoft Learn, tài liệu *CREATE INDEX (Transact-SQL)* và *Microsoft JDBC Driver for SQL Server / Connecting with encryption*. Các ví dụ trong tài liệu này là mô phỏng phục vụ thiết kế, chưa phải toàn bộ `01_schema.sql` có thể chạy độc lập.


---

## PHỤ LỤC C. Những điều chỉnh chính từ v1.2 lên v1.3 (08/11/2026)

| Nhóm nội dung | Quyết định v1.3 | Mục tham chiếu |
|---|---|---|
| Phạm vi | **Không thêm phân hệ, bảng, vai trò hay quy trình kế toán**; ưu tiên demo đơn giản, có kiểm thử | 0.3; 1.4 |
| COD và phương thức | COD người nhận trả **cho shipper** kể cả chuyển khoản/ví; shipper nộp lại chi nhánh; không xử lý tiền chuyển trực tiếp cho công ty | 5.9 |
| Ngày đối soát | Dùng `COD_COLLECTED.recorded_at` = ngày Admin ghi nhận trên hệ thống; `COD_REMITTED.recorded_at` là ngày nộp, có thể khác | 2.2; 3.3; 5.9; 8.10 |
| Đơn giao xong chưa có COD | Liệt kê riêng ở trạng thái **Chưa xác nhận thu COD**, không coi số dư bằng 0 là đã đối soát | 5.9; 5.10; 11 |
| Phí vận chuyển | Chỉ cho ghi nhận khi đơn đã được lấy; không hoàn phí/không hỗ trợ miễn phí vận chuyển trong MVP | 5.6; 5.9 |
| Phân công/giao lại | Giao lại với **cùng assignment và shipper/xe**; đổi shipper chỉ trước khi lấy hàng | 5.7; 5.8 |
| Trạng thái nhất quán | Ma trận `ShipmentStatus` ↔ `Assignment.status` và cặp `end_reason` rõ ràng | 5.8; 6.4 |
| Chống ghi sai | Transaction cho nhiều bảng; khóa/kiểm tra lại năng lực shipper và tải xe khi lưu; unique index chặn trùng assignment cùng đơn | 5.7; 6.4; 8.11 |
| Báo cáo | Xác định mốc ngày theo đúng bảng gốc; ngày giao lấy từ tracking; COD tách khỏi doanh thu phí | 5.2; 5.10; 8.10 |
| SQL Server | `BEGIN TRANSACTION` thay `START TRANSACTION`, `base_fee > 0`, bổ sung kiểm soát miền trạng thái và hướng sinh mã đơn | 6.2; 8.7; 8.11 |
| Kiểm thử và nhóm | Bổ sung test biên, test đồng thời, test COD chưa thu; làm rõ người sở hữu Service/DAO | 9; 11 |

**Cố ý không bổ sung trong v1.3:** bảng đối soát thứ 10, mã lô nộp COD bắt buộc, thanh toán một phần, hoàn tiền điện tử, chứng từ điều chỉnh, đổi shipper sau khi lấy hàng, ứng dụng shipper, tài khoản nhiều vai trò, bản đồ/GPS, thời hạn giao thực tế và các Design Pattern không có nhu cầu sử dụng.

> **Trạng thái tài liệu:** Đặc tả nghiệp vụ/kiến trúc đã được rà soát để chốt ERD/UML. Các DDL đầy đủ, UML cuối cùng và mã Java vẫn là bước tiếp theo; các quy tắc mô phỏng (giá, số lần thất bại, tải trọng, loại xe) là baseline phục vụ đồ án, không phải chính sách vận hành ngoài đời.
