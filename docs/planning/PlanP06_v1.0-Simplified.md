# P06 — Dashboard & Reports (MVP) — Implementation Plan v1.0 Simplified

**Project:** Courier Management System v1.3  
**Stack:** Java 21, Maven, Java Swing Classic, JDBC, Microsoft SQL Server  
**Working folder:** `E:\Projects\Courier-C05-Final`  
**Branch dự kiến:** `feature/p06-dashboard-reports`  
**Phụ trách theo kế hoạch:** TV1 (Dashboard, tích hợp MainFrame) + TV4 (ReportPanel/COD và truy vấn báo cáo)  
**Đầu ra:** Một đợt triển khai, một lượt nghiệm thu read-only, một PR vào `develop`.  
**Trạng thái hiện tại:** P05 đã APPROVED FOR COMMIT theo báo cáo, **chưa có xác nhận PR P05 đã merge**. Kiểm tra Git trước khi triển khai P06.

> Tài liệu này là kế hoạch để Codex triển khai trong project local. Không khẳng định đã sửa code P06 hay đã kiểm thử trên SQL Server.

## 0. Điều kiện đầu vào và an toàn Git

1. Mở đúng `E:\Projects\Courier-C05-Final`, kiểm tra `git status -sb`, `git branch --show-current` và `git worktree list`.
2. `git fetch origin` để kiểm tra trạng thái mới nhất. **Chỉ bắt đầu khi `origin/develop` đã chứa đầy đủ P01–P05**, bao gồm sửa lỗi sắp xếp số/giờ trong PaymentPanel của P05. Kiểm tra lịch sử PR/commit và so sánh source, không suy ra chỉ từ tên nhánh.
3. Nếu P05 chưa merge hoặc còn các file P05 chưa commit trong working tree: **BLOCKED**, không đổi nhánh, merge, cherry-pick, reset, stash hoặc ghi đè.
4. Nếu đã merge, đồng bộ local `develop` bằng fast-forward khi an toàn, tạo `feature/p06-dashboard-reports` từ `origin/develop`/`develop` đã đồng bộ ngay trong thư mục project gốc.
5. Bảo toàn mọi file untracked có từ trước (`ServiceSupport.java`, các file kế hoạch, ...). Không `git add .`, `git add -A`, `git reset --hard`, `git clean` hoặc force push.
6. Đọc bản source thực tế, `docs/planning/CLASS_OWNERSHIP.md`, Implementation Plan v1.0, đặc tả v1.3, `docs/design/data-dictionary.md`, `docs/design/api-contracts.md` trước khi tạo class. Không nhân đôi class nếu đã có.

## 1. Mục tiêu và phạm vi

P06 hoàn thành **2 màn hình đọc dữ liệu**:

- `DashboardPanel`: bốn KPI trong ngày và hai danh sách việc cần xử lý.
- `ReportPanel`: bốn nhóm báo cáo theo kỳ: Vận đơn, Hiệu suất shipper, Phí đã thu, COD/Đối soát.

Yêu cầu: nguồn dữ liệu SQL Server thật; đúng mốc thời gian từng chỉ số; làm mới; hiển thị rõ trong MainFrame 1100×700; không treo EDT; không nhân đôi giá trị tiền/đơn vì JOIN sai; không chồng lấn PaymentPanel P01–P05.

**Ngoài phạm vi:** export Excel/PDF, biểu đồ/chart nếu chưa có, lịch trình tự động, dự báo, kế toán công nợ, gửi trả COD cho người gửi, nhiều chi nhánh, phân quyền mới, bảng/cột/index mới, sửa/ghi thanh toán. Không thêm bảng thứ 10.

## 2. Phân vai và tránh xung đột file

| Owner | File/module thuộc quyền triển khai | Yêu cầu phối hợp |
|---|---|---|
| TV1 | `DashboardPanel.java`, `MainFrame.java` (chỉ nối panel nếu cần), smoke Dashboard UI | Gọi API `ReportService.getDashboard()`; không viết SQL trong Panel |
| TV4 | `ReportDAO.java`, `ReportService.java`, `ReportPanel.java`, DTO/View của báo cáo, smoke DAO/Service/Report UI | Là **một chủ sở hữu** các truy vấn dùng chung, gồm query Dashboard; không sửa MainFrame nếu TV1 phụ trách |
| TV1 + TV4 | Chốt DTO `DashboardView`, bộ lọc ngày, luồng mở chi tiết và kết quả test | Mỗi file chỉ một owner. Nếu Codex làm một mình, vẫn tuân thủ ranh giới này để nhóm dễ tiếp quản |

**Lý do:** P06 chỉ một feature/PR để giảm xung đột; quy tắc ownership vẫn được thể hiện ở báo cáo bàn giao. `ReportService` và `ReportDAO` phải có một người sửa chính để tránh hai nhánh viết trùng truy vấn.

## 3. Dashboard — định nghĩa 4 KPI chính xác

| KPI | Định nghĩa SQL | Mốc tính ngày |
|---|---|---|
| Đơn tạo hôm nay | `COUNT` shipment được tạo trong hôm nay | `shipments.created_at` |
| Đang giao | `COUNT` shipment có trạng thái hiện tại `DANG_GIAO` | **Ảnh chụp hiện trạng**, không lọc ngày tạo |
| Giao thành công hôm nay | Đếm **vận đơn duy nhất** có tracking event `new_status='DA_GIAO'` trong hôm nay | `tracking_logs.changed_at` |
| Phí đã thu hôm nay | `SUM(payments.amount)` chỉ với `transaction_type='SHIPPING_FEE'` đã ghi nhận trong hôm nay | `payments.recorded_at` |

Quy ước:

- Lấy khung ngày theo **giờ Việt Nam của SQL Server demo** (xác minh server đang sử dụng đúng giờ). Tính `[đầu ngày, đầu ngày tiếp theo)`; không lọc bằng `CAST(column AS date)` nếu có thể dùng bound param.
- Dữ liệu `DATETIME2` do SQL Server tạo; UI không tự lấy `LocalDate.now()` để định nghĩa một “hôm nay” khác. Nếu server không theo UTC+7, báo giới hạn, không tự áp chuyển múi giờ khác cho dữ liệu cũ.
- KPI đang giao là **tại thời điểm xem**; không cộng `DA_LAY_HANG`, `GIAO_THAT_BAI` hoặc `CHO_HOAN_HANG`.
- Giao thành công dựa trên event tracking, không suy từ `shipments.created_at` hay số assignments từng tồn tại.
- Phí đã thu là **SHIPPING_FEE** thực tế, không phải tổng giá phí cần thu (`shipments.shipping_fee`), không phải COD.
- Kết quả rỗng → 0; tiền dùng `BigDecimal`, tránh `double`/`float`.

### Hai danh sách cần xử lý

1. **Chờ phân công**: shipment có `status='CHO_PHAN_CONG'`. Cột: mã đơn, người nhận, ngày tạo, trạng thái; chọn có thể mở màn hình chi tiết sẵn có.
2. **Giao thất bại cần xử lý**: shipment có `status='GIAO_THAT_BAI'` ở thời điểm xem. Cột: mã đơn, ngày ghi nhận lỗi mới nhất (nếu truy xuất được), ghi chú/nguyên nhân (nếu có), trạng thái; không tự chuyển trạng thái.

Giới hạn mỗi danh sách một số dòng hợp lý (ví dụ 10–20) để Dashboard tải nhanh; hiển thị số còn lại hoặc hướng mở màn hình nghiệp vụ hiện có nếu project hỗ trợ. Sắp xếp thời điểm mới nhất trước và dùng ID phụ để ổn định thứ tự cùng giây. `JTable` chỉ đọc; không thực hiện nghiệp vụ chỉnh sửa trong Dashboard.

## 4. ReportPanel — bốn tab báo cáo

### 4.1. Tab Vận đơn

- Bộ lọc: **từ ngày–đến ngày tạo vận đơn** (`shipments.created_at`).
- KPI: tổng đơn tạo trong kỳ; số đơn trong kỳ hiện **đã giao** `DA_GIAO`, **đã hoàn** `DA_HOAN_HANG`, **đã hủy** `DA_HUY`, và **đang xử lý** (các trạng thái không thuộc ba nhóm kết thúc). Dùng enum/status thực tế để phân loại rõ; mỗi shipment thuộc đúng một nhóm hiện trạng.
- Bảng: mã đơn, ngày tạo, loại dịch vụ, trạng thái **hiện tại**, phí vận chuyển theo đơn nếu cần tra cứu (không được ghi nhãn là “đã thu” nếu chỉ là shipping_fee).
- **Nhãn bắt buộc:** “Đơn tạo trong kỳ, trạng thái tại thời điểm xem”. Một đơn tạo ngày A, giao ngày B được tính vào kỳ tạo A với trạng thái hiện hành; **không** coi đó là “số đơn giao trong kỳ B”.
- Nếu thực sự cần thêm thông tin giao theo kỳ, không tự mở rộng hoặc trộn định nghĩa; dùng báo cáo hiệu suất/Tracking theo ngày sự kiện.

### 4.2. Tab Hiệu suất shipper

- Bộ lọc: từ–đến ngày **hoàn thành giao/hoàn**; dữ liệu thời điểm từ tracking event (`new_status='DA_GIAO'` hoặc `new_status='DA_HOAN_HANG'`, `tracking_logs.changed_at`).
- Quy trách nhiệm cho shipper qua `assignments` có `status='COMPLETED'` và `end_reason='DELIVERED'`/`'RETURNED'` tương ứng, **không** dùng shipper phân công cũ `CLOSED/UNASSIGNED`, không dùng xe hiện tại.
- Số đơn giao thành công = số shipment distinct hoàn tất DELIVERED thuộc kỳ; số đơn hoàn = shipment distinct hoàn tất RETURNED thuộc kỳ; không nhân lần do nhiều tracking log thất bại/giao lại.
- Tỷ lệ = DELIVERED / (DELIVERED + RETURNED) × 100%. Mẫu số 0 → “Chưa có dữ liệu”, không ép bằng 0%.
- Bảng: shipper (mã/tên), giao thành công, hoàn, tổng hoàn tất, tỷ lệ. Có thể lọc một shipper hoặc tất cả nếu không làm quá nhiều API.
- Đơn đang giao, thất bại nhưng chưa kết thúc, hoặc hủy trước khi giao/hoàn không được đưa vào mẫu số.
- Kiểm tra JOIN tracking ↔ assignment bảo đảm một event hoàn tất gắn đúng assignment thực sự hoàn tất, tránh việc một lần bỏ gán làm tăng số lượng.

### 4.3. Tab Phí vận chuyển đã thu

- Bộ lọc kỳ là **`SHIPPING_FEE.recorded_at`**, không phải ngày tạo/giao của shipment.
- Tính từ `payments.amount` với `transaction_type='SHIPPING_FEE'` và join `shipments.service_type_id`/`service_types` chỉ khi cần phân nhóm.
- Cách nhóm: **theo ngày, theo tháng hoặc theo dịch vụ** (combo). Chỉ cho phép các lựa chọn mã hóa cố định, không nối chuỗi SQL từ input tùy ý.
- Trả số giao dịch phí và tổng phí đã thu; nếu cần chi tiết, bảng payment đơn giản, không lặp dữ liệu.
- `SUM` bằng `BigDecimal`; phiếu COD_COLLECTED/COD_REMITTED **không tính thành doanh thu**.
- Khi nhóm theo tháng nhưng người dùng chọn khoảng ngày lẻ, vẫn chỉ lấy payment nằm **trong khoảng đã lọc**, rồi hiển thị theo tháng của các dòng được chọn; không lấy thêm toàn tháng ngoài range.

### 4.4. Tab COD và đối soát

- **Tái sử dụng P05**: `PaymentService.getCodReconciliation(filter, session)` và `CodReconciliationView`, hoặc điều phối thông qua `ReportService.getCodReport` **delegation**. Không tự viết một phiên bản tính COD thứ hai trong `ReportDAO`.
- Ngày lọc chính: `COD_COLLECTED.recorded_at` (Admin ghi nhận khoản đã thu), không phải ngày nộp COD.
- Số đã nộp = toàn bộ `COD_REMITTED` đến **thời điểm tải báo cáo** ứng với các khoản COD_COLLECTED thuộc kỳ, dù ngày remitted ở ngoài kỳ thu.
- 3 tổng và bảng chi tiết: **Đã thu / Đã nộp / Còn phải nộp**. Phân shipper qua assignment của khoản thu COD. Số tiền chuyển COD không phải doanh thu phí.
- **Danh sách riêng**: đã giao + COD >0 nhưng thiếu COD_COLLECTED, dùng API P05 phù hợp; nếu có bộ lọc ngày giao riêng phải dán nhãn rõ “Ngày giao”, lấy tracking event DA_GIAO.
- Không copy-paste cả tab P05 với các thao tác ghi tiền. ReportPanel chỉ đọc; có thể chuyển hướng sang PaymentPanel “Đối soát COD” nếu dự án có API điều hướng an toàn.

## 5. Hợp đồng Java / kiến trúc đơn giản

Ưu tiên khớp code đang có và D06. Không tạo lớp trừu tượng cho từng báo cáo nếu không cần.

- `ReportDAO` — chỉ SELECT, `PreparedStatement`, mỗi query đúng grain (shipment hoặc payment/assignment hoàn tất), không JOIN many-to-many rồi SUM trực tiếp.
- `ReportService` — validate filter, gọi DAO, tính/kiểm tra tổng, cung cấp:
  - `getDashboard(session)` → `DashboardView` (4 KPI + hai danh sách + loadedAt).
  - `getShipmentReport(DateRange,session)` → view số liệu và các dòng.
  - `getShipperPerformance(DateRange,session)` → danh sách shipper + tỷ lệ.
  - `getFeeReport(DateRange,grouping,session)` → rows tổng phí theo nhóm.
  - `getCodReport(CodReconciliationFilter,session)` → **delegate** P05.
  - `getMissingCodCollections(shipperId,deliveryDateRange,session)` nếu P05 chưa có API phù hợp, còn không tái sử dụng.
- `DateRange`: `LocalDate from/to`, cả hai bao gồm; validate không null, from <= to; chuyển thành `LocalDateTime startInclusive`, `nextDayStartExclusive` trước khi đặt tham số.
- DTO/View theo style hiện có; tiền `BigDecimal`, thời điểm `LocalDateTime`, ID số nguyên; tỷ lệ dùng phép chia có rounding phù hợp, không lưu tỷ lệ vào DB.
- `DashboardPanel`, `ReportPanel`: chỉ nhận filter, tạo SwingWorker, hiển thị JTable/chỉ số; không SQL trong UI; không block EDT.
- `MainFrame`: kết nối `DashboardPanel`/`ReportPanel` thật vào CardLayout, tái sử dụng AdminSession; giữ nguyên LoginFrame/menu/kiểu Classic Swing. Nếu các màn đã tồn tại, nâng cấp chúng thay vì tạo tên khác.
- Không thay đổi `PaymentDAO`, `PaymentService` P01–P05 trừ khi có lỗi ngăn tái sử dụng P05; mọi thay đổi phải nêu rõ lý do.

## 6. Nguyên tắc SQL báo cáo

1. **Read-only**: không INSERT, UPDATE, DELETE, TRUNCATE, ALTER, CREATE hoặc thay đổi seed. Không thêm view/stored procedure chỉ để thuận tiện.
2. Mốc ngày theo SQL Server demo UTC+7 (xác minh), khoảng `[from 00:00, to + 1 day 00:00)` dùng bound parameter. Ngày hôm nay lấy từ SQL Server; các báo cáo kỳ nhập dùng LocalDate cho bound và cùng chuẩn giờ đang lưu.
3. Không `NOLOCK`, không tự thay đổi database isolation/RCSI/SNAPSHOT. Hiển thị `loadedAt` và “Làm mới” vì dữ liệu có thể đổi giữa hai lượt xem.
4. Tránh nhân bản khi join: không ghép trực tiếp `shipments × tracking_logs × assignments × payments` rồi `SUM` mà chưa gom đúng grain.
5. `COUNT DISTINCT shipment_id` hoặc lấy đúng một assignment COMPLETED/giao theo quy tắc bất biến, không tăng thống kê do retry giao.
6. Mọi tham số (`shipperId`, from/to, serviceTypeId) dùng `PreparedStatement`. Các giá trị grouping/sort được map từ enum danh sách trắng.
7. Service chỉ đọc và DAO đóng ResultSet/Statement đúng vòng đời; không tự mở transaction ghi. Nếu nhiều câu query độc lập, không tự hứa cùng snapshot; chạy và gắn nhãn thời điểm tải.
8. Thống kê 0 bản ghi → các tổng bằng 0, tỷ lệ N/A; các kiểu số không overflow/ngầm đổi sang float.

### Ví dụ điều kiện ngày (mẫu minh họa, điều chỉnh theo source)

```sql
WHERE p.transaction_type = 'SHIPPING_FEE'
  AND p.recorded_at >= ?
  AND p.recorded_at < ?
```

Với report service: truyền `fromDate.atStartOfDay()` và `toDate.plusDays(1).atStartOfDay()` dưới dạng `Timestamp`. Không dựng SQL trực tiếp từ chuỗi date trên UI.

### Các lỗi thường gặp phải phòng tránh

- `SUM(shipping_fee)` từ shipments rồi gọi là phí đã thu; **sai**.
- Tính COD nhận/nộp theo ngày `COD_REMITTED`; **sai định nghĩa kỳ thu P05**.
- Đếm thành công theo current status và gọi là giao hôm nay; **sai mốc thời gian**.
- Đếm số assignment từng phân công như số đơn hoàn tất của shipper; **sai shipper lịch sử**.
- Sort cột tiền/ngày theo chuỗi trình bày; **sai**: giữ `BigDecimal`/`LocalDateTime` trong TableModel, renderer chỉ để format.
- Kết luận tổng bằng nhau khi query chi tiết/tổng được chạy trên hai snapshots khác nhau; tránh bằng cách tổng hợp từ cùng rows khi phù hợp.

## 7. UI Swing Classic tại 1100×700

### DashboardPanel

- Bốn ô KPI rõ chữ, không quá nhiều màu hoặc hiệu ứng.
- Hai bảng “Chờ phân công” và “Giao thất bại cần xử lý” trong JScrollPane có chiều cao hợp lý; toolbar “Làm mới”, nhãn “Cập nhật lúc ...”.
- Double-click/chọn “Xem chi tiết” chỉ khi có navigation sẵn và được test; nếu chưa hỗ trợ, không làm nút chết. Không tự tạo dialog trùng ShipmentDetailDialog.

### ReportPanel

- `JTabbedPane` bốn tab **Vận đơn / Shipper / Phí vận chuyển / COD**.
- Bộ lọc khoảng ngày hiển thị rõ, tùy tab ghi chú mốc ngày (tạo / hoàn thành / thu phí / thu COD), thông báo từ ngày > đến ngày.
- `JTable` dưới mỗi tab, `JScrollPane`; nhóm phí theo ngày/tháng/dịch vụ; COD hiển thị 3 tổng và 2 bảng riêng (đối soát/thiếu xác nhận).
- Sắp xếp tiền và ngày đúng kiểu; bảng không có dữ liệu hiển thị rỗng + tổng 0 hoặc tỷ lệ “Chưa có dữ liệu”.
- SwingWorker đọc bất đồng bộ; disable/giới hạn tác vụ trùng; bỏ kết quả cũ khi filter đổi/tab đóng/logout, không kẹt busy. Lỗi đọc không reset số liệu thành giả 0 khi đã có dữ liệu cũ mà phải báo lỗi và trạng thái làm mới.
- MainFrame 1100×700 không che bộ lọc, nút, footer; khi cần chỉ scroll vùng bảng, không buộc maximized.

## 8. Trình tự code trong một lượt

**P06.1 — Kiểm tra baseline:** Git gate P05, khảo sát DashboardPanel/ReportPanel/MainFrame/ReportService/ReportDAO hiện có; đọc class ownership.

**P06.2 — API + truy vấn:** xác định DTO/filter; viết DAO SELECT (Dashboard, shipment, shipper, fee) và ReportService; COD delegate P05; không sửa P05.

**P06.3 — UI:** hoàn thiện DashboardPanel, ReportPanel 4 tab, nối MainFrame nếu thiếu; bảo toàn LoginFrame và các màn khác.

**P06.4 — Smoke offline:** các cases số liệu, lọc ngày, JOIN, tỷ lệ 0, sorting, SwingWorker; dùng fake connection/DAO theo pattern test hiện hữu.

**P06.5 — Kiểm tra:** JDK 21 `mvn clean verify`, smoke liên quan, `git diff --check`; báo file diff và khuyết điểm. **Chưa JDBC write**, không commit/push/merge.

**P06.6 — Nghiệm thu JDBC/GUI read-only (lượt riêng):** SQL SELECT độc lập và GUI thật 1100×700; snapshot số bản ghi/hash khi cần; không tạo fixture nếu không có dữ liệu tương ứng, đánh dấu NOT RUN với tình huống thiếu.

**P06.7 — Tích hợp:** Khi APPROVED FOR COMMIT, stage chính xác các file P06 đã rà soát, commit/push nhánh, một PR vào develop, kiểm CI/diff rồi merge theo Git Workflow.

## 9. Ma trận test tối thiểu

| ID | Nhóm | Điều kiện kiểm tra | Kỳ vọng |
|---|---|---|---|
| D01 | Dashboard | Shipment tạo hôm nay | COUNT theo created_at, không tính ngày giao |
| D02 | Dashboard | Status DANG_GIAO hiện tại | Đếm bất kể ngày tạo |
| D03 | Dashboard | DA_GIAO trong tracking hôm nay | Đếm DISTINCT shipment theo changed_at |
| D04 | Dashboard | SHIPPING_FEE thu hôm nay | SUM payment loại SHIPPING_FEE, không COD |
| D05 | Dashboard | CHO_PHAN_CONG/GIAO_THAT_BAI | Hai danh sách đúng, không nhầm với completed |
| R01 | Vận đơn | Kỳ tạo A, giao ngày B | Thuộc kỳ tạo A, current status DA_GIAO |
| R02 | Vận đơn | Trạng thái hoàn/hủy/chưa kết thúc | Phân nhóm không đếm trùng; tổng nhóm = tổng tạo |
| R03 | Shipper | Giao retry nhiều lần rồi DELIVERED | 1 shipment thành công, không đếm các log thất bại |
| R04 | Shipper | UNASSIGNED shipper A, DELIVERED shipper B | Chỉ shipper B được ghi nhận thành công |
| R05 | Shipper | COMPLETED/RETURNED | Tính hoàn hàng đúng shipper |
| R06 | Shipper | Không có đơn hoàn tất | Tỷ lệ hiển thị “Chưa có dữ liệu” |
| R07 | Phí | Đơn có phí phải thu nhưng chưa SHIPPING_FEE | Không cộng doanh thu |
| R08 | Phí | Có SHIPPING_FEE, COD_COLLECTED, COD_REMITTED | Chỉ SHIPPING_FEE vào báo cáo phí |
| R09 | Phí | Lọc khoảng ngày lẻ, nhóm tháng | Không lấy giao dịch ngoài khoảng lọc |
| R10 | COD | COD_COLLECTED A, COD_REMITTED B | Khoản đã nộp vẫn tính kỳ thu A |
| R11 | COD | Một shipper đã từng bỏ gán | JOIN shipper của assignment DELIVERED |
| R12 | COD | Đã giao nhưng thiếu COD_COLLECTED | Chỉ ở danh sách thiếu thu, không cộng tổng đã thu |
| U01 | GUI | MainFrame 1100×700 | Tab/bảng/bộ lọc không bị che |
| U02 | GUI | Sort tiền và ngày | Theo BigDecimal/LocalDateTime, không theo chuỗi |
| U03 | GUI | Filter đảo ngày hoặc kỳ rỗng | Thông báo đúng / totals 0; không treo |
| U04 | GUI | Chuyển tab, logout, refresh nhanh | Không kẹt, không áp kết quả cũ |
| S01 | Toàn vẹn | JDBC SELECT và GUI chỉ đọc | 4 bảng nghiệp vụ và payments không đổi |

Chạy test với fixtures thực đã có; nếu một trường hợp chưa có dữ liệu, ghi NOT RUN trên JDBC/GUI nhưng vẫn test bằng offline fixture/fake DAO. Không tạo dữ liệu ghi thật riêng cho P06 nếu không được duyệt.

## 10. Nghiệm thu SQL Server thực tế

**Database dự kiến:** `LAPTOP-ANHCCB9R:1433 / CourierManagement_S01_Test_20261117_01`. Bắt buộc xác nhận bằng `ConnectionFactory.getConnection()` trước SELECT.

- Trước nghiệm thu, chụp counts/khảo sát dữ liệu hiện tại; không mặc định snapshot cũ còn đúng. Lần báo cáo P05 gần nhất có 48 shipments, 27 assignments, 112 tracking logs, 15 payments; chỉ dùng làm mốc tham khảo.
- SQL độc lập đối chiếu bốn KPI Dashboard theo *ngày SQL Server hiện tại* (nếu bằng 0 là hợp lệ, không tự tạo đơn).
- Với report kỳ 17/11/2026 và 22/11/2026, lấy các ngày có dữ liệu để đối chiếu SQL với Service/UI; riêng COD kỳ 17–22/11 của shipper 1 trước đây báo đã thu/đã nộp 490.000đ, nhưng **phải SELECT lại** trước kết luận.
- So báo cáo phí với đúng 5 SHIPPING_FEE theo lần snapshot trước (không mặc định vẫn là 5).
- Đơn chưa xác nhận COD: nếu dữ liệu 0, kiểm empty state; đánh dấu ca có dòng thực NOT RUN.
- Chụp before/after counts, khi cần hashes dữ liệu tham chiếu; tuyệt đối không DML.
- Nếu phát hiện sai khác Dashboard–Report có thể do **mốc thời gian khác nhau**, phải tách và giải thích thay vì sửa SQL để ép chúng bằng nhau.

## 11. Điều kiện nghiệm thu P06

**READY FOR JDBC/GUI TEST** khi:

- Maven clean verify JDK 21 PASS; smoke mới PASS; không làm hỏng payment smoke 137 checks baseline (hoặc số thực tế sau bổ sung).
- Hai Panel hoạt động trên mock/offline; SQL query không làm DML; COD dùng đúng P05.
- Git diff chỉ thuộc file P06 hoặc chỉnh sửa cần thiết có lý do.

**APPROVED FOR COMMIT** khi:

- Dashboard bốn KPI và hai danh sách khớp SELECT độc lập.
- Bốn tab báo cáo khớp dữ liệu thực trong ít nhất hai khoảng ngày khác nhau và empty state.
- Phí chỉ gồm SHIPPING_FEE; COD theo kỳ thu; shipper performance đúng lịch sử assignment.
- GUI 1100×700 không khuất nút; numeric/date sorting đúng; chuyển tab/refresh không treo.
- Database chỉ đọc, dữ liệu cũ nguyên vẹn; các ca NOT RUN được mô tả trung thực.
- Không tự stage, commit, push hoặc merge trong lượt bàn giao code.

## 12. Codex prompt ngắn để triển khai

> Tiếp tục Courier Management System v1.3 — P06. Làm trong `E:\Projects\Courier-C05-Final`. Đọc toàn bộ `docs/planning/PlanP06_v1.0-Simplified.md`, đặc tả v1.3, Implementation Plan, D04/D06 và source mới nhất. Kiểm tra `origin/develop` đã có PR P05; nếu chưa, báo BLOCKED và không đổi nhánh. Nếu đã đủ điều kiện, tạo `feature/p06-dashboard-reports` tại thư mục gốc, bảo toàn mọi untracked. Triển khai DashboardPanel 4 KPI + hai danh sách và ReportPanel 4 báo cáo, dùng ReportDAO/ReportService, tái sử dụng P05 cho COD, đúng các mốc ngày/shipper/số tiền, read-only. Tuân thủ ownership TV1 Dashboard/MainFrame và TV4 Report/DAO/Service; một PR, không sửa trùng file. Chạy JDK21 Maven clean verify, smoke offline và diff check. Không DML SQL Server, không tự commit/push/merge, không làm P07 hoặc các chức năng ngoài P06. Báo file thay đổi, test PASS/FAIL/NOT RUN và kết luận READY FOR JDBC/GUI TEST, NEEDS FIX hoặc BLOCKED.
