# Kiến trúc và hợp đồng giữa các lớp

**Trạng thái: Chưa chốt.**

Dự kiến tạo tài liệu thiết kế (sau khi duyệt):
- Trách nhiệm `UI -> Service -> DAO -> SQL Server`.
- Hợp đồng dữ liệu/method giữa UI, Service, DAO và Model.
- Phân công trách nhiệm transaction, kiểm tra trạng thái, tính phí, thu/nộp COD, ghi tracking.
- Quy ước quản lý lỗi/validation và kết nối JDBC.

Không triển khai API hoặc lưu đồ nghiệp vụ khi chưa chốt giao diện tương tác giữa các nhóm.
