# Kịch bản kiểm tra dữ liệu demo v1.1

Các kịch bản này được tạo bởi [seed chính thức](../../sql/02_sample_data.sql); xem [hướng dẫn cài đặt](README.md) trước khi chạy trên database demo mới.

Seed giữ 150 khóa kịch bản `n`, nhưng INSERT vận đơn theo `created_at`. Vì vậy `n` **không phải** `shipment_id` hay mã `VD...`. Kết quả cuối của seed xuất ánh xạ `scenario_n → shipment_id → tracking_code` cho các dòng trong bảng dưới đây; hãy lưu kết quả đó và dùng ID thực tế để mở đơn trên GUI. Số điện thoại người nhận là hồ sơ lặp lại, không còn dùng để mã hóa `n` như v1.0.

```sql
-- Truy vấn dưới đây kiểm tra thứ tự tạo của 20 vận đơn đầu.
SELECT TOP (20) s.shipment_id, s.tracking_code, s.status, s.recipient_name,
       s.recipient_phone, s.created_at
FROM dbo.shipments AS s
ORDER BY s.shipment_id;
```

| Khóa kịch bản n | Kịch bản | Điều cần thấy |
|---|---|---|
| 1 | Standard giao thành công | Tạo → phân công → lấy hàng → đang giao → đã giao; assignment DELIVERED |
| 3 | Bỏ gán và gán lại | Hai assignment: CLOSED/UNASSIGNED rồi COMPLETED/DELIVERED; COD gắn với assignment giao sau |
| 5 | Giao lại, thiếu xác nhận COD | Giao thất bại rồi giao lại thành công; không có COD_COLLECTED |
| 7 | COD đã thu, chưa nộp | P05/P06 còn phải nộp > 0 |
| 11 | Giao lại thành công | Một assignment xuyên suốt lần thất bại và lần giao lại |
| 35 | Same-day giao lại | Một lần giao thất bại làm đơn này giao sang ngày sau; đây là ngoại lệ hợp lệ |
| 91 | Hoàn hàng | Kết thúc COMPLETED/RETURNED, không có COD_COLLECTED |
| 92 | Thử giao lại rồi hoàn | Hai lần giao thất bại, kết thúc RETURNED |
| 105 | Đang giao | Một assignment ACTIVE, chưa có log kết thúc |
| 126 | Chờ phân công gần hiện tại | Chưa có assignment, xuất hiện trong Dashboard/Điều phối |
| 136 | Giao thất bại chờ xử lý | Một assignment ACTIVE; Dashboard có dòng cần xử lý |
| 140 | Chờ hoàn hàng | Một assignment ACTIVE, chưa thể coi là đã hoàn |
| 143 | Hủy trước phân công | Không có assignment; tracking kết thúc DA_HUY |
| 147 | Hủy sau phân công | Assignment CLOSED/CANCELED; tracking kết thúc DA_HUY |

Chọn thêm một đơn SAME_DAY giao trong ngày và một đơn EXPRESS để so với Standard; chọn một khoản COD nộp cùng ngày và một khoản nộp ngày sau trong kết quả audit. Đối chiếu ngày `created_at`, `tracking_logs.changed_at` hoặc `payments.recorded_at` đúng với từng báo cáo. Riêng P05/P06 lọc theo ngày `COD_COLLECTED.recorded_at` dù khoản nộp xảy ra ở ngày khác.
