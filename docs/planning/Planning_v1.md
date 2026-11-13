 # COURIER MANAGEMENT SYSTEM — KẾ HOẠCH TRIỂN KHAI

> **Phiên bản kế hoạch:** 1.0 — ngày 08/11/2026  
> **Tài liệu nguồn:** `Courier_Management_System_Project_Description_v1.3_SQLServer.md`  
> **Định hướng:** Đơn giản, đúng nghiệp vụ, triển khai được và demo được  
> **Nhóm:** 4 sinh viên — Java Swing + JDBC + Microsoft SQL Server  
> **Thời lượng tham khảo:** 7 tuần (có thể rút ngắn hoặc kéo dài theo hạn nộp thực tế)

## 0. Mục tiêu và quy tắc thực hiện

### 0.1. Đầu ra cuối cùng

- Ứng dụng desktop Java Swing có `LoginFrame`, `MainFrame` và **9 menu**: Dashboard, Khách hàng, Shipper, Phương tiện, Vận đơn, Điều phối, Theo dõi, Thanh toán/COD, Báo cáo.
- Microsoft SQL Server có **đúng 9 bảng**: `admins`, `customers`, `shippers`, `vehicles`, `service_types`, `shipments`, `assignments`, `tracking_logs`, `payments`.
- Có CRUD, tính phí Strategy, phân công và theo dõi trạng thái, ghi nhận phí/COD, nộp COD và đối soát theo shipper/ngày ghi nhận thu COD.
- Chạy được tối thiểu **ba kịch bản demo tích hợp** và các kiểm thử dữ liệu sai; có ERD Peter Chen, mô hình quan hệ, UML Class Diagram, script SQL, tài liệu cài đặt và báo cáo.

### 0.2. Nguyên tắc chống phức tạp hóa

1. **Giữ phạm vi v1.3**: một vai trò Admin, 9 menu, 9 bảng; không thêm GPS, API thanh toán, quản lý tuyến đường, nhiều vai trò hay kế toán hoàn COD cho người gửi.
2. **Làm phần tối thiểu chạy được trước**: đăng nhập → CRUD cơ bản → tạo vận đơn → phân công → tracking → thu/nộp COD → báo cáo.
3. **Chỉ một nơi quyết định mỗi quy tắc**: phí ở Java Strategy, chuyển trạng thái ở Service, SQL ở DAO, dữ liệu nguồn tại SQL Server.
4. **Tích hợp hằng tuần** qua Pull Request; không đợi cả nhóm viết xong mới ghép.
5. **Không thêm cột/bảng mới trừ khi có lỗi nghiệp vụ không thể giải quyết bằng mô hình hiện tại và cả nhóm đồng ý.**
6. Mỗi nhiệm vụ chỉ được đánh dấu **Done** khi code chạy, có dữ liệu kiểm thử và người khác trong nhóm có thể chạy lại.

### 0.3. Phụ thuộc chính

```mermaid
flowchart LR
  A[Chốt quy tắc v1.3] --> B[ERD Chen + Mô hình quan hệ]
  B --> C[DDL 9 bảng + dữ liệu mẫu]
  A --> D[UML + API Service/DAO]
  C --> E[DAO/JDBC + CRUD]
  D --> E
  E --> F[Tạo vận đơn + tính phí]
  F --> G[Điều phối + Tracking]
  G --> H[Thu phí + COD + nộp COD]
  H --> I[Dashboard + Báo cáo]
  I --> J[Kiểm thử tích hợp + Bàn giao]
```

> Có thể làm thiết kế giao diện và các phần độc lập song song. Sơ đồ trên mô tả **điểm cần có để tích hợp**, không buộc cả nhóm phải làm tuần tự hoàn toàn.

## 1. Phân công nhóm bốn người

| Thành viên | Phụ trách chính | Phần phối hợp | Nghiệm thu chủ đạo |
|---|---|---|---|
| **TV1 — Nền tảng & UI** | Maven/repo, `LoginFrame`, `MainFrame`, `BaseManagementPanel`, `CustomerPanel`, `DashboardPanel` | Quản lý PR và tích hợp; hỗ trợ truy vấn/hiển thị báo cáo | Đăng nhập, giao diện 9 menu, CRUD khách hàng, Dashboard đúng dữ liệu |
| **TV2 — Shipper/Vehicle/Dispatch** | `ShipperPanel`, `VehiclePanel`, `DispatchPanel`, `ShipperService`, `VehicleService`, `DispatchService`, `VehicleFactory` | Kiểm tra tải trọng/số đơn; các subclass `Vehicle` | Không phân công trùng, quá tải, sai trạng thái; lưu lịch sử gán |
| **TV3 — Shipment/Pricing** | `ShipmentPanel`, các dialog vận đơn, `ShipmentService`, `ShippingFeeStrategy`, Factory Strategy | Dữ liệu `service_types`, test tính phí, giao diện chi tiết đơn | Tạo/sửa/hủy vận đơn đúng; phí Standard/Express/Same-day đúng |
| **TV4 — Tracking/Payment/COD** | `TrackingPanel`, `PaymentPanel`, `TrackingService`, `PaymentService`, truy vấn COD/`ReportPanel` | Phối hợp TV1 để làm phần giao diện báo cáo | Trạng thái đúng; thu/nộp COD đúng assignment và ngày; báo cáo khớp DB |

**Quy tắc sở hữu phần dùng chung:** TV1 giữ cấu hình build, khung UI và ghép PR; cả nhóm thống nhất `sql/01_schema.sql`, nhưng chỉ một người tích hợp cuối vào nhánh `main`. `ShipmentService` do TV3 sở hữu; `DispatchService` do TV2; `TrackingService` và `PaymentService` do TV4. DAO của module nào ưu tiên người phụ trách module đó viết; không tạo hai DAO cùng chức năng.

**Phân chia Database:** ERD, mô hình quan hệ và tên cột do cả nhóm thống nhất. TV1 hỗ trợ dựng DDL nền và kết nối; TV2 rà bảng `shippers`, `vehicles`, `assignments`; TV3 rà `customers`, `service_types`, `shipments`; TV4 rà `tracking_logs`, `payments`; TV1 rà `admins`. Cả nhóm chạy thử **một bản `01_schema.sql` thống nhất**.

## 2. Lộ trình 7 giai đoạn tham khảo

### Giai đoạn 1 — Chốt thiết kế (Tuần 1)

**Mục tiêu:** Bốn người hiểu giống nhau về dữ liệu, nghiệp vụ và phương thức trước khi code.

| Mã việc | Công việc | Phụ trách | Đầu ra |
|---|---|---|---|
| D01 | Đọc và khóa các quy ước v1.3; ghi rõ quy tắc đã chốt | Cả nhóm | `docs/design/decisions.md` (ngắn) |
| D02 | Hoàn thiện ERD **Peter Chen** từ bản draw.io hiện có nếu đã vẽ | TV2 + TV3, cả nhóm review | `docs/erd/courier-chen.drawio` và ảnh/PDF |
| D03 | Chuyển ERD thành mô hình quan hệ **9 bảng**, nêu PK/FK, min–max, participation, 3NF | TV3 + TV4 | `docs/erd/relational-model.md` |
| D04 | Chốt từ điển dữ liệu: tên cột, kiểu, NULL/NOT NULL, UNIQUE, CHECK, FK | Cả nhóm; TV1 tổng hợp | `docs/design/data-dictionary.md` |
| D05 | Vẽ UML Class Diagram: Model, Service, DAO, Strategy, Factory, các lớp kế thừa | TV2 + TV3 + TV4 | `docs/uml/class-diagram.drawio` |
| D06 | Chốt hợp đồng Service/DAO tối thiểu và luồng 9 Panel | TV1 điều phối | `docs/design/api-contracts.md`; wireframe đơn giản |

**Điều kiện qua giai đoạn:** Không còn hai cách hiểu khác nhau về `ShipmentStatus`, `Assignment.status`, `end_reason`, thời điểm `recorded_at`, người nhận COD, điều kiện phân công và giá trong `service_types`. Các tài liệu được cả nhóm duyệt. **Chưa cần viết code nghiệp vụ.**

**Lưu ý:** Bản ERD draw.io nếu đã vẽ 9 thực thể là tài liệu đầu vào; ưu tiên rà soát và bổ sung thay vì vẽ lại từ đầu.

### Giai đoạn 2 — Khởi tạo dự án & Database (Tuần 2)

**Mục tiêu:** Có một repo chạy được, kết nối SQL Server thành công, và một chức năng đọc/ghi dữ liệu thật.

| Mã việc | Công việc | Phụ trách | Đầu ra |
|---|---|---|---|
| B01 | Chọn chung phiên bản JDK/IDE, Maven; tạo project Java Swing | TV1 | Project có thể `mvn compile`/chạy `Main` |
| B02 | Viết `sql/01_schema.sql`: 9 bảng và thứ tự tạo đúng | TV1 tích hợp, TV2–4 review | DDL chạy sạch trên database mới |
| B03 | Tạo PK/FK, CHECK, UNIQUE, hai filtered unique index; composite FK COD | TV1 + TV2 + TV4 | Thử chèn dữ liệu sai bị từ chối |
| B04 | Tạo `sql/02_sample_data.sql`: Admin hash, dịch vụ, khách hàng, shipper, xe | TV3 + TV1 | Dữ liệu mẫu có tiếng Việt; chạy lại trên DB trống |
| B05 | Viết cấu hình JDBC, `ConnectionFactory`, ví dụ DAO và xử lý exception | TV1 | Java đọc được 1 danh sách khách hàng từ SQL Server |
| B06 | Thống nhất package và enum mã nghiệp vụ | Cả nhóm | Build không lỗi; không có enum trùng |

**Điều kiện qua giai đoạn:** Người thứ hai trong nhóm clone repo, dùng README để tạo SQL Server DB mới và chạy ví dụ Java thành công. Không có tài khoản/mật khẩu DB thật trong Git.

### Giai đoạn 3 — Giao diện nền và CRUD (Tuần 3)

**Mục tiêu:** Ứng dụng có thể đăng nhập và quản lý dữ liệu nền mà vận đơn cần sử dụng.

| Mã việc | Công việc | Phụ trách | Đầu ra |
|---|---|---|---|
| C01 | `LoginFrame`, xác thực Admin bằng hash, đăng xuất | TV1 | Đúng mở MainFrame; sai hiển thị thông báo chung |
| C02 | `MainFrame` + `CardLayout` + 9 menu, placeholder khi module chưa hoàn thành | TV1 | Chuyển được qua 9 màn hình, không crash |
| C03 | `CustomerPanel` + `CustomerService`/DAO, CRUD và tìm kiếm | TV1 | Thêm/sửa/ngừng hoạt động/tìm kiếm |
| C04 | `ShipperPanel` + Service/DAO | TV2 | Kiểm tra trạng thái và giới hạn nhận đơn |
| C05 | `VehiclePanel` + Service/DAO, gán xe hiện tại cho shipper | TV2 | Xe không bị gán đồng thời cho hai shipper |

**Điều kiện qua giai đoạn:** Có thể đăng nhập → tạo khách hàng → tạo shipper → tạo xe → gán xe cho shipper → đóng app/mở lại vẫn còn dữ liệu. UI không chạy SQL trực tiếp trong `JButton`.

### Giai đoạn 4 — Vận đơn và Strategy tính phí (Tuần 4)

**Mục tiêu:** Tạo được vận đơn hợp lệ với mức phí tính đúng và dữ liệu lịch sử tạo đơn.

| Mã việc | Công việc | Phụ trách | Đầu ra |
|---|---|---|---|
| S01 | Model `Shipment`, Service/DAO tạo và tìm vận đơn | TV3 | Danh sách đơn từ SQL Server |
| S02 | Strategy tính phí Standard/Express/Same-day từ `service_types` | TV3 | Có test giá trị biên và fee đúng |
| S03 | Form tạo/sửa/hủy đơn đúng trạng thái; tự hiển thị phí | TV3 | `ShipmentPanel`, dialog chi tiết |
| S04 | Tạo shipment + tracking log khởi tạo **trong một transaction** | TV3, TV4 phối hợp | Không có shipment thiếu log khi lỗi xảy ra |
| S05 | Cho xem tab chi tiết: thông tin, phân công, lịch sử, thanh toán | TV3 tạo khung; TV2/4 kết nối dữ liệu | Chi tiết đơn đọc được dữ liệu hiện có |

**Điều kiện qua giai đoạn:** Tạo đơn Express 2kg ra 45.000đ; trọng lượng dịch vụ không hợp lệ bị từ chối; hủy đơn không xóa vật lý; thay bảng giá sau khi tạo không làm đổi `shipping_fee` cũ.

### Giai đoạn 5 — Điều phối và Tracking (Tuần 5)

**Mục tiêu:** Chạy được luồng giao hàng có lịch sử phân công và chuyển trạng thái hợp lệ.

| Mã việc | Công việc | Phụ trách | Đầu ra |
|---|---|---|---|
| T01 | Phân công đơn cho shipper/xe phù hợp, kiểm tra số đơn và tải | TV2 | `assignments.ACTIVE`, trạng thái `DA_PHAN_CONG` |
| T02 | Bỏ phân công trước lấy hàng, đóng `CLOSED / UNASSIGNED` | TV2 | Giữ lịch sử, đơn trở lại `CHO_PHAN_CONG` |
| T03 | `TrackingService` kiểm tra chuyển trạng thái và log | TV4 | Chặn nhảy trạng thái trái phép |
| T04 | Giao thành công/hoàn hàng đóng assignment theo `end_reason` | TV2 + TV4 | `COMPLETED / DELIVERED` hoặc `RETURNED` |
| T05 | Giao thất bại, giao lại tối đa 3 lần trên **cùng assignment** | TV4 | Test đủ 3 lần bị chặn lần giao lại kế tiếp |
| T06 | Test transaction, filtered index, kiểm tra lại năng lực/tải khi lưu | TV2 + TV4 | Không còn dữ liệu phân công/lịch sử dở dang |

**Điều kiện qua giai đoạn:** Demo được từ tạo đơn → phân công → lấy hàng → đang giao → đã giao; và luồng giao thất bại → giao lại/hoàn hàng. Không đổi shipper sau khi đã lấy hàng trong MVP.

### Giai đoạn 6 — Thanh toán/COD và báo cáo (Tuần 6)

**Mục tiêu:** Hoàn tất end-to-end nghiệp vụ tiền và các chỉ số quan trọng.

| Mã việc | Công việc | Phụ trách | Đầu ra |
|---|---|---|---|
| P01 | Ghi nhận `SHIPPING_FEE` đúng trạng thái, chống trùng | TV4 | Phí đã thu hiển thị và không thu trùng |
| P02 | Ghi nhận `COD_COLLECTED` sau `DA_GIAO`, gắn assignment `DELIVERED` | TV4 | COD quy đúng shipper giao thành công |
| P03 | Ghi nhận `COD_REMITTED` một/nhiều đơn; mỗi đơn nộp toàn phần | TV4 | Commit tất cả hoặc rollback tất cả |
| P04 | `PaymentMethod` tiền mặt/chuyển khoản/ví điện tử, xác nhận trước khi lưu | TV4 | Tham chiếu bắt buộc với chuyển khoản/ví |
| P05 | Đối soát theo shipper/ngày **Admin ghi nhận COD thu** | TV4 | Đã thu – đã nộp = còn phải nộp; không nhầm với doanh thu |
| P06 | Dashboard và ReportPanel: số đơn, phí đã thu, COD, hiệu suất | TV1 (Dashboard, query hiển thị) + TV4 (COD/Report) | KPI báo cáo khớp dữ liệu SQL Server |

**Điều kiện qua giai đoạn:** Demo được trường hợp từng gán SP001, bỏ gán, SP002 giao thành công, COD thuộc SP002; COD thu ngày A, nộp ngày B vẫn lên đúng báo cáo kỳ thu A; đơn đã giao nhưng chưa xác nhận thu COD hiện riêng. Không hỗ trợ người nhận chuyển tiền COD thẳng cho chi nhánh trong MVP.

### Giai đoạn 7 — Kiểm thử, hoàn thiện và bàn giao (Tuần 7)

**Mục tiêu:** Ứng dụng có thể chạy lại ổn định trên máy khác, đủ minh chứng học thuật OOP và Database.

| Mã việc | Công việc | Phụ trách | Đầu ra |
|---|---|---|---|
| Q01 | Chạy lại `01_schema.sql` + `02_sample_data.sql` trên DB trống | TV1 + TV2 | Cài mới từ đầu thành công |
| Q02 | Test nghiệp vụ đúng/sai, phí biên, duplicate payment, sai assignment COD | Cả nhóm | `docs/test-cases/test-results.md` |
| Q03 | Test rollback khi tạo đơn/phân công/nộp nhiều COD; kiểm tra ràng buộc | TV2 + TV4 | Không có dữ liệu lưu nửa chừng |
| Q04 | Sửa lỗi giao diện; tránh treo Swing; thông báo tiếng Việt rõ ràng | TV1, từng người sửa module mình | Demo ổn định |
| Q05 | Hoàn thiện README, ERD, UML, DDL/DML, ảnh demo, báo cáo, slide | Cả nhóm, phân trang phụ trách | Bộ nộp đủ theo yêu cầu giảng viên |
| Q06 | Tập demo A/B/C và review chéo kiến thức | Cả nhóm | Mỗi thành viên trình bày được module + SQL + OOP |

**Điều kiện qua giai đoạn:** Một máy khác có thể clone repo, thiết lập cấu hình local, chạy SQL và mở ứng dụng; tất cả kịch bản demo chính thành công; không còn lỗi P0/P1 ảnh hưởng luồng chính.

## 3. Hợp đồng kết nối tối thiểu giữa các module

**Quy ước:** các chữ ký sau là *gợi ý để thống nhất*, chưa phải API bắt buộc hay yêu cầu tạo thêm DTO phức tạp.

| Service | Nghiệp vụ cần cung cấp | Dữ liệu trả về cần thống nhất |
|---|---|---|
| `AuthenticationService` | `login(username, password)` | Admin hợp lệ / thất bại |
| `CustomerService` | thêm, sửa, ngừng hoạt động, tìm kiếm | `Customer` / `List<Customer>` |
| `ShipperService` | CRUD, gán xe, xem suất nhận còn lại | `Shipper` + số đơn đang nhận |
| `VehicleService` | CRUD, kiểm tra xe hoạt động, hỗ trợ shipment | `Vehicle`/khả dụng |
| `ShipmentService` | tạo, sửa trước phân công, hủy, tìm, xem chi tiết | `Shipment` và mã vận đơn |
| `DispatchService` | phân công, bỏ phân công, xem assignment hiện tại | `Assignment`, hoặc lỗi nghiệp vụ |
| `TrackingService` | chuyển trạng thái, ghi lý do, lấy timeline | `ShipmentStatus`, `List<TrackingLog>` |
| `PaymentService` | thu phí, xác nhận COD thu/nộp, lấy đối soát | `Payment`, tổng theo shipper/ngày |
| `ReportService` | số liệu theo mốc ngày rõ ràng | Thống kê đơn/phí/COD |

**Giao ước kỹ thuật bắt buộc:**

- `Service` kiểm tra nghiệp vụ; `DAO` thực thi SQL; UI gọi Service và chỉ hiển thị kết quả/lỗi.
- Một transaction nhiều bảng dùng **cùng JDBC `Connection`**; Service quyết định `commit/rollback`, DAO không tự commit độc lập trong luồng đó.
- `ShipmentStatus`, `AssignmentStatus`, `TransactionType`, `PaymentMethodCode` dùng mã đã chốt; không viết mỗi Panel một enum riêng.
- `recorded_at` do SQL Server sinh; báo cáo COD nhóm theo ngày ghi nhận `COD_COLLECTED.recorded_at`, tiền đã nộp tính đến thời điểm xem.
- Chỉ một bản ghi `ACTIVE` cho một vận đơn, nhưng một shipper có thể nhận nhiều đơn trong giới hạn; total load kiểm tra lại khi lưu.

## 4. Cấu trúc repo tinh gọn

```text
courier-management/
├── pom.xml
├── README.md
├── .gitignore
├── config.example.properties
├── sql/
│   ├── 01_schema.sql
│   └── 02_sample_data.sql
├── docs/
│   ├── requirements/     # bản đặc tả v1.3
│   ├── planning/         # file plan này
│   ├── design/           # quyết định, data dictionary, API
│   ├── erd/              # draw.io + mô hình quan hệ
│   ├── uml/              # class diagram
│   └── test-cases/       # kịch bản và kết quả test
└── src/main/java/com/courier/
    ├── model/
    ├── dao/
    ├── service/
    ├── strategy/
    ├── factory/
    ├── ui/
    ├── config/
    └── util/
```

Không tạo thư mục hoặc lớp chưa có nhu cầu. Có thể gom `strategy`/`factory` vào module nếu số lớp ít, miễn toàn nhóm thống nhất.

## 5. Quy ước Git/GitHub đơn giản

1. Chỉ dùng **`develop` là nhánh tích hợp ổn định**; mỗi nhiệm vụ dùng nhánh `feature/<ten-viec>` hoặc `fix/<ten-loi>`. Chưa cần `dev`, `staging`, CI/CD hay `PROD`.
2. Chia Pull Request nhỏ, ưu tiên một module hoặc một nhiệm vụ cụ thể. PR cần ghi *làm gì*, *cách chạy/test*, *có thay đổi SQL hay không*.
3. Ít nhất **một thành viên khác review** PR trước khi merge vào `main`.
4. Sau merge, mỗi người `git pull` trước khi làm tiếp; tránh sửa đồng thời `01_schema.sql` hoặc enum dùng chung mà không thông báo.
5. Cấu hình DB thật giữ ở file local thuộc `.gitignore`; commit chỉ `config.example.properties`.
6. Cuối mỗi giai đoạn: merge bản chạy được, chạy lại test nhanh và ghi trạng thái `Done / Blocked` trên GitHub Issues hoặc bảng việc đơn giản.

## 6. Bộ kiểm thử tối thiểu trước khi nộp

| Nhóm | Tình huống bắt buộc | Kết quả mong đợi |
|---|---|---|
| Đăng nhập | Đúng/sai mật khẩu | Đúng vào MainFrame; sai bị từ chối |
| CRUD | Khách hàng/shipper/xe thiếu trường, trạng thái ngừng | Validate và không phá dữ liệu lịch sử |
| Giá | Standard 2kg, Express 2/4kg, Same-day 2/6kg, các ngưỡng 1kg/3kg/5kg | Đúng công thức và từ chối quá cân |
| Vận đơn | Tạo hợp lệ; hủy trước lấy; thử sửa sau lấy | Tạo có log; không sửa/hủy sai trạng thái |
| Dispatch | Xe bảo trì, quá tải, shipper quá suất, phân công trùng | Từ chối, không có assignment dở dang |
| Tracking | Trình tự hợp lệ, nhảy trạng thái sai, giao thất bại 3 lần | Log đầy đủ, sai bị chặn |
| COD | Thu trước giao; thu trùng; nộp trước thu; nộp trùng | Từ chối và không ghi trùng |
| Attribution | SP001 bỏ gán, SP002 giao thành công | COD thuộc SP002 |
| Ngày | Ghi COD thu ngày A, nộp ngày B | Báo cáo kỳ thu A vẫn hiện khoản đã nộp |
| Rollback | Lỗi giữa transaction và nộp nhiều đơn | Không lưu một phần |
| Báo cáo | So sánh KPI với truy vấn SQL | Kết quả trùng, COD không cộng phí vận chuyển |

## 7. Ba kịch bản demo bảo vệ

**Demo A — Thành công:** Login → Customer → Shipper/Vehicle → Tạo vận đơn Express 2kg → Phân công → Đã lấy hàng → Đang giao → Đã giao → Thu phí → Xác nhận COD đã thu → COD đã nộp → xem đối soát và Dashboard.

**Demo B — Giao thất bại:** Tạo đơn → phân công → giao thất bại có lý do → giao lại trên cùng assignment → giao thành công; hoặc đi tiếp chờ hoàn → hoàn hàng. Kiểm tra tracking, assignment và giới hạn lần thất bại.

**Demo C — Dữ liệu sai/an toàn:** Xe bảo trì, quá tải, phí vượt giới hạn, giao dịch COD trùng, giao COD khi chưa giao thành công, phân công SP001 rồi gán lại SP002 trước lấy; chứng minh DB/Service từ chối sai và đối soát không gán nhầm tiền.

## 8. Checklist bắt đầu ngay — việc đầu tiên nên làm

- [ ] Đưa bản đặc tả v1.3 vào `docs/requirements/` trên GitHub; giữ bản v1.2 để tham khảo nếu cần.
- [ ] Đưa file kế hoạch này vào `docs/planning/` và mở GitHub Issues cho D01–D06.
- [ ] Dùng ERD draw.io 9 thực thể đang có (nếu đã vẽ) làm bản nháp; rà thuộc tính, khóa, min–max và participation.
- [ ] Chốt bảng từ điển dữ liệu 9 bảng và quy tắc `ShipmentStatus` ↔ `AssignmentStatus`.
- [ ] Chốt UML Class Diagram cùng interface/method Service/DAO tối thiểu.
- [ ] Chọn chung JDK, Maven, IDE, SQL Server instance và cách cấu hình local; **sau đó** mở công việc B01–B06.

### Definition of Done (một việc được coi là xong)

- Có file/code lưu trong repo đúng nơi và Pull Request đã được review.
- Chạy được trên máy người khác sau khi làm theo README; không phụ thuộc cấu hình bí mật của máy tác giả.
- Có ít nhất một kiểm thử đúng và một kiểm thử sai phù hợp với chức năng.
- Không làm hỏng luồng end-to-end đã hoàn thành ở giai đoạn trước.
- Nếu thay đổi tên bảng/cột/enum/hợp đồng Service thì đã cập nhật tài liệu và thông báo cho cả nhóm.

---

**Ghi chú:** Đây là *kế hoạch đề xuất* để triển khai đặc tả v1.3; chưa phải bằng chứng rằng bất kỳ giai đoạn hoặc nhiệm vụ nào đã hoàn tất. Nếu nhóm đã thực hiện một phần (ví dụ ERD), hãy kiểm tra đầu ra và đánh dấu hoàn thành thay vì làm lại.
