# COURIER MANAGEMENT SYSTEM v1.3 — KẾ HOẠCH TRIỂN KHAI P01 & P02

> **Phiên bản:** 1.0 — 22/11/2026  
> **Phạm vi:** Giai đoạn 6 — P01 (thu phí vận chuyển) và P02 (xác nhận COD đã thu)  
> **Stack:** Java 21, Swing Classic, Maven, JDBC, Microsoft SQL Server  

---

## 1. Mục tiêu và điều kiện đầu vào

### 1.1. Hai nghiệp vụ cần hoàn thành

**P01 — `SHIPPING_FEE`:** Admin ghi nhận chi nhánh đã thu phí vận chuyển từ **người gửi**. Số tiền lấy từ `shipments.shipping_fee` đã chốt, không nhập tay hoặc tính lại từ bảng giá hiện tại.

**P02 — `COD_COLLECTED`:** Admin xác nhận **người nhận đã trả tiền COD cho shipper** sau khi vận đơn được giao thành công. Số tiền lấy từ `shipments.cod_amount`. Giao dịch gắn với **assignment đã giao thành công**, không gắn vào shipper/xe hiện tại.

**Phân biệt:** COD là khoản thu hộ, **không phải doanh thu phí vận chuyển**. `COD_COLLECTED` chưa phải `COD_REMITTED` (shipper nộp tiền về chi nhánh).

### 1.2. Điều kiện trước khi triển khai

- Kiểm tra `origin/develop` đã chứa Giai đoạn 4 và T01–T05; **không mặc định T05 đã merge** chỉ vì Codex báo `APPROVED FOR COMMIT`.
- T06 (concurrency nâng cao) đã được hoãn sang Giai đoạn 7, không đánh dấu DONE. Kiểm tra chống trùng khi ghi Payment vẫn là yêu cầu bắt buộc.
- Đọc source `PaymentDAO` từ S05 và bất cứ code Payment của TV4 trên nhánh khác. **Không viết trùng hoặc ghi đè**.
- Đối chiếu `sql/01_schema.sql` trước khi viết SQL; tài liệu từ điển là hợp đồng thiết kế, không thay cho kiểm tra DDL thực tế.
- Nguồn đối chiếu: đặc tả v1.3 mục 5.9, `docs/design/api-contracts.md`, `docs/design/data-dictionary.md`, `Planning_v1.md`.

### 1.3. Trong phạm vi / ngoài phạm vi

| Trong lượt P01–P02 | Để lại sau |
|---|---|
| Ghi nhận `SHIPPING_FEE` | P03 `COD_REMITTED` |
| Ghi nhận `COD_COLLECTED` | P05 đối soát COD |
| Ba phương thức thanh toán và validation tối thiểu dùng chung (một phần P04) | P06 Dashboard/Report |
| Hai tab Phí vận chuyển và Thu COD | Hoàn tiền, sửa/xóa payment, trả COD cho người gửi |
| Chống trùng, transaction, GUI xác nhận, smoke/JDBC | API ngân hàng/ví thật; bảng/cột mới |

**Không tạo Service/DAO mới ngoài nhu cầu.** Ưu tiên một `PaymentService`, một `PaymentDAO` hiện có, một `PaymentPanel` với hai tab.

---

## 2. Thiết kế kỹ thuật dùng chung

### 2.1. Bảng `payments` theo D04

| Cột | Kiểu SQL | P01 | P02 |
|---|---|---|---|
| `payment_id` | `INT IDENTITY` | DB tạo | DB tạo |
| `shipment_id` | `INT` | Đơn được chọn | Đơn được chọn |
| `assignment_id` | `INT NULL` | **NULL** | **ID DELIVERED** |
| `transaction_type` | `VARCHAR(20)` | `SHIPPING_FEE` | `COD_COLLECTED` |
| `amount` | `DECIMAL(12,0)` | `shipping_fee` | `cod_amount` |
| `payment_method` | `VARCHAR(20)` | CASH/BANK_TRANSFER/E_WALLET | Như P01 |
| `reference_code` | `NVARCHAR(100) NULL` | Theo phương thức | Theo phương thức |
| `recorded_at` | `DATETIME2(0)` | DB sinh | DB sinh |
| `admin_id` | `INT` | Admin hợp lệ | Admin hợp lệ |

**Constraint trong từ điển:** UNIQUE `(shipment_id, transaction_type)`, CHECK số tiền dương, CHECK phương thức; `assignment_id` NULL nếu SHIPPING_FEE và NOT NULL với COD; composite FK `(assignment_id,shipment_id)` tới assignment cùng đơn. Khi lập trình phải xác minh constraint trong DDL/DB hiện hành.

Không nhập `recorded_at` ở UI, không tự chọn payment ID. Phép tính tiền dùng `BigDecimal`, không dùng `double`.

### 2.2. Phương thức thanh toán — phần tối thiểu của P04

| Mã | Nhãn hiển thị | Mã tham chiếu |
|---|---|---|
| `CASH` | Tiền mặt | Không bắt buộc, có thể NULL |
| `BANK_TRANSFER` | Chuyển khoản | Bắt buộc sau `trim()` |
| `E_WALLET` | Ví điện tử | Bắt buộc sau `trim()` |

- Chỉ ghi nhận thủ công; không kết nối cổng thanh toán.
- Validation chính ở Service, UI hỗ trợ, DB CHECK bảo vệ.
- Không đặt UNIQUE cho `reference_code`.
- Không tạo ba class triển khai PaymentMethod nếu một enum và validation đơn giản là đủ.

### 2.3. API/Command tối thiểu

Hợp đồng D06 gợi ý:

```java
recordShippingFee(FeeReceiptCommand command, AdminSession session)
recordCodCollection(CodCollectionCommand command, AdminSession session)
```

- `FeeReceiptCommand`: `shipmentId`, `methodCode`, `referenceCode`.
- `CodCollectionCommand`: `shipmentId`, `expectedDeliveredAssignmentId`, `methodCode`, `referenceCode`.
- **Không nhận `amount`, `recordedAt`, `adminId` từ UI.**
- Với P02, `expectedDeliveredAssignmentId` là snapshot người dùng đã thấy, **không phải quyền tự chọn assignment**: Service phải tìm lại assignment DELIVERED trên DB.
- Tái sử dụng View/DTO/enum/error class thực tế; các chữ ký trên **không phải code đã tồn tại**.

### 2.4. Transaction và lỗi dùng chung

1. Admin xem dữ liệu và hộp thoại xác nhận **trước khi mở transaction**.
2. Service kiểm tra session/Admin còn active; mở JDBC transaction.
3. Khóa **shipment** để kiểm tra lại trạng thái và số tiền; sau đó đọc assignment/payment nếu cần, đúng thứ tự khóa D06.
4. Kiểm tra giao dịch cùng loại đã tồn tại; INSERT qua PaymentDAO.
5. Commit một lần; UI refresh sau commit.

Quy tắc lỗi:
- `VALIDATION_ERROR`, `NOT_FOUND`, `SESSION_INVALID`: từ chối và giữ form.
- `ALREADY_RECORDED`/unique conflict: không INSERT thêm, đọc lại.
- `STALE_DATA`/`CONFLICT`: yêu cầu tải lại.
- Lỗi trước commit: **rollback**; không có payment dở dang.
- Commit có kết quả không xác định: `OUTCOME_UNKNOWN`, **không retry mù**; khóa thao tác ghi đến khi refresh thành công.
- Commit thành công, refresh lỗi: báo **“Đã lưu, chưa tải lại được”**, không báo ghi thất bại.

Mỗi thao tác chỉ tạo payment; **không đổi trạng thái shipment/assignment/tracking**.

---
## 3. P01 — Ghi nhận SHIPPING_FEE

### 3.1. Quy tắc nghiệp vụ

**Được ghi nhận phí** khi shipment có trạng thái:
`DA_LAY_HANG`, `DANG_GIAO`, `GIAO_THAT_BAI`, `CHO_HOAN_HANG`, `DA_GIAO`, `DA_HOAN_HANG`.

**Từ chối**: `CHO_PHAN_CONG`, `DA_PHAN_CONG`, `DA_HUY`.

Điều kiện thêm:
- Có shipment và Admin active.
- `shipments.shipping_fee > 0`.
- Chưa tồn tại `payments` với `(shipment_id, 'SHIPPING_FEE')`.
- Phương thức/tham chiếu hợp lệ.

**Tiền ghi vào `payments.amount` = `shipments.shipping_fee` đã lưu.** Không tính lại Strategy, không dùng giá dịch vụ hiện tại.

### 3.2. Trình tự triển khai P01

**P01-A — Service/DAO**
1. Rà PaymentDAO đọc của S05, kiểm tra API, SQL và kiểu View hiện có.
2. Bổ sung method tra trạng thái đã thu phí nếu thiếu.
3. Bổ sung INSERT đúng cột schema, `transaction_type='SHIPPING_FEE'`, `assignment_id=NULL`.
4. Thực hiện `PaymentService.recordShippingFee` với validate, transaction, chống trùng, rollback và `OUTCOME_UNKNOWN`.
5. Dùng payment method validation chung (CASH/BANK_TRANSFER/E_WALLET).
6. Không sửa logic T01–T05 hoặc tính lại phí.

**P01-B — PaymentPanel**
1. Tái sử dụng Panel đã có; nếu chưa có, tạo một Swing Panel đơn giản.
2. Tab **Phí vận chuyển**: bảng mã đơn, người gửi, trạng thái, phí chốt, đã thu/chưa thu, ngày thu.
3. Chọn dòng → hiển thị số tiền chỉ đọc, phương thức, mã tham chiếu.
4. Hộp thoại xác nhận: mã đơn, số tiền, loại phí, phương thức.
5. Nút **Xác nhận đã thu phí**; sau commit refresh bảng và dữ liệu S05 khi mở lại.
6. Mọi JDBC qua `SwingWorker`, chống double submit; JTable có sort/filter phải đổi view row → model row.
7. Khi đã thu/không đủ điều kiện: không cho lưu, hiển thị lý do; Service vẫn kiểm tra lại dưới khóa.
8. `MainFrame` chỉ nối đúng PaymentPanel hiện hành, không thay khung UI.

### 3.3. Kiểm thử P01

| Mã | Ca kiểm thử | Kết quả mong đợi |
|---|---|---|
| P01-01 | `DA_LAY_HANG`, phí > 0, chưa thu | Thêm đúng 1 SHIPPING_FEE |
| P01-02 | `DA_GIAO`, chưa thu | Cho ghi nhận |
| P01-03 | `CHO_PHAN_CONG` / `DA_PHAN_CONG` / `DA_HUY` | Bị từ chối, không INSERT |
| P01-04 | Xác nhận thu phí lần 2 | `ALREADY_RECORDED`, không trùng |
| P01-05 | Bảng giá dịch vụ đã đổi | Vẫn lấy `shipping_fee` cũ |
| P01-06 | `CASH` không có reference | Hợp lệ |
| P01-07 | Chuyển khoản/ví thiếu reference | Bị từ chối |
| P01-08 | INSERT lỗi trước commit | Rollback, không sinh payment |
| P01-09 | Commit kết quả không rõ | `OUTCOME_UNKNOWN`, không tự thử lại |
| P01-10 | Mở S05 tab Thanh toán | Thấy đúng phí đã thu, không cộng COD |

**Điều kiện hoàn thành P01:** Maven Verify JDK21, smoke riêng, một ca ghi JDBC thật và một ca từ chối, GUI qua LoginFrame, báo cáo before/after, PR review và merge.

---

## 4. P02 — Xác nhận COD_COLLECTED

### 4.1. Quy tắc nghiệp vụ

Admin chỉ ghi `COD_COLLECTED` khi đồng thời thỏa:
1. Shipment tồn tại và `status='DA_GIAO'`.
2. `cod_amount > 0`.
3. Có **đúng một** assignment thuộc shipment này, `status='COMPLETED'` và `end_reason='DELIVERED'`.
4. Chưa có `COD_COLLECTED` cho shipment.
5. Admin active, phương thức/tham chiếu hợp lệ.
6. Nếu UI mang `expectedDeliveredAssignmentId`, phải khớp dữ liệu DB vừa đọc.

**Dữ liệu bắt buộc:** `payments.amount = shipments.cod_amount`; `payments.assignment_id = assignment_id` của lần giao thành công; `payment_method` hợp lệ; `recorded_at` do DB sinh.

Không xác định shipper bằng `shippers.vehicle_id` hiện tại, không chọn ngẫu nhiên một assignment cũ và không để UI tự nhập amount/assignment ID.

Từ chối `DA_HOAN_HANG`, `DANG_GIAO`, COD=0, assignment không thuộc đơn, assignment chưa DELIVERED, COD đã ghi nhận.

### 4.2. Trình tự triển khai P02

**P02-A — Service/DAO**
1. Dùng lại PaymentService/DAO và transaction pattern của P01.
2. Bổ sung SELECT tìm assignment `COMPLETED / DELIVERED` đúng shipment (ưu tiên helper trong AssignmentDAO nếu đã có).
3. `PaymentService.recordCodCollection` kiểm tra trạng thái shipment, COD, assignment, snapshot và duplicate dưới khóa.
4. INSERT **một** `COD_COLLECTED`, đúng `shipment_id`, `assignment_id`, `cod_amount`, `admin_id`, phương thức/reference.
5. Commit, refresh và xử lý exception giống P01.
6. Không INSERT `COD_REMITTED`; không UPDATE shipment/assignment khi thu COD.

**P02-B — PaymentPanel**
1. Thêm **Tab Thu COD** trong cùng PaymentPanel.
2. Bảng: mã đơn, trạng thái, shipper đã giao thành công, COD đã chốt, Chưa ghi nhận/Đã thu, ngày ghi nhận.
3. Khi chọn đơn: số tiền COD chỉ đọc; tên shipper lấy từ assignment DELIVERED; chọn phương thức/reference.
4. Trước lưu hiện hộp thoại xác nhận **mã đơn, shipper nhận tiền, số COD, phương thức**.
5. Nút **Xác nhận shipper đã thu COD**; nếu đã ghi nhận thì chỉ hiển thị giao dịch.
6. Tái sử dụng `SwingWorker`, kiểm soát double submit/OUTCOME_UNKNOWN, JTable view → model.
7. S05 tab Thanh toán phải đọc được COD mới. Trạng thái **đã thu COD** không có nghĩa là **đã nộp COD**.

### 4.3. Kiểm thử P02

| Mã | Ca kiểm thử | Kết quả mong đợi |
|---|---|---|
| P02-01 | `DA_GIAO`, COD>0, assignment DELIVERED | Thêm đúng 1 COD_COLLECTED |
| P02-02 | Đơn đang giao / đã hoàn hàng | Bị từ chối |
| P02-03 | `DA_GIAO` nhưng COD=0 | Bị từ chối |
| P02-04 | Không có assignment DELIVERED hợp lệ | Bị từ chối |
| P02-05 | `assignment_id` thuộc shipment khác | Bị từ chối |
| P02-06 | Xác nhận COD lần thứ 2 | `ALREADY_RECORDED`, không trùng |
| P02-07 | Kiểm tra payment vừa thêm | Amount đúng COD, assignment đúng DELIVERED |
| P02-08 | CASH/chuyển khoản/ví | Validation tham chiếu đúng |
| P02-09 | Snapshot assignment cũ | `STALE_DATA`/`CONFLICT`, không INSERT |
| P02-10 | INSERT lỗi trước commit | Rollback |
| P02-11 | S05 tab Thanh toán | COD thu đúng; chưa nộp nếu chưa có P03 |
| P02-12 | Đóng dialog không xác nhận | Không ghi database |

**Điều kiện hoàn thành P02:** P01 đã merge; Maven/smoke PASS; thử một ca ghi thật và một ca từ chối; GUI LoginFrame→PaymentPanel PASS; S05 phản ánh đúng; PR review và merge.

---
## 5. Phân công nhóm và kiểm soát phạm vi

| Lượt | Phụ trách | Đầu ra |
|---|---|---|
| P00 — rà nhanh | TV4/Codex | Kiểm tra PaymentDAO S05, schema, API và nhánh TV4 |
| P01-A | TV4/Codex | PaymentService + DAO ghi SHIPPING_FEE; validation phương thức chung |
| P01-B | TV4/Codex | Tab Phí, SwingWorker, smoke và GUI |
| P01-Review | Chủ dự án/TV1 | Review, một vòng JDBC/GUI, PR → develop |
| P02-A | TV4/Codex | recordCodCollection và truy vấn assignment DELIVERED |
| P02-B | TV4/Codex | Tab Thu COD, smoke và GUI |
| P02-Review | Chủ dự án/TV1 | Review, một vòng JDBC/GUI, PR → develop |

**Không giao TV4 và Codex cùng sửa PaymentService/PaymentDAO trên hai nhánh mà chưa phối hợp.** Nếu TV4 đã có code, ưu tiên review rồi tích hợp chọn lọc như đã làm với Dispatch TV2.

### 5.1. File dự kiến ảnh hưởng

- **P01:** `PaymentService.java` (nếu chưa có), `PaymentDAO.java` (bổ sung), `PaymentPanel.java`, `MainFrame.java` nếu còn placeholder, command cần thiết, `PaymentServiceSmoke.java`.
- **P02:** mở rộng **chính** PaymentService/DAO/Panel và test từ P01; có thể thêm helper SELECT nhỏ vào AssignmentDAO nếu thiếu.
- Không tạo `CodDAO`, `CodPanel`, `PaymentTransactionManager` hay các lớp bao bọc không cần thiết.
- Không thay đổi schema, seed, Tracking/Dispatch/Shipment nghiệp vụ.

### 5.2. Quy tắc Git

Tạo P01 từ `develop` mới nhất (sau khi chắc T05 đã merge):

```bash
git status -sb
git fetch origin
git switch develop
git pull --ff-only origin develop
git switch -c feature/p01-shipping-fee
```

**Sau khi P01 merge**, tạo P02:

```bash
git switch develop
git pull --ff-only origin develop
git switch -c feature/p02-cod-collected
```

Nếu Git báo thay đổi tracked chưa được bảo vệ hoặc nhánh đã tồn tại thì dừng để kiểm tra; không reset/clean/stash để ép.

Codex **không tự stage/commit/push/merge**. Chủ dự án chỉ stage các file thuộc nhiệm vụ, kiểm tra `git diff --cached --name-only` và `git diff --cached --check`, rồi mới commit/PR. Không dùng `git add .`, `git add -A`, không stage `target/`, mật khẩu hoặc ba file untracked cũ (`PlanS04.md`, `PlanS04_v1.2-Simplified.md`, `ServiceSupport.java`) nếu còn tồn tại.

---

## 6. Kế hoạch JDBC/GUI tối giản trên SQL Server

### 6.1. Database dùng kiểm thử (không phải nơi viết tùy ý)

- Server: `LAPTOP-ANHCCB9R`
- Database: `CourierManagement_S01_Test_20261117_01`

**Lượt triển khai code:** chỉ SELECT để kiểm tra schema/fixture, chưa tự INSERT payment hoặc tạo fixture nếu chưa được chủ dự án duyệt lượt ghi. Trước mọi DML phải xác minh server/database từ Connection thực tế.

Không thay đổi các fixture cũ: VD1, VD35, VD39, VD44, VD1048, VD1049, các VD S03R. Không xóa/reseed/truncate, không chạy lại sample_data.

### 6.2. Một fixture dùng chung P01 → P02

Ưu tiên tạo **một vận đơn mới** qua `ShipmentService.create()` với ghi chú `P01_P02_TEST`, phí dương và COD dương. Tạo/đưa qua trạng thái bằng API hợp lệ, không UPDATE shipment trực tiếp từ SQL:

1. `CHO_PHAN_CONG`: thử P01 **bị từ chối**.
2. Phân công thành `DA_PHAN_CONG`: P01 vẫn bị từ chối.
3. `DA_LAY_HANG`: xác nhận thu `SHIPPING_FEE` một lần; thử lần hai phải bị từ chối; xem S05.
4. `DANG_GIAO → DA_GIAO`: xác minh assignment `COMPLETED/DELIVERED`.
5. Xác nhận `COD_COLLECTED` một lần; thử lần hai phải bị từ chối; payment gắn đúng assignment; xem S05.
6. Trạng thái cuối: Shipment `DA_GIAO`, assignment `COMPLETED/DELIVERED`, **một SHIPPING_FEE và một COD_COLLECTED**; chưa có COD_REMITTED.

Khi P01 được triển khai trước P02, có thể giữ fixture tại DA_LAY_HANG hoặc chuẩn bị phù hợp để tiếp tục P02 sau này. Mọi thay đổi phải ghi lại ID/ảnh minh chứng. Nếu fixture đã bị dùng cho lần thử trước, không tự lặp thao tác ghi.

### 6.3. Bằng chứng tối thiểu

- `mvn clean verify` JDK21 — PASS; smoke dạng `main()` chạy **riêng**, ghi số checks thực tế.
- Mỗi P01/P02: ít nhất **một ca ghi thành công và một ca bị từ chối** bằng Service/JDBC thật.
- GUI LoginFrame → PaymentPanel: bảng, thông báo, dialog xác nhận, chọn đúng đơn sau sort/filter.
- SELECT đối chiếu `payments.amount`, `assignment_id`, `transaction_type`, `recorded_at`, `admin_id`; `shipments` và assignment không bị thay đổi bởi thao tác Payment.
- S05 tab Thanh toán hiển thị số tiền đúng.
- Xác nhận không phát sinh `COD_REMITTED` tự động.
- Test chưa chạy phải ghi `NOT RUN`; không gộp Maven PASS với JDBC/GUI PASS.

---

## 7. Checklist nghiệm thu và bàn giao

### P01

- [ ] Đã kiểm tra source PaymentDAO từ S05 / nhánh TV4.
- [ ] `SHIPPING_FEE` chỉ ghi cho sáu trạng thái hợp lệ.
- [ ] Amount lấy đúng `shipping_fee`, assignment NULL.
- [ ] Ba phương thức và mã tham chiếu đúng.
- [ ] Chống trùng cả Service và DB, rollback khi lỗi.
- [ ] PaymentPanel hiển thị/ghi nhận đúng, dùng SwingWorker.
- [ ] Maven, smoke, JDBC và GUI đã chạy thực tế; có evidence.
- [ ] Chỉ file thuộc P01 trong PR; merge vào develop.

### P02

- [ ] P01 đã merge trước khi tạo nhánh P02.
- [ ] `COD_COLLECTED` chỉ cho DA_GIAO, COD>0.
- [ ] Payment gắn đúng assignment `COMPLETED/DELIVERED` cùng shipment.
- [ ] Amount lấy `cod_amount`, không nhập tay.
- [ ] Không thu trùng; không ghi `COD_REMITTED`.
- [ ] Tab Thu COD dùng lại giao diện/validation của P01.
- [ ] S05 phản ánh COD đã thu và còn phải nộp đúng.
- [ ] Maven, smoke, JDBC và GUI đã chạy thực tế; PR review rồi merge.

### Mẫu báo cáo Codex sau mỗi lượt

1. Branch, HEAD, Git status; file tạo/sửa.
2. API chính xác của source đã triển khai.
3. Validation trạng thái/số tiền/assignment.
4. Transaction, chống trùng, rollback, OUTCOME_UNKNOWN.
5. Kết quả Maven, smoke, JDBC, GUI: PASS / FAIL / NOT RUN.
6. Fixture và kết quả SELECT trước/sau.
7. Những giới hạn chưa kiểm chứng; kết luận `READY FOR JDBC/GUI TEST`, `NEEDS FIX`, `BLOCKED` hoặc `APPROVED FOR COMMIT`.
8. Không tự commit/push/merge.

---

## 8. Prompt ngắn để giao Codex

### Giao P01

> Đọc kỹ file `docs/planning/PlanP01_P02_v1.0-Simplified.md`. Chỉ triển khai **P01** trên nhánh `feature/p01-shipping-fee` theo các mục 1–3, 5–7 của kế hoạch. Kiểm tra PaymentDAO S05 và code TV4 trước khi tạo class; thêm phần PaymentMethod dùng chung tối thiểu. Không làm P02–P06, không thực hiện DML SQL Server trong lượt code; chỉ chạy Maven/smoke. Không stage/commit/push/merge, không sửa schema/seed, giữ nguyên file untracked cũ. Báo cáo rồi dừng.

### Giao P02

> Đọc kỹ file `docs/planning/PlanP01_P02_v1.0-Simplified.md`. Chỉ triển khai **P02** trên nhánh `feature/p02-cod-collected` sau khi P01 merge. Tái sử dụng PaymentService/DAO/Panel và validation P01; tìm đúng assignment COMPLETED/DELIVERED và lưu COD_COLLECTED với assignment đó. Không làm P03/P05/P06, không DML trước lượt test được duyệt. Chạy Maven/smoke, báo cáo rồi dừng; không tự commit/push/merge.

---

## 9. Kết luận

**P01 trước, P02 sau.** Hai nhiệm vụ dùng chung một PaymentService, một PaymentDAO và PaymentPanel hai tab; không thêm tầng kiến trúc thừa.

- P01: phí vận chuyển = số tiền **đã chốt** trong shipment.
- P02: COD = tiền hàng **shipper đã thu**, gắn đúng assignment giao thành công.
- Sau P02 mới triển khai **P03 COD đã nộp**, **P05 đối soát** và **P06 báo cáo**.

**Không đánh dấu P01/P02 DONE trước khi kiểm thử và merge PR.**
