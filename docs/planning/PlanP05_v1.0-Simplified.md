# COURIER MANAGEMENT SYSTEM v1.3
## P05 — ĐỐI SOÁT COD THEO SHIPPER VÀ NGÀY ADMIN GHI NHẬN THU

> **Phiên bản:** 1.0 — 22/11/2026  
> **Phụ trách:** TV4 (Payment/COD).  
> **Công nghệ:** Java 21, Maven, Java Swing Classic, JDBC, Microsoft SQL Server.  
> **Hình thức:** Một lượt triển khai P05 + smoke offline; một lượt nghiệm thu JDBC chỉ đọc + GUI; một PR sau nghiệm thu.  
> **Thư mục triển khai:** `E:\Projects\Courier-C05-Final`.  
> **Nhánh mục tiêu:** `feature/p05-cod-reconciliation`.  
> **Trạng thái:** KẾ HOẠCH; không phải báo cáo code P05 đã hoàn thành.

---

## 1. Điều kiện bắt đầu và tài liệu chuẩn

### 1.1. Git baseline — kiểm tra trước khi code

1. Kiểm tra `git status -sb`, nhánh và `git fetch origin`; **không làm mất các thay đổi tracked/untracked**.
2. P03 + P04 hiện mới được báo cáo `APPROVED FOR COMMIT`, **chưa có bằng chứng trong hội thoại rằng đã commit, push và merge vào `origin/develop`**. Phải kiểm chứng `origin/develop` đã chứa `recordCodRemittanceBatch`, tab Nộp COD, và smoke P03/P04 mới nhất. P01/P02 cũng phải hiện diện.
3. Nếu P03/P04 chưa được merge: **BLOCKED: P03_P04_BASE_NOT_READY**. Không bắt đầu P05 trên `develop` cũ, không tự cherry-pick/rebase/merge, không tự đưa các thay đổi chưa commit của P03/P04 vào nhánh mới.
4. Khi `origin/develop` đủ code, làm việc trong chính thư mục `Courier-C05-Final`: đồng bộ `develop` theo fast-forward nếu an toàn rồi tạo nhánh `feature/p05-cod-reconciliation` từ `develop` đã đồng bộ. Không cần tạo worktree mới.
5. Giữ nguyên các file kế hoạch untracked và `ServiceSupport.java` đang có; không `git add .`, `git add -A`, `git clean`, `git reset --hard`, force push hoặc stash tùy tiện.

### 1.2. Đọc/đối chiếu trước khi chỉnh source

- `docs/specifications/Courier_Management_System_Project_Description_v1.3_SQLServer.md`: mục Payment/COD, tab Đối soát COD, quy tắc ngày, ví dụ đối soát.
- `docs/design/api-contracts.md` (D06): `CodReconciliationFilter`, `CodReconciliationView`, `CodRow`, `MissingCodRow`; `PaymentService.getCodReconciliation(filter)`; xử lý lỗi và hợp đồng Service/DAO.
- `docs/design/data-dictionary.md` (D04): `payments`, `shipments`, `assignments`, `tracking_logs`.
- `sql/01_schema.sql` và constraints thực tế: xác minh bảng/cột/kiểu/unique thay vì đoán.
- `docs/planning/CLASS_OWNERSHIP.md` nếu có; Implementation Plan v1.0, Stage 6 P05.
- Source hiện hành sau P01–P04: `PaymentDAO`, `PaymentService`, `PaymentPanel`, models/DTOs, `AssignmentDAO`, `ConnectionFactory`, `AdminSession`, S05 payment summary và các smoke.

Nếu vị trí/tên tài liệu trong repository khác, tìm file tương đương. Nếu có mâu thuẫn về thiết kế, dừng và báo cáo; không tự sửa schema.

---

## 2. Mục tiêu và ngoài phạm vi

**P05 = báo cáo đối soát COD chỉ đọc theo shipper + kỳ Admin ghi nhận `COD_COLLECTED`.**

Các kết quả cần có:

1. Bảng chi tiết các vận đơn **đã ghi nhận COD_COLLECTED**, với ngày ghi nhận, shipper lịch sử, số đã thu, số đã nộp, số còn phải nộp và ngày nộp.
2. Tổng theo cùng tập dòng lọc: `totalCollected`, `totalRemitted`, `totalPending`.
3. Bộ lọc shipper và **từ ngày–đến ngày của `COD_COLLECTED.recorded_at` (bao gồm cả hai ngày)**.
4. Danh sách riêng **Đã giao nhưng chưa xác nhận thu COD**, không cộng vào tổng đối soát, có nhãn rõ ràng về ý nghĩa kỳ ngày.
5. Tab **Đối soát COD** trong `PaymentPanel` hiện tại; hiển thị đầy đủ ở MainFrame 1100×700, tải bất đồng bộ bằng `SwingWorker`, không đóng băng EDT.
6. Smoke offline + JDBC SELECT thực tế + GUI thực tế; tuyệt đối không cần ghi thêm payment chỉ để nghiệm thu P05.

**Không làm:**

- P06 Dashboard/ReportPanel/báo cáo tổng hợp doanh thu và hiệu suất; không tạo `ReportService` chỉ vì P05 nếu project chưa cần.
- INSERT/UPDATE/DELETE; không cho sửa/xóa/reverse payment; không thực hiện nộp COD trong tab đối soát (tab Nộp COD của P03 tiếp tục xử lý ghi).
- Bảng `cod_reconciliation`/`payment_batches`, cột dư nợ, stored procedure hay schema migration.
- Thanh toán COD trực tiếp về chi nhánh, COD một phần, hoàn phí, xuất Excel/PDF, biểu đồ, phân quyền mới, multi-tenant.
- Kiểm thử deadlock/commit uncertainty có chủ đích trên SQL Server thật; thuộc giai đoạn kiểm thử tích hợp sau.

---

## 3. Bất biến nghiệp vụ, công thức và kỳ lọc

### 3.1. Nguồn sự thật

- **COD đã thu:** `payments` với `transaction_type='COD_COLLECTED'`.
- **COD đã nộp:** `payments` với `transaction_type='COD_REMITTED'` của **cùng shipment** (và phải khớp `assignment_id` với khoản đã thu).
- **Shipper:** `assignments.shipper_id` của **`COD_COLLECTED.assignment_id`**, liên kết với shipment giao thành công (`assignments.status='COMPLETED'`, `end_reason='DELIVERED'`). **Không dùng shipper đang quản lý xe hiện tại hoặc assignment cũ bất kỳ.**
- **Kỳ thu COD:** `COD_COLLECTED.recorded_at` do SQL Server tạo khi Admin xác nhận, không phải `COD_REMITTED.recorded_at`, không phải ngày giao hàng.
- **Thời điểm đã nộp:** `COD_REMITTED.recorded_at` nếu có; hiển thị để xem lịch sử, **không lọc theo ngày nộp** khi xác định kỳ thu COD.
- **Tiền:** `DECIMAL(12,0)` SQL Server ↔ `BigDecimal` Java; không tính tiền bằng `double`/`float`.

### 3.2. Công thức cho từng đơn

```
collected = COD_COLLECTED.amount
remitted  = COD_REMITTED.amount, nếu chưa có thì 0
pending   = collected - remitted
```

P03 quy định nộp **toàn bộ** một lần, nên dữ liệu hợp lệ có `remitted=0` hoặc `remitted=collected`, và `pending` chỉ là `collected` hoặc `0`. **Không viết P05 thành cơ chế nộp một phần**.

Tổng đối soát tính trên các dòng của **tập COD_COLLECTED đã lọc**:

```
totalCollected = SUM(collected)
totalRemitted  = SUM(remitted)
totalPending   = totalCollected - totalRemitted
```

Tổng phải khớp bảng; danh sách rỗng → 0/0/0, không NULL/NaN. Nếu dữ liệu bất thường (`remitted > collected`, khác assignment/shipper, trùng khoản thu/nộp trái quy tắc), báo lỗi dữ liệu hoặc cảnh báo rõ; **không làm tròn, bỏ qua hoặc âm thầm sửa payment**.

### 3.3. Kỳ ngày

- Nếu người dùng nhập **Từ 17/11/2026 – Đến 17/11/2026**, phải bao gồm mọi `COD_COLLECTED.recorded_at` trong ngày 17/11/2026.
- Truy vấn sargable: `collected.recorded_at >= startOfFrom` và `< startOfDay(to + 1)`; **không lọc bằng `CAST(collected.recorded_at AS DATE)` trên cột trong WHERE** nếu không cần.
- Đầu vào UI có thể là `LocalDate`, parse nghiêm ngặt ngày Việt Nam; `from <= to`, khoảng không hợp lệ → validation, không query.
- Đồng bộ quy ước đồng hồ SQL Server của hệ thống demo (`SYSDATETIME()`, giờ Việt Nam tại máy DB). Không tự chuyển timezone/UTC bừa bãi. `DATETIME2(0)` không mang timezone.
- Có thể cho bộ lọc **Tất cả shipper** nếu UI/source đang hỗ trợ gọn nhẹ; khi chọn một shipper thì áp dụng theo assignment lịch sử. Mặc định kỳ tháng hiện tại hoặc khoảng phù hợp, nhưng phải hiển thị rõ giá trị mặc định và có thể chỉnh ngày.
- Bộ lọc thay đổi không được làm biến đổi bản ghi payment đã lưu; các tổng phải được tính lại từ đúng query kết quả, không cộng dồn vào dữ liệu UI cũ.

### 3.4. Không nhầm COD với doanh thu

- `SHIPPING_FEE` mới là khoản phí vận chuyển chi nhánh đã thu.
- `COD_COLLECTED` và `COD_REMITTED` chỉ là các mốc **tiền thu hộ và tiền shipper đã nộp**, **không phải doanh thu**.
- Không cộng `SHIPPING_FEE` vào `totalCollected`, `totalRemitted`, `totalPending`.

### 3.5. Vận đơn đã giao nhưng chưa xác nhận thu COD

- Điều kiện: `shipments.status='DA_GIAO'`, `shipments.cod_amount>0`, có assignment `COMPLETED/DELIVERED` đúng shipment, **chưa có payment `COD_COLLECTED`**.
- Hiển thị **riêng** dưới nhãn “Đã giao — Chưa xác nhận thu COD” (mã đơn, shipper từ assignment DELIVERED, COD phải thu, ngày giao nếu sẵn có).
- **Không cộng** các đơn này vào tổng COD đã thu, đã nộp hoặc còn phải nộp. Chúng chưa được xác nhận thu nên không được diễn giải là khoản shipper đang giữ.
- Vì đơn này **không có `COD_COLLECTED.recorded_at`**, không được áp bộ lọc kỳ thu lên chúng theo cách giả tạo. MVP đề xuất danh sách riêng theo shipper **không lọc ngày thu** và hiển thị dòng chú thích: “Danh sách chưa xác nhận thu COD không áp dụng bộ lọc kỳ thu bên trên.” Nếu cần lọc ngày giao thì dùng một bộ lọc **Ngày giao** riêng, không tráo ý nghĩa kỳ thu; tránh mở rộng P06 không cần thiết.

---

## 4. Ví dụ nghiệm thu trên dữ liệu đã báo cáo (chỉ làm kỳ vọng, phải SELECT lại)

Theo snapshot đọc từ SQL Server ngày 22/11/2026, shipper 1 có:

| Vận đơn | Thu COD | Ngày `COD_COLLECTED` | COD_REMITTED | Chưa nộp |
|---|---:|---|---:|---:|
| `VD39` | 120.000 | 17/11/2026 | 120.000 — payment #13 | 0 |
| `VD40` | 121.000 | 17/11/2026 | 0 | 121.000 |
| `VD1050` | 12.000 | 22/11/2026 | 12.000 — payment #14 | 0 |

| Bộ lọc shipper 1 | Đã thu | Đã nộp | Còn phải nộp |
|---|---:|---:|---:|
| 17/11/2026 → 17/11/2026 | 241.000 | 120.000 | 121.000 |
| 22/11/2026 → 22/11/2026 | 12.000 | 12.000 | 0 |
| 17/11/2026 → 22/11/2026 | 253.000 | 132.000 | 121.000 |

**Chứng minh trọng tâm:** VD39 được thu ngày 17/11 và nộp về sau vẫn tính 120.000 **đã nộp** trong kết quả kỳ **thu 17/11**. VD40 nằm cùng kỳ nhưng chưa nộp nên còn phải nộp 121.000. Ngày thu VD1050 là 22/11; không bị gộp vào kỳ 17/11.

Các số trên **không được hardcode** vào ứng dụng/smoke; là oracle nghiệm thu trên snapshot hiện có. Nếu trạng thái DB thay đổi, cập nhật kỳ vọng từ SELECT thực tế trước khi đánh giá PASS/FAIL.

---

## 5. Thiết kế tối thiểu theo lớp

### 5.1. `PaymentDAO` (READ-ONLY)

Bổ sung truy vấn `findCodReconciliationRows(...)` (hoặc đặt tên khớp convention đang có):

- Tham số: optional `shipperId`, `fromRecordedDate`, `toRecordedDate` (inclusive), `Connection` nếu DAO đang theo pattern nhận connection.
- Bắt đầu từ `COD_COLLECTED c`, JOIN `shipments s`, JOIN `assignments a ON a.assignment_id=c.assignment_id AND a.shipment_id=c.shipment_id`, JOIN `shippers sh`, LEFT JOIN `COD_REMITTED r ON r.shipment_id=c.shipment_id`.
- **Không** đặt điều kiện `r.recorded_at BETWEEN ...` vì như vậy làm rớt khoản nộp ngày B khỏi kỳ thu ngày A.
- **Không** lọc `r` ở WHERE vì LEFT JOIN sẽ biến thành INNER JOIN, làm mất đơn chưa nộp.
- Ưu tiên không tính tổng từ JOIN với `tracking_logs`: có thể nhân số dòng nếu một đơn có nhiều log. Chỉ join ngày giao khi cần bằng subquery đã gộp một dòng/đơn.
- Phải có `c.payment_id`, `c.assignment_id`, `c.amount`, `c.recorded_at`, shipment code, `a.shipper_id`, tên shipper; `r.payment_id`, `r.assignment_id`, `r.amount`, `r.recorded_at` (nullable).
- Kiểm tra nếu `r.assignment_id != c.assignment_id` (không được làm mất lỗi bằng điều kiện JOIN che giấu); báo bất thường dữ liệu thay vì coi là “chưa nộp”.
- Sort ổn định: `c.recorded_at`, `c.payment_id` (hoặc chiều giảm, thống nhất và nêu rõ).
- `PreparedStatement`; không ghép chuỗi người dùng vào SQL. Không thực hiện DML.

**Phác thảo SQL để định hướng, cần kiểm tra schema trước khi áp dụng:**

```sql
SELECT s.shipment_id, s.tracking_code,
       c.payment_id AS collected_payment_id,
       c.assignment_id AS collected_assignment_id,
       c.amount AS collected_amount,
       c.recorded_at AS collected_at,
       a.shipper_id, sh.name AS shipper_name,
       r.payment_id AS remitted_payment_id,
       r.assignment_id AS remitted_assignment_id,
       r.amount AS remitted_amount,
       r.recorded_at AS remitted_at
FROM payments AS c
JOIN shipments AS s ON s.shipment_id = c.shipment_id
JOIN assignments AS a
  ON a.assignment_id = c.assignment_id AND a.shipment_id = c.shipment_id
JOIN shippers AS sh ON sh.shipper_id = a.shipper_id
LEFT JOIN payments AS r
  ON r.shipment_id = c.shipment_id AND r.transaction_type = 'COD_REMITTED'
WHERE c.transaction_type = 'COD_COLLECTED'
  AND c.recorded_at >= ?
  AND c.recorded_at < ?
  -- AND a.shipper_id = ?   (chỉ khi chọn shipper cụ thể)
ORDER BY c.recorded_at, c.payment_id;
```

- Param 1: đầu ngày `from`, param 2: **đầu ngày kế tiếp `to`** (exclusive) do Java tính; không inject SQL ngày từ textbox.
- Trạng thái `COMPLETED/DELIVERED` cần được đối chiếu/validate; nếu dữ liệu thu COD không nhất quán thì báo bất thường, không âm thầm loại khỏi tổng.
- Với LEFT JOIN, đọc NULL `r.payment_id` đúng kiểu; không coi 0 là payment ID thật.

**Truy vấn riêng cho missing COD** (ưu tiên reuse DAO read P02 nếu kết quả đúng):

- `s.status='DA_GIAO' AND s.cod_amount>0`.
- Có assignment `COMPLETED/DELIVERED` theo shipment (đúng dữ liệu lịch sử).
- `NOT EXISTS (SELECT 1 FROM payments c WHERE c.shipment_id=s.shipment_id AND c.transaction_type='COD_COLLECTED')`.
- Shipper lịch sử từ assignment đã giao; không từ xe hiện tại.
- Không thêm transaction, log, payment.

### 5.2. `PaymentService` (READ-ONLY)

Theo D06:

```java
CodReconciliationView getCodReconciliation(CodReconciliationFilter filter)
```

Có thể thêm phương thức đọc danh sách chưa xác nhận COD nếu chưa có API phù hợp, theo convention code hiện tại. Tránh tạo Service riêng chỉ để cộng số.

Service chịu trách nhiệm:

1. Validate `shipperId` nếu chọn cụ thể, `from`/`to` không NULL nếu UI yêu cầu, `from <= to`; xử lý ngày không hợp lệ.
2. Gọi DAO trên DB, nhận danh sách một dòng trên mỗi `COD_COLLECTED`.
3. Đối chiếu `r.amount == c.amount`, `r.assignment_id == c.assignment_id`; dữ liệu không đúng thì thông báo rõ, không báo số liệu đáng tin cậy giả.
4. Tính tổng bằng `BigDecimal.ZERO` và phép `add/subtract`, không tin tổng tính từ các dòng UI có thể đã bị sort/filter cục bộ.
5. Đóng Connection đúng convention DAO/Service hiện tại, không giữ connection lúc render GUI.
6. Trả `loadedAt`/thời điểm tải và nhãn kỳ thu rõ ràng. Dữ liệu báo cáo phản ánh DB tại **thời điểm tải**, không mặc định cập nhật liên tục.
7. Thông báo lỗi query mà không phá kết quả trước đó theo kiểu khiến người dùng tưởng dữ liệu mới là mới; dùng nhãn “Lỗi tải/ dữ liệu cũ” nếu còn hiển thị dữ liệu cũ.

**View/DTO tối thiểu theo D06** (reuse class/record nếu đã có, không tạo lớp trùng):

- `CodReconciliationFilter`: `shipperId`, `fromRecordedDate`, `toRecordedDate`.
- `CodRow`: `shipmentId`, `trackingCode`, `assignmentId`, `shipperId`, `shipperName`, `collectionRecordedAt`, `collectedAmount`, `remittanceRecordedAt`, `remittedAmount`, `pendingAmount`; có thể bổ sung các payment ID cần đối chiếu.
- `CodReconciliationView`: `rows`, `totalCollected`, `totalRemitted`, `totalPending`, `loadedAt`, mô tả kỳ lọc.
- `MissingCodRow`: `shipmentId`, `trackingCode`, shipper từ assignment DELIVERED, `deliveredAt` (nếu xác định được chính xác), `codAmount`; **không có ngày ghi nhận thu**.

Không ghi `collected_amount`, `remitted_amount` vào DB ngoài `payments` và không thêm `is_remitted` vào shipment.

### 5.3. `PaymentPanel` — thêm tab thứ tư “Đối soát COD”

**Lưu ý:** Đặc tả ban đầu mô tả 3 tab khi nghiệp vụ chưa tách P03; sau P03 `PaymentPanel` thực tế đã có tab Nộp COD. Thêm tab P05 như tab **thứ tư**; không phá 3 tab cũ.

Gợi ý bố cục Classic Swing:

```text
┌───────────────────────────────────────────────────────────────────────────┐
│ [Phí vận chuyển] [Thu COD] [Nộp COD] [Đối soát COD]                     │
├───────────────────────────────────────────────────────────────────────────┤
│ Shipper: [Tất cả / chọn shipper]    Từ: [dd/MM/yyyy]  Đến: [dd/MM/yyyy] │
│ [Xem đối soát]  [Làm mới]                                          ... │
│ Kỳ thu: Ngày ADMIN GHI NHẬN COD_COLLECTED — không phải ngày nộp COD     │
├───────────────────────────────────────────────────────────────────────────┤
│ Mã đơn | Ngày thu | Shipper | Đã thu | Đã nộp | Còn nộp | Ngày nộp       │
│ ...                                                                       │
├───────────────────────────────────────────────────────────────────────────┤
│ COD đã thu: xxx   COD đã nộp: yyy   COD còn phải nộp: zzz               │
├───────────────────────────────────────────────────────────────────────────┤
│ ĐÃ GIAO — CHƯA XÁC NHẬN THU COD (danh sách riêng, không thuộc kỳ thu)    │
│ Mã đơn | Shipper giao | COD phải thu | Ngày giao (nếu có)               │
└───────────────────────────────────────────────────────────────────────────┘
```

**Chi tiết UI:**

- `JTable` chỉ đọc, `DefaultTableModel.isCellEditable=false`, số tiền có dấu phân cách VND, ngày/giờ nhất quán.
- Dùng `BorderLayout`, `JSplitPane` hoặc hai panel dọc có `JScrollPane`; **không** ép mọi thành phần vào một FlowLayout dài để tránh nút bị khuất ở **1100×700**.
- Hai bảng có header rõ, danh sách missing COD phân biệt với “còn phải nộp”. Tổng luôn dựa vào tập dòng của DAO/Service filter, không phụ thuộc user sort JTable.
- Khi đổi filter, nút Xem đối soát chạy `SwingWorker`; cập nhật dữ liệu trên EDT trong `done()`, trạng thái loading/empty/error rõ ràng, không block UI.
- Không kích hoạt lại các lỗi cũ: `OUTCOME_UNKNOWN` của tab ghi tiền chỉ được giải phóng bằng **refresh đúng tab**; **refresh Đối soát COD không được giải khóa ghi** ở bất cứ tab P01/P02/P03 nào.
- P05 không có nút ghi tiền và **không thực hiện retry giao dịch**.
- Nếu danh sách P05 tải thất bại, giữ nguyên trạng thái tab ghi và không khẳng định các khoản đã nộp/chưa nộp theo dữ liệu stale.
- Có thể nhấn vào mã đơn để mở chi tiết S05 **nếu đã có khả năng reuse an toàn**, không phát triển navigation mới phức tạp.

---

## 6. Kiểm thử offline — bắt buộc trước JDBC

Tạo smoke nhỏ, ví dụ:

- `src/test/java/com/courier/service/PaymentReconciliationSmoke.java`
- `src/test/java/com/courier/ui/PaymentReconciliationPanelSmoke.java`

Tận dụng pattern smoke của P01–P04, không tạo test framework mới.

### 6.1. Test logic (Service/DAO giả lập)

| ID | Tình huống | Kỳ vọng |
|---|---|---|
| R01 | Không có dòng hợp lệ | Rows rỗng, totals = 0/0/0 |
| R02 | Thu 120k, chưa nộp | 120k/0/120k |
| R03 | Thu 120k, đã nộp toàn phần | 120k/120k/0 |
| R04 | 3 dòng hỗn hợp | Tổng khớp từng dòng và `totalPending = totalCollected-totalRemitted` |
| R05 | Thu ngày A, nộp ngày B | Lọc kỳ thu ngày A vẫn tính khoản đã nộp ở ngày B |
| R06 | Nộp ngày A, thu ngày B (nếu dữ liệu bất thường) | Không lọc theo ngày nộp, cảnh báo bất nhất nếu có |
| R07 | Lọc shipper | Dùng shipper của `COD_COLLECTED.assignment_id`, không dùng shipper hiện tại |
| R08 | Đổi shipper/xe sau giao | Báo cáo shipper lịch sử không đổi |
| R09 | Khoảng một ngày và giờ cuối ngày | Đủ dòng 00:00:00 đến 23:59:59 của ngày đã chọn |
| R10 | `from > to`, format ngày sai | Validation, không gọi DAO |
| R11 | Remittance sai amount/assignment | Phát hiện bất nhất, không báo tổng tưởng như hợp lệ |
| R12 | SHIPPING_FEE và các payment khác | Không bị cộng vào COD |
| R13 | Đã giao nhưng thiếu COD_COLLECTED | Vào bảng riêng, không cộng totalCollected/totalPending |
| R14 | Hai assignment do từng bỏ gán | Gán đúng shipper DELIVERED mà COD_COLLECTED tham chiếu |

### 6.2. Test GUI headless / offline

| ID | Tình huống | Kỳ vọng |
|---|---|---|
| U01 | Tab Đối soát COD được mở | Tải bất đồng bộ đúng một lần, không kẹt busy |
| U02 | Đổi lọc shipper/ngày | Query dùng bộ lọc mới, không hiển thị total cũ như kết quả mới |
| U03 | Sort JTable / chọn dòng | Tổng không tự đổi theo lựa chọn, không lệch shipment ID |
| U04 | Danh sách rỗng | Thông điệp rỗng và total 0 |
| U05 | Query lỗi | Báo lỗi, không mở khóa ghi của tab khác |
| U06 | Chuyển nhanh giữa 4 tab | Không rơi first-load và không kẹt SwingWorker |
| U07 | Size 1100×700 | Filter, bảng, ba tổng và phần missing đều truy cập được (cuộn nếu cần) |
| U08 | Đối soát không ghi payment | Không có đường gọi `INSERT`/`recordCodRemittanceBatch` từ tab P05 |

Chạy `mvn clean verify` bằng JDK 21; smoke P01–P04 + P05; `git diff --check`. Kết quả ghi số kiểm tra thực tế, không tự đặt PASS nếu chưa chạy.

---

## 7. Nghiệm thu JDBC (SELECT) + GUI thật

### 7.1. Preflight read-only

- Xác minh `ConnectionFactory.getConnection()` đến **`LAPTOP-ANHCCB9R:1433` / `CourierManagement_S01_Test_20261117_01`**. Đây là môi trường test người dùng đã chọn, không phải mặc định ghi lên server khác.
- Đọc snapshot thật hiện tại: đếm shipments, assignments, tracking_logs, payments; thống kê COD_COLLECTED, COD_REMITTED.
- Không chạy smoke JDBC tạo fixture và không ghi `COD_REMITTED` mới. Có thể SELECT các payment #7, #8, #12, #13, #14 và assignment #20, #21, #27 để đối chiếu nếu chúng còn tồn tại.
- Nếu dữ liệu đã đổi so với báo cáo ngày 22/11, **không coi đó là lỗi source**; so sánh lại kỳ vọng với DB mới.

### 7.2. Bộ nghiệm thu tích hợp, ưu tiên không DML

1. `shipper=1`, 17/11/2026 đến 17/11/2026: kỳ vọng theo snapshot = **thu 241.000; nộp 120.000; còn 121.000**.
2. `shipper=1`, 22/11/2026 đến 22/11/2026: **12.000; 12.000; 0**.
3. `shipper=1`, 17/11/2026 đến 22/11/2026: **253.000; 132.000; 121.000**.
4. Kiểm tra VD39 vẫn được ghi đã nộp cho kỳ **thu 17/11**, mặc dù ngày nộp khác ngày thu (nếu SELECT xác nhận ngày nộp thực sự sau ngày 17/11).
5. Lọc shipper khác / kỳ không có dữ liệu: không lẫn shipper và tổng = 0 khi rỗng.
6. Bảng missing COD: đối chiếu danh sách qua SELECT; không cộng những đơn này vào các tổng.
7. So sánh tổng Service/DAO, JTable và SQL trên cùng filter; chỉ hiển thị trạng thái “đã tải” sau khi có kết quả.
8. GUI MainFrame 1100×700: 4 tab, ô lọc, nút, bảng, tổng và danh sách missing truy cập được; chuyển tab không ảnh hưởng giao dịch.
9. Đối chiếu S05 cho VD39, VD40, VD1050: lịch sử payment khớp đối soát (nếu S05 có tab thanh toán).
10. Snapshot số bản ghi/hashes trước–sau để khẳng định **không DML**. P05 là read-only, không cần phê duyệt ghi.

**Lưu ý:** Kết quả JDBC thật phải được đọc từ database trước khi kết luận. Không hardcode ba khoản VD39/VD40/VD1050 vào query/report.

---

## 8. Đầu ra và phạm vi file kỳ vọng

| Thành phần | Kỳ vọng thay đổi |
|---|---|
| `PaymentDAO.java` | Thêm query đối soát + đọc missing COD (nếu chưa có chức năng tương đương) |
| `PaymentService.java` | Service `getCodReconciliation(filter)` và tổng hợp/validation; đọc missing nếu cần |
| `PaymentPanel.java` | Thêm tab thứ tư, bộ lọc, hai bảng/tổng, `SwingWorker` |
| DTO/View | Dùng classes sẵn có hoặc thêm DTO tối thiểu theo D06; không nhân đôi model |
| `PaymentReconciliationSmoke.java` | Smoke Service/DAO giả lập |
| `PaymentReconciliationPanelSmoke.java` | Smoke Swing headless |
| Docs (nếu có yêu cầu) | Cập nhật README/ghi chú P05 cực ngắn; không tự sửa đặc tả đã chốt |

**Không chỉnh:** `MainFrame` nếu đã có `PaymentPanel` qua CardLayout, `ShipmentService`, `TrackingService`, `DispatchService`, schema/seed, `ReportPanel` P06, `ServiceSupport.java` untracked không liên quan.

### Definition of Done (P05)

- [ ] Đúng baseline `origin/develop` chứa P01–P04 đã merge; P05 ở nhánh riêng trên `Courier-C05-Final`.
- [ ] Kỳ ngày lọc `COD_COLLECTED.recorded_at` inclusive; ngày nộp không chi phối việc lọc.
- [ ] Shipper từ assignment của khoản COD thu; không từ xe/current assignment.
- [ ] Tất cả dòng và tổng chính xác, kể cả chưa nộp, và không coi COD là doanh thu.
- [ ] Danh sách đã giao/chưa xác nhận COD riêng, không cộng vào các tổng.
- [ ] GUI Swing Classic đọc được ở 1100×700, không kẹt EDT hay mở khóa sai tab.
- [ ] Maven verify + các smoke liên quan PASS, diff sạch.
- [ ] JDBC SELECT + GUI thực tế PASS theo snapshot được xác minh; không làm thay đổi dữ liệu SQL.
- [ ] Chỉ commit file P05 sau nghiệm thu; PR `feature/p05-cod-reconciliation` → `develop` không lẫn file cũ.

---

## 9. Prompt giao Codex — triển khai code P05 trong một lượt

> Có thể copy toàn bộ khối dưới đây vào Codex. Chỉ triển khai và kiểm thử offline; JDBC/GUI nghiệm thu ở lượt tiếp theo sau khi code READY.

```text
Tiếp tục Courier Management System v1.3, Giai đoạn 6 — P05 (COD Reconciliation).

Thư mục duy nhất: E:\Projects\Courier-C05-Final.
Đọc kỹ docs/planning/PlanP05_v1.0-Simplified.md và các tài liệu spec v1.3, D04, D06, Implementation Plan.

1. KIỂM TRA BASELINE TRƯỚC KHI CODE
- Kiểm tra git status, branch, origin/develop.
- P03/P04 cần đã commit, push và merge vào origin/develop, bao gồm batch COD + tab Nộp COD + smoke; đồng thời có P01/P02 mới nhất.
- Nếu chưa merge P03/P04, kết luận BLOCKED: P03_P04_BASE_NOT_READY. Không tự merge/cherry-pick/stash/reset hay viết đè thay đổi chưa commit.
- Khi đủ điều kiện, đồng bộ develop bằng fast-forward an toàn rồi tạo nhánh feature/p05-cod-reconciliation ngay tại Courier-C05-Final. Không tạo thư mục/worktree mới.
- Bảo vệ các file untracked kế hoạch/ServiceSupport.java hiện có.

2. TRIỂN KHAI P05 CHỈ ĐỌC
- PaymentDAO: truy vấn COD_COLLECTED + LEFT JOIN COD_REMITTED; shipper là assignment.shipper_id của COD_COLLECTED. Kỳ ngày dùng COD_COLLECTED.recorded_at, bao gồm from/to, không lọc ngày COD_REMITTED.
- PaymentService: getCodReconciliation(filter); tính collected/remitted/pending bằng BigDecimal. Phát hiện payment bất nhất; không âm thầm che giấu.
- UI: thêm tab thứ tư Đối soát COD trong PaymentPanel: filter shipper, ngày thu từ/đến, bảng từng đơn, tổng thu/nộp/còn nộp, danh sách riêng đơn DA_GIAO COD>0 chưa có COD_COLLECTED.
- Danh sách missing COD không có collectionRecordedAt, không được dùng cùng filter kỳ thu. Gắn nhãn rõ ràng; không cộng vào tổng.
- SwingWorker và giao diện Classic Swing 1100×700; đảm bảo refresh P05 không mở khóa OUTCOME_UNKNOWN của các tab ghi.
- Tái sử dụng DAO/DTO/View và helpers sẵn có; không refactor P01–P04 khi không cần.

3. SMOKE OFFLINE
- Thêm test nhỏ Service + Panel theo pattern hiện có.
- Kiểm tra kỳ ngày A thu/B nộp, hai shipper, full vs pending, không có dữ liệu, ngày cuối, validation, delivered chưa collected, reassign, SQL/payment bất nhất, tab switch.
- Maven clean verify JDK 21; chạy smoke liên quan, git diff --check.
- CHƯA chạy SQL Server DML và chưa chủ động tạo fixture/ghi payment. Chưa cần giao diện GUI thật ở lượt code nếu không thể vận hành.

4. PHẠM VI KHÔNG LÀM
- Không P06, không tạo ReportService/Dashboard, không chỉnh schema/seed, không batch insert hoặc form ghi trong tab P05, không sửa payment đã xác nhận.
- Không tự stage, commit, push, merge; không xóa worktree hoặc file untracked.

5. BÁO CÁO
- Git baseline/HEAD, file thay đổi, mô tả query và quy ước ngày, danh sách smoke và số check PASS, kết quả Maven.
- Lập checklist JDBC SELECT + GUI thực tế, không DML, dùng snapshot VD39/VD40/VD1050 nếu còn khớp.
- Kết luận READY FOR JDBC/GUI TEST / NEEDS FIX / BLOCKED.
Dừng sau khi bàn giao code và smoke offline.
```

## 10. Ghi chú tích hợp

P05 **không cần** dựng thêm một vận đơn mới để test phép cộng. Các giao dịch được báo cáo gần nhất đã đủ minh họa khác ngày và còn nợ COD, với điều kiện snapshot hiện tại vẫn đúng. Một khi P05 được nghiệm thu, P06 mới lấy định nghĩa số liệu COD này để dùng lại trong Dashboard/Report, **không tự tạo hai cách tính COD khác nhau**.
