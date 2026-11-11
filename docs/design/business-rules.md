# Quy tắc nghiệp vụ — Courier v1.3

**Nguồn:** S §5–8, decisions.md R01–R22 và Q01–Q06. Các chi tiết N01–N08 là phương án thiết kế cần duyệt ở review.md; không làm thay đổi baseline.

## 1. Khái niệm và bất biến

**Assignment (lần phân công)** là một nhiệm vụ có định danh riêng, gắn một đơn, một shipper và một xe tại lúc gán. **ACTIVE (còn hiệu lực)** bao gồm chờ lấy, lấy hàng, đang giao, thất bại và chờ hoàn; chỉ đóng khi bỏ gán/hủy/giao xong/hoàn xong.

| Mã | Bất biến sau commit |
|---|---|
| I01 | CHO_PHAN_CONG/DA_HUY không có ACTIVE |
| I02 | DA_PHAN_CONG/DA_LAY_HANG/DANG_GIAO/GIAO_THAT_BAI/CHO_HOAN_HANG có đúng 1 ACTIVE |
| I03 | DA_GIAO có assignment COMPLETED/DELIVERED; DA_HOAN_HANG có COMPLETED/RETURNED; không ACTIVE |
| I04 | Mỗi đơn ít nhất 1 log tạo, log mới nhất khớp trạng thái hiện tại |
| I05 | activeCount ≤ max_active_shipments; activeWeight ≤ capacity_kg |
| I06 | Assignment mới dùng đúng xe hiện tại của shipper; xe/shipper hoạt động; lịch sử xe không chạy theo xe hiện tại |
| I07 | Mỗi đơn ≤1 payment/transaction_type; amount>0; không sửa/xóa payment đã xác nhận |
| I08 | COD gắn đúng shipment và assignment COMPLETED/DELIVERED; thu/nộp cùng assignment, amount=cod_amount |
| I09 | REMITTED chỉ sau COLLECTED; mỗi đơn nộp toàn phần; một batch cùng shipper |
| I10 | Phí chốt trong shipment; COD không cộng doanh thu phí; số dư0 không chứng minh đã ghi nhận COD |

## 2. Chuyển trạng thái và chủ thao tác

Ngoài bảng dưới đều bị chặn. UI chỉ gọi đúng lệnh nghiệp vụ; không có API “set status tùy ý”. Tạo/hủy/phân công cùng gọi nguồn chuyển trạng thái trong TrackingService bằng Connection của lệnh đang chạy.

| Từ | Sang | Lệnh sở hữu | Điều kiện / tác động assignment |
|---|---|---|---|
| Chưa tồn tại | CHO_PHAN_CONG | ShipmentService.create | Tạo shipment + initial log, chưa assignment |
| CHO_PHAN_CONG | DA_PHAN_CONG | DispatchService.assign | Đủ năng lực, tạo ACTIVE |
| CHO_PHAN_CONG | DA_HUY | ShipmentService.cancel | Hủy trước lấy, không tạo assignment giả |
| DA_PHAN_CONG | CHO_PHAN_CONG | DispatchService.unassign | Chưa lấy, có lý do; ACTIVE→CLOSED/UNASSIGNED |
| DA_PHAN_CONG | DA_HUY | ShipmentService.cancel | ACTIVE→CLOSED/CANCELED cùng transaction |
| DA_PHAN_CONG | DA_LAY_HANG | TrackingService.updateStatus | Có đúng1 ACTIVE, giữ ACTIVE |
| DA_LAY_HANG | DANG_GIAO | TrackingService.updateStatus | Giữ ACTIVE |
| DANG_GIAO | GIAO_THAT_BAI | TrackingService.updateStatus | Lý do bắt buộc; ghi thêm1 failure log, giữ ACTIVE |
| GIAO_THAT_BAI | DANG_GIAO | TrackingService.updateStatus | failureCount<3, cùng assignment/shipper/xe |
| GIAO_THAT_BAI | CHO_HOAN_HANG | TrackingService.updateStatus | Quyết định hoàn, vẫn ACTIVE |
| DANG_GIAO | DA_GIAO | TrackingService.updateStatus | ACTIVE→COMPLETED/DELIVERED |
| CHO_HOAN_HANG | DA_HOAN_HANG | TrackingService.updateStatus | ACTIVE→COMPLETED/RETURNED |

```mermaid
stateDiagram-v2
    [*] --> CHO_PHAN_CONG
    CHO_PHAN_CONG --> DA_PHAN_CONG : Phân công
    DA_PHAN_CONG --> CHO_PHAN_CONG : Bỏ gán
    CHO_PHAN_CONG --> DA_HUY : Hủy
    DA_PHAN_CONG --> DA_HUY : Hủy
    DA_PHAN_CONG --> DA_LAY_HANG
    DA_LAY_HANG --> DANG_GIAO
    DANG_GIAO --> DA_GIAO
    DANG_GIAO --> GIAO_THAT_BAI : Có lý do
    GIAO_THAT_BAI --> DANG_GIAO : Số thất bại nhỏ hơn 3
    GIAO_THAT_BAI --> CHO_HOAN_HANG
    CHO_HOAN_HANG --> DA_HOAN_HANG
    DA_GIAO --> [*]
    DA_HOAN_HANG --> [*]
    DA_HUY --> [*]
```

Đếm thất bại bằng log new_status=GIAO_THAT_BAI. Lần thứ3 vẫn ghi nhận được; ở trạng thái đó không retry nữa, chỉ chọn hoàn. Không hiểu thành “được retry3 lần nữa”, không tự đóng assignment khi thất bại. Hoàn sớm sau thất bại lần1/2 vẫn hợp lệ. Không tự tăng phí vì retry/hoàn.

| Assignment.status | end_reason | ended_at |
|---|---|---|
| ACTIVE | NULL | NULL |
| CLOSED | UNASSIGNED hoặc CANCELED | Có, ≥assigned_at |
| COMPLETED | DELIVERED hoặc RETURNED | Có, ≥assigned_at |

CANCELED là mã chính xác của v1.3. Giữ assignment cũ khi bỏ gán, không UPDATE shipper_id/vehicle_id của dòng lịch sử. N07 đề xuất bất biến các dòng đã đóng, log và payment, không cung cấp API sửa/xóa.

## 3. Phân công và hồ sơ

Trong transaction, kiểm tra lại đơn CHO_PHAN_CONG và không ACTIVE; shipper ACTIVE, có xe hiện tại; xe ACTIVE; phù hợp một kiện; activeCount+1≤max; activeWeight+weight≤capacity. Bằng giới hạn vẫn nhận được. Danh sách ứng viên trên UI chỉ tham khảo, không là kết quả xác thực cuối.

- Xe máy: weight≤20kg và ≤capacity. Van: weight≤capacity. Truck: weight≤capacity và service_code khác SAME_DAY. Tổng tải phải kiểm tra thêm trong DispatchService, không có truy vấn SQL trong Vehicle.supportsShipment.
- Phân công dùng shippers.vehicle_id do Service đọc, UI không được chọn một xe khác để lách quan hệ hiện tại.
- service_area tùy chọn, chỉ tham khảo; không chặn theo địa chỉ. Same-day không tự kiểm tra thời hạn giao thực tế.
- Failure/chờ hoàn chiếm suất và tải. Giao/hoàn/bỏ gán/hủy đóng assignment mới giải phóng.
- Không đổi/bỏ xe hoặc cho nghỉ khi shipper còn ACTIVE. max_active_shipments≥1, giảm không thấp hơn số ACTIVE.
- Xe bảo trì/ngừng không nhận phân công; không đưa vào trạng thái đó nếu còn ACTIVE. N01 bổ sung chặn sửa loại xe/capacity trong lúc ACTIVE.
- Mỗi xe hiện tại tối đa một shipper, nhiều shipper có vehicle_id=NULL hợp lệ. Gán xe từ ShipperPanel, VehiclePanel hiển thị người dùng chỉ đọc.
- Không xóa hồ sơ đã được tham chiếu. Hồ sơ chưa dùng có thể xóa nếu không còn liên kết; hồ sơ có lịch sử dùng ngừng hoạt động/nghỉ khi đủ điều kiện. Không DELETE đơn, assignment, log, payment.
- N04: customer/service đã dừng chỉ chặn đơn mới; các đơn đã chốt tiếp tục được điều phối/tracking. Khi đổi weight/service để báo giá lại phải dùng service đang hoạt động. Không đổi người gửi sau tạo.

## 4. Phí và dữ liệu đơn

| Service | base | extra/kg vượt1 | Phụ phí | max kg |
|---|---:|---:|---|---:|
| STANDARD | 25.000 | 5.000 | 0 | 30 |
| EXPRESS | 35.000 | 10.000 | 10.000 nếu weight>3 | 20 |
| SAME_DAY | 50.000 | 15.000 | 20.000 cố định | 5 |

extraUnits=max(0,ceil(weight−1)); fee=base+extraUnits×extra+phụ phí theo Strategy. Kiểm tra weight>0 và ≤max trước tính. Java BigDecimal, tiền VNĐ nguyên, weight DECIMAL(8,2). N02 đề xuất từ chối weight hơn2 số lẻ/tiền có phần lẻ thay vì âm thầm làm tròn; extraUnits làm tròn **số kg tính thêm**, không làm tròn dữ liệu nhập tùy ý.

| Biên | Expected |
|---|---:|
| Standard0,01 /1 /1,01 /2 /30 /30,01kg | 25.000 /25.000 /30.000 /30.000 /170.000 /từ chối |
| Express2 /3 /3,01 /4 /20 /20,01kg | 45.000 /55.000 /75.000 /75.000 /235.000 /từ chối |
| Same-day2 /5 /5,01 /6kg | 85.000 /130.000 /từ chối /từ chối |

Các con số đọc từ service_types; không hard-code giá trong subclass, không tính bản thứ hai trong SQL. Thiếu/sai cấu hình phải trả lỗi; không default giá0. Mọi đơn shipping_fee>0, base_fee>0; không miễn phí vận chuyển.

Tạo đơn chốt pickup/delivery/recipient và phí; tên/SĐT người gửi lấy hồ sơ Customer hiện hành. Chỉ sửa tại CHO_PHAN_CONG: người nhận, địa chỉ, mô tả, weight/service/COD/notes; không sửa sender_customer_id, tracking_code, created_at hoặc ID. Muốn sửa đơn DA_PHAN_CONG phải bỏ gán trước; hủy đã gán thì đóng trực tiếp CANCELED, không ép bỏ gán trước.

N03: chỉ đổi recipient/notes/địa chỉ thì giữ phí cũ; weight/service thực sự đổi mới tính lại theo cấu hình hiện hành. Khi lưu khác fee preview, trả PRICE_CHANGED cho xem lại trước lệnh mới. Đọc đơn cũ không tính lại phí. Không lưu rate-history/bảng giá mới, nên không tái dựng được các con số bảng giá cũ đã bị thay, chỉ giữ phí chốt.

Mã KH/SP/XE hiển thị từ ID; shipment có tracking_code computed từ shipment_id (VD123), không nhập tay/không pad cắt số, không UUID. IDENTITY có thể có khoảng trống sau rollback, không yêu cầu liên tục.

## 5. Dòng tiền, điều kiện thu/nộp

| Loại | Bên trả → nhận | Khi được ghi | Liên kết/số tiền |
|---|---|---|---|
| SHIPPING_FEE | Người gửi → chi nhánh | Một trong DA_LAY_HANG, DANG_GIAO, GIAO_THAT_BAI, CHO_HOAN_HANG, DA_GIAO, DA_HOAN_HANG; chưa ghi phí | assignment=NULL; amount=shipping_fee |
| COD_COLLECTED | Người nhận → shipper | DA_GIAO, COD>0, đúng assignment COMPLETED/DELIVERED, chưa COLLECTED | Đúng assignment giao; amount=cod_amount |
| COD_REMITTED | Shipper → chi nhánh | Có COLLECTED, chưa REMITTED, toàn phần | Cùng assignment và amount như COLLECTED |

Không có thu/nộp COD với cod_amount=0. Thu phí/COD độc lập: không cần thu phí trước khi ghi COD hoặc đánh dấu DA_GIAO. Hoàn hàng vẫn thu đủ phí chốt khi chưa thu, không thu COD; không có hoàn phí. COD chuyển khoản/ví vẫn trả cho shipper; không có chuyển trực tiếp chi nhánh trong MVP.

CASH không bắt buộc reference; BANK_TRANSFER/E_WALLET bắt buộc mã tham chiếu không rỗng. Một lần nộp nhiều đơn có thể chung mã; không UNIQUE(reference_code). Phương thức COLLECTED có thể khác REMITTED.

Trước ghi có hộp xác nhận đơn/shipper/loại khoản/số tiền/phương thức. UI không truyền amount tùy nhập, assignmentId chọn tùy ý hoặc recordedAt. Sau xác nhận chứng từ không sửa/xóa. Batch cùng shipper theo Q06, ≥1 đơn không lặp, một phương thức trên form: kiểm tra tất cả dưới khóa rồi một REMITTED/đơn, một transaction. Một dòng sai → rollback toàn bộ, không tự bỏ qua.

## 6. Ngày và báo cáo

recorded_at do SQL Server ghi bằng cơ chế thời gian DB; server demo UTC+7, không nhập tay/backdate/collected_at. Nhãn ngày COD phải là **Ngày ghi nhận thu COD**. Ngày D dùng [D00:00, D+1 00:00); ngày đến của UI bao gồm, biên trên truyền DAO là ngày sau loại trừ.

| Chỉ số | Mốc ngày/đơn vị tính |
|---|---|
| Tạo hôm nay/kỳ | shipments.created_at, 1 dòng/đơn |
| Đang giao hiện tại | shipments.status=DANG_GIAO, không áp kỳ tạo |
| Giao/hoàn theo kỳ | logs.changed_at khi new_status=DA_GIAO/DA_HOAN_HANG |
| Hiệu suất shipper | Cùng kỳ log hoàn tất; shipper từ đúng assignment COMPLETED/DELIVERED hoặc RETURNED; giao/(giao+hoàn), mẫu0: Chưa có dữ liệu |
| Đơn tạo trong kỳ theo trạng thái | Lọc created_at; nhóm status hiện tại, ghi nhãn rõ |
| Phí đã thu | SHIPPING_FEE.recorded_at, SUM amount; không shipping_fee chưa thu |
| Đối soát COD | Lọc COD_COLLECTED.recorded_at, shipper từ assignment của dòng đó; nối REMITTED đúng shipment+assignment, nộp đến thời điểm xem |
| Đã giao chưa ghi COD | Danh sách riêng cod_amount>0, chưa COLLECTED; N05 lọc ngày log giao, không có ngày ghi nhận để lọc |

Đang xử lý gồm 6 trạng thái chưa kết thúc. Không đếm assignment UNASSIGNED/CANCELED vào hiệu suất; không đếm nhiều failure logs thành nhiều đơn. COD không doanh thu phí. Dùng một tập CodRow gốc COLLECTED để tính chi tiết và tổng, không JOIN mọi log/assignment rồi SUM nhân dòng.

Ví dụ ghi thu350.000+250.000+200.000 ngàyA, nộp2 đơn đầu ngàyB: xem kỳ ghi nhậnA sau nộp → thu800.000/nộp600.000/còn200.000. KỳB không có COLLECTED thì đối soát kỳ thuB là0/0/0 dù có chuyển tiền nộp ngàyB. Báo cáo này không phải dòng tiền theo ngày nộp.

Đơn DA_GIAO chưa ghi COD không bị diễn giải là đã đối soát chỉ vì chưa có nợ ghi nhận. Báo cáo thiếu ghi nhận không cộng vào tổng COLLECTED. Chi tiết và tổng cùng dữ liệu đọc; không dùng NOLOCK, không tuyên bố báo cáo lịch sử as-of khi hệ thống không lưu cơ chế đó.
