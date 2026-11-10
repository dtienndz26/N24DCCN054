# Git Workflow — Courier Management System

## Quy ước các nhánh

- `main`: Phiên bản ổn định, phục vụ demo và bàn giao.
- `develop`: Tích hợp và kiểm thử các chức năng.
- `feature/*`: Phát triển chức năng mới.
- `fix/*`: Sửa lỗi.
- `docs/*`: Cập nhật tài liệu.

## Quy trình làm việc nhóm

1. Cập nhật nhánh `develop` mới nhất.
2. Tạo nhánh riêng từ `develop` cho nhiệm vụ được giao.
3. Viết code, kiểm thử và commit.
4. Push nhánh lên GitHub.
5. Tạo Pull Request vào `develop`.
6. Kiểm tra thay đổi và chạy thử trước khi merge.
7. Khi `develop` ổn định, tạo Pull Request từ `develop` vào `main`.

## Quy ước Commit

- `feat:` Thêm chức năng.
- `fix:` Sửa lỗi.
- `docs:` Thay đổi tài liệu.
- `refactor:` Cải tiến cấu trúc code mà không thay đổi hành vi.
- `build:` Thay đổi cấu hình build hoặc dependencies.
- `test:` Thêm hoặc sửa kiểm thử.

## Quy tắc chung

- Không push trực tiếp lên `main` hoặc `develop`.
- Không commit mật khẩu, thông tin xác thực hoặc file cấu hình riêng.
- Trước khi tạo Pull Request phải kiểm tra Maven build thành công.
- Không tự ý thay đổi các nghiệp vụ đã chốt trong đặc tả v1.2.
- Ưu tiên Pull Request nhỏ, có mô tả rõ ràng.
