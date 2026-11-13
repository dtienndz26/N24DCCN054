# B05 — JDBC, ConnectionFactory và CustomerDAO

Ngày kiểm chứng: **12/11/2026**. Phạm vi: B05, Implementation Plan v1.0 / Project Description v1.3.

**Kết quả:** Maven Verify thành công với Java 21.0.12. Chương trình Java riêng đã kết nối SQL Server thật qua Microsoft JDBC, Windows Authentication và đọc đủ **5 khách hàng B04**. Unicode, hai email NULL, một khách hàng inactive, DATETIME2(0), đóng Connection và truyền lỗi DAO đều đạt. Chờ chủ dự án nghiệm thu; chưa thực hiện B06 hoặc Giai đoạn 3.

## 1. Khảo sát và bảo toàn công việc cũ

- Làm trực tiếp tại `E:\Projects\Courier-Management-System`, nhánh `develop`. Không dùng ZIP hoặc tự fetch/pull/chuyển nhánh.
- Có sẵn một thay đổi tracked trong `docs/planning/Planning_v1.md`: quy ước nhánh tích hợp từ main sang develop. Giữ nguyên thay đổi này. Không có file untracked khi bắt đầu.
- Chỉ có năm class Main và Swing; các package config/model/dao chưa có class cần triển khai. CustomerPanel có Customer nội bộ cho dữ liệu mẫu; không chỉnh sửa file đó.
- `pom.xml` đã có `com.microsoft.sqlserver:mssql-jdbc:13.6.0.jre11`, dùng được với Java 21; giữ nguyên Maven dependency và build.
- Đã đọc kế hoạch, CLASS_OWNERSHIP, API contracts, D04, relational model, schema B02+B03 và Java hiện có. `sql/02_sample_data.sql` **không tồn tại trên working tree của nhánh này tại lúc khảo sát**; không tái tạo hoặc thay seed trong B05. Đối chiếu dữ liệu B04 bằng kết quả đã bàn giao trong chat và dữ liệu thật trong SQL Server.
- Xác nhận database `CourierManagement_B04_Test_20261112_01` có 5 khách hàng, 2 email NULL và 1 inactive trước khi cấu hình JDBC. Không giả định database `CourierManagementDB` có seed.
- CLASS_OWNERSHIP dự kiến chuyển CustomerPanel sang model chung khi tích hợp; chỉ dẫn cụ thể của chủ dự án ở B05 yêu cầu giữ nguyên UI, nên việc chuyển này để C03.
- Với ví dụ B05, chọn CustomerDAO dạng **class JDBC trực tiếp** theo phạm vi chủ dự án cho phép và phương án tinh gọn của D06. Chưa chốt thay cả kiến trúc D05 hoặc DAO của thành viên khác; trước khi mở rộng nhiều DAO cần đồng bộ quyết định chung theo CLASS_OWNERSHIP.

## 2. File tạo/sửa

| File | Nội dung |
|---|---|
| `src/main/java/com/courier/config/ConnectionFactory.java` | Đọc cấu hình UTF-8/env, kiểm tra đầu vào, tạo Connection mới bằng SQLServerDataSource |
| `src/main/java/com/courier/model/Customer.java` | Model đọc gồm đúng 7 thuộc tính của customers |
| `src/main/java/com/courier/dao/CustomerDAO.java` | `findAll(Connection): List<Customer>`, SELECT rõ 7 cột |
| `src/test/java/com/courier/dao/CustomerJdbcSmoke.java` | Chương trình kiểm chứng JDBC thủ công, độc lập Main/Swing |
| `config.example.properties` | Cấu hình mẫu dạng thuộc tính riêng, Windows Authentication mặc định |
| `docs/planning/B05_JDBC_NOTES.md` | Báo cáo này |

File local **`config.properties`** được tạo để chạy lại trên máy hiện tại, đã xác minh bị `.gitignore` bỏ qua. Không có mật khẩu vì dùng Windows Authentication. Không commit file này. DLL xác thực Windows nằm ngoài repository tại `C:\Users\TIEN\.courier\jdbc-auth\13.6.0\x64`.

Giữ nguyên Main, toàn bộ Swing, pom.xml, .gitignore, CLASS_OWNERSHIP, DDL và các file SQL đang có. Không stage/commit/push/merge Git.

## 3. Cấu hình kết nối

ConnectionFactory không có database mặc định. Mỗi lần gọi `getConnection()` trả một Connection mới; bên gọi phải đóng bằng try-with-resources. Factory không tạo hoặc sửa database.

Thứ tự ưu tiên: **biến môi trường từng thuộc tính → file local → mặc định kỹ thuật**. File mặc định là `config.properties` trong working directory; `COURIER_DB_CONFIG` chọn một file UTF-8 khác. Nếu chỉ dùng env thì không bắt buộc có file mặc định; nếu chỉ định đường dẫn file mà file không tồn tại thì báo lỗi.

| Thuộc tính file | Biến môi trường | Mặc định kỹ thuật |
|---|---|---|
| db.server | COURIER_DB_SERVER | Bắt buộc |
| db.port | COURIER_DB_PORT | 1433 |
| db.database | COURIER_DB_DATABASE | Bắt buộc |
| db.integratedSecurity | COURIER_DB_INTEGRATED_SECURITY | true |
| db.encrypt | COURIER_DB_ENCRYPT | true |
| db.trustServerCertificate | COURIER_DB_TRUST_SERVER_CERTIFICATE | false |
| db.loginTimeout | COURIER_DB_LOGIN_TIMEOUT | 5 giây, cho phép 1–120 |
| db.username | COURIER_DB_USERNAME | Chỉ bắt buộc khi integratedSecurity=false |
| db.password | COURIER_DB_PASSWORD | Chỉ bắt buộc khi integratedSecurity=false |

Cấu hình local đã chạy thành công:

```properties
db.server=localhost
db.port=1434
db.database=CourierManagement_B04_Test_20261112_01
db.integratedSecurity=true
db.encrypt=true
db.trustServerCertificate=true
db.loginTimeout=5
```

**1434 là cổng TCP thực tế đã kiểm chứng trên máy này**, không suy ra từ tên database hoặc mặc định driver. Metadata SQL Server báo TSQL listener ONLINE tại loopback 1434 và JDBC đã kết nối được. Không tự thay đổi cổng, dịch vụ, cấu hình SQL Server hay quyền tài khoản. Máy thành viên khác phải xác minh cổng thực tế của họ.

`trustServerCertificate=true` phục vụ local/lab với chứng chỉ tự ký. Với chứng chỉ tin cậy, cấu hình false. SQLServerDataSource nhận riêng từng thuộc tính; không ghép user/password vào URL. Mẫu `db.url` cũ được thay bằng các thuộc tính trên; file local cũ cần cập nhật theo mẫu mới.

### Windows Authentication và DLL

NativeAuthentication dùng tài khoản Windows đang chạy Java, không phải tài khoản ứng dụng `admin_demo`. Không cần mật khẩu Admin demo hoặc mật khẩu SQL trong cấu hình này.

Driver JAR Maven hiện tại cần **`mssql-jdbc_auth-13.6.0.x64.dll`** cho JVM Windows x64. Đã tải DLL tương ứng từ artifact Microsoft trên Maven Central, kiểm tra Authenticode **Valid**, signer **Microsoft Corporation**; lưu ngoài project. Không thêm DLL vào Git hoặc thay đổi PATH hệ thống.

Nguồn artifact:
[Microsoft JDBC auth 13.6.0 x64 trên Maven Central](https://repo.maven.apache.org/maven2/com/microsoft/sqlserver/mssql-jdbc_auth/13.6.0.x64/mssql-jdbc_auth-13.6.0.x64.dll).

VM option trên máy hiện tại:

```text
-Djava.library.path=C:\Users\TIEN\.courier\jdbc-auth\13.6.0\x64
```

Máy khác tải đúng phiên bản/kiến trúc tương ứng với JAR/JVM và thay đường dẫn. Hướng dẫn chính thức: [Microsoft — Windows integrated authentication](https://learn.microsoft.com/en-us/sql/connect/jdbc/building-the-connection-url#connecting-with-integrated-authentication-on-windows).

## 4. Model, DAO và exception

| Cột SQL | Thuộc tính / kiểu Java |
|---|---|
| customer_id INT | customerId / int |
| name NVARCHAR(100) | name / String |
| phone VARCHAR(20) | phone / String, giữ số 0 đầu |
| email VARCHAR(150) NULL | email / String nullable |
| address NVARCHAR(255) | address / String |
| is_active BIT | active / boolean |
| created_at DATETIME2(0) | createdAt / LocalDateTime, giữ giờ/phút/giây, không gắn timezone |

Customer là class bất biến có constructor và getter. DAO dùng PreparedStatement, SELECT rõ bảy cột, ORDER BY customer_id; không lọc is_active. NVARCHAR đọc bằng getNString, email NULL giữ Java null, timestamp chuyển bằng toLocalDateTime. Không lấy dữ liệu từ CustomerPanel.

PreparedStatement và ResultSet được đóng bằng try-with-resources; DAO không mở/đóng/commit/rollback Connection của caller. SQLException được bọc bằng SQLException có ngữ cảnh an toàn, giữ SQLState, errorCode và cause gốc, không trả danh sách rỗng khi lỗi. Đây là ví dụ B05 chưa có Service; chuyển sang DataAccessException/AppError theo hợp đồng D06 sẽ được xem xét khi có tầng Service, không tạo framework exception/Service trong B05.

Factory báo rõ lỗi thiếu cấu hình, giá trị port/boolean sai hoặc lỗi kết nối. Không ghi URL, user/password, raw driver message hay stack trace ra log. Smoke in thông báo an toàn cùng SQLState/errorCode; cause gốc vẫn có trong exception để xem trong debugger khi cần. Cấu hình SQL Authentication có hỗ trợ nhưng chưa kiểm chứng trên server này.

## 5. Chạy trên IntelliJ

1. Mở project local bằng IntelliJ, Reload Maven. Chọn **Project SDK = JDK 21**, Maven Runner JRE cũng JDK 21.
2. Trên máy hiện tại đã có `config.properties` như mục 3. Máy khác sao chép `config.example.properties` thành `config.properties`, điền đúng server/cổng/database đã seed B04. Không dùng tài khoản Admin ứng dụng làm tài khoản SQL Server.
3. Mở `src/test/java/com/courier/dao/CustomerJdbcSmoke.java`, chạy method `main`. Trong Run → Edit Configurations, chọn class **`com.courier.dao.CustomerJdbcSmoke`**, classpath của module project có test classes.
4. **Program arguments:** `CourierManagement_B04_Test_20261112_01`. Đây là database mong đợi, được so với `Connection.getCatalog()` trước khi query khách hàng.
5. **Working directory:** `E:\Projects\Courier-Management-System`.
6. **VM options:** thêm đường dẫn DLL ở mục 3; có thể thêm `-Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8`. Console IntelliJ chọn UTF-8 để hiển thị đủ dấu.
7. Chạy. Mong đợi tên database/driver, năm dòng đọc từ DB và `B05 PASS`. Không chạy Main hoặc chỉnh CustomerPanel cho phép thử này.
8. Maven tool window → Lifecycle → **verify** để kiểm tra build.

Chương trình smoke là integration check chạy thủ công, **không tự chạy trong Maven Verify** và không thêm JUnit/plugin/dependency mới. Vì vậy BUILD SUCCESS không được dùng thay bằng chứng đã kết nối DB; bằng chứng riêng ở mục 6.

Tùy chọn PowerShell trên máy hiện tại sau khi Verify đã biên dịch test classes:

```powershell
$jdbcJar = Join-Path $env:USERPROFILE '.m2/repository/com/microsoft/sqlserver/mssql-jdbc/13.6.0.jre11/mssql-jdbc-13.6.0.jre11.jar'
$jdbcClasspath = "target/classes;target/test-classes;$jdbcJar"
& 'C:/Program Files/Java/jdk-21.0.12/bin/java.exe' '-Dfile.encoding=UTF-8' '-Dstdout.encoding=UTF-8' '-Djava.library.path=C:/Users/TIEN/.courier/jdbc-auth/13.6.0/x64' -cp $jdbcClasspath com.courier.dao.CustomerJdbcSmoke CourierManagement_B04_Test_20261112_01
```

Nếu `mvn` không có trong PATH, dùng Maven bundled của IntelliJ. Lần kiểm chứng này chạy `mvn.cmd verify` từ `C:\Program Files\JetBrains\IntelliJ IDEA Community Edition 2025.2.6.3\plugins\maven\lib\maven3\bin` với JAVA_HOME trỏ JDK 21.0.12.

## 6. Kết quả thực tế và bằng chứng

**Maven Verify: BUILD SUCCESS**, biên dịch 8 source classes và 1 test source, release 21; không sửa pom.xml.

JDBC chạy thật bằng JDK **21.0.12**, Maven artifact **13.6.0.jre11**, driver báo **Microsoft JDBC Driver 13.6 for SQL Server 13.6.0.0**, SQL Server local **17.0.1000.7**.

Đầu ra Java (đã đặt UTF-8 cho console):

```text
Database: CourierManagement_B04_Test_20261112_01
Driver: Microsoft JDBC Driver 13.6 for SQL Server 13.6.0.0
id=1 | Nguyễn Văn An | email=an.nguyen@example.com | active=true | createdAt=2026-11-12T21:07:42
id=2 | Trần Thị Bích | email=null | active=true | createdAt=2026-11-12T21:07:42
id=3 | Lê Minh Đức | email=duc.le@example.com | active=true | createdAt=2026-11-12T21:07:42
id=4 | Phạm Ngọc Hà | email=ha.pham@example.com | active=true | createdAt=2026-11-12T21:07:42
id=5 | Đặng Thu Thảo | email=null | active=false | createdAt=2026-11-12T21:07:42
B05 PASS: five real rows; Unicode/NULL/inactive/timestamps correct; connection closed; DAO error propagated.
```

Dữ liệu in ra lấy từ `CustomerDAO.findAll(conn)` và ResultSet thật. Mảng tên/địa chỉ/email trong smoke chỉ dùng so sánh expected với dữ liệu vừa fetch, không dùng thay thế query hoặc tạo danh sách Customer giả. createdAt trong output là giá trị B04 được lưu từ trước, không tạo bằng đồng hồ Java. Không giả định ID luôn bắt đầu từ 1; chỉ kiểm tra ID dương và thứ tự DAO ổn định.

Smoke đọc lại cùng Connection để xác nhận DAO không đóng nó; sau try-with-resources kiểm tra Connection đã đóng; gọi DAO trên Connection đã đóng phải ném exception và giữ cause SQLException. Việc đóng statement/result set được bảo đảm bằng cấu trúc try-with-resources đã rà mã; chưa đo leak qua kiểm thử tải.

Các ca sai cấu hình đã chạy thực tế qua các JVM riêng, override env, không sửa dữ liệu:

| Ca | Kết quả thực tế |
|---|---|
| port không phải số | Exit 1, thông báo db.port phải là số nguyên 1–65535, SQLState HY000 |
| database rỗng | Exit 1, thiếu db.database, HY000 |
| integratedSecurity không phải true/false | Exit 1, báo boolean không hợp lệ, HY000 |
| COURIER_DB_CONFIG trỏ file không tồn tại | Exit 1, báo file không tồn tại, HY000 |
| port 1, loginTimeout 1 giây | Exit 1, connection failed, SQLState **08S01**, errorCode 0 |
| cấu hình master nhưng argument yêu cầu database B04 | Exit 1, sai đích, không query khách hàng |

Log các lần chạy được lưu ở `target/b05-jdbc-results.txt` (build output bị Git ignore). Lần in console đầu chưa đặt UTF-8 hiển thị dấu sai, nhưng các phép so Unicode trong Java đã PASS; chạy lại với stdout UTF-8 hiển thị đúng như trên. Không thay đổi dữ liệu để sửa vấn đề hiển thị.

## 7. Giới hạn và hướng khắc phục

- Thiếu DLL/sai kiến trúc: dùng đúng file 13.6.0 x64 với JDK x64, đặt java.library.path trước khi JVM khởi động và restart Run configuration. Không thay password để xử lý lỗi DLL.
- Lỗi 08S01: kiểm tra cổng TCP thật, server và TLS; SSMS kết nối Shared Memory không tự chứng minh JDBC TCP sẽ chạy. Máy hiện tại đã chạy thành công cổng 1434; không tự restart hoặc đổi cấu hình SQL Server của người dùng.
- Sai database: chọn rõ db.database và argument mong đợi; không seed hoặc CREATE DATABASE từ Java.
- Chưa thử SQL Authentication, máy thành viên khác hoặc server có chứng chỉ TLS tin cậy. Chưa triển khai Service/transaction ghi, C01, C03 hoặc B06.
- Các SET option cần cho thao tác ghi trên computed/filtered index B03 sẽ phải được xác minh khi triển khai đường ghi. B05 chỉ SELECT; không tự thêm batch SQL phiên hoặc thay thiết lập database.
- Không INSERT/UPDATE/DELETE, tạo DB, đổi DDL hoặc seed trong toàn bộ Java B05. Main/Swing vẫn chạy như trước; nested Customer sẽ được giải quyết khi tích hợp C03.
