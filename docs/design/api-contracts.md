# D06 — Hợp đồng UI, Service và DAO

**API thiết kế v1.3 để duyệt, không phải mã Java.** Tên phương thức là hợp đồng trao đổi để chia module. Mọi thao tác ghi kiểm tra lại dữ liệu DB, không dựa vào nút đã khóa ở UI. R01–R22/Q01–Q06 được giữ nguyên; các chi tiết N01–N08 là phương án chờ duyệt ở [review.md](review.md).

## 1. Hợp đồng chung

- UI truyền ID và dữ liệu nhập qua Command; không truyền Connection, SQL, actorId tùy chọn, số tiền thanh toán tự nhập hoặc xe giao hàng tùy ý.
- `session` do AuthenticationService tạo sau đăng nhập, cung cấp adminId cho các lệnh; mỗi lệnh kiểm tra phiên và Admin còn hoạt động. Không lấy adminId từ ô nhập.
- `Result<T>` theo khái niệm có nhánh thành công `data` hoặc thất bại `AppError(code,message,fieldErrors,conflictingIds)`. Đây là kiểu trả kết quả dự kiến, không phải yêu cầu xây framework.
- Service trả DTO/View đã tách tài nguyên JDBC; không trả ResultSet/lazy object, không đưa password_hash ra UI. Tài nguyên phải đóng trước trả kết quả.
- Tiền/cân nặng đi qua BigDecimal, ID int, ngày LocalDate, thời điểm LocalDateTime theo +07:00. UI chỉ định dạng chuỗi VNĐ/kg; không quyết định phép làm tròn hay số tiền cuối.
- Trim chuỗi trước kiểm tra; chuỗi tùy chọn rỗng → NULL. Họ tên/địa chỉ bắt buộc không rỗng, độ dài theo [data-dictionary.md](data-dictionary.md); SĐT là chuỗi, không parse số làm mất số 0. Đề xuất định dạng SĐT 8–15 chữ số sau bỏ khoảng trắng/dấu phân cách, có thể có dấu + đầu; đây là đề xuất validation thuộc N02 cần duyệt cùng form; không đặt UNIQUE nếu nguồn chưa yêu cầu.
- UI tạo SwingWorker cho tác vụ DB, nhận kết quả và cập nhật trên EDT; đang xử lý thì disable nút. Không giữ Connection/khóa trong khi chờ Admin bấm hộp thoại xác nhận.
- Lỗi nghiệp vụ trả rõ nguyên nhân bằng tiếng Việt; lỗi SQL kỹ thuật ghi nội bộ, UI nhận thông báo an toàn và mã lỗi. Không lộ mật khẩu/URL kết nối.

### Kiểm soát dữ liệu cũ

`ShipmentStamp` là DTO gồm status và lastTrackingId lúc UI đọc. Lệnh đổi trạng thái/assign/unassign/cancel kiểm tra lại stamp dưới khóa. Nếu assignment đã đổi, so cả expectedAssignmentId. Sửa vận đơn/hồ sơ dùng expectedOriginal (các trường gốc lúc mở form), so với dữ liệu DB dưới khóa để tránh ghi đè sửa đổi từ cửa sổ khác. Không thêm rowversion/cột token trong vòng thiết kế này.

Dữ liệu cũ → STALE_DATA, tải lại chi tiết, không tự ghi đè. Không coi việc UI đang chọn một dòng là bằng chứng trạng thái vẫn còn hợp lệ.

## 2. DTO/Command dùng chung

| Kiểu thiết kế | Dữ liệu tối thiểu |
|---|---|
| AdminSession | adminId, username; không chứa password/hash |
| ShipmentCreateCommand | senderCustomerId, recipientName/Phone, pickupAddress, deliveryAddress, goodsDescription, weightKg, serviceTypeId, codAmount, notes |
| ShipmentUpdateCommand | recipientName/Phone, pickupAddress, deliveryAddress, goodsDescription, weightKg, serviceTypeId, codAmount, notes; không có senderCustomerId/trackingCode/createdAt |
| FeeQuote | serviceTypeId, serviceCode, weightKg, extraUnits, phụ phí áp dụng, totalFee; dữ liệu preview, không có quyền chốt giá |
| ShipmentStamp | status, lastTrackingId |
| ShipmentSummary/Detail | ID/mã, dữ liệu đơn, shippingFee/codAmount, stamp; detail thêm history/assignment/paymentSummary |
| AssignCommand | shipmentId, shipperId, expectedStamp; không nhận vehicleId để thay xe hiện tại |
| UnassignCommand/CancelCommand | shipmentId, expectedStamp, expectedAssignmentId nếu có, reason |
| StatusChangeCommand | shipmentId, expectedStamp, expectedAssignmentId, targetStatus, note |
| FeeReceiptCommand | shipmentId, methodCode, referenceCode; không nhận amount/assignmentId/recordedAt |
| CodCollectionCommand | shipmentId, expectedDeliveredAssignmentId từ View xác nhận (chỉ so dữ liệu cũ), methodCode, referenceCode; Service tự tìm assignment DELIVERED làm nguồn sự thật |
| CodRemittanceBatchCommand | shipperId, danh sách shipmentId không lặp, expectedCollectedPaymentId theo từng đơn, methodCode, referenceCode |
| CodReconciliationFilter | shipperId, fromRecordedDate, toRecordedDate (bao gồm) |
| CodReconciliationView | danh sách CodRow, totalCollected, totalRemitted, totalPending, loadedAt, nhãn ngày lọc |
| CodRow | shipmentId/code, assignmentId, shipperId/name, collectionRecordedAt/amount, remittanceRecordedAt/amount, pending |
| MissingCodRow | shipmentId/code, shipperId/name từ assignment DELIVERED, deliveredAt, codAmount chưa ghi nhận; không có collectionRecordedAt |
| Master…Draft | Các trường nhập tương ứng customers/shippers/vehicles trong từ điển; không nhận trường dẫn xuất |
| AppError | code, message, fieldErrors, conflictingIds, thông tin làm mới/báo giá mới khi cần |

UI hiển thị người gửi từ Customer hiện hành và địa chỉ/người nhận chốt theo shipment theo v1.3. Detail không đưa danh sách có thể sửa payment/log; đây là view chỉ đọc.

## 3. Hợp đồng UI → Service

### Xác thực, hồ sơ và dữ liệu chọn

| UI/lệnh | Service.method và đầu vào | Trả về | Điều kiện/ghi dữ liệu |
|---|---|---|---|
| LoginFrame | AuthenticationService.login(username,passwordChars) | AdminSession | Tài khoản hoạt động, hash đúng; sai trả thông báo chung |
| MainFrame đăng xuất | AuthenticationService.logout(session) | Thành công | Hủy phiên ứng dụng, đóng màn hình nghiệp vụ; không thêm bảng session |
| CustomerPanel danh sách | CustomerService.search(CustomerFilter) | List<CustomerRow> | Mã/tên/SĐT/trạng thái; kết quả rỗng là list rỗng |
| Customer thêm/sửa | CustomerService.create(draft,session); update(id,draft,expectedOriginal,session) | CustomerView | Kiểm tra bắt buộc/định dạng; update có khóa và so original |
| Customer ngừng/kích hoạt/xóa | CustomerService.setActive(id,value,expectedOriginal,session); deleteUnused(id,expectedOriginal,session) | CustomerView/hoàn tất | Xóa chỉ khi không có shipment tham chiếu; nếu có yêu cầu ngừng hoạt động rõ ràng |
| ShipperPanel CRUD | ShipperService.search/create/update tương tự | ShipperView/List | update hồ sơ không tự thay xe qua draft chung; activeCount do query |
| Shipper nghỉ/kích hoạt | ShipperService.setWorkStatus(id,status,expectedOriginal,session) | ShipperView | Nghỉ chỉ khi không có ACTIVE |
| Shipper gán/bỏ xe | ShipperService.changeCurrentVehicle(shipperId,newVehicleId nullable,expectedOldVehicleId,session) | ShipperView | Không ACTIVE của shipper; xe mới hợp lệ/không bị dùng; UQ bảo vệ |
| Shipper xóa | ShipperService.deleteUnused(id,expectedOriginal,session) | Hoàn tất | Không lịch sử, không có xe hiện tại; nếu có lịch sử chỉ dùng nghỉ khi hợp lệ |
| VehiclePanel CRUD | VehicleService.search/create/update tương tự | VehicleView/List | Hồ sơ theo N01; không gán shipper tại đây |
| Xe đổi trạng thái | VehicleService.setStatus(id,status,expectedOriginal,session) | VehicleView | Bảo trì/ngừng khi không ACTIVE |
| Xe xóa | VehicleService.deleteUnused(id,expectedOriginal,session) | Hoàn tất | Không assignment lịch sử và không shipper đang giữ |
| Chọn customer/dịch vụ | CustomerService.listActive(); ShipmentService.listAvailableServices() | Các Option DTO | Không tạo ServiceTypePanel mới |

`ShipperService.update` nhận maxActiveShipments, phải khóa/check không giảm dưới activeCount. Các lệnh search/detail không sửa dữ liệu. Việc xóa không tự đổi thành ngừng dùng âm thầm; UI trình bày đúng hành động và lý do nếu bị từ chối.

### Vận đơn, điều phối và tracking

| UI/lệnh | Service.method và đầu vào | Trả về | Hậu điều kiện |
|---|---|---|---|
| Preview phí | ShipmentService.quoteFee(weightKg,serviceTypeId) | FeeQuote | Không ghi DB |
| Tạo đơn | ShipmentService.create(ShipmentCreateCommand,expectedPreviewFee,session) | ShipmentDetail | 1 shipment +1 initial log, hoặc không có gì |
| Tìm/chi tiết | ShipmentService.search(filter); getDetail(id) | List/ShipmentDetail | Không cập nhật phí khi đọc |
| Sửa đơn | ShipmentService.update(id,ShipmentUpdateCommand,expectedOriginal,expectedPreviewFee khi đổi giá,session) | ShipmentDetail | Chỉ CHO_PHAN_CONG; giữ phí nếu không đổi cân/dịch vụ |
| Hủy đơn | ShipmentService.cancel(CancelCommand,session) | ShipmentDetail | Đổi trạng thái+log, đóng ACTIVE nếu có, giữ lịch sử |
| Danh sách shipper phù hợp | DispatchService.findCandidates(shipmentId) | List<CandidateView> | currentVehicleId, activeCount, activeWeight, capacity, lý do không phù hợp; chỉ tham khảo |
| Phân công | DispatchService.assign(AssignCommand,session) | AssignmentView + ShipmentStamp mới | 1 ACTIVE + DA_PHAN_CONG +1 log, cùng transaction |
| Bỏ phân công | DispatchService.unassign(UnassignCommand,session) | ShipmentDetail | CLOSED/UNASSIGNED + CHO_PHAN_CONG +1 log |
| Tra cứu timeline | TrackingService.getTimeline(shipmentId) | List<TrackingLogView> | ORDER changedAt,trackingId; thứ tự ổn định khi trùng giây |
| Chọn trạng thái tiếp theo | TrackingService.getAllowedNextStates(shipmentId) | List<ShipmentStatus> | Chỉ chuyển bằng Tracking; không trả ASSIGN/UNASSIGN/CANCEL để UI gọi sai luồng |
| Cập nhật tracking | TrackingService.updateStatus(StatusChangeCommand,session) | ShipmentDetail | Ma trận hợp lệ, log đúng 1, đóng assignment khi giao/hoàn |

Mọi lệnh ảnh hưởng trạng thái đều dùng **một nguồn kiểm tra** trong TrackingService. Tạo/hủy/phân công gọi API nội bộ của nó bằng cùng Connection và đúng operation context; không gọi public updateStatus rồi commit riêng.

### Thanh toán và báo cáo

| UI/lệnh | Service.method và đầu vào | Trả về | Hậu điều kiện |
|---|---|---|---|
| Ghi nhận phí | PaymentService.recordShippingFee(FeeReceiptCommand,session) | PaymentView | SHIPPING_FEE đúng shipping_fee, assignment NULL |
| Ghi nhận COD thu | PaymentService.recordCodCollection(CodCollectionCommand,session) | PaymentView | COD_COLLECTED đúng assignment DELIVERED, amount=cod_amount |
| Chọn nhiều đơn nộp COD | PaymentService.recordCodRemittanceBatch(command,session) | BatchReceiptView | Một REMITTED/đơn; cùng shipper; tất cả hoặc không gì |
| Lịch sử/khả năng thanh toán | PaymentService.getShipmentPaymentSummary(shipmentId) | PaymentSummary | eligibleActions và lý do, phí/COD độc lập |
| Đối soát | PaymentService.getCodReconciliation(filter) | CodReconciliationView | Ngày ghi nhận COD thu; đã nộp đến lúc xem; chỉ đọc |
| Dashboard | ReportService.getDashboard() | DashboardView | Ngày theo SQL Server UTC+7 ở môi trường demo; 4 KPI+bảng cần xử lý |
| Báo cáo đơn | ReportService.getShipmentReport(dateRange) | ReportView | Kỳ tạo, trạng thái hiện tại |
| Hiệu suất | ReportService.getShipperPerformance(dateRange) | ReportView | Kỳ log giao/hoàn changed_at; shipper từ assignment COMPLETED đúng kết quả |
| Báo cáo phí | ReportService.getFeeReport(dateRange,grouping) | ReportView | Kỳ SHIPPING_FEE.recorded_at |
| Báo cáo COD | ReportService.getCodReport(filter) | CodReconciliationView | Cùng định nghĩa đối soát, kỳ ghi nhận thu COD |
| Đã giao chưa ghi COD | ReportService.getMissingCodCollections(shipperId,deliveryDateRange) | List<MissingCodRow> | Khoảng ngày giao riêng, có nhãn khác kỳ thu; không cộng vào tổng COD đã thu |

BatchReceiptView gồm danh sách paymentId/shipmentId, tổng, shipper, phương thức, recordedAt; không tạo batchId hay coi referenceCode là định danh batch duy nhất. Phí/COD không nhận “amount tùy nhập” từ UI; Service tự xác định số tiền rồi UI hiển thị xác nhận trước lệnh.

## 4. Hợp đồng Service → DAO

### Trách nhiệm và vòng đời tài nguyên

Service hoặc helper transaction do Service gọi sở hữu Connection: mở → tắt autoCommit → khóa/đọc/kiểm tra → gọi nhiều DAO → commit hoặc rollback → khôi phục cấu hình nếu trả pool → đóng. DAO nhận **Connection được truyền vào**, không tự mở kết nối khác cho cùng nghiệp vụ, không commit/rollback/đóng Connection của caller. DAO đóng PreparedStatement/ResultSet của chính nó.

DAO trả object/Optional/List hoặc số dòng ảnh hưởng/generated ID. Kết quả update lẽ ra 1 mà bằng 0 → dữ liệu cũ/bất biến bị phá, rollback; không coi là thành công. Insert không được bỏ qua vi phạm unique. SQLException được chuyển thành DataAccessException nội bộ cùng nguyên nhân, Service phân loại AppError; không nuốt lỗi.

Tất cả giá trị nhập qua PreparedStatement. Tên cột sort/grouping phải chọn từ danh sách cho phép, không nối chuỗi UI vào SQL. GO chỉ có thể xuất hiện trong script dành SSMS ở giai đoạn sau, không gửi qua JDBC.

### Danh mục DAO dự kiến

Mọi chữ “conn” sau đây chỉ Connection cùng transaction; các chữ ký là thiết kế hợp đồng, chưa phải khai báo Java.

| DAO | Các thao tác cần có | Không được làm |
|---|---|---|
| AdminDAO | findByUsername, findActiveById, lấy thời điểm từ SQL Server qua truy vấn hệ thống | Trả password_hash ra UI; tự quyết định login đúng |
| CustomerDAO | search/findById, lockById(conn,id), insert/update/deleteIfUnused, hasShipments | Tự ngừng customer khi UI xin xóa |
| ShipperDAO | search/find, lockByIds(conn,sortedIds), insert/update, changeVehicle, findCurrentVehicleOwner | Tự thêm assignment hoặc lưu activeCount |
| VehicleDAO | search/find, lockByIds, insert/update/deleteIfUnused, findHistoricalUsage | Tự đổi shipper hoặc tính phụ phí |
| ServiceTypeDAO | listAvailable, findById, lockRateById(conn,id) | Tính phí trong SQL hoặc tự default mã sai |
| ShipmentDAO | search/findDetail, lockByIds, insert, updateEditableFields, updateStatusIfExpected, findReferencedMaster | Tự tạo tracking log; sửa phí khi đọc |
| AssignmentDAO | findActive/findDelivered, countActive, sumActiveWeight, insert, closeIfActive | Tự kiểm tra policy rồi commit; sửa FK lịch sử |
| TrackingLogDAO | list/countFailures/findLatest, insert | Tự kiểm tra chuyển tiếp hoặc sửa/xóa log |
| PaymentDAO | findByShipmentAndType, findCollectionsForBatch, insert, listHistory | Chấp nhận amount tự nhập; sửa/xóa payment |
| ReportDAO | queryDashboard/queryShipmentReport/queryPerformance/queryFeeReport/queryCodRows/queryMissingCod | Ghi DB; JOIN nhân dòng rồi SUM trực tiếp |

Các truy vấn lock dùng khóa cập nhật giữ đến cuối transaction theo phương án khóa ở phần 6; read-only search không dùng khóa ghi. countActive/sumActiveWeight phải nhận conn và chạy **sau khi đã giữ khóa cha**; không dùng một kết quả query từ màn hình ứng viên.

## 5. Biên transaction và quyền ghi

| Lệnh | Ghi chính | Ghi phối hợp | Quyền điều phối |
|---|---|---|---|
| Tạo vận đơn | shipments | initial tracking_log | ShipmentService; TrackingService chèn log nội bộ |
| Sửa vận đơn | shipments | Không có log chuyển trạng thái nếu status không đổi | ShipmentService |
| Phân công/bỏ gán | assignments | shipment.status + log | DispatchService; TrackingService nội bộ |
| Hủy | shipment.status | đóng ACTIVE nếu có + log | ShipmentService phối hợp TrackingService |
| Lấy/giao/thất bại/hoàn | shipment.status | log + đóng assignment khi kết thúc | TrackingService |
| Gán xe/nghỉ/max đơn | shippers | Kiểm tra vehicles/assignments dưới khóa | ShipperService |
| Đổi trạng thái/capacity xe | vehicles | Kiểm tra ACTIVE/lịch sử | VehicleService |
| Thu phí/thu COD | payments | Kiểm tra shipment/assignment/payment | PaymentService |
| Nộp COD nhiều đơn | nhiều dòng payments | Không thêm bảng batch | PaymentService, một transaction toàn bộ |

TrackingService là **nguồn chèn tracking_logs duy nhất**. Service gọi API nội bộ này chỉ sau xác minh đầu vào đúng lệnh và tài nguyên đang khóa. Không dùng trigger cùng ghi log; nếu giảng viên yêu cầu trigger, phải duyệt lại trách nhiệm trước triển khai.

## 6. Giao thức đồng thời đề xuất

Chọn READ COMMITTED cho lệnh ghi, bổ sung khóa cập nhật giữ tới cuối transaction trên **dòng cha** liên quan (cơ chế UPDLOCK/HOLDLOCK khi triển khai T-SQL phù hợp). Đây là quyết định thiết kế cần kiểm thử với phiên bản SQL Server của nhóm, không giả định khóa hàng được cấp chính xác từng hàng hoặc không bao giờ bị deadlock.

### Thứ tự khóa thống nhất

Theo nhóm: **customers → shippers → vehicles → service_types → shipments → assignments → payments → tracking_logs**. Trong mỗi nhóm khóa ID tăng dần. Một thao tác chỉ lấy các nhóm cần thiết; không được giữ khóa nhóm sau rồi quay lại khóa nhóm trước. Khóa Admin không tham gia làm mutex toàn hệ thống; đọc kiểm tra phiên riêng.

- Phân công khóa shipper → xe hiện tại → shipment; đọc lại các giá trị, đếm ACTIVE/tải rồi tạo assignment. Hai đơn khác nhau cùng shipper/xe tranh cùng khóa cha, nên không cùng nhìn thấy một “chỗ trống” rồi đều ghi.
- Đổi xe khóa shipper và cả xe cũ/mới theo ID; kiểm tra không ACTIVE và không bị shipper khác giữ. filtered UQ bảo vệ trường hợp cạnh tranh gán xe vào một shipper khác.
- VehicleService khóa xe trước khi kiểm tra ACTIVE/sửa; Dispatch cũng phải khóa xe nên không thể phân công chen giữa kiểm tra và sửa.
- Tạo đơn khóa customer và service_type trước khi kiểm tra active/giá; tạo shipment+log sau đó. Sửa không được đổi customer; khi đổi cân nặng/dịch vụ phải khóa service_type liên quan trước shipment để tính lại phí. Chỉ sửa notes/thông tin nhận không tính lại phí. Nếu dịch vụ đã ngừng mà chỉ sửa ghi chú, không làm vô hiệu phí đã chốt theo N04.
- Giao/hoàn/hủy/bỏ gán cần biết shipper/xe hiện tại: có thể đọc để **khám phá** ID trước transaction, sau đó khóa theo thứ tự trên và đọc lại shipment+active assignment. Nếu khác kết quả khám phá, rollback và trả STALE_DATA hoặc thử lại có giới hạn sau đọc mới, không tiếp tục với khóa sai.
- Thu/nộp payment không sửa phân công, có thể khóa shipment trực tiếp rồi đọc assignment đã đóng bất biến và payment. Nộp nhiều đơn khóa tất cả shipment theo ID trước khi kiểm tra/ghi các payment; không khóa thứ tự checkbox.
- Khi đóng assignment cũng phải tuân theo khóa shipper/xe để count/tải không thay đổi ngoài giao thức. Assignment identity/FK không được cập nhật tùy ý.

Giao thức khóa cha bảo vệ aggregate vì **mọi writer trong ứng dụng phải cùng tuân thủ**. UNIQUE chỉ chặn trùng cùng shipment, không tự chặn quá tải. Việc sửa tay SQL ngoài ứng dụng có thể phá bất biến liên bảng; không tuyên bố schema đơn thuần chặn mọi trường hợp đó. Các script đổi bảng giá/hồ sơ phải chạy trong quy trình kiểm soát, không sửa tay song song lúc demo.

### Lỗi đồng thời và kết quả không chắc chắn

- Vi phạm unique assignment/payment → CONFLICT hoặc ALREADY_RECORDED; rollback, đọc lại kết quả và cho UI làm mới, không chèn lần hai.
- Deadlock/victim → transaction bị hủy; chỉ thử lại có giới hạn **sau khi xác định đã rollback**, cùng điều kiện nghiệp vụ đọc lại. Không giữ khóa trong khi hỏi người dùng.
- Lỗi giữa transaction → rollback toàn bộ, kể cả log/assignment đã insert trước đó. Khoảng trống IDENTITY sau rollback là bình thường.
- Mất kết nối khi commit → có thể chưa biết đã ghi hay chưa. Trả OUTCOME_UNKNOWN và tải lại theo shipment/type; không tự thử lại ghi mù. Với batch kiểm tra từng shipment/type đã commit cùng tập, không tự tạo khoản “bù”.
- Chỉ nhận thành công sau commit. UI load lại View sau commit; nếu refresh lỗi thì thông báo đã ghi nhưng chưa tải mới, không yêu cầu ghi lại giao dịch.

## 7. Hợp đồng lỗi

| Mã | Tình huống | Phản hồi UI |
|---|---|---|
| VALIDATION_ERROR | Rỗng, quá dài, cân nặng/tiền/ngày sai | Hiển thị theo trường, giữ dữ liệu form |
| AUTH_FAILED / SESSION_INVALID | Sai đăng nhập, phiên không hợp lệ | Thông báo chung/chuyển đăng nhập |
| NOT_FOUND | ID không tồn tại | Bỏ chọn dòng, tải lại |
| STALE_DATA | Trạng thái/assignment/hồ sơ đã đổi | Hiện dữ liệu mới, yêu cầu thao tác lại |
| INVALID_TRANSITION | Chuyển trạng thái không hợp lệ | Nêu trạng thái hiện tại và hướng hợp lệ |
| SHIPPER_UNAVAILABLE / VEHICLE_UNAVAILABLE | Nghỉ, chưa xe, xe bảo trì/ngừng/bị gán | Hiện nguyên nhân, cập nhật ứng viên |
| ACTIVE_LIMIT_EXCEEDED / CAPACITY_EXCEEDED | Quá số đơn/tổng tải | Hiện giới hạn và số hiện có |
| UNSUPPORTED_SHIPMENT | Motorbike quá 20kg hoặc Truck/Same-day | Hiện quy tắc loại xe |
| SERVICE_INACTIVE / SERVICE_CONFIG_INVALID | Dịch vụ mới bị ngừng/sai cấu hình | Không tự chọn giá/mã mặc định |
| PRICE_CHANGED | Phí lưu khác preview hiện có | Trả báo giá mới, Admin xác nhận lại trước lệnh mới |
| ALREADY_RECORDED | Đã thu/nộp cùng loại | Hiện giao dịch hiện có; không tạo thêm |
| COD_NOT_ELIGIBLE / COLLECTION_REQUIRED | Chưa giao/không COD/không assignment/thiếu khoản thu | Nêu điều kiện thiếu |
| BATCH_NOT_ELIGIBLE | Có đơn sai, trùng ID hoặc khác shipper | Chỉ rõ mã đơn; toàn bộ chưa ghi |
| HISTORICAL_DATA_PROTECTED | Sửa/xóa lịch sử, hồ sơ đang dùng | Giải thích hành động phù hợp trong phạm vi |
| CONFLICT / DATABASE_UNAVAILABLE | Cạnh tranh hoặc DB lỗi đã xác định rollback | Cho làm mới/thử lại sau |
| OUTCOME_UNKNOWN | Không xác định kết quả commit | Đọc lại kết quả trước mọi ý định ghi tiếp |

## 8. Hợp đồng đọc báo cáo

ReportDAO trả danh sách chi tiết hoặc projection tổng hợp đã khử trùng theo grain (đơn vị một dòng) phù hợp: shipment, assignment kết thúc hoặc payment thu. PaymentService/ReportService dùng chung query COD, không có hai định nghĩa khác nhau.

Chi tiết và tổng đối soát tính từ cùng tập CodRow trả về trong một lần đọc, tổng có thể cộng từ danh sách đó. Không chạy một truy vấn tổng rồi một truy vấn chi tiết độc lập và cam kết chúng khớp khi có giao dịch mới xen giữa. Không dùng NOLOCK. Khi dữ liệu thay đổi sau lần xem, UI ghi thời điểm tải và cần refresh; không xây dựng kho báo cáo lịch sử/as-of trong MVP.

Dashboard có nhiều KPI hiện tại, các mốc được ghi nhãn như [business-rules.md](business-rules.md). Đối chiếu Dashboard–Reports trên cùng dữ liệu không đang bị sửa. Nếu cần nhất quán snapshot nhiều truy vấn, phải chốt read transaction phù hợp sau xác nhận cấu hình DB; không âm thầm bật RCSI/SNAPSHOT trong vòng thiết kế.

## 9. Tài liệu kỹ thuật cho quyết định transaction

- [Microsoft Learn — Table hints](https://learn.microsoft.com/en-us/sql/t-sql/queries/hints-transact-sql-table): UPDLOCK giữ khóa cập nhật đến cuối transaction; HOLDLOCK liên quan SERIALIZABLE. Hint phải dùng đúng phạm vi, không gắn tùy tiện vào mọi truy vấn.
- [Microsoft Learn — Transaction locking and row versioning guide](https://learn.microsoft.com/en-us/sql/relational-databases/sql-server-transaction-locking-and-row-versioning-guide): khác biệt mức cô lập, locking/row versioning; không dùng đọc bẩn cho số liệu COD.

Kế hoạch khóa ở trên là **thiết kế riêng của đồ án dựa trên các cơ chế này**, chưa phải kết quả kiểm thử tải/đồng thời thực tế.


## 10. Làm rõ kỹ thuật theo v1.3 và Q01–Q06

### Thời điểm và sinh mã

- Mọi command từ UI không có timestamp hoặc actorId tự chọn. AdminId từ session; thời điểm từ SQL Server, demo server UTC+7, không clock Java hoặc backdate.
- N06 đề xuất đọc một thời điểm DB sau các khóa cần thiết, ngay trước ghi rồi dùng cho cả log và đóng assignment trong lệnh; batch nộp cũng dùng cùng thời điểm DB cho các dòng. Giá trị đó là dữ liệu nội bộ tin cậy của transaction, không là tham số thời gian công khai để UI gửi tùy ý.
- Customer/shipper/vehicle API trả ID thật; mã KH/SP/XE chỉ định dạng ở view. ShipmentDAO.insert bỏ tracking_code khỏi payload, nhận generated shipmentId rồi đọc lại tracking_code computed trong cùng Connection. Không chèn NULL/chuỗi tạm rồi UPDATE mã, không MAX+1/UUID. Các điểm kiểm tra UNIQUE/SET option của computed được giao B02–B03, không chạy tại đây.

### Thanh toán

- Shipping_fee/base_fee luôn dương. Không có ngoại lệ miễn phí hoặc API recordZeroPayment.
- Với CASH, referenceCode không bắt buộc; chuỗi rỗng→NULL, mã tùy chọn nếu có được trim/kiểm độ dài theo DD. Chuyển khoản/ví bắt buộc mã, có thể chung mã khi nộp nhiều đơn.
- API cùng shipper cho batch nộp là Q06 đã duyệt, không là đề xuất mới. Phương thức được chọn một lần trên form; Service tạo mỗi đơn một payment toàn phần.
- ReportService.getCodReport và PaymentService.getCodReconciliation dùng chung query/tập CodRow; ngày trong filter là collectionRecordedAt=COD_COLLECTED.recorded_at. Danh sách MissingCodRow dùng deliveryDateRange riêng vì chưa có payment để lấy ngày ghi nhận.
- Hiệu suất dùng log giao/hoàn để lọc kỳ, assignment COMPLETED tương ứng để lấy shipper; không lấy assignment mới nhất theo ID hoặc xe hiện tại.

### Phương án chống dữ liệu cũ không thêm cột

expectedOriginal là bản giá trị gốc khi mở form, không lưu vào DB thành cột token. ShipmentStamp gồm status/lastTrackingId giúp phát hiện đổi trạng thái; khi sửa thông tin đơn, so cả payload gốc dưới khóa. Với confirm tiền, số tiền và assignment phải được tính/đọc lại; nếu khác nội dung đã hiện ở hộp xác nhận thì trả STALE_DATA/PRICE_CHANGED thay vì ghi ngầm.

Các read-model/list đơn giản có thể trả Model an toàn hoặc view nhỏ. Command/Result/AppError ở đây là kiểu hợp đồng về mặt thiết kế, không bắt buộc tạo framework phản hồi hoặc DTO cho mọi getter. Không có yêu cầu thêm web API/controller/ORM.
