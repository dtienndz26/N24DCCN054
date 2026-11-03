# Decision Log — Nhật ký quyết định thiết kế

## Những điểm đã chốt (tham chiếu đặc tả v1.2)

- Java Swing + JDBC + Microsoft SQL Server; nhóm 4; một loại tài khoản Admin.
- 9 phân hệ và 9 bảng **dự kiến** theo đặc tả.
- Có lịch sử phân công và theo dõi trạng thái.
- Có thu phí, thu COD, ghi nhận nộp COD, đối soát theo shipper/ngày.
- Phạm vi OOP/Pattern tuân theo đặc tả, không tự thêm module hay vai trò sử dụng.

## Vấn đề cần nhóm duyệt trước khi lập trình

| Mã | Quyết định cần xác nhận | Trạng thái | Người/chứng cứ duyệt |
|---|---|---|---|
| D-01 | Chuỗi chuyển trạng thái và điều kiện giao lại/hủy | Chưa duyệt | — |
| D-02 | Quy tắc phân công/đổi shipper, trạng thái ACTIVE và giới hạn xe | Chưa duyệt | — |
| D-03 | Công thức tính phí/ngưỡng và dữ liệu trong `service_types` | Chưa duyệt | — |
| D-04 | Ghi nhận thanh toán, liên kết COD với assignment đã giao | Chưa duyệt | — |
| D-05 | Quy tắc đối soát COD theo ngày thu và tiền nộp lũy kế | Chưa duyệt | — |
| D-06 | Mô hình quan hệ, ràng buộc SQL Server và các exception còn mở | Chưa duyệt | — |
| D-07 | UML class, hợp đồng UI/Service/DAO, phân chia trách nhiệm | Chưa duyệt | — |

> Danh sách dùng để theo dõi **việc duyệt thiết kế**, không hàm ý các quyết định đã được thay đổi hay chưa có quy tắc trong đặc tả. Khi duyệt ghi ngày, nội dung cụ thể và liên kết PR/biên bản.
