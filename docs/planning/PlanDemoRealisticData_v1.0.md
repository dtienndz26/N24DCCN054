# Plan Demo Realistic Data v1.0 — Courier Management System v1.3

**Mục tiêu:** Xây dựng lại dữ liệu **giả lập nhưng hợp lý và đa dạng** để demo các màn hình Vận đơn, Điều phối, Theo dõi, Thanh toán/COD, Dashboard và Báo cáo. Đây là bước chuẩn bị trước Giai đoạn 7, không thay đổi quy tắc nghiệp vụ hoặc cấu trúc 9 bảng.

**Môi trường nguồn cần bảo vệ:** `LAPTOP-ANHCCB9R:1433 / CourierManagement_S01_Test_20261117_01`. Không chạy lệnh ghi/xóa trên database này. Tạo database mới có tên đề xuất `CourierManagement_Demo_Realistic` sau khi xác nhận quyền tạo database.

**Thư mục code:** `E:\Projects\Courier-C05-Final`. Chỉ bắt đầu trên nhánh mới khi P06 đã merge vào `origin/develop` và working tree không có thay đổi tracked chưa được bảo vệ. Giữ mọi file untracked (đặc biệt ServiceSupport.java và các Plan*.md).

## 1. Nguyên tắc bắt buộc

1. **Dữ liệu là synthetic**, không dùng dữ liệu khách hàng thật, email thật hoặc số điện thoại từ danh bạ. Email dùng `example.com`; không tích hợp gửi SMS/email.
2. **Giữ nguyên schema v1.3:** 9 bảng, constraint, computed `tracking_code`, CHECK, FK, unique, filtered index. Không thêm cột/bảng, không `ALTER TABLE` để nới quy tắc vì seed khó chạy.
3. **Không sửa database test hiện tại:** giữ các fixture từ P01–P06 và bằng chứng hash/snapshot. Không `DROP DATABASE`, `TRUNCATE`, `DELETE`, `UPDATE` trong môi trường nguồn.
4. **Một bộ seed có thể chạy lại từ đầu trên database demo trống:** nếu đã có shipments hoặc dữ liệu demo thì báo lỗi, không xóa tự động. Hướng dẫn tái tạo database thủ công sau khi sao lưu và được duyệt riêng.
5. **Không dùng `SYSDATETIME()` làm timestamp của mọi bản ghi.** Tạo mốc từng nghiệp vụ dựa trên lịch sử giả lập. Trong ứng dụng chạy thường, timestamp vẫn do SQL Server cấp như hiện tại. Việc chèn timestamp lịch sử là ngoại lệ chỉ dùng cho script seed demo.
6. **Không fake bằng cách sửa một vài cột status/time mà bỏ qua bảng liên quan.** Tạo chuỗi events hợp lệ và kiểm tra liên kết `shipments` → `assignments` → `tracking_logs` → `payments`.
7. **Không ngầm đánh dấu toàn bộ dữ liệu là đã thanh toán:** phải có đơn chưa thu phí, chưa ghi COD, COD đã thu nhưng chưa nộp và đã nộp đủ.
8. **Không giả định cấu trúc SQL chỉ từ kế hoạch:** đọc `sql/01_schema.sql`, `sql/02_sample_data.sql`, D04, D06, các enum/Service đang có trước khi viết seed.

## 2. Quy mô và thành phần

| Thành phần | Mục tiêu | Nội dung |
|---|---:|---|
| Admin | Tài khoản demo hợp lệ theo cơ chế login hiện có | Không hardcode mật khẩu rõ trong Git |
| Khách hàng | 40 | Tên Việt, nhiều người gửi lặp lại hợp lý, đa dạng địa chỉ và trạng thái active |
| Shipper | 12 | Khác tên, khu vực, giới hạn đơn ACTIVE, lịch sử nhận việc |
| Phương tiện | 12–15 | MOTORBIKE/VAN/TRUCK, sức chứa hợp lệ; vài xe bảo trì/inactive nhưng không có đơn ACTIVE |
| Dịch vụ | Theo 3 service types chính thức | Standard/Express/Same-day; tính phí từ cấu hình và Strategy hiện hành |
| Vận đơn | 150 | Hàng hóa/khối lượng/COD/dịch vụ/người nhận phong phú |
| Assignment | Theo chuỗi nghiệp vụ | Nhiều hơn số đơn được phân công do có 4–8 ca bỏ gán/gán lại |
| Tracking | Theo chuỗi nghiệp vụ | Không ép số lượng; thông thường vài trăm bản ghi, tùy trạng thái |
| Payment | Theo nghiệp vụ | Shipping fee, COD collected, COD remitted (mỗi loại tối đa 1/đơn) |

### Phân bổ 150 trạng thái cuối

| Status | Số lượng |
|---|---:|
| `DA_GIAO` | 90 |
| `DA_HOAN_HANG` | 14 |
| `DANG_GIAO` | 9 |
| `DA_LAY_HANG` | 6 |
| `DA_PHAN_CONG` | 6 |
| `CHO_PHAN_CONG` | 10 |
| `GIAO_THAT_BAI` | 4 |
| `CHO_HOAN_HANG` | 3 |
| `DA_HUY` | 8 |
| **Tổng** | **150** |

Đây là tỷ lệ mục tiêu, không phải mệnh lệnh làm trái sức chứa/giới hạn ACTIVE. Nếu `max_active_shipments` hoặc capacity không đủ, Codex phải điều chỉnh phân bổ hoặc số shipper/xe trước khi tạo, rồi ghi rõ sự khác biệt.

### Nội dung vận đơn phải đa dạng

- Hàng hóa: quần áo, giày dép, sách, tài liệu, đồ gia dụng nhỏ, phụ kiện điện tử, mỹ phẩm đóng gói, thực phẩm khô, dụng cụ văn phòng, linh kiện, kiện hàng lớn.
- Trọng lượng tập trung 0.2–5 kg; một số 5–20 kg; vài kiện nặng hơn chỉ gán xe phù hợp. Không để Same-day đi bằng TRUCK hoặc MOTORBIKE nhận trên 20 kg.
- Có đơn COD=0, COD thấp và COD cao; một số khách gửi nhiều lần, nhưng người nhận/địa chỉ/mô tả không trùng hàng loạt.
- Địa điểm mô phỏng có tính logic theo khu vực giao hàng (ví dụ Bà Rịa – Vũng Tàu, TP.HCM, Đồng Nai) và quãng đường ảnh hưởng thời gian giả lập; không xây module tính tuyến đường mới.
- Tên đầy đủ/Unicode hợp lệ; điện thoại demo đúng định dạng mà hệ thống kiểm tra nhưng tuyệt đối không dùng để liên hệ thực tế.
- Notes tự nhiên, không để 150 bản ghi cùng `Demo data` hoặc một chuỗi giống nhau.

## 3. Thời gian giả lập — phần quan trọng nhất

### Phân phối ngày

- Tạo dữ liệu trải trong khoảng 3–6 tháng gần thời điểm chạy seed, không tập trung vào cùng một ngày.
- Có các đợt đông đơn cuối tuần/đầu tuần và ngày ít đơn; không phân phối đều tuyệt đối như robot.
- Bảo đảm có dữ liệu trong tháng hiện tại, tuần gần nhất và một số hoạt động gần ngày chạy seed để Dashboard có ý nghĩa.
- Lấy `@AnchorDateTime` từ **giờ SQL Server đã xác minh là UTC+7** tại lúc seed, dùng seed số cố định để tái tạo quy luật tương đối; hỗ trợ tùy chọn anchor cố định để chụp demo/so sánh.
- Không tạo timestamp tương lai. Nếu chạy seed quá sớm trong ngày, không ép hoàn tất một đơn trong vài phút chỉ để KPI “hôm nay” khác 0.
- Giờ hoạt động thiên về 08:00–20:00, đôi khi có ca muộn; phút/giây thay đổi, không đặt hàng loạt lúc 00:00 hoặc cùng giây.

### Chuỗi thời gian hợp lý trong từng vận đơn

Ví dụ **đơn giao thành công**, chỉ là mẫu minh họa:

| Event | Timestamp minh họa |
|---|---|
| Tạo đơn, log CHO_PHAN_CONG | 18/11 08:32:17 |
| Phân công, log DA_PHAN_CONG | 18/11 09:16:40 |
| Lấy hàng, log DA_LAY_HANG | 18/11 13:05:26 |
| Đang giao, log DANG_GIAO | 19/11 08:44:11 |
| Đã giao, log DA_GIAO | 19/11 14:27:35 |
| Assignment COMPLETED/DELIVERED | 19/11 14:27:35 |
| Admin xác nhận COD_COLLECTED | 19/11 16:13:48 |
| Shipper nộp COD_REMITTED | 21/11 10:24:09 |

**Lưu ý:** `ended_at` của assignment trùng thời điểm log kết thúc là hợp lý. Ngược lại, hai tracking events kế tiếp của **cùng một vận đơn** không được tùy tiện trùng timestamp. `tracking_logs` đầu tiên có thể có timestamp bằng `shipments.created_at`.

**Quy tắc kiểm chứng** (điều chỉnh khoảng tùy thực tế):

- `created_at` ≤ `assigned_at` ≤ `ended_at` (nếu có), `created_at` ≤ mọi `tracking.changed_at`.
- Timeline theo `(changed_at, tracking_id)` phải khớp ma trận status và `old_status/new_status` nối liên tục.
- Sau log tạo đơn, mỗi bước trạng thái khác nhau có độ trễ thực tế (thường từ vài phút đến nhiều giờ/ngày), không cùng giây; kiểm tra 0 cặp log khác loại cùng `changed_at` trên một đơn.
- Mọi timestamp ≤ `SYSDATETIME()` của demo server.
- Thời điểm SHIPPING_FEE ≥ bước lấy hàng; thời điểm COD_COLLECTED ≥ lúc giao thành công; COD_REMITTED ≥ COD_COLLECTED, có nhiều khoản nộp ngày sau.
- `tracking_logs.new_status` cuối cùng bằng `shipments.status` hiện tại.

### Kịch bản trạng thái cần có

1. Giao thành công bình thường.
2. Bỏ phân công trước lúc lấy hàng: `DA_PHAN_CONG → CHO_PHAN_CONG`, assignment cũ `CLOSED/UNASSIGNED`; gán shipper mới, giao thành công; COD gắn với **assignment DELIVERED cuối cùng**.
3. Giao thất bại có lý do → thử giao lại → giao thành công; không vượt số lần thất bại mà TrackingService quy định.
4. Giao thất bại 1–3 lần → `CHO_HOAN_HANG → DA_HOAN_HANG`, assignment `COMPLETED/RETURNED`.
5. Đơn mới chờ phân công; đang phân công; đã lấy; đang giao; giao thất bại chờ xử lý; chờ hoàn; hủy hợp lệ trước khi lấy hàng.
6. Các trạng thái chưa kết thúc có assignment ACTIVE đúng quy tắc; các trạng thái cuối không còn ACTIVE. Không có một xe/shipper vượt giới hạn ACTIVE hoặc tổng tải.

## 4. Tạo dữ liệu thanh toán thực tế

- `SHIPPING_FEE`: chỉ với đơn ở một trong 6 trạng thái hợp lệ, amount = `shipping_fee`, `assignment_id = NULL`; rải thời điểm ghi nhận.
- `COD_COLLECTED`: chỉ với `DA_GIAO` có `cod_amount > 0`, amount = `cod_amount`, assignment là `COMPLETED/DELIVERED` của chính đơn, shipper xác định từ assignment.
- `COD_REMITTED`: chỉ khi có COD_COLLECTED cùng assignment, toàn phần, ghi nhận sau thu; có khoản nộp sau 1–3 ngày, thậm chí khác kỳ ngày báo cáo.
- Không có hai payment cùng `(shipment_id, transaction_type)`. Không có refund/partial COD theo v1.3.
- Cả `CASH`, `BANK_TRANSFER`, `E_WALLET` xuất hiện. Hai phương thức sau có reference Unicode/ASCII không rỗng ≤100 ký tự; có thể dùng chung reference cho các đơn cùng một lần nộp batch.
- Bố trí ít nhất 3–5 vận đơn **đã giao, COD dương, chưa COD_COLLECTED** để demo danh sách thiếu thu P05/P06.
- Bố trí ít nhất 5 vận đơn **COD_COLLECTED nhưng chưa COD_REMITTED** để demo số dư phải nộp khác 0.
- Có ít nhất 5 vận đơn đủ điều kiện **chưa ghi SHIPPING_FEE** để tab Phí không chỉ toàn “Đã thu”.
- Có các đơn `COD=0` (không được phát sinh COD_COLLECTED), và các ca COD đủ/thiếu đối soát để minh họa.
- Doanh thu phí chỉ cộng SHIPPING_FEE, không cộng COD.

## 5. Thiết kế script và tài liệu

Trước khi ghi, đọc cách seed hiện tại; đề xuất các file:

- `sql/demo/02_demo_realistic_data.sql`: seed SQL Server sau khi chạy **schema v1.3 trên database demo trống**. Phải tự tạo hoặc hướng dẫn seed master/admin/service_types cần thiết; không phụ thuộc vào chạy đồng thời `02_sample_data.sql` cũ nếu file cũ chèn luôn shipments.
- `sql/tests/demo_realistic_checks.sql`: **chỉ SELECT và assertions đọc**, có thể `THROW` nếu dữ liệu sai; không UPDATE hoặc DELETE.
- `docs/demo-data/README.md`: thứ tự chạy, database target, cách chọn cấu hình JDBC, seed/anchor, đối chiếu trước–sau, giới hạn và rollback an toàn.
- `docs/demo-data/DEMO_SCENARIOS.md`: ID/tracking code của ca đẹp nhất: giao thành công; retry; hoàn; bỏ gán/gán lại; thiếu COD; COD chưa nộp; nộp ngày khác; báo cáo ngày/tháng.

Nếu Codex thấy một file seed Java tạm là cách ngắn nhất để tái sử dụng Strategy/Service thì có thể đề xuất, nhưng **không sửa Service production để backdate**. Chỉ giữ phần cần thiết phục vụ seed, không phát triển framework giả dữ liệu.

### Đặc tính kỹ thuật script

- Ràng buộc target database rõ ràng; `DB_NAME()` phải bằng tên demo đích; nếu sai `THROW` ngay **trước mọi lệnh ghi**.
- Kiểm tra schema có đủ 9 bảng và môi trường sạch; nếu có bản ghi demo trước đó thì fail-fast, không tự xóa.
- Dùng `N'...'` cho tiếng Việt, `DECIMAL` cho tiền/trọng lượng; lấy PK sinh ra qua `OUTPUT INSERTED`/`SCOPE_IDENTITY` thay vì dự đoán ID; không ghi `tracking_code` computed.
- Có thể dùng T-SQL `INSERT` với `DATETIME2(0)` lịch sử **chỉ trong demo**, kèm comment giải thích quy tắc mặc định `SYSDATETIME()` cho app thật.
- Dùng thuật toán dữ liệu xác định theo seed (`@Seed`) và mốc thời gian; tránh phụ thuộc `NEWID()` hoàn toàn ngẫu nhiên khiến không tái hiện được lỗi.
- Đảm bảo SQL Server constraint đi qua tự nhiên; không `NOCHECK CONSTRAINT`, không `DISABLE TRIGGER`, không bỏ FK hay unique.
- `BEGIN TRY / BEGIN TRAN / COMMIT` và `CATCH / ROLLBACK / THROW`; hạn chế transaction quá dài nếu không cần. Khả năng chạy 1 lần trên DB trống và rollback khi lỗi.
- Không hardcode mật khẩu/plaintext; nếu cần Admin demo phải đi theo cách hash/khởi tạo tài khoản hiện có.
- Không thay đổi `01_schema.sql`, `02_sample_data.sql` cũ trừ khi có đề xuất riêng được duyệt.

## 6. Các kiểm tra chất lượng bắt buộc

1. **Ràng buộc:** FK, UNIQUE, CHECK, filtered ACTIVE, enum codes hợp lệ. Không có bảng/cột ngoài v1.3.
2. **Chuỗi trạng thái:** log đầu, old/new nối liên tục, log cuối = `shipments.status`, không thiếu log khi đổi status.
3. **Thời gian:** không ở tương lai, log theo thứ tự; không có 2 chuyển trạng thái của một đơn cùng giây; assignment start/end đúng; tiền sau nghiệp vụ tương ứng.
4. **Assignment:** mỗi shipment tối đa 1 ACTIVE; end_reason/status chính xác; ràng buộc shipper/vehicle tải trọng/giới hạn theo mô hình v1.3; shipper COD theo DELIVERED.
5. **Phí:** phí theo Service Strategy + cấu hình service_types (không ngẫu nhiên), phương thức/reference hợp lệ.
6. **COD:** không sai assignment/số tiền; không thu trước giao; không nộp trước thu; không trùng; nhóm thiếu thu/chưa nộp tồn tại thật.
7. **Đa dạng:** nhiều ngày/giờ/tháng, trạng thái, shipper, khách hàng, dịch vụ, hàng hóa, phương thức; không có các chuỗi placeholder hàng loạt.
8. **Báo cáo:** kiểm thử Dashboard và P05/P06 trên DB demo với ít nhất một kỳ ngày có giao/thu phí và một kỳ thu COD khác kỳ nộp.
9. **GUI:** MainFrame 1100×700; các màn hình 9 menu; 4 tab Payment; 4 tab Report; ShipmentDetailDialog timeline có giờ khác nhau; sort theo tiền/ngày chính xác.
10. **Bảo toàn:** `CourierManagement_S01_Test_20261117_01` không đổi. So sánh schema demo = schema gốc; không kết nối nhầm database khi tạo dữ liệu.

## 7. Quy trình triển khai có kiểm soát

**Lượt A — Audit & code seed (không DML):**

- Kiểm tra P06 đã merge, Git clean tracked và file untracked được bảo vệ.
- Đọc schema, sample cũ, service/enum, auth và configuration.
- Tạo các SQL seed + audit + README + kịch bản. Đọc/kiểm tra mã nguồn, static checks.
- Báo cáo `READY TO CREATE DEMO DATABASE` hoặc `NEEDS FIX/BLOCKED`, danh sách lệnh ghi dự kiến.
- Chưa tạo database, chưa chạy seed, chưa chuyển JDBC cấu hình.

**Lượt B — Build DB demo sau khi chủ dự án duyệt riêng:**

- Tạo DB `CourierManagement_Demo_Realistic` (CREATE, không DROP DB khác).
- Chạy schema chính thức trên DB mới và seed đã kiểm tra, rồi script assertions. Toàn bộ DML chỉ trên DB demo.
- Xác minh JDBC thực tế DB_NAME, số lượng bảng/dòng và trạng thái.
- So sánh database test cũ trước/sau để xác nhận không bị đổi.

**Lượt C — Nghiệm thu giao diện:**

- Trỏ **cấu hình local** của ứng dụng sang DB demo; không commit mật khẩu hoặc đường dẫn máy cá nhân.
- Kiểm tra thực tế ShipmentDetailDialog, Dashboard, Reports, PaymentPanel và các luồng hiển thị.
- Không chạy smoke JDBC có ghi trên DB demo hoặc thao tác ghi tay khi đang chụp minh chứng, trừ khi có ca riêng được phê duyệt.
- Nếu cần sửa data, sửa seed và tạo lại DB demo được cấp phép; không sửa dữ liệu bằng DML ad-hoc khiến seed không tái tạo được.

## 8. Điều kiện DONE

- Bảo đảm schema 9 bảng nguyên vẹn; seed chạy thành công trên database demo trống.
- Khoảng 150 shipment, trạng thái và lịch sử đủ phong phú, không trùng hàng loạt `created_at` hoặc nhiều tracking event cùng giây trong một đơn.
- Dữ liệu payment/assignment/tracking nhất quán; các tab P01–P06 hiển thị có dữ liệu thực tế để demo.
- Có ca bỏ gán → gán lại → COD đúng shipper hoàn thành; retry; hoàn; missing COD; pending remittance; nộp COD sau ngày thu.
- `sql/tests/demo_realistic_checks.sql` PASS; Maven build trên code hiện tại không bị ảnh hưởng.
- Demo GUI 1100×700 PASS; database test cũ không thay đổi.
- Tất cả thao tác đã ghi chỉ diễn ra sau khi người dùng xác nhận database đích.
