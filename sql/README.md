# SQL Server — cài đặt SwiftShip

[01_schema.sql](01_schema.sql) dựng schema chính thức 9 bảng/71 cột. [02_sample_data.sql](02_sample_data.sql) là **seed chính thức duy nhất**, chứa Realistic Demo Data v1.1 đã nghiệm thu: 1 Admin, 3 loại dịch vụ, 40 khách hàng, 12 shipper, 14 xe và 150 vận đơn. [demo_realistic_checks.sql](tests/demo_realistic_checks.sql) kiểm tra bất biến nghiệp vụ, Unicode và độ đa dạng. Xem thêm [kịch bản demo](../docs/demo-data/DEMO_SCENARIOS.md).

## Cài mới trên database riêng

1. Tạo **database mới, trống** tên `CourierManagement_Demo_<hậu_tố>` trên SQL Server có múi giờ UTC+7. Ví dụ `CourierManagement_Demo_Member01`. Nếu tên đã tồn tại, chọn tên mới; không xóa hoặc ghi đè.
2. Chạy [01_schema.sql](01_schema.sql) trên đúng database. Kiểm tra 9 bảng và 71 cột.
3. Chạy [02_sample_data.sql](02_sample_data.sql) đúng một lần. Chỉ định biến SQLCMD `ApprovedDatabase` bằng **chính xác tên database** ở bước 1. Seed từ chối database khác, schema sai, constraint bị tắt hoặc không đáng tin, bảng đã có dữ liệu, múi giờ khác UTC+7 và file Unicode bị đọc sai. Toàn bộ dữ liệu ghi trong một transaction; lỗi trước commit sẽ rollback. Seed không tự DROP, TRUNCATE hay DELETE dữ liệu có sẵn.
4. Chạy [demo_realistic_checks.sql](tests/demo_realistic_checks.sql) với cùng `ApprovedDatabase`. Các bất biến phải PASS; đánh giá riêng các dòng WARNING về tính tự nhiên.
5. Cấu hình JDBC local trỏ tới database mới và chạy ứng dụng. Không commit `config.properties`.

Chạy từ thư mục gốc bằng `sqlcmd` sau khi đã tạo database (thay server và tên database theo máy của mình):

```powershell
sqlcmd -S localhost -E -C -d CourierManagement_Demo_Member01 -b -f 65001 -i sql/01_schema.sql
sqlcmd -S localhost -E -C -d CourierManagement_Demo_Member01 -b -f 65001 -v ApprovedDatabase=CourierManagement_Demo_Member01 -i sql/02_sample_data.sql
sqlcmd -S localhost -E -C -d CourierManagement_Demo_Member01 -b -f 65001 -v ApprovedDatabase=CourierManagement_Demo_Member01 -i sql/tests/demo_realistic_checks.sql
```

Trong SSMS, bật **SQLCMD Mode** ở query window, chọn database mới, kiểm tra `SELECT DB_NAME()`, đặt `:setvar ApprovedDatabase "CourierManagement_Demo_Member01"` rồi dùng `:r` với đường dẫn tuyệt đối tới file seed. Lặp lại trong cửa sổ audit. Chạy schema trước seed. Không bôi đen và chạy riêng từng đoạn trong transaction.

`-f 65001` yêu cầu `sqlcmd` đọc UTF-8 đúng cách; `-b` trả lỗi cho lệnh gọi. Seed có Unicode preflight trước mọi thao tác ghi. Kiểm tra tên và địa chỉ tiếng Việt bằng SELECT hoặc JDBC sau khi seed. Các timestamp lịch sử được seed tạo có chủ đích; mã vận đơn do SQL Server tính. Số lượng assignment/tracking/payment và tổng tiền phải đối chiếu với audit trên database vừa tạo. Tài khoản `admin_demo` chỉ có BCrypt hash trong SQL; mật khẩu không lưu dạng rõ trong repository.

## Fixture và kiểm thử lịch sử

[02_extended_seed_legacy.sql](tests/fixtures/02_extended_seed_legacy.sql) là **fixture kiểm thử riêng**, giữ bộ dữ liệu trước đây gồm 25 khách hàng, 10 shipper, 12 xe, 40 vận đơn, 22 assignment, 79 tracking log và 10 payment. Chỉ chạy trên database mới, trống, tên `CourierManagement_Seed_Test_<hậu_tố>` khi cần tái hiện baseline đó. `ShipmentTransactionSmoke` còn cố định tên database S01 cũ, nên không thể trỏ thẳng tới fixture mới nếu chưa điều chỉnh riêng ở lượt kiểm thử. Fixture này không phải lựa chọn cài đặt ứng dụng demo.

[b04_sample_data_tests.sql](tests/b04_sample_data_tests.sql) và `CustomerJdbcSmoke` kiểm tra **seed B04 ban đầu** gồm 5 khách, 3 xe, 4 shipper và không có vận đơn. Chúng không tương thích với seed chính thức hoặc fixture 25/40. Kết quả lịch sử B04 trong tài liệu không phải kết quả kiểm thử seed mới. [b03_constraints_tests.sql](tests/b03_constraints_tests.sql) cần một database B03 riêng đã chạy schema nhưng chưa seed; kiểm thử constraint có transaction rollback. Không chạy các smoke JDBC có thao tác ghi trên database demo.

Khi kiểm thử cài đặt trên máy mới ở Q01, tạo database demo sạch, chạy schema → seed → audit, xác minh Unicode/JDBC/GUI và ghi nhận các smoke nào dùng fixture riêng. Không sửa assertion lịch sử để ép PASS trên seed mới.

Xem [README dự án](../README.md), [hướng dẫn demo](../docs/demo-data/README.md) và [từ điển dữ liệu](../docs/design/data-dictionary.md). Không đưa file dữ liệu SQL Server, backup hay mật khẩu cá nhân vào Git.
