# Courier Management System

> Đồ án kết thúc học phần **Lập trình hướng đối tượng (OOP)** và **Cơ sở dữ liệu (Database)**.  
> Trạng thái: **Đang thiết kế — chưa triển khai mã nguồn.**

## 1. Thông tin dự án

- **Nền tảng:** Java desktop, **Java Swing**.
- **Kết nối CSDL:** JDBC.
- **Hệ quản trị CSDL:** **Microsoft SQL Server** (không dùng MySQL).
- **Nhóm:** 4 sinh viên.
- **Người dùng hệ thống:** một loại tài khoản **Admin**.
- **Phạm vi chức năng:** 9 phân hệ: Dashboard, Khách hàng, Shipper, Phương tiện, Vận đơn, Điều phối, Theo dõi, Thanh toán/COD và Báo cáo.
- **Cơ sở dữ liệu:** 9 bảng dự kiến, chưa phải lược đồ SQL cuối cùng.

## 2. Nguồn yêu cầu chính thức

Đọc **[Đặc tả v1.2 SQL Server](docs/specifications/Courier_Management_System_Project_Description_v1.2_SQLServer.md)** trước khi bắt đầu thiết kế hoặc lập trình.

Đặc tả là bản gốc đã được nhóm lựa chọn để làm cơ sở; **không tự sửa nghiệp vụ đã chốt**. Các điểm còn cần duyệt phải được ghi nhận trong [Decision Log](docs/planning/DECISION_LOG.md).

## 3. Cấu trúc repository

```text
Courier-Management-System/
├── README.md
├── CONTRIBUTING.md
├── .gitignore
├── config.example.properties
├── docs/
│   ├── specifications/       # Đặc tả v1.2 SQL Server (bản gốc)
│   ├── erd/                  # ERD Peter Chen và mô hình quan hệ sau khi duyệt
│   ├── uml/                  # UML Class Diagram sau khi duyệt
│   ├── architecture/         # Kiến trúc, hợp đồng UI-Service-DAO
│   ├── planning/             # Log quyết định và kế hoạch công việc
│   ├── test-cases/           # Kịch bản và kết quả kiểm thử
│   └── report/               # Báo cáo, hình minh họa khi hoàn thiện
├── sql/                     # DDL, dữ liệu mẫu sau khi chốt mô hình quan hệ
└── src/com/courier/
    ├── model/
    ├── dao/
    ├── service/
    ├── strategy/
    ├── factory/
    ├── ui/
    ├── util/
    └── config/
```

> Thư mục mã nguồn hiện chỉ có tệp `.gitkeep` để Git quản lý thư mục rỗng. Bố trí Java/build tool có thể cập nhật **sau khi nhóm chốt thiết kế**, không tự hiểu rằng đã có chương trình chạy được.

## 4. Kiến trúc dự kiến

```mermaid
flowchart LR
    A[Java Swing UI] --> B[Service]
    B --> C[DAO / Repository]
    C --> D[(Microsoft SQL Server)]
    B --> E[Model / Strategy / Factory]
```

Mô hình trên chỉ nêu **định hướng phân lớp** trong đặc tả; chưa thay thế UML Class Diagram chính thức.

## 5. Quy tắc cộng tác

- `main`: bản đã được kiểm tra và thống nhất.
- Phát triển trên nhánh `feature/<ten-tinh-nang>`; thiết kế có thể dùng `docs/<chu-de>`.
- Đưa thay đổi vào `main` qua **Pull Request**, có ít nhất một thành viên đọc và góp ý trước khi merge.
- Không commit tài khoản/mật khẩu SQL Server hoặc các tệp cấu hình cá nhân.
- Xem chi tiết trong [CONTRIBUTING.md](CONTRIBUTING.md).

## 6. Các công việc cần hoàn thành trước khi lập trình

Xem [kế hoạch thiết kế](docs/planning/DESIGN_CHECKLIST.md): rà soát nghiệp vụ → ERD Peter Chen → mô hình quan hệ 9 bảng → UML → hợp đồng UI/Service/DAO → phân công và kiểm thử.

## 7. Trạng thái hiện tại

- [x] Đặc tả **v1.2 SQL Server** được lưu trong repository.
- [x] Chuẩn bị cấu trúc và quy ước cộng tác.
- [ ] Duyệt các quyết định kỹ thuật còn mở.
- [ ] Hoàn thành và duyệt ERD/mô hình quan hệ.
- [ ] Hoàn thành và duyệt UML/kiến trúc.
- [ ] Hoàn thành và duyệt hợp đồng UI-Service-DAO.
- [ ] Mời 3 thành viên sau khi hoàn tất thiết lập ban đầu.
- [ ] Bắt đầu lập trình.
