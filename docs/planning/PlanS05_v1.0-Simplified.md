# PlanS05 v1.0-Simplified — Xem chi tiết vận đơn (4 tab)

**Dự án:** Courier Management System v1.3  
**Mã việc:** S05 — Giai đoạn 4  
**Ngày lập:** 20/11/2026  
**Phụ trách:** TV3 (UI/Shipment); TV2 (đọc Assignment); TV4 (đọc Tracking/Payment)  
**Nhánh dự kiến:** `feature/s05-shipment-detail` → `develop`  
**Trạng thái:** Kế hoạch triển khai sau khảo sát Codex; chưa phải kết quả nghiệm thu.

> **Mục tiêu một câu:** Chọn một vận đơn → nhấn **Xem chi tiết** → mở cửa sổ Classic Swing có **4 tab chỉ đọc**, hiển thị **dữ liệu hiện có** từ SQL Server; không ghi/thay đổi nghiệp vụ.

## 1. Phạm vi S05

**Bắt buộc:**

- Thay popup chi tiết hiện tại của `ShipmentPanel` bằng `ShipmentDetailDialog` dùng `JDialog` + `JTabbedPane`.
- Tab **Thông tin**: mã, ngày tạo, trạng thái, tên/SĐT người gửi (từ hồ sơ customer hiện hành), người nhận/SĐT, địa chỉ lấy/giao, mô tả, cân nặng, dịch vụ, phí vận chuyển đã chốt, COD, ghi chú.
- Tab **Phân công**: toàn bộ lịch sử `assignments` của đơn; shipper, **xe theo `assignments.vehicle_id` (xe lịch sử)**, thời gian, trạng thái, lý do kết thúc; không chỉ lấy xe hiện tại của shipper.
- Tab **Lịch sử**: các dòng `tracking_logs` theo **`changed_at, tracking_id`** tăng dần; trạng thái cũ/mới, ghi chú, thời gian, Admin nếu dữ liệu có.
- Tab **Thanh toán**: phí phải thu = `shipping_fee` đã chốt, phí đã thu từ `SHIPPING_FEE`, COD phải thu từ `cod_amount`, COD đã xác nhận thu từ `COD_COLLECTED`, COD đã nộp từ `COD_REMITTED`, COD **đã thu nhưng chưa nộp** = đã thu − đã nộp (không âm); kèm lịch sử giao dịch khi có.
- Đơn chưa có assignment/payment phải hiện thông báo **chưa có dữ liệu**, không báo lỗi và không giả định đã thu COD.
- Lấy dữ liệu qua **Service → DAO**, dùng `SwingWorker` để không chặn EDT. Không SQL trực tiếp trong `ShipmentPanel`/`JDialog`.

**Không làm trong S05:** T01–T06 (phân công/tracking cập nhật), P01–P06 (ghi nhận thanh toán), sửa/hủy vận đơn, bảng/cột mới, framework/service tầng mới không cần thiết. Nếu cần nút điều hướng sang menu khác, chỉ làm khi cơ chế điều hướng hiện có hỗ trợ sạch; không bắt buộc xây thêm module.

**Tồn đọng riêng:** Chức năng **Sửa/Hủy** của S03 vẫn chưa hoàn tất, phải theo dõi riêng; S05 DONE không đồng nghĩa đã đạt mọi điều kiện qua Giai đoạn 4.

## 2. Hiện trạng đã khảo sát và điều kiện Git

Theo báo cáo Codex (chưa phải kiểm tra trực tiếp trong lượt viết kế hoạch):

| Thành phần | Trạng thái để tận dụng |
|---|---|
| `ShipmentService.getById`, `ShipmentDAO.findById` | Đã có; dùng lại để đọc shipment |
| `CustomerDAO.findById`, `ServiceTypeDAO.findById` | Đã có; đọc tên người gửi/dịch vụ hiện tại |
| `ShipmentPanel.showDetails()` | Đã có `SwingWorker` và xử lý đúng hàng sau sort/filter, nhưng đang hiển thị `JOptionPane` |
| `TrackingLogDAO`, `TrackingService` | Có ghi initial log; **chưa** có API đọc timeline |
| `AssignmentDAO` | **Chưa** có truy vấn lịch sử theo `shipment_id` |
| `PaymentDAO` | **Chưa** có truy vấn giao dịch theo `shipment_id` |
| `ShipmentDetailDialog`, `ShipmentService.getDetail` | **Chưa** có; TV3 triển khai tối thiểu |

- S04 đã merge vào **`origin/develop`** qua PR #27 (báo cáo ghi merge commit `868f90a`). **`develop` local còn cũ**; phải kiểm tra `git status -sb`, `git fetch origin` và cập nhật `develop` bằng `git pull --ff-only origin develop` trước khi tạo nhánh S05.
- Chỉ tạo `feature/s05-shipment-detail` từ `develop` mới nhất. Không viết S05 tiếp lên nhánh S04 hay tự merge lại S04.
- Bảo toàn **ba file untracked**: `docs/planning/PlanS04.md`, `docs/planning/PlanS04_v1.2-Simplified.md`, `src/main/java/com/courier/service/ServiceSupport.java`. Không reset/stash/clean, không tự stage; nếu Git từ chối switch vì có nguy cơ ghi đè thì dừng để xử lý an toàn.
- Chỉ đọc thử trên `LAPTOP-ANHCCB9R / CourierManagement_S01_Test_20261117_01` sau khi xác minh `ConnectionFactory` đang dùng đúng DB. Không chạy DML/reset dữ liệu trong S05.

## 3. Phân công và API tối thiểu

| Owner | Việc cần làm | Hợp đồng đọc gợi ý (đối chiếu source trước khi code) |
|---|---|---|
| **TV2** | Đọc **tất cả** lịch sử phân công của một đơn, JOIN shipper + **xe lịch sử** | `AssignmentDAO.findHistoryByShipmentId(Connection,int)` → danh sách, kể cả `ACTIVE`/`CLOSED`/`COMPLETED` |
| **TV4** | Đọc timeline và payment theo một đơn | `TrackingLogDAO.findByShipmentId(Connection,int)` và `PaymentDAO.findByShipmentId(Connection,int)` |
| **TV3** | Gom kết quả vào một view nhỏ và dựng dialog | `ShipmentService.getDetail(id)` hoặc chữ ký theo quy ước xác thực hiện tại; `ShipmentDetail` gọn, read-only |

- Chữ ký trên là **gợi ý**, không ép đổi các API đang có; trước khi code TV2/TV3/TV4 chốt rõ tên, kiểu trả về, package, ownership.
- Không tạo cùng chức năng truy vấn ở hai DAO khác nhau; không sửa quyền ghi log của TV4.
- Chỉ tạo record/DTO gọn khi việc đưa dữ liệu từ Service sang UI thật sự cần; không viết DTO framework.
- Kiểm tra Admin theo convention xác thực có sẵn của ứng dụng. D06 mô tả API chi tiết `getDetail(id)`; chỉ thêm `session` nếu code hiện tại yêu cầu, không tự đổi hợp đồng rộng.
- Dữ liệu lấy từ nhiều bảng có thể cập nhật giữa các lần đọc; S05 chỉ cần hiển thị **ảnh chụp lúc tải**, có nút Làm mới, không tuyên bố là snapshot giao dịch nhất quán nếu chưa có cơ chế đó.

## 4. Triển khai S05.1–S05.4

### S05.1 — Chuẩn bị và chốt hợp đồng (TV3 chủ trì)

1. Xác nhận PR S04 đã merge vào `origin/develop`, đồng bộ local `develop`, tạo nhánh S05 an toàn, kiểm tra các file untracked không thay đổi.
2. Mở `ShipmentPanel.showDetails()` và các DAO/Service hiện có; ghi lại phương thức thực tế, không viết lại hàm đọc shipment đã có.
3. TV2/TV4/TV3 chốt API SELECT, record trả về và dữ liệu tối thiểu cho bốn tab.

**Đầu ra:** nhánh S05 đúng nền, danh sách API đã có/thiếu, trách nhiệm không trùng.

### S05.2 — Bổ sung truy vấn đọc (TV2 + TV4, TV3 ghép Service)

1. TV2 thêm truy vấn lịch sử assignments theo `shipment_id`, lấy **vehicle_id trong bản ghi assignment**, JOIN nhãn biển số/shipper; `ORDER BY assigned_at, assignment_id`.
2. TV4 thêm truy vấn tracking theo `shipment_id`, `ORDER BY changed_at, tracking_id`.
3. TV4 thêm truy vấn payment theo `shipment_id`, giữ `transaction_type`, `amount`, `payment_method`, `recorded_at`, `assignment_id`; SQL có tham số.
4. TV3 tạo `ShipmentService.getDetail(...)` tổng hợp `Shipment`, customer, service type, assignment history, tracking history, payment history; dùng Connection theo conventions hiện tại.
5. Nếu không tồn tại shipment → báo không tìm thấy; nếu assignment/payment trống → trả **list rỗng**, không `null` mơ hồ.

**Đầu ra:** đọc được bốn nhóm dữ liệu mà không có INSERT/UPDATE/DELETE.

### S05.3 — Giao diện chỉ đọc (TV3)

1. Tạo `ShipmentDetailDialog` đơn giản, vừa kích thước cửa sổ Swing hiện có, bố cục dễ đọc, không thiết kế lại `MainFrame`.
2. `JTabbedPane`: **Thông tin / Phân công / Lịch sử / Thanh toán**. Lịch sử có thể dùng `JTable` (không bắt buộc timeline đồ họa).
3. Thay `JOptionPane` ở `ShipmentPanel.showDetails()`: lấy đúng `shipmentId` từ dòng được chọn sau sort/filter và mở dialog.
4. Dùng `SwingWorker` để đọc, có trạng thái **Đang tải... / Không có dữ liệu / Lỗi tải / Đã tải**. Không đặt JDBC trên EDT.
5. Không áp kết quả tải muộn lên dialog đã đóng, panel đã logout hoặc lựa chọn khác; cho phép làm mới khi dữ liệu thay đổi ở module khác.
6. Tab thanh toán: **không gộp COD vào phí vận chuyển** và không hiển thị “COD đã thu” khi chưa có `COD_COLLECTED`.

**Đầu ra:** nhấn Xem chi tiết mở được bốn tab từ SQL Server, không ghi dữ liệu.

### S05.4 — Kiểm thử và bàn giao (TV3 + TV2 + TV4)

- Chạy Maven Verify, smoke đọc dữ liệu, GUI thực tế; ghi rõ test nào mới chỉ compile.
- Không chạy SQL ghi; kiểm tra baseline dữ liệu trước/sau để xác minh S05 chỉ đọc.
- Kiểm thử các case ở mục 5, ghi PASS/FAIL/NOT RUN; kiểm tra diff riêng từng owner.
- Báo cáo file thay đổi, API, kết quả, giới hạn và trạng thái PR. **Không tự commit/push/merge** nếu chủ dự án chưa duyệt.

## 5. Ma trận kiểm thử gọn (10 ca)

| ID | Ca kiểm thử | Kết quả mong đợi |
|---|---|---|
| T01 | Mở **VD44** vừa tạo | Thông tin đúng; 1 log đầu `NULL → CHO_PHAN_CONG`; chưa có assignment/payment phải hiện trạng thái trống |
| T02 | Mở **VD1** | Hiện lịch sử phân công thực tế; shipper/xe đúng từ assignment, không nhầm xe hiện tại |
| T03 | Mở **VD35** | Hiện cả COD đã thu và đã nộp; còn phải nộp = 0 theo dữ liệu ghi nhận |
| T04 | Mở **VD39** | Có COD đã thu nhưng chưa nộp; còn phải nộp = đã thu − đã nộp |
| T05 | Mở một đơn chỉ có `cod_amount>0` nhưng **chưa có COD_COLLECTED** | Không tính COD chưa thu vào "đã thu" hoặc "còn phải nộp" |
| T06 | Mở đơn từ JTable đã sắp xếp/lọc | Đúng ID đang chọn, không lấy nhầm `viewRow` làm `modelRow` |
| T07 | Không chọn dòng, hoặc ID bị xóa/không tồn tại | Thông báo phù hợp, không crash |
| T08 | Đóng dialog/đăng xuất khi `SwingWorker` đang tải | Không hiện dữ liệu muộn hoặc lỗi UI |
| T09 | Lỗi kết nối hoặc truy vấn SQL chỉ đọc | Báo lỗi, cho làm mới khi phù hợp; UI không treo |
| T10 | Đối chiếu trước/sau và hồi quy S04 | Không DML; số shipments/assignments/tracking_logs/payments giữ nguyên; tạo đơn S04 vẫn hoạt động |

Các ví dụ VD1/VD35/VD39/VD44 là **fixture theo báo cáo khảo sát**, phải đối chiếu thực tế trên database đang kết nối. Không hard-code các mã này vào ứng dụng. Nếu thiếu fixture, dùng đơn khác phù hợp và ghi lý do.

## 6. Definition of Done (điều kiện chốt S05)

- [ ] S05 tách nhánh từ `develop` đã chứa S04; ba file untracked có từ trước được bảo toàn.
- [ ] Cửa sổ `ShipmentDetailDialog` có **bốn tab chỉ đọc**, mở đúng vận đơn từ `ShipmentPanel`.
- [ ] Tab Thông tin đọc đúng phí đã chốt, COD, dữ liệu sender/recipient; không tính lại phí cũ.
- [ ] Tab Phân công đọc đầy đủ assignment history, dùng xe lịch sử `assignments.vehicle_id`.
- [ ] Tab Lịch sử sắp theo `changed_at, tracking_id`, hiển thị log đầu và các lần chuyển trạng thái.
- [ ] Tab Thanh toán phân biệt **phí đã thu**, **COD phải thu**, **COD đã thu**, **COD đã nộp**, **COD đã thu còn phải nộp**; không giả định đã thu nếu không có payment.
- [ ] Bốn tab xử lý dữ liệu rỗng và lỗi; JDBC ngoài EDT; không áp kết quả muộn sau khi dialog đóng/logout.
- [ ] PASS các test đọc SQL Server và GUI phù hợp; không phát sinh DML; Maven Verify và smoke hồi quy được báo cáo trung thực.
- [ ] Không thay đổi schema/seed, không tạo CRUD Dispatch/Tracking/Payment, không đưa file `ServiceSupport.java` untracked vào commit.
- [ ] Có bàn giao file thay đổi, bằng chứng test, giới hạn; chủ dự án duyệt rồi mới commit/push/PR.

## 7. Rủi ro trọng tâm và quy ước đơn giản hóa

- **Nhầm xe hiện tại với xe lịch sử:** lấy xe từ `assignments.vehicle_id`, không từ `shippers.vehicle_id`.
- **Nhầm tiền COD chưa thu với tiền shipper còn phải nộp:** chỉ tính còn phải nộp từ `COD_COLLECTED − COD_REMITTED`.
- **Làm trước module tương lai:** S05 chỉ SELECT, không tự triển khai đầy đủ Assignment/Tracking/Payment Service.
- **Chồng chéo sửa file:** TV2 sở hữu AssignmentDAO; TV4 sở hữu TrackingLogDAO/PaymentDAO; TV3 sở hữu ShipmentService/Dialog/Panel.
- **Nhồi UI:** Java Swing hiển thị dữ liệu, không SQL trực tiếp, không xử lý chính sách tiền ở label.
- **Tài liệu dài:** chỉ giữ mức chi tiết cần làm, chưa lập plan khác dài hơn trừ khi phát hiện thiếu yêu cầu chính thức.

## 8. Bàn giao ngắn

TV3 báo cáo: branch/HEAD; S04 trong base; file đã sửa; chữ ký API TV2/TV4; demo mở VD44/VD1/VD35/VD39; Maven/JDBC/GUI PASS–FAIL–NOT RUN; bằng chứng chỉ đọc; giới hạn; PR dự kiến vào `develop`.

**Nguồn đối chiếu:** `Planning_v1.md` §Giai đoạn 4 S05; đặc tả v1.3 §5.6.4; `docs/design/api-contracts.md` (D06); `docs/design/data-dictionary.md`; báo cáo khảo sát S05 của Codex. Những tên API trong tài liệu là **gợi ý**, phải xác minh trong source thực tế trước khi áp dụng.
