# Dữ liệu demo thực tế v1.1

Bộ seed chính thức [sql/02_sample_data.sql](../../sql/02_sample_data.sql) tạo dữ liệu **giả lập** cho một database mới, trống, có tên `CourierManagement_Demo_<hậu_tố>`. Không chạy trên database đang dùng hoặc database có dữ liệu.

## Cài đặt trên database demo mới

1. Tạo database mới, trống, theo mẫu `CourierManagement_Demo_<hậu_tố>` trên SQL Server có múi giờ Việt Nam (`+07:00`); ví dụ `CourierManagement_Demo_Member01`. Nếu tên đã tồn tại, chọn tên khác.
2. Chạy nguyên bản `sql/01_schema.sql` trên database mới. Schema phải có 9 bảng, 71 cột.
3. Chạy toàn bộ `sql/02_sample_data.sql` đúng một lần. Cung cấp biến `ApprovedDatabase` bằng **đúng tên database đã chọn**. Script kiểm tra tên, múi giờ, Unicode, schema, constraint và chín bảng trống trước khi ghi. Toàn bộ seed chạy trong một transaction; lỗi trước COMMIT sẽ rollback.
4. Chạy `sql/tests/demo_realistic_checks.sql` trên cùng database và cùng giá trị `ApprovedDatabase`. Các bất biến nghiệp vụ phải PASS; xem riêng các dòng `WARNING` về độ tự nhiên.
5. Cấu hình JDBC local vào database mới, xác minh `DB_NAME()` và chạy ứng dụng. Không commit cấu hình cá nhân.

Ví dụ chạy từ thư mục gốc bằng `sqlcmd` (thay server và tên database cho máy của mình):

```powershell
sqlcmd -S localhost -E -C -d CourierManagement_Demo_Member01 -b -f 65001 -i sql/01_schema.sql
sqlcmd -S localhost -E -C -d CourierManagement_Demo_Member01 -b -f 65001 -v ApprovedDatabase=CourierManagement_Demo_Member01 -i sql/02_sample_data.sql
sqlcmd -S localhost -E -C -d CourierManagement_Demo_Member01 -b -f 65001 -v ApprovedDatabase=CourierManagement_Demo_Member01 -i sql/tests/demo_realistic_checks.sql
```

Trong SSMS, bật **SQLCMD Mode** trong query window, chọn database mới rồi đặt `:setvar ApprovedDatabase "CourierManagement_Demo_Member01"` trước lệnh `:r` tới mỗi file seed/audit. Kiểm tra `SELECT DB_NAME()` trước khi chạy. Thiếu `-f 65001` có thể làm hỏng dấu tiếng Việt; Unicode preflight chặn lỗi này trước khi ghi. Không chạy lại seed trên database đã có dữ liệu.

Seed không có `USE`, `CREATE DATABASE`, `DROP`, `TRUNCATE`, `DELETE` bảng thật hoặc tắt constraint. Script sẽ từ chối database đã chứa dữ liệu. Không sửa lẻ các dòng trong database v1.0 để tạo v1.1; hãy dùng database mới được duyệt.

## Quy mô và dữ liệu

Dự kiến 1 Admin, 3 dịch vụ, 40 khách hàng, 12 shipper, 14 xe, 150 vận đơn và 142 lịch sử phân công. Cả chín trạng thái vận đơn đều có mặt. Các kịch bản phân công lại, giao lại, hoàn hàng, hủy, phí chưa thu, COD chưa xác nhận và COD chưa nộp được giữ từ v1.0. Số tracking/payment và tổng tiền phải lấy từ audit sau khi chạy; không coi số cũ của v1.0 là chuẩn của V2.

Hồ sơ, số điện thoại và biển số **do nhóm tự dựng cho demo**; các số điện thoại có hình thức di động 10 chữ số nhưng tuyệt đối không dùng để liên hệ. Email dùng tên người dùng tự nhiên và đuôi `@gmail.com` theo yêu cầu trình diễn; chúng được đặt giả lập, không được dùng để gửi thư và có thể vô tình trùng tài khoản thật. Một số email là NULL. Người nhận lặp lại giữ nguyên tên, số điện thoại và địa chỉ. Địa chỉ có số nhà và khu vực đa dạng. Xe máy dùng dạng biển `69-B2-592.22`, ô tô dùng dạng `51D-382.16`; số biển không theo ID. Tải trọng xe và giới hạn đơn của shipper khác nhau; có shipper đang đủ tải, còn chỗ, không có đơn, nghỉ hoặc chưa có xe.

## Mốc thời gian và tính tái lập

`@Seed = 20261124` và `@RequestedAnchor` ở đầu seed quyết định dữ liệu. Với `@RequestedAnchor = NULL`, mốc là giờ SQL Server khi chạy. Có thể đặt một mốc giờ Việt Nam trong quá khứ **trước khi chạy trên database mới trống** để tái tạo cùng lịch sử. Không đặt mốc tương lai. Seed sắp xếp 150 vận đơn theo `created_at` trước khi INSERT để mã `VD...` tăng theo thời gian tạo. Khóa kịch bản `n` không phải `shipment_id`; kết quả cuối của seed xuất ánh xạ `n → shipment_id` cho các tình huống tiêu biểu.

Ngày tạo trải trên khoảng năm tháng, với ngày dày, ngày thưa và ngày không có đơn. Giờ, phút, giây dùng các phép hoán vị khác nhau theo khóa kịch bản thay vì cộng giờ từ một mốc duy nhất. Đơn đang mở tập trung gần anchor. Đơn giao trong ngày thường bắt đầu buổi sáng và hoàn tất cùng ngày; Express thường nhanh hơn Standard. Sự kiện vượt giờ làm việc được dời tới ca tiếp theo. Cùng một sự kiện dùng chung timestamp giữa tracking log và assignment; COD chỉ phát sinh sau giao thành công. Phí dùng đúng bảng giá và quy tắc `ShippingFeeStrategy` gồm phí nền, `CEILING` kg vượt, phụ phí Express/Same-day.

COD nộp có trường hợp cùng ngày thu, ngày hôm sau và sau vài ngày. Khoản nộp ngày B vẫn được P05/P06 tính vào kỳ của ngày thu A. Script audit xuất các nhóm độ trễ và thời gian giao theo dịch vụ. `PASS` chỉ xác nhận các bất biến và kịch bản bắt buộc; dòng `WARNING` yêu cầu đánh giá thủ công độ tự nhiên trước khi chốt demo.

Seed chỉ lưu **hash BCrypt** của `admin_demo`, không lưu mật khẩu rõ. Nếu không có mật khẩu phù hợp, chỉ đặt lại qua hộp nhập kín trên **database demo mới của mình** sau khi xác minh đúng database và được phê duyệt. Không ghi mật khẩu vào Git.

Các vận đơn tiêu biểu được mô tả tại [DEMO_SCENARIOS.md](DEMO_SCENARIOS.md). Trong GUI, kiểm tra Dashboard, Vận đơn, Điều phối, Theo dõi, Thanh toán/COD, Báo cáo và bốn tab Chi tiết ở 1100×700. Không chạy smoke JDBC có ghi trên database demo. KPI “hôm nay” phụ thuộc anchor và có thể bằng 0 khi chạy seed đầu ngày.
