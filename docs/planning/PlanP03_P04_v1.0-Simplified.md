# COURIER MANAGEMENT SYSTEM v1.3
## Kế hoạch triển khai P03 + P04 trong MỘT lượt

> **Phiên bản:** 1.0 — 22/11/2026  
> **Phụ trách:** TV4 (Payment/COD); chủ dự án/Codex hỗ trợ kiểm tra và tích hợp  
> **Công nghệ:** Java 21 · Maven · Java Swing Classic · JDBC · Microsoft SQL Server  
> **Trạng thái:** KẾ HOẠCH/GIAO VIỆC — chưa phải báo cáo P03/P04 đã hoàn thành  
> **Phạm vi Git:** một nhánh, một đợt triển khai code và kiểm thử offline, một PR chung sau khi nghiệm thu.  
> **Nguyên tắc:** Tái sử dụng P01–P02, không overengineering, không thay schema/seed, không tự ghi DB thử nghiệm khi chưa duyệt.

---

## 1. Bối cảnh, điều kiện bắt đầu

- **P01** `SHIPPING_FEE` đã được báo cáo merge vào `develop` qua PR #40.
- **P02** `COD_COLLECTED` đã đạt `APPROVED FOR COMMIT` sau các sửa lỗi `PaymentPanel`, nhưng **chưa có xác nhận trong cuộc hội thoại rằng PR P02 đã merge**. Trước khi code P03/P04, kiểm tra `origin/develop` thực sự chứa toàn bộ P02 (kể cả fix `OUTCOME_UNKNOWN`, lần tải tab COD đầu tiên, footer ở 1100×700 và `PaymentPanelSmoke`).
- Worktree `E:\Projects\Courier-P02-Fix` từng chứa thay đổi chưa commit; **bảo vệ chúng**. Không tự xóa/reset/clean/stash các worktree cũ.
- **T06** kiểm thử nâng cao đã hoãn sang Giai đoạn 7; không được coi là DONE. P03 vẫn cần xử lý transaction và chống trùng đúng.
- Kiểm tra code TV4 đã có trước khi thêm phương thức/lớp mới. Nếu P03/P04 đã tồn tại trên nhánh khác, báo và review để tránh viết lại.

**Điều kiện mở triển khai:** Nhánh làm việc mới chứa bản P01 + P02 đã merge, hoặc chủ dự án đã duyệt một base khác rõ ràng. Nếu chưa có P02 trên base, trả `BLOCKED: P02_BASE_NOT_READY`, không tự trộn commit.

### Tài liệu chuẩn để đối chiếu

1. `docs/specifications/Courier_Management_System_Project_Description_v1.3_SQLServer.md`, mục **5.9** và **7.3**.
2. `docs/design/api-contracts.md` (D06: command, transaction, thứ tự khóa và xử lý lỗi).
3. `docs/design/data-dictionary.md` (bảng `payments`, `shipments`, `assignments`).
4. `sql/01_schema.sql` và các test constraints thực tế.
5. `docs/planning/Planning_v1.md` hoặc file kế hoạch Giai đoạn 6 hiện có (P03/P04).
6. Source hiện tại: `PaymentService`, `PaymentDAO`, `PaymentPanel`, `ShipmentDAO`, `AssignmentDAO`, `AdminSession`, `ConnectionFactory`, các enum/lớp `PaymentMethod` và smoke P01–P02.

Nếu tên file trong repo khác, Codex tìm đúng file tương đương. **SQL thực tế là nguồn xác minh cột và ràng buộc khi triển khai; không tự sửa thiết kế.**

---

## 2. Mục tiêu và giới hạn phạm vi

| Mã | Việc cần làm | Tiêu chí cốt lõi |
|---|---|---|
| **P03** | Admin ghi nhận shipper **đã nộp** COD về chi nhánh cho **1 hoặc nhiều vận đơn** | Mỗi đơn nộp **toàn bộ**, cùng shipper, tối đa một `COD_REMITTED`/đơn, **toàn batch commit hoặc rollback** |
| **P04** | Dùng ba `PaymentMethod` + **hộp thoại xác nhận trước khi ghi** | `CASH`, `BANK_TRANSFER`, `E_WALLET`; kiểm tra `reference_code`; chia sẻ quy tắc với P01/P02/P03 |

**Không làm:** P05 đối soát theo ngày/shipper, P06 Dashboard/Report, refund, chỉnh/xóa payment, nộp COD một phần, ngân hàng/ví thật, bảng batch, batch ID mới, thêm cột hoặc bảng, sửa phí/tính lại phí, sửa Tracking/Dispatch/Shipment business logic.

### Hiểu đúng dòng tiền

- `SHIPPING_FEE`: người gửi → chi nhánh (**doanh thu phí vận chuyển đã thu**).
- `COD_COLLECTED`: người nhận → **shipper**, xác nhận đã thu hộ, **không phải doanh thu**.
- `COD_REMITTED`: **shipper → chi nhánh**, Admin ghi nhận shipper đã bàn giao COD trước đó.
- Ba payment type độc lập. `COD_REMITTED` **không thay thế** và **không sửa** `COD_COLLECTED`.
- Số tiền còn phải nộp sau này = đã thu hộ − đã nộp, nhưng **báo cáo đối soát theo kỳ thuộc P05**, không triển khai tại P03.

---

## 3. Bất biến nghiệp vụ P03

### 3.1. Điều kiện của **mỗi** vận đơn được chọn

1. Vận đơn tồn tại và `status = DA_GIAO` (phù hợp quy tắc v1.3 cho COD).
2. Đã có **đúng một** payment `COD_COLLECTED` thuộc vận đơn.
3. Chưa có payment `COD_REMITTED` thuộc vận đơn.
4. COD đã thu có `amount > 0`, bằng COD đã chốt của shipment và thuộc assignment cùng shipment.
5. Assignment của `COD_COLLECTED.assignment_id` có `status=COMPLETED`, `end_reason=DELIVERED` và thuộc **đúng shipment**.
6. Shipper cho nghiệp vụ này là **`assignments.shipper_id` lịch sử** của assignment DELIVERED, **không** phải shipper hiện tại hay xe hiện tại. `shipper_id` đó phải khớp `shipperId` của lô.
7. Dữ liệu Admin/PaymentMethod hợp lệ; số tiền và assignment do **Service đọc DB**, không nhận `amount` hay `assignmentId` tùy ý từ UI.
8. `expectedCollectedPaymentId` của từng đơn (snapshot UI) phải khớp bản ghi thu COD thật. Lệch → `STALE_DATA`, không ghi.

### 3.2. Điều kiện của **cả batch**

- Có **ít nhất một** vận đơn; danh sách shipment ID không lặp và không có ID không hợp lệ.
- **Tất cả** COD đã thu thuộc **một shipper**. Chọn khác shipper → từ chối **cả batch**.
- **Mỗi đơn nộp toàn phần**: `COD_REMITTED.amount = COD_COLLECTED.amount`; không nhập số tiền tùy ý hoặc chia nhỏ.
- Mỗi đơn nhận **một** dòng `payments` mới với `transaction_type=COD_REMITTED`, `assignment_id` **trùng** `COD_COLLECTED.assignment_id`, `admin_id` hiện hành, `payment_method` và `reference_code` đã xác nhận.
- `recorded_at` theo DEFAULT SQL Server; không cho nhập/sửa ngày, không đồng nhất ngày nộp với ngày thu COD.
- Một lần xác nhận nhiều đơn có thể **dùng chung `reference_code`** (không UNIQUE theo mã tham chiếu).
- **Một transaction duy nhất:** một dòng lỗi hoặc một đơn đã nộp → không có dòng mới nào trong batch được commit.
- SQL Server đã có `UNIQUE(shipment_id, transaction_type)`; xử lý duplicate từ **Service + DB**.

### 3.3. Hợp đồng dữ liệu `payments`

| Cột | Giá trị khi nộp COD |
|---|---|
| `shipment_id` | Shipment đã chọn và xác minh |
| `assignment_id` | Từ **COD_COLLECTED.assignment_id** đã kiểm tra DELIVERED |
| `transaction_type` | `COD_REMITTED` |
| `amount` | `COD_COLLECTED.amount` (đối chiếu với `shipments.cod_amount`) |
| `payment_method` | `CASH` / `BANK_TRANSFER` / `E_WALLET` |
| `reference_code` | Chuẩn hóa theo P04; có thể trùng trên nhiều dòng batch |
| `admin_id` | Admin hợp lệ từ phiên |
| `payment_id`, `recorded_at` | Database tự sinh |

**Không tạo** bảng `payment_batches`, bảng đối soát, cột `remitted_amount`/`is_remitted` trên shipment. Dùng dữ liệu payment gốc.

---

## 4. P04 — Phương thức thanh toán và xác nhận trước khi lưu

### 4.1. Ba phương thức dùng chung

| Mã DB | Tên giao diện | Quy tắc reference |
|---|---|---|
| `CASH` | Tiền mặt | Không bắt buộc; chuỗi trống/space → `NULL`, mã không rỗng vẫn được giữ nếu hợp lệ |
| `BANK_TRANSFER` | Chuyển khoản | Bắt buộc chuỗi không rỗng sau trim |
| `E_WALLET` | Ví điện tử | Bắt buộc chuỗi không rỗng sau trim |

- Với cả ba loại, `reference_code` sau trim có chiều dài **tối đa 100 ký tự** (đúng `NVARCHAR(100)`).
- Validate trong Service; UI hiển thị lỗi gần ô nhập; DB CHECK hỗ trợ. Không gọi API ngân hàng/ví và không đặt UNIQUE cho `reference_code`.
- **Đọc source trước:** nếu P01/P02 đã có `PaymentMethod` + ba class `CashPayment`, `BankTransferPayment`, `EWalletPayment` thì **tái sử dụng trực tiếp**. Nếu chưa có, thực hiện cấu trúc interface + 3 class **tối thiểu** theo đặc tả OOP đã chọn ở kế hoạch v1.1, nhưng **không refactor P01/P02 hàng loạt**; chỉ đồng bộ phần kiểm tra/chuẩn hóa dùng chung cần thiết.
- Không tạo Factory, registry, framework hoặc tầng chiến lược phức tạp chỉ cho ba nhánh điều kiện.

### 4.2. Xác nhận giao dịch thủ công — bắt buộc

Trước **mọi** lệnh ghi P01/P02/P03, hộp thoại xác nhận phải thể hiện đủ: loại giao dịch, bên giao/bên nhận tiền, mã đơn, số tiền **chỉ đọc**, phương thức, mã tham chiếu (nếu có); với COD hiển thị shipper.

**P03 batch:** hộp thoại có **shipper**, số vận đơn, **danh sách mã đơn + số COD từng đơn**, **tổng**, phương thức/tham chiếu và thông báo "Xác nhận shipper đã nộp COD về chi nhánh". Nếu chọn *Cancel* hoặc đóng dialog → **0 INSERT**; chỉ mở transaction sau khi đã xác nhận.

Lần gọi Service phải **đọc và kiểm tra lại dữ liệu** dưới transaction; preview chỉ mang ý nghĩa xác nhận, không chốt số tiền từ UI. Nếu dữ liệu thay đổi khi confirm → `STALE_DATA`, refresh trước khi xác nhận lại.

### 4.3. Chấp nhận giới hạn P04 đã triển khai từ P01/P02

P01/P02 đã hỗ trợ phương thức và dialog ở mức nào thì **chỉ bổ sung phần thiếu**. Đặc biệt giữ nguyên các sửa lỗi tab đã có: `OUTCOME_UNKNOWN` không được mở khóa bởi refresh tab khác; COD initial load không mất; footer tab không che nút ở **1100×700**.

**P04 hoàn thành** khi ba phương thức, validation và dialog xác nhận đúng cho **cả P01, P02, P03** theo smoke/GUI đã có; không cần tạo một menu P04 riêng.

---

## 5. API và DAO tối thiểu cần bổ sung

### 5.1. API Service (theo D06)

```java
PaymentService.recordCodRemittanceBatch(command, adminSession)
```

`CodRemittanceBatchCommand` tối thiểu:

- `shipperId`.
- `items`: danh sách **không trùng** `(shipmentId, expectedCollectedPaymentId)`.
- `methodCode`, `referenceCode`.

Không nhận `amount`, `recordedAt`, `assignmentId` từ UI.

`BatchReceiptView` (hoặc View có sẵn phù hợp) trả về danh sách `(paymentId, shipmentId)`, `total`, `shipperId`, phương thức, `recordedAt`/thời điểm trả theo DB. **Không có batchId**.

**Đọc tối thiểu cho UI:** `PaymentService.listCodPendingRemittance(shipperId/filter)` hoặc phương thức đọc tương đương theo convention code, trả về mã đơn, shipment ID, `COD_COLLECTED.payment_id`, amount, `assignment_id`, shipper lịch sử, ngày ghi nhận thu và trạng thái chưa nộp. Đây là danh sách **ứng viên để nộp**, không phải báo cáo P05.

Tên kiểu và chữ ký chính xác có thể thay đổi để tương thích source; không tạo DTO/layer song song với phần P01/P02 đã có.

### 5.2. DAO

Ưu tiên mở rộng `PaymentDAO` hiện có:

- Đọc `COD_COLLECTED` và `COD_REMITTED` theo shipment + cùng Connection.
- Truy vấn ứng viên chưa nộp theo shipper từ `payments COD_COLLECTED` JOIN `assignments` lịch sử và kiểm tra chưa có `COD_REMITTED`.
- INSERT một dòng `COD_REMITTED` **trên Connection do Service quản lý**, trả `payment_id` theo convention của DAO.
- Nếu cần helper kiểm tra assignment DELIVERED, tái sử dụng helper từ P02/`AssignmentDAO`, **không tạo CODDAO mới**.

**Không sửa** chức năng `PaymentDAO` đọc lịch sử cho S05 và PaymentSummary; S05 phải hiển thị thêm COD_REMITTED sau refresh nhờ cùng nguồn payments.

### 5.3. Giao thức transaction / khóa (điểm quan trọng nhất)

Với `recordCodRemittanceBatch`:

1. Validate sơ bộ session, method, reference, danh sách ID không trùng, shipper ID hợp lệ; không giữ transaction trong lúc dialog đang mở.
2. Mở **một** JDBC Connection/transaction; xác thực Admin active theo convention hiện có.
3. **Sắp xếp shipmentId tăng dần** và **khóa mọi shipment** theo thứ tự đó trước khi đọc assignment/payment hoặc thực hiện INSERT nào; dùng cách khóa đang có trong `ShipmentDAO.lockById()` và D06. Không khóa theo thứ tự checkbox/tùy ý.
4. Với toàn bộ shipment đã khóa: đọc lại `COD_COLLECTED`, `COD_REMITTED`, assignment DELIVERED, shipper lịch sử, amount và expected collected payment ID; kiểm tra tất cả trước khi ghi.
5. Nếu bất kỳ đơn nào sai, **rollback toàn bộ**, trả mã lỗi tương ứng (`ALREADY_RECORDED`, `STALE_DATA`, `VALIDATION_ERROR`, `CONFLICT`…), không INSERT một phần.
6. Nếu tất cả hợp lệ: INSERT đúng một `COD_REMITTED`/shipment trên **cùng Connection**, mỗi dòng ghi đúng amount/assignment; lấy các payment ID.
7. Commit **một lần**. Sau commit mới trả `BatchReceiptView`; UI refresh.

**Chống cạnh tranh:** hai Admin nộp cùng đơn phải không tạo trùng; `UNIQUE(shipment_id, transaction_type)` là bảo vệ cuối. SQL Server error **2601/2627** cần phân loại duplicate payment phù hợp (không che mất nguyên nhân gốc). Hai transaction chọn tập giao nhau → không được commit nửa batch. Deadlock/rollback và commit không rõ phải theo quy tắc D06; **không retry mù**.

**OUTCOME_UNKNOWN**: vì commit có thể đã thành công, UI khóa ghi P03 và yêu cầu refresh thành công **tab Nộp COD**, đối chiếu **từng shipment** trong tập vừa xác nhận; refresh tab Phí/Thu COD **không mở khóa P03**. Không tự chèn khoản "bù" nếu chỉ một phần hiển thị chưa rõ.

**Commit thành công nhưng refresh lỗi:** báo "Đã ghi nhận nộp COD, chưa tải lại được", không hiển thị ghi thất bại hoặc tự tạo giao dịch lần hai.

---

## 6. GUI Swing — một tab mới P03, không mở rộng P05 sớm

Trong `PaymentPanel` đã có **Phí vận chuyển** và **Thu COD**, thêm **tab thứ ba: "Nộp COD"** (tên rõ ràng để không nhầm với đối soát P05).

### 6.1. Bảng chọn và filter

- Bộ lọc **shipper** (một shipper tại một thời điểm), tùy chọn mã vận đơn; nút Làm mới.
- `JTable` có checkbox chọn đơn: mã đơn, shipper đã giao, COD đã thu, ngày ghi nhận thu COD, trạng thái **Chưa nộp**; chỉ hiển thị đơn đủ điều kiện.
- Chọn một hoặc nhiều đơn **cùng shipper**; nếu người dùng đổi shipper thì bỏ chọn tập cũ và tải lại.
- Số đơn và **tổng COD dự kiến nộp** tính từ các dòng đang chọn để preview; **không chuyển số tiền này thành đầu vào tin cậy của Service**.
- Một `JComboBox` phương thức, text field mã tham chiếu, nút **"Xác nhận COD đã nộp"** và Làm mới.
- Khi nộp thành công, các dòng biến mất khỏi danh sách chưa nộp (hoặc chuyển sang Đã nộp nếu UI hiện có hỗ trợ) và S05 đọc lịch sử payment mới.

### 6.2. Bố cục và hành vi

- Vẫn **Classic Swing**; giữ `MainFrame` **1100×700**, không làm footer bị khuất như lỗi P02 từng gặp. Dùng panel nhiều hàng / BorderLayout thay vì xếp tất cả vào một FlowLayout dài.
- `SwingWorker` cho SELECT và ghi; khóa nút khi busy; chống double click; JTable sort/filter phải đổi **view row → model row** trước khi lấy ID và checkbox.
- Một dialog xác nhận **batch** duy nhất trước Service; nếu Cancel thì không mở transaction hay INSERT.
- Không mở khóa P03 OUTCOME_UNKNOWN chỉ vì refresh P01/P02 thành công.
- Phí và COD thu giữ nguyên hành vi đang PASS; không thay đổi các tab khác ngoài phần chung thật sự cần thiết.

---

## 7. Kiểm thử trong cùng một lượt code P03 + P04

### 7.1. Offline (bắt buộc trước khi xin DML)

Chạy `mvn clean verify` bằng Java 21, các smoke liên quan, và `git diff --check`. Smoke dạng `main()` cần chạy riêng nếu Maven Verify không tự chạy.

| ID | Ca | Kết quả mong đợi |
|---|---|---|
| P03-01 | Batch **1 đơn** đủ điều kiện | 1 REMITTED, amount/assignment đúng |
| P03-02 | Batch **2 đơn** cùng shipper | 2 REMITTED, một commit, tổng đúng |
| P03-03 | Batch có shipment ID lặp | Từ chối toàn batch |
| P03-04 | Danh sách rỗng | Từ chối |
| P03-05 | Hai đơn thuộc **khác shipper** | Từ chối toàn batch |
| P03-06 | Đơn chưa có COD_COLLECTED | Từ chối toàn batch |
| P03-07 | Một đơn đã có COD_REMITTED | Từ chối toàn batch; không ghi các đơn khác |
| P03-08 | Assignment không DELIVERED/khác shipment | Từ chối |
| P03-09 | `expectedCollectedPaymentId` cũ | STALE_DATA, không ghi |
| P03-10 | Ghi 2 đơn, INSERT đơn thứ 2 lỗi | **Rollback cả đơn 1** |
| P03-11 | Hai thao tác nộp cùng đơn / UNIQUE 2601,2627 | Tối đa 1 REMITTED; lỗi phân loại đúng |
| P03-12 | Commit không rõ | OUTCOME_UNKNOWN; không retry, khóa P03 |
| P03-13 | Khóa nhiều shipments | Thứ tự tăng dần, bất kể thứ tự checkbox |
| P03-14 | Đơn từng gán shipper A, bỏ gán, shipper B giao | COD thuộc shipper B; chọn A bị từ chối |
| P03-15 | P03 không làm thay đổi shipments, assignments, tracking_logs | Không ghi ngoài payments |
| P04-01 | CASH mã trống | Hợp lệ, NULL |
| P04-02 | BANK_TRANSFER mã trống/space | VALIDATION_ERROR |
| P04-03 | E_WALLET mã trống/space | VALIDATION_ERROR |
| P04-04 | Tham chiếu >100 ký tự | VALIDATION_ERROR |
| P04-05 | Batch nhiều đơn cùng mã tham chiếu | Hợp lệ, không UNIQUE theo mã |
| P04-06 | Hủy dialog | 0 INSERT, không mở transaction ghi |
| P04-07 | OUTCOME_UNKNOWN P03 → refresh P01/P02 | P03 vẫn khóa |
| P04-08 | OUTCOME_UNKNOWN P03 → refresh P03 thành công | Đối chiếu tập đã chọn rồi mới cho thao tác mới |
| P04-09 | Chuyển tab nhanh, MainFrame 1100×700 | Không kẹt busy, nút hiện đủ |
| P04-10 | P01/P02 regression | Phí và COD thu vẫn hiển thị/ghi theo quy tắc cũ |

**Không xây framework stress test/concurrency mới** cho một lượt này. Tái sử dụng fake JDBC/Swing headless smoke đang có, chỉ bổ sung assert còn thiếu.

### 7.2. JDBC/GUI thực tế — một lượt kiểm thử được duyệt riêng

**Database test đã dùng trước đây**: `LAPTOP-ANHCCB9R / CourierManagement_S01_Test_20261117_01`. **Chỉ SELECT trong lượt triển khai code**; **chưa được tự thực hiện DML**. Trước mỗi lần ghi thật phải kiểm tra đúng server/database từ `ConnectionFactory`, chụp snapshot liên quan và xin chủ dự án duyệt phạm vi.

**Dữ liệu đã từng xác nhận ở lượt P02 (phải SELECT kiểm tra lại):** VD1050 / shipment 1050, assignment 27 (shipper 1), payment **#12** COD_COLLECTED **12.000đ**; chưa có COD_REMITTED vào thời điểm kiểm thử P02. Không giả định hiện giờ vẫn như vậy.

**Đề xuất fixture để chứng minh batch 2 đơn với ít dữ liệu nhất:**
1. **Giữ VD1050 chưa nộp** cho đến khi test batch, nếu SELECT xác nhận còn đủ điều kiện.
2. Sau khi được duyệt ghi, tạo **đúng một** fixture mới `P03_P04_TEST` qua ShipmentService → DispatchService (shipper **1** nếu đủ điều kiện) → TrackingService đến `DA_GIAO` → `PaymentService.recordCodCollection`. Sử dụng COD > 0, lưu ID/amount. Không UPDATE trực tiếp để tạo trạng thái giả.
3. Trên GUI tab Nộp COD, chọn **VD1050 + fixture mới**, cùng shipper, chọn một phương thức P04 (ví dụ `E_WALLET` có tham chiếu `P03-P04-TEST-01`), xem confirm và ghi **một batch**.
4. SELECT kiểm tra có đúng **hai** `COD_REMITTED`: amount bằng COD_COLLECTED từng đơn, assignment trùng, recorded_at hợp lệ, một mã tham chiếu có thể xuất hiện trên cả hai, không có payment trùng.
5. Kiểm tra S05 hiển thị đủ phí đã thu/COD thu/COD nộp, không lẫn doanh thu; không tự ghi P05.
6. Dùng offline smoke cho rollback lỗi đơn thứ hai và batch một đơn để tránh tạo thêm fixture ghi thật.

**Không** chỉnh/xóa/hoàn nguyên các dữ liệu lịch sử S03R/T03/T04/T05 hoặc fixture khác. Không chạy lại smoke tạo P01/P02 trên VD1050. Khi hộp thoại công cụ yêu cầu xác nhận thao tác tài chính, chủ dự án xác nhận riêng trước khi bấm OK, kể cả dữ liệu chỉ là database test.

**Khi test thật không thể chạy:** ghi `NOT RUN`, không báo JDBC/GUI PASS từ smoke giả lập.

---

## 8. Quy trình Git: một nhánh/một PR cho P03 + P04

Sau khi P02 đã merge, từ repo gốc hoặc worktree biệt lập:

```bash
git status -sb
git fetch origin
git log --oneline -8 origin/develop
```

Kiểm tra `origin/develop` có P02 cùng fix đã merge, sau đó (nếu worktree hiện tại an toàn):

```bash
git switch develop
git pull --ff-only origin develop
git switch -c feature/p03-p04-cod-remittance
```

Nếu repo gốc có file tracked/untracked cần bảo vệ, ưu tiên **worktree mới** và không đổi nhánh hoặc dọn repo gốc; kiểm tra đường dẫn/branch trước khi tạo. Không dùng `git reset --hard`, `git clean`, `git stash`, `git add .`, `git add -A`.

**Chưa tự stage/commit/push/merge.** Sau khi nghiệm thu, chỉ stage **file thực tế** thuộc P03/P04, kiểm tra `git diff --cached --name-only`, `git diff --cached --check`; chủ dự án quyết định PR `feature/p03-p04-cod-remittance` → `develop`.

Đặc biệt bảo toàn file untracked trước đây (kế hoạch S04, `ServiceSupport.java`, kế hoạch P01/P02 nếu chưa được commit) và các thay đổi trong `Courier-P02-Fix` nếu còn. Không stage file chứa chuỗi kết nối/mật khẩu.

---

## 9. Tiêu chí hoàn thành (DoD)

**P03:**
- [ ] Có `recordCodRemittanceBatch`, nhận ít nhất 1 đơn; tính đúng tiền từng đơn, cùng shipper đã giao.
- [ ] Duy nhất một REMITTED/đơn, không nộp một phần; đúng assignment DELIVERED của COD_COLLECTED.
- [ ] Khóa shipment tăng dần, kiểm tra lại mọi điều kiện, batch atomic/rollback.
- [ ] Giao diện tab **Nộp COD**, chọn nhiều đơn cùng shipper, tổng read-only, confirm rõ.
- [ ] Không chạm bảng khác, S05 đọc đúng payment đã nộp; dữ liệu không liên quan không đổi.

**P04:**
- [ ] Ba phương thức dùng chung cho P01/P02/P03; validate tham chiếu `trim`, 100 ký tự.
- [ ] Ghi nhận CASH/chuyển khoản/ví chỉ là **Admin xác nhận thủ công**, không chuyển tiền thực.
- [ ] Hộp thoại xác nhận trước ghi, Cancel không INSERT.
- [ ] Giữ `OUTCOME_UNKNOWN` đúng tab, không tự retry; giữ UI 1100×700 ổn định.

**Bàn giao một lượt:**
- [ ] Maven Verify JDK21 PASS và smoke tương ứng ghi rõ số checks.
- [ ] `git diff --check` PASS; thay đổi tối thiểu, không phá P01/P02.
- [ ] Chưa tự DML cho đến khi có phép kiểm thử ghi riêng.
- [ ] Báo cáo rõ `READY FOR JDBC/GUI TEST | NEEDS FIX | BLOCKED`.
- [ ] Sau JDBC/GUI thực tế PASS mới xem xét `APPROVED FOR COMMIT`.

---

## 10. Prompt đầy đủ giao Codex — triển khai P03 + P04 **trong một lượt**

> Dự án: Courier Management System v1.3, Java 21 + Swing + JDBC + SQL Server.  
> Đọc kỹ file **`PlanP03_P04_v1.0-Simplified.md`** và các nguồn đặc tả D04/D06/v1.3 được chỉ ra trong file.  
> **Mục tiêu:** triển khai **P03 và P04 cùng một lượt** trên nhánh `feature/p03-p04-cod-remittance`, tối đa tái sử dụng PaymentDAO/PaymentService/PaymentPanel và test từ P01–P02.  
> **Kiểm tra Git trước:** Xác nhận `origin/develop` đã chứa **P02 kèm các sửa lỗi UI**. Nếu chưa, báo `BLOCKED: P02_BASE_NOT_READY`, không tự merge/cherry-pick hoặc viết trên base thiếu. Bảo vệ repo gốc và mọi worktree/file untracked.  
> **P03:** Thêm `recordCodRemittanceBatch` với danh sách các cặp `(shipmentId, expectedCollectedPaymentId)`, một shipper và một phương thức. Danh sách không trùng; tìm COD_COLLECTED, kiểm tra assignment COMPLETED/DELIVERED/shipper lịch sử; không có COD_REMITTED; tiền/assignment lấy từ payment đã thu, không lấy từ UI. Khóa **tất cả shipment theo ID tăng dần trước khi đọc payment và ghi**, tất cả điều kiện hợp lệ mới INSERT; một transaction, một commit, rollback toàn batch, không tự retry OUTCOME_UNKNOWN. Thêm một tab Swing **Nộp COD** chọn 1/nhiều đơn cùng shipper, tổng và dialog xác nhận.  
> **P04:** Kiểm tra ba PaymentMethod CASH/BANK_TRANSFER/E_WALLET, trim reference tối đa 100 ký tự, chuyển khoản/ví bắt buộc, CASH optional. Tái sử dụng interface/ba class đang có; nếu chưa có, thêm triển khai tối thiểu theo đặc tả OOP nhưng không tạo framework mới. Bảo đảm xác nhận trước ghi cho P03 và giữ P01/P02.  
> **Giới hạn:** Không P05/P06, không sửa schema/seed, không tạo batch table, không thêm các Service/DAO không cần thiết, không đổi source T01–T05. Không dùng DML SQL Server trong lượt lập trình; chỉ SELECT khi cần. Không tự stage/commit/push/merge. Không xóa worktree/file untracked.  
> **Kiểm thử:** Maven clean verify JDK21; smoke cho batch một/nhiều đơn, rollback nếu đơn thứ 2 lỗi, stale/duplicate, cùng shipper, phương thức/reference, Cancel, OUTCOME_UNKNOWN riêng P03, UI 1100×700; kiểm tra git diff --check.  
> **Bàn giao:** Danh sách file sửa, API thực tế, cách giữ assignment/amount/shipper đúng, transaction & lock order, kết quả build/smoke, fixture cho JDBC/GUI, và kết luận `READY FOR JDBC/GUI TEST | NEEDS FIX | BLOCKED`. Dừng sau báo cáo.

---

**Ghi chú:** Việc gộp P03 và P04 trong một lượt chỉ gộp **phát triển code và kiểm thử offline**. Lượt ghi SQL Server/GUI thật vẫn cần xác nhận fixture và phạm vi ghi cụ thể. Không tự coi hoàn thành P05 chỉ vì đã có tab nộp COD.
