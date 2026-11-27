# PlanS04 v1.2-Simplified — Tạo vận đơn và tracking log trong một transaction

**Dự án:** Courier Management System v1.3  
**Mã việc:** S04, Giai đoạn 4 — Vận đơn và Strategy tính phí  
**Phụ trách:** TV3 (Shipment/Pricing), phối hợp TV4 (Tracking)  
**Công nghệ:** Java 21, Swing, JDBC, Maven, Microsoft SQL Server  
**Nhánh dự kiến:** `feature/s04-shipment-transaction`

**Trạng thái:** Kế hoạch để nhóm duyệt và triển khai; chưa phải kết quả kiểm thử.

> **Mục tiêu trong một câu:** Khi Admin tạo vận đơn, hệ thống lưu **1 `shipments` + 1 `tracking_logs` khởi tạo** trong **cùng một JDBC transaction**; lỗi trước commit thì không lưu dở dang.

## 1. Phạm vi và kết quả cần có

**Sau S04, luồng Tạo vận đơn hoạt động thật:** Admin mở menu Vận đơn → nhập thông tin → xem phí dự kiến S02 → nhấn **Lưu** → Service kiểm tra/tính lại phí → lưu đơn và log → trả mã `VD...` và làm mới danh sách.

**Bắt buộc hoàn thành:**

- Có `ShipmentService.create(...)` công khai để `ShipmentPanel` gọi; kiểm tra input, Admin, khách hàng và dịch vụ đang hoạt động.
- Phí cuối **do Strategy S02 tính lại trong transaction**, không lấy nguyên giá từ form.
- `ShipmentDAO.insert(...)` và helper ghi initial log của TV4 dùng **cùng `Connection`**; chỉ `ShipmentService` commit/rollback.
- Đơn mới `CHO_PHAN_CONG`, log đầu tiên `old_status = NULL`, `new_status = CHO_PHAN_CONG`, đúng `admin_id`.
- Nút Lưu hoạt động qua `SwingWorker`; không tạo lặp do nhấn liên tiếp; thông báo thành công **sau commit**.
- Có kiểm thử tạo thành công, rollback, sai dữ liệu, giá thay đổi và GUI thật trên DB S04 riêng.

**Không làm trong S04:** sửa/hủy vận đơn hoàn chỉnh; phân công shipper/xe; Tracking chuyển trạng thái; thanh toán/COD; bốn tab chi tiết S05; bảng/cột SQL mới. Các nút **Sửa/Hủy** chưa có API an toàn vẫn phải khóa/hiện thông báo đang chờ.

**Lưu ý:** S04 DONE **không đồng nghĩa** toàn bộ chức năng Sửa/Hủy của S03 đã DONE. Các nghiệp vụ ấy cần phần việc và test riêng theo đặc tả v1.3.

## 2. Điều kiện bắt đầu và phần có sẵn

Trước khi code, TV3 kiểm tra `git status -sb`, `git fetch origin` và xác nhận **PR S03 đã merge vào `origin/develop`**. Sau đó mới cập nhật `develop` bằng `git pull --ff-only` và dùng nhánh S04 từ nền mới nhất. Không tự reset/stash/clean, không ghi đè việc chưa commit, không tạo thêm worktree. File `ServiceSupport.java` untracked phải được giữ nguyên và không được đưa vào commit.

| Thành phần | Kết quả S01–S03 / việc S04 cần làm |
|---|---|
| `ShipmentDAO.insert(Connection, ...)` | **Đã có**, trả về `Shipment` gồm ID/mã computed. Dùng lại, không viết INSERT thứ hai. |
| `ShipmentService`, `ServiceTypeDAO` | Đã có đọc/tìm và `quoteFee`. Bổ sung create và đọc bảng giá **có khóa** trong transaction. |
| `ShippingFeeStrategy` + Factory | Đã có từ S02. Tái sử dụng, không lặp công thức ở UI/DAO. |
| `ShipmentPanel`, `MainFrame` | Có từ S03. Kết nối nút Lưu, giữ Classic Swing và `AdminSession`. |
| `CustomerDAO.lockById(Connection, id)` | Theo khảo sát Codex đã có; kiểm tra chữ ký thật trước khi gọi. |
| `TrackingService` / `TrackingLogDAO` | Chưa thấy ở thời điểm review. **TV4 tạo phần initial log tối thiểu**, không xây cả T03–T05. |

**Tài liệu đối chiếu:** `Planning_v1.md` mục S04; đặc tả v1.3 mục 5.6; `docs/design/api-contracts.md` **bản mới có `expectedPreviewFee` và `PRICE_CHANGED`**; `data-dictionary.md`; `sql/01_schema.sql` và source hiện tại. Khi chữ ký mẫu khác source, ưu tiên chỉnh cách gọi phù hợp, **không viết lại hàng loạt class**.

## 3. Chia việc rõ TV3 và TV4

| Người | Cần làm | Không làm thay |
|---|---|---|
| **TV3** | `ShipmentService.create`, command nhập nếu cần, validate, đọc/khóa dữ liệu, Strategy, transaction, bật nút Lưu, kiểm thử tích hợp | Không tự INSERT `tracking_logs` ở DAO Shipment |
| **TV4** | `TrackingLogDAO.insert` và helper **ghi log tạo đơn đầu tiên** nhận `Connection` từ TV3; test riêng phần ghi log | Không mở connection thứ hai, không commit/rollback/close connection của TV3 |
| **TV1** | Hỗ trợ build, kiểm tra tích hợp MainFrame/PR khi cần | Không tạo Service/DAO trùng chức năng |

**Hợp đồng gợi ý (chốt tên/chữ ký với source thật trước khi code):**

```java
// TV3: ShipmentService
Shipment create(ShipmentCreateCommand input,
                BigDecimal expectedPreviewFee,
                AdminSession session)
        throws SQLException, ShipmentException;

// TV4: helper dành cho Service, không cho UI tự gọi
void appendInitialLog(Connection conn, int shipmentId,
                      int adminId, String note) throws SQLException;
```

`ShipmentCreateCommand` chỉ chứa các trường form: ID khách gửi, người nhận/điện thoại, địa chỉ lấy/giao, mô tả, cân nặng, ID dịch vụ, COD, ghi chú. **Không** nhận `tracking_code`, trạng thái, `adminId` tự nhập hay phí chốt từ UI. Dùng class/record nhỏ nếu cần, không tạo framework DTO.

TV3 và TV4 thống nhất **một đường ghi tracking duy nhất**: `TrackingService` gọi `TrackingLogDAO` trên connection của caller. `changed_at` để SQL Server sinh bằng default. Nếu helper ghi lỗi, lỗi phải truyền ngược lên `ShipmentService` để rollback.

## 4. Luồng xử lý chuẩn cần triển khai

1. **Validate input thuần Java:** trim, trường bắt buộc, độ dài theo data dictionary, `weightKg > 0`, COD không âm, kiểu `BigDecimal`, preview phí hợp lệ.
2. **Bắt đầu transaction:** mở một JDBC `Connection`, `setAutoCommit(false)`; xác thực phiên/Admin theo convention của dự án.
3. **Đọc và khóa theo thứ tự D06:** `CustomerDAO.lockById(conn, id)` → `ServiceTypeDAO.lockRateById(conn, id)` (bổ sung DAO method này nếu thiếu). Kiểm tra tồn tại, `is_active`, cấu hình bảng giá và giới hạn cân nặng **trên dữ liệu vừa khóa**. Không dùng `quoteFee()` mở connection khác để chốt giá.
4. **Tính phí bằng Strategy S02:** `BigDecimal actualFee`. So sánh bằng `compareTo(expectedPreviewFee)`, không so chuỗi hay số thực `double`.
5. **Nếu phí đã thay đổi:** không INSERT. Kết thúc transaction, trả **`PRICE_CHANGED` + phí mới**. UI hiển thị phí mới và hỏi Admin ngoài transaction; chỉ khi Admin đồng ý mới gửi **lệnh create mới** với preview vừa xác nhận. Nếu từ chối, giữ form.
6. **Nếu phí khớp:** gọi `ShipmentDAO.insert(conn, ...)` đã có; đặt `status=CHO_PHAN_CONG`, `shipping_fee=actualFee`. Lấy `Shipment` và mã `VD...` do SQL Server computed từ ID.
7. **Ghi log trên cùng connection:** `TrackingService.appendInitialLog(conn, shipmentId, adminId, note)`. Log có `old_status=NULL`, `new_status=CHO_PHAN_CONG`, thời gian do DB sinh.
8. **Commit đúng một lần** khi cả hai INSERT xong. Sau khi commit được xác nhận, trả thành công, đóng tài nguyên; UI mới làm mới danh sách.

**Quy tắc rollback:** Mọi lỗi *trước commit* (kể cả `SQLException`, `ShipmentException` **checked**, `RuntimeException`) phải được rollback. Không nuốt lỗi hoặc báo thành công giả. DAO/helper không được tự commit/rollback. Nếu rollback cũng lỗi, giữ lỗi gốc và báo kết quả chưa chắc chắn, không khẳng định đã hoàn tác.

**Khóa dữ liệu:** Dùng cách khóa có chủ đích theo hợp đồng D06 (ví dụ `UPDLOCK` phù hợp ở DAO), giữ đến cuối transaction; không đặt khóa cho mọi truy vấn đọc. **Không** giữ transaction/khóa trong lúc Admin đọc hộp thoại hỏi xác nhận giá.

### Bốn kết quả UI cần phân biệt

| Tình huống | Phản hồi |
|---|---|
| **Lỗi trước commit, rollback xác nhận** | Báo thất bại, giữ form để sửa hoặc thử lại khi thích hợp. |
| **`PRICE_CHANGED`** | Chưa có INSERT. Hiện phí mới, yêu cầu Admin xác nhận và gửi lệnh **mới**. |
| **Đã commit nhưng refresh lỗi** | Báo **đã lưu VD...**, danh sách chưa cập nhật; hướng dẫn **Làm mới**, **không Lưu lại**. |
| **`OUTCOME_UNKNOWN`** do mất xác nhận lúc commit | Không tự thử lại; kiểm tra database/danh sách đơn mới trước. Nếu chưa rõ thì yêu cầu xác minh thủ công. |

Không cần xây framework xử lý lỗi mới. Dùng lỗi/exception convention có sẵn, miễn UI phân biệt được các trường hợp trên. Vì schema không có idempotency key, **không hứa** tự phát hiện chính xác mọi lần tạo đơn khi kết nối mất đúng lúc commit.

## 5. Thứ tự triển khai gọn (S04.0–S04.4)

| Bước | Phụ trách | Việc làm | Đầu ra |
|---|-----|---|---|
| **S04.0** | TV3 | Kiểm tra Git/S03, xác nhận source/API, chốt tên helper và test DB | Có nhánh S04 đúng và hợp đồng thống nhất |
| **S04.1** | TV4 | Tạo `TrackingLogDAO` + helper ghi initial log tối thiểu | Có thể INSERT log bằng caller's Connection |
| **S04.2** | TV3 | Tạo `create(...)`, command nhỏ; khóa customer → service type; tính lại phí; transaction; xử lý lỗi | Tạo đơn + log nguyên tử qua Service |
| **S04.3** | TV3 | Nối form `ShipmentPanel`, SwingWorker, xử lý `PRICE_CHANGED`/commit/refresh | Nút Lưu thật, UI không treo/lưu lặp |
| **S04.4** | TV4 | Test SQL/JDBC/GUI và hồi quy, báo cáo file và giới hạn | Bằng chứng nghiệm thu, sẵn sàng PR |

**File dự kiến:** sửa `ShipmentService.java`, `ServiceTypeDAO.java`, `ShipmentPanel.java`; tái dùng `ShipmentDAO.java`, `CustomerDAO.java`; có thể thêm `ShipmentCreateCommand.java`, `TrackingService.java`, `TrackingLogDAO.java`, 1–2 smoke test. Đây là **dự kiến**, không phải yêu cầu tạo đủ file nếu code hiện tại đã có giải pháp tương đương. Không sửa schema/seed.

## 6. Kế hoạch kiểm thử tối thiểu (10 ca)

**Chỉ chạy test ghi trên database S04 riêng** (ví dụ `CourierManagement_S04_Test_20261118_01`) đã tạo từ `01_schema.sql` + `02_sample_data.sql`. Không ghi vào Demo, S01 Test, C04/C05 hay database của thành viên khác. Ghi rõ tên server/DB; kiểm tra danh sách seed trước test (mặc định mở rộng có **40 shipments**). Đối chiếu số dòng `shipments`/`tracking_logs` trước và sau từng ca.

| ID | Kiểm thử | Kết quả cần đạt |
|---|---|---|
| **T01** | Tạo EXPRESS **2 kg**, bảng giá seed chuẩn | Phí **45.000đ**; đúng 1 shipment + 1 log ban đầu; mã `VD...`, status `CHO_PHAN_CONG`, đúng Admin. |
| **T02** | Log lỗi **sau khi ShipmentDAO đã trả ID** (failpoint trong test) | Rollback; không còn shipment/log test; xác minh bằng connection mới sau rollback. |
| **T03** | Thiếu trường, cân nặng `<= 0`, COD âm | Từ chối; không INSERT. |
| **T04** | Vượt `max_weight_kg` (ví dụ SAME_DAY **6 kg**) | Từ chối; không INSERT. |
| **T05** | Customer/service không tồn tại hoặc inactive; Admin/session không hợp lệ | Từ chối; không INSERT; nếu cần thay trạng thái chỉ làm trên S04 test và khôi phục. |
| **T06** | Preview phí cũ sau khi đổi bảng giá trong S04 test | `PRICE_CHANGED` + phí mới; **0 shipment/0 log**. Xác nhận rồi gửi lệnh mới sẽ lưu đúng giá mới. Khôi phục bảng giá fixture. |
| **T07** | Ghi `notes=NULL`, `cod_amount=0`; tạo đơn hợp lệ | Đọc lại đúng NULL/0; mã `VD` do SQL Server sinh. |
| **T08** | Thử lỗi nghiệp vụ/SQL sau khi bắt đầu transaction | Rollback được, không mất lỗi gốc và không lưu dở dang. |
| **T09** | Bấm Lưu liên tiếp và mô phỏng **refresh lỗi sau commit** | Không gửi hai lần từ cùng form; nếu refresh lỗi vẫn báo **đã lưu**, không ghi lại. |
| **T10** | Smoke kết quả commit không chắc chắn + hồi quy S01–S03 | UI không auto retry khi `OUTCOME_UNKNOWN`; Maven Verify, smoke S01/S02/S03 phù hợp PASS (ghi rõ thứ thực chạy). |

**Cách test an toàn:** Với T02, cần biết ID đã INSERT rồi mới kích hoạt failpoint cho log, rollback và xác minh từ connection khác. Test dữ liệu đã commit chỉ ở DB S04 riêng; lưu ID để đối chiếu, không sửa/xóa seed. T05–T06 chụp giá/trạng thái fixture trước và **khôi phục** sau kiểm thử. `OUTCOME_UNKNOWN` có thể kiểm tra bằng **mô phỏng có kiểm soát**, không cần cố tình ngắt SQL Server thật. Không tự xóa cả DB để dọn test.

## 7. Tiêu chí nghiệm thu S04 (Definition of Done)

- [ ] S03 đã merge vào `develop`; nhánh S04 bắt đầu từ nền mới nhất, các file local chưa commit không bị ảnh hưởng.
- [ ] TV3–TV4 chốt và dùng **một** helper initial log; TV4 sở hữu INSERT `tracking_logs`.
- [ ] `ShipmentService.create` dùng đúng `AdminSession`, input hợp lệ, **customer/service active**, Strategy S02, khóa theo D06; giá preview đổi thì báo `PRICE_CHANGED` và **không ghi**.
- [ ] Thành công: **1 shipment + 1 log** được commit cùng transaction; log `NULL → CHO_PHAN_CONG`, phí/ID/mã `VD...` đúng.
- [ ] Lỗi trước commit: rollback, không có shipment mồ côi; xử lý checked `ShipmentException` và SQLException.
- [ ] UI Lưu qua SwingWorker; chỉ báo đã lưu sau commit, phân biệt refresh lỗi và `OUTCOME_UNKNOWN`.
- [ ] 10 ca kiểm thử lõi được thực hiện/đánh dấu PASS–FAIL–NOT RUN trung thực trên DB riêng; Maven Verify và smoke hồi quy phù hợp được ghi rõ.
- [ ] Không phụ thuộc file `ServiceSupport.java` untracked; biên dịch được khi file đó không có; không thêm bảng/cột, không làm hỏng C03–C05, S01–S03.
- [ ] Có báo cáo: file thay đổi, API, DB test, các kết quả, phần chưa làm. **Không tự commit/push/merge** nếu chủ dự án chưa đồng ý.

## 8. Bàn giao cho TV3 và kiến thức cần hiểu

**TV3 báo cáo ngắn gọn:** (1) Git và file đã sửa; (2) chữ ký API tạo đơn/helper TV4; (3) cách quản lý transaction; (4) kết quả 10 test, Maven Verify, smoke/GUI; (5) ảnh/chứng cứ UI nếu có; (6) rủi ro/giới hạn, nhất là chưa có Sửa/Hủy và `OUTCOME_UNKNOWN`; (7) trạng thái sẵn sàng PR. TV4 xác nhận initial log dùng cùng Connection và không tự commit.

**Để bảo vệ OOP + Database, TV3 cần giải thích được:** Vì sao UI không tự tính/ghi giá? Vì sao Strategy S02 tính phí nhưng Service chốt phí? Vì sao hai INSERT dùng cùng Connection? Khi ghi log lỗi thì rollback giúp gì? Vì sao `tracking_code` không tự sinh bằng `COUNT(*)+1`?

**Sau S04:** S05 làm chi tiết vận đơn. Sửa/hủy an toàn của S03 là phần còn mở, phải được lên việc/kiểm thử riêng theo quy tắc trạng thái và assignment; **không âm thầm bật hai nút này**.

---

**Nguyên tắc xuyên suốt:** Gọn để sinh viên triển khai, nhưng không bỏ transaction, tính phí đúng, lịch sử khởi tạo, và các quy tắc an toàn đã chốt trong D06.
