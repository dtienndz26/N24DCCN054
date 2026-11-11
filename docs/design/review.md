# Rà soát đặc tả v1.3 và Implementation Plan v1.0

**Ngày 11/11/2026 — thiết kế để duyệt.** S = đặc tả v1.3 đính kèm; P = kế hoạch v1.0 đính kèm; A = decisions.md hiện hành đã đọc; DD = từ điển dữ liệu đã được Q03 duyệt. Không dùng bộ v1.2 cũ làm nguồn quyết định.

## 1. Kết luận

Bản v1.3 đã thống nhất được luồng phân công/giao lại, dòng tiền COD qua shipper, ngày ghi nhận COD, phí dương và không hoàn phí. Phần cần làm tiếp là chuyển các quy tắc đó thành hợp đồng/schema đủ rõ cho bốn người triển khai độc lập. Có một số mâu thuẫn tài liệu/tiến độ và vài trường hợp biên chưa được nêu, không cần tăng số bảng để xử lý.

## 2. Mâu thuẫn và điểm cần đồng bộ

| ID | Nguồn | Vấn đề | Cách xử lý trong bộ này |
|---|---|---|---|
| F01 | P §5 và DoD; S §13.5; A §F | Nguồn cũ nói PR vào main và bắt buộc một người khác review; workflow hiện hành đã có develop và cho phép tự merge | Dùng A §F đã được chốt, không xin duyệt lại Git. PR vào develop, release PR develop→main; review chéo có thể dùng hỗ trợ, không là điều kiện bắt buộc |
| F02 | P T05 so với S §5.8 | Tiêu đề “giao lại tối đa 3 lần” dễ thành ba retry ngoài lần đầu; S giới hạn **3 lần ghi nhận thất bại** | Dùng giới hạn 3 failure: sau failure thứ 3 chặn retry; thông thường có tối đa 2 retry sau lần giao đầu thất bại. Không tự chuyển sang hoàn khi chưa có xác nhận |
| F03 | S Phụ lục A.3 so với P giai đoạn 1/2 | Một DoD trước lập trình đòi DDL đã chạy, trong khi B02–B03 mới là giai đoạn viết DDL | Vòng này duyệt mô hình/kiểu/ràng buộc; chạy DDL nghiệm thu B02–B03 sau cho phép triển khai |
| F04 | S §13.2 vs P giai đoạn 5/6 | S muốn cuối tuần 5 tới COD, nhưng P đặt toàn bộ payment ở tuần 6 | Giữ cả phạm vi, phân biệt giai đoạn/phụ thuộc với tuần. Mốc giao→thu COD là ưu tiên end-to-end; đề xuất lịch N08, không cam kết hạn chưa được cung cấp |
| F05 | DD phần mở đầu/Q04/tracking_code; A Q01–Q06 | DD còn chữ “đề xuất/chưa duyệt” dù Q03/Q04/Q02 đã được chấp thuận | Chỉ cập nhật nhãn trạng thái trong bản xuất; giữ nguyên kiểu, độ dài, NULL và quyết định mã từ ID |
| F06 | S §7.10/13.5 vs P §4 | S còn đường src/com/courier, kế hoạch chọn Maven src/main/java/com/courier | Theo Maven trong kế hoạch; src/main/java, không tạo hai cây source |
| F07 | DD assignments CHECK dạng OR | Nhánh CLOSED/COMPLETED có ended_at nhưng end_reason=NULL có thể khiến biểu thức ra UNKNOWN; SQL CHECK không tự loại UNKNOWN | Mỗi nhánh kết thúc phải yêu cầu end_reason IS NOT NULL rõ ràng; không đổi nullability chung vì ACTIVE cần NULL. Chi tiết data-dictionary.md |
| F08 | S §8.5 và P D03 | Yêu cầu giải thích 3NF nhưng status/end_reason của assignment có dư thừa; payments cũng có liên kết COD có điều kiện | Giữ 9 bảng và cột baseline; trình bày phụ thuộc và dư thừa kiểm soát, không tuyên bố “có ID nên toàn bộ đạt 3NF”. Nếu giảng viên đòi tuyệt đối, cần quyết định thiết kế mới |
| F09 | P checklist và tài liệu thiết kế hiện có | Checklist trống không chứng minh công việc chưa làm; D02 đã được chấp thuận | Giữ D02 và file gốc; D01 có Q01–Q06 đã chốt nhưng việc lưu repo chưa có bằng chứng. Không đặt lại mọi giai đoạn về đầu |
| F10 | S §5.10 | Lọc hiệu suất theo shipper rõ người chịu trách nhiệm nhưng mốc giao/hoàn phải lấy tracking, không chọn tùy tiện assignment gần nhất | Dùng log DA_GIAO/DA_HOAN_HANG để lọc ngày, JOIN đúng assignment COMPLETED tương ứng để gán shipper |
| F11 | P S04/T03 | Tạo đơn cần initial log ở giai đoạn4 nhưng nguồn chuyển trạng thái/log lại nằm T03 giai đoạn5 | Tách T03a core nội bộ làm trước S04; T03b TrackingPanel tích hợp sau T01, không nhân đôi logic ghi log |

F01–F06/F09/F10 là đồng bộ theo nguồn/ưu tiên đã có, không phải yêu cầu người dùng duyệt lại phạm vi. F07 là sửa đặc tả ràng buộc cho đúng ý nghĩa đã chốt, chưa tạo DDL. F08 được đưa vào phần giải thích học thuật của mô hình quan hệ.

## 3. Phương án mới cần duyệt — N01–N08

Đây là lựa chọn làm rõ các chỗ nguồn chưa chốt, không tự áp dụng thành quyết định đã duyệt. Các tài liệu tiếp theo dùng cột “phương án” như ứng viên thiết kế nhất quán.

| ID | Thiếu/biên và hậu quả | Phương án để duyệt | Phạm vi ảnh hưởng |
|---|---|---|---|
| N01 | Chưa quy định sửa vehicle_type/capacity khi xe đang có ACTIVE; có thể làm các đơn đang nhận vượt tải hoặc trái policy | Chặn sửa loại xe/capacity khi có ACTIVE; không thêm cột snapshot. Khi không ACTIVE cho sửa hồ sơ, lịch sử assignment giữ ID xe nhưng thông tin hồ sơ xe hiển thị hiện hành | VehicleService, UI, test |
| N02 | DECIMAL có scale nhưng quy tắc nhập cân nặng/tiền lẻ chưa cụ thể | Chấp nhận kg tối đa 2 chữ số lẻ và tiền VNĐ nguyên; từ chối số vượt độ chính xác thay vì để SQL tự làm tròn; trim/giới hạn chuỗi theo DD | Validation, Strategy, form |
| N03 | Giá có thể đổi giữa preview và lưu; chưa chốt khi chỉ sửa người nhận/notes có tính lại phí không | Giữ phí nếu weight/service không đổi; khi đổi thì đọc giá hiện hành. Nếu giá lưu khác preview đã xác nhận, trả PRICE_CHANGED cho UI xem lại, chưa ghi | ShipmentService, FeeQuote |
| N04 | Customer/service ngừng hoạt động sau tạo đơn; kiểm tra quá rộng có thể chặn đơn lịch sử đang xử lý | Chặn dùng cho đơn mới; đơn đã chốt được xử lý tiếp. Người gửi không đổi sau tạo. Chỉ khi đổi dịch vụ/cân nặng để báo giá lại mới yêu cầu service đang hoạt động | Shipment/Dispatch |
| N05 | Danh sách chưa xác nhận COD không có recorded_at để lọc kỳ ghi nhận | Danh sách riêng lọc theo ngày log DA_GIAO, có nhãn “Ngày giao”; không áp bộ lọc ngày ghi nhận COD lên bản ghi chưa tồn tại | Payment/Report UI, ReportDAO |
| N06 | Nhiều form/cửa sổ cùng sửa, bấm trùng, aggregate tải/số đơn; chưa chốt thứ tự khóa | Giao thức khóa dòng cha + so trạng thái/dữ liệu gốc dưới khóa như api-contracts.md; không thêm cột rowversion/request_id; lấy thời điểm từ DB sau khi đã giữ khóa cần thiết | Tất cả Service ghi, DAO |
| N07 | Chưa có quy ước cụ thể cho bất biến lịch sử và kết quả commit không chắc chắn | Không cung cấp API sửa/xóa log/payment/assignment đã đóng. Nếu mất kết nối lúc commit, đọc lại theo shipment/type trước mọi lần thử lại; không báo rollback chắc chắn khi không biết | Transaction/error/UI |
| N08 | Chưa có hạn nộp/JDK/SQL Server thực tế/tên TV và mốc tuần 5 khác nhau | Giữ mã việc/phân vai của P; TV1 hỗ trợ Report để cân tải. Chọn mốc theo phụ thuộc ở team-work-plan.md, ghi phiên bản thực tế trước B01. Không tự giả định 7 tuần tính từ hôm nay | Kế hoạch nhóm |

Không mở lại Q06 cùng shipper, Q05 service_area tùy chọn hoặc Q02 computed tracking_code. Cách hiện thực computed column cần xác minh ở B02–B03, không đổi về UUID/COUNT+1 hoặc thêm bảng cấp mã.

## 4. Nội dung đã đủ rõ trong v1.3

| Quy tắc | Hệ quả cần giữ |
|---|---|
| Fee>0, base_fee>0, không miễn/hoàn phí | Không có payment 0 hoặc luồng miễn phí; thu phí được ở sáu trạng thái sau lấy hàng |
| CANCELED (một chữ L) | Tên enum/check chính xác là CANCELED; không lấy mã CANCELLED từ bản nháp cũ |
| Đổi người gửi bị cấm sau tạo | UpdateShipment không nhận senderCustomerId |
| Giao lại giữ assignment | Failure không giải phóng slot/tải, không tự tính thêm phí |
| COD trả cho shipper kể cả chuyển khoản/ví | Không coi COD chuyển thẳng chi nhánh là khoản shipper còn phải nộp trong MVP |
| Ngày COD là recorded_at do DB ghi | Không thêm collected_at, không backdate; nhãn phải là ngày ghi nhận |
| Thu COD sau DA_GIAO là thao tác riêng | Cho tồn tại đơn đã giao chưa ghi nhận COD; phải có danh sách riêng |
| Một payment/loại/đơn, toàn phần | Nộp nhiều đơn là nhiều REMITTED trong một transaction, không có bảng batch |
| Reference có thể trùng | Không tạo UNIQUE(reference_code) |
| Same-day và service_area chỉ mô phỏng/tham khảo | Không tự thêm SLA giao đúng ngày hoặc định tuyến/kiểm tra vùng |

## 5. Giới hạn kiểm chứng

Đã đối chiếu nội dung tài liệu, min–max, số bảng/cột, tên enum, công thức và hợp đồng. Không truy cập repository hoặc máy SQL Server của nhóm, không đánh dấu đã build/test hay xác nhận task triển khai Done. Các nguồn có chữ “review nhóm” không tạo điều kiện reviewer bắt buộc trái workflow mới.

## 6. Biên bản để chủ dự án duyệt

| ID | Trạng thái | Kết luận/người duyệt/ngày |
|---|---|---|
| Q01–Q06 | ĐÃ DUYỆT 11/11/2026 | Giữ nguyên theo decisions.md |
| D02 | ĐÃ ĐƯỢC CHẤP THUẬN trong tiến trình dự án | Giữ file courier-chen.drawio, không duyệt lại |
| N01–N08 | CHỜ DUYỆT | Chưa có kết luận cho các đề xuất mới |
| D03–D06 bản xuất này | CHỜ DUYỆT THIẾT KẾ | Chưa chuyển sang giai đoạn code |
