# Quy ước làm việc nhóm

## Nguyên tắc

Repository dùng chung cho 4 thành viên. **Chưa mời thành viên ở giai đoạn chuẩn bị ban đầu**. Sau khi nhóm tham gia, mọi công việc đi qua nhánh tính năng + Pull Request.

### Quy trình một công việc

1. Xem yêu cầu trong đặc tả v1.2 và tạo GitHub Issue hoặc cập nhật tài liệu công việc.
2. Tạo nhánh từ `main` mới nhất. Ví dụ: `docs/erd-chen`, `feature/customer-crud`, `fix/cod-reconciliation`.
3. Sửa tệp đúng phạm vi, chạy kiểm tra cần thiết.
4. Commit với mô tả rõ ràng (ví dụ: `docs: add first ERD draft`).
5. Push nhánh lên GitHub, tạo Pull Request vào `main`.
6. Một thành viên khác đọc thay đổi, kiểm tra với đặc tả trước khi merge.
7. Merge khi đã xử lý góp ý; kéo bản `main` mới về máy.

### Quy ước đặt tên

- Java class/interface: `PascalCase`; method/variable: `camelCase`.
- Bảng/cột SQL Server: `snake_case`.
- Java enum constants: `UPPER_SNAKE_CASE`.
- Tài liệu sử dụng Markdown (`.md`), đặt theo đúng thư mục `docs/`.

### Không được đưa vào Git

- Mật khẩu thật, token, `.env`, `config.properties` cá nhân.
- Database backup `.bak`, dữ liệu `.mdf`/`.ldf`, kết quả build và tệp IDE cá nhân.

Dùng `config.example.properties` làm mẫu và lưu cấu hình chạy thật ở `config.properties` (đã nằm trong `.gitignore`).

### Khi thay đổi cơ sở dữ liệu

- Chỉ thay `sql/01_schema.sql` sau khi ERD/mô hình quan hệ được duyệt.
- Nếu thay schema trong tương lai, PR phải cập nhật DAO/Model/test liên quan.
- Không tạo hoặc chỉnh logic tính phí, trạng thái, thu/nộp COD theo ý kiến riêng khi chưa được duyệt.

### Các mục tiêu rà soát

Đúng 9 phân hệ, 9 bảng dự kiến, lịch sử phân công, trạng thái hợp lệ, tính phí từ cấu hình, và đối soát COD theo đúng lần giao thành công. Tham chiếu đặc tả v1.2; mọi thay đổi phạm vi cần ghi lại quyết định.
