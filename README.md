# Courier Management System v1.3

> **Cập nhật seed sau C05:** `sql/02_sample_data.sql` hiện tạo dữ liệu mở rộng (25 khách, 12 xe, 10 Shipper, 40 vận đơn). Hướng dẫn cài B04, số dòng 5/3/4/0 và `CustomerJdbcSmoke` ở các mục lịch sử bên dưới chỉ dành cho bộ seed B04 cũ; không chạy test B04 trên database dùng seed mới. Xem [hướng dẫn SQL hiện tại](sql/README.md) để tạo database mới và chạy schema → seed.

Đồ án kết thúc học phần **Lập trình hướng đối tượng (OOP)** và **Cơ sở dữ liệu (Database)** của nhóm **4 sinh viên**, dùng **Java 21, Java Swing, Maven, JDBC và Microsoft SQL Server**.

Phạm vi đã chốt: một loại tài khoản **Admin**, 9 menu (Dashboard, Khách hàng, Shipper, Phương tiện, Vận đơn, Điều phối, Theo dõi, Thanh toán/COD, Báo cáo) và đúng **9 bảng, 71 cột**. Nguồn nghiệp vụ là [Project Description v1.3 SQL Server](docs/specifications/Courier_Management_System_Project_Description_v1.3_SQLServer.md); không tự thay đổi quy tắc đã chốt.

## 1. Đã có gì ở cuối Giai đoạn 2?

| Công việc | Đầu ra đã triển khai và kết quả kiểm thử |
|---|---|
| B01 | Maven build và giao diện Swing nền chạy được |
| B02–B03 | Schema 9 bảng/71 cột, đầy đủ khóa/ràng buộc/index; B03 đạt 153/153 PASS |
| B04 | Seed Admin BCrypt, 3 dịch vụ, 5 khách hàng, 3 xe, 4 shipper; kiểm tra dữ liệu đạt 13/13 PASS |
| B05 | ConnectionFactory, Customer model, CustomerDAO; Java/JDBC đọc được 5 khách hàng thật |
| B06 | 9 enum dùng chung, 33 mã, khớp 12 miền mã SQL; chủ dự án xác nhận PR đã merge vào develop |

**Chưa bắt đầu Giai đoạn 3.** LoginFrame hiện chỉ mở giao diện chính khi nhấn nút, chưa xác thực tài khoản trong database. Dashboard/CustomerPanel còn dữ liệu minh họa trong bộ nhớ; UI chưa tích hợp danh sách JDBC. CRUD thật, Service, điều phối, tracking, tính phí và thanh toán/COD vẫn là công việc các giai đoạn sau. Tài khoản Admin seed không chứng minh chức năng đăng nhập đã hoàn thành.

Tài liệu này hướng dẫn cài trên máy mới. Việc một thành viên khác clone và chạy lại vẫn cần được kiểm chứng; chưa coi toàn bộ Giai đoạn 2 đã nghiệm thu chỉ vì các bước dưới đây đã được viết.

## 2. Chuẩn bị môi trường

| Công cụ | Yêu cầu / cách kiểm tra |
|---|---|
| JDK | **21**, khuyến nghị JVM Windows x64; chạy `java -version` và `javac -version` |
| IntelliJ IDEA | Mở được Maven project; chọn Project SDK và Maven Runner JRE là JDK 21 |
| Maven | Chạy `mvn -version`, kiểm tra Java version = 21; hoặc dùng Maven bundled trong IntelliJ |
| SQL Server | Database Engine đang chạy, tài khoản Windows có quyền kết nối và tạo database mới |
| SSMS | Công cụ kết nối và chạy script; cài SSMS không thay thế Database Engine |
| Git | Chạy `git --version` |

Driver **Microsoft JDBC `13.6.0.jre11`** đã khai báo trong [pom.xml](pom.xml), được kiểm chứng với Java 21. Không cần thêm JAR thủ công vào project hoặc đổi dependency. Máy cần truy cập Maven repository để tải dependency lần đầu.

## 3. Clone và mở project

Trên **máy mới**, tại thư mục muốn chứa project:

```powershell
git clone --branch develop https://github.com/dtienndz26/Courier-Management-System.git
cd Courier-Management-System
git branch --show-current
```

Kết quả nhánh mong đợi là `develop`. Nếu đã có bản local và có thay đổi riêng, kiểm tra `git status` trước; không clone đè hoặc reset để làm theo ví dụ.

Trong IntelliJ:

1. Chọn **File → Open**, mở thư mục vừa clone hoặc `pom.xml`, chọn mở như Maven project nếu được hỏi.
2. Trong **File → Project Structure → Project**, chọn **SDK = JDK 21**.
3. Trong **Settings → Build, Execution, Deployment → Build Tools → Maven**, dùng Maven bundled nếu máy chưa cài Maven riêng; Maven Runner JRE chọn JDK 21.
4. Mở cửa sổ **Maven**, nhấn **Reload All Maven Projects**, đợi tải dependency xong.

Các lệnh terminal trong README được chạy từ **thư mục gốc chứa pom.xml**. Đường dẫn clone trên máy mỗi người có thể khác nhau.

## 4. Tạo database mới và nạp dữ liệu

### 4.1. Kết nối SQL Server và xác minh TCP

1. Mở SSMS, chọn **Database Engine**, điền server/instance thực tế của máy và **Windows Authentication**, rồi Connect. Server có thể là `localhost` hoặc một named instance tùy cách cài.
2. Xác minh cổng **TCP của đúng instance**, vì JDBC dùng TCP. SSMS kết nối được qua Shared Memory chưa chứng minh TCP đã sẵn sàng.
3. Xem **SQL Server Configuration Manager → SQL Server Network Configuration → Protocols for <instance> → TCP/IP**. Kiểm tra Enabled và cổng trong tab IP Addresses, đồng thời có thể xem dòng “Server is listening on” trong SQL Server Error Log. Khi dùng cổng động, xác nhận cổng đang lắng nghe thực tế sau khi dịch vụ khởi động.
4. Nếu TCP/IP đang tắt, người quản trị có thể Enable rồi restart **đúng dịch vụ instance** để áp dụng. Thống nhất thời điểm trước khi restart dịch vụ đang dùng chung. Đây là thao tác cấu hình máy cài mới, không phải yêu cầu đổi server đang hoạt động của cả nhóm. [Hướng dẫn Microsoft về giao thức mạng](https://learn.microsoft.com/en-us/sql/database-engine/configure-windows/enable-or-disable-a-server-network-protocol).
5. Có thể thử lại trong SSMS với server dạng `tcp:localhost,<cổng_đã_xác_minh>`; thay toàn bộ phần `<cổng_đã_xác_minh>` bằng số thực tế. Với JDBC, điền hostname và port vào hai thuộc tính riêng, không chép nguyên chuỗi server SSMS vào db.server.

Cổng **1433** trong file mẫu chỉ là giá trị phổ biến. **1434** là cổng từng chạy thành công trên máy chủ dự án, không bắt buộc trên máy thành viên khác. Nếu SQL Server ở máy khác, cần quyền truy cập mạng/firewall phù hợp với cổng được cấp.

### 4.2. Dựng schema và seed bằng SSMS

Dùng ví dụ **`CourierManagement_B04_Test_Setup01`** để phù hợp với bộ kiểm tra B04. Nếu tên đã tồn tại, chọn hậu tố mới; không DROP hoặc xóa database cũ để cài lại.

1. Trong Object Explorer, nhấp phải **Databases → New Database…**, nhập tên mới ở trên và OK. Database phải mới, trống, dành riêng cho lần cài này.
2. Mở [sql/01_schema.sql](sql/01_schema.sql) bằng **File → Open → File**. Chọn database vừa tạo trong ô database trên thanh công cụ. Kiểm tra đúng tên trước khi chạy.
3. Bỏ vùng đang bôi đen nếu có, nhấn **Execute/F5** để chạy **toàn bộ file**. Đây là schema hoàn chỉnh **B02+B03**, đã có PK/FK/CHECK/UNIQUE/index; không cần chạy một file B03 bổ sung. Script không tự tạo/chuyển database và sẽ từ chối nếu đã có bảng dự án.
4. Chỉ khi schema thành công mới mở [sql/02_sample_data.sql](sql/02_sample_data.sql), chọn lại đúng database mới ở tab đó và chạy toàn bộ. Mỗi tab SSMS có thể đang chọn database khác nhau.
5. Seed phải hoàn thành với số dòng **1 Admin, 3 dịch vụ, 5 khách hàng, 3 xe, 4 shipper**. Bốn bảng shipments, assignments, tracking_logs, payments vẫn trống.
6. Mở [sql/tests/b04_sample_data_tests.sql](sql/tests/b04_sample_data_tests.sql), chọn cùng database đã seed và chạy toàn bộ. Mong đợi **13 PASS, 0 FAIL, 0 transaction mở** cùng các bảng kết quả tiếng Việt.
7. Xác minh nhanh trong New Query của chính database đó:

```sql
SELECT DB_NAME() AS current_database, @@TRANCOUNT AS open_transactions;
SELECT COUNT(*) AS user_tables FROM sys.tables WHERE is_ms_shipped = 0;
SELECT COUNT(*) AS user_columns
FROM sys.columns AS c JOIN sys.tables AS t ON t.object_id = c.object_id
WHERE t.is_ms_shipped = 0;
SELECT customer_id, name, email, address, is_active, created_at
FROM dbo.customers ORDER BY customer_id;
```

Kết quả: đúng tên database, **0 transaction mở, 9 bảng, 71 cột**; năm khách hàng gồm Nguyễn Văn An, Trần Thị Bích, Lê Minh Đức, Phạm Ngọc Hà, Đặng Thu Thảo, với **2 email NULL và 1 inactive**. Tên/địa chỉ phải giữ đủ dấu. Trong Object Explorer có thể Refresh → Tables để xem đủ chín bảng dbo.

Seed B04 **không idempotent**: chạy lần hai sẽ báo **54003**, không tự cập nhật hoặc bỏ qua từng dòng. Script cũng chặn `CourierManagementDB`, database hệ thống và tên theo tiền tố `CourierManagement_B03_`; vì vậy không dùng các tên này cho luồng cài mới trên.

**Không chạy test B03 trên database đã seed.** B03 cần database riêng theo mẫu `CourierManagement_B03_Test_<hậu_tố>` và cả chín bảng trống. Hướng dẫn SQL, bảng giá baseline và cách tách B03/B04 xem [sql/README.md](sql/README.md).

## 5. Cấu hình JDBC

Từ thư mục gốc, nếu chưa có file local:

```powershell
Copy-Item config.example.properties config.properties
```

Nếu `config.properties` đã tồn tại, mở và đối chiếu thay vì sao chép đè. File local bị Git ignore. Mở nó và đặt tên database vừa tạo, ví dụ:

```properties
db.server=localhost
db.port=1433
db.database=CourierManagement_B04_Test_Setup01
db.integratedSecurity=true
db.encrypt=true
db.trustServerCertificate=true
db.loginTimeout=5
```

**Thay db.port bằng cổng TCP đã xác minh ở mục 4**, kể cả khi khác 1433; thay server/database nếu dùng tên khác. Không dùng db.url từ mẫu cũ: ConnectionFactory hiện đọc các thuộc tính riêng dưới đây.

| Thuộc tính | Ý nghĩa |
|---|---|
| db.server | Hostname/IP của SQL Server, ví dụ localhost; không gắn tiền tố tcp: hoặc port vào đây |
| db.port | Cổng TCP dạng số, 1–65535; với named instance dùng host và cổng của instance đó |
| db.database | Tên chính xác database đã dựng schema và seed B04; Java không tự chọn database mặc định |
| db.integratedSecurity | true: tài khoản Windows chạy Java, NativeAuthentication; false: dùng SQL login |
| db.encrypt | true bật mã hóa kết nối TLS; mặc định code là true |
| db.trustServerCertificate | true bỏ xác minh chứng chỉ, chỉ dùng local/lab khi phù hợp; dùng false với chứng chỉ tin cậy. File mẫu là true, mặc định code khi thiếu thuộc tính là false |
| db.loginTimeout | Thời gian chờ đăng nhập, 1–120 giây; mặc định 5 |

**Windows Authentication:** tài khoản Windows chạy IntelliJ/Java phải được SQL Server cấp quyền vào database. Không cần điền db.username/db.password. Tài khoản ứng dụng Admin trong bảng admins không phải tài khoản kết nối SQL Server.

**SQL Authentication:** code hỗ trợ `db.integratedSecurity=false` và hai thuộc tính `db.username`, `db.password` trong file local, hoặc hai biến môi trường tương ứng. Server phải được cấu hình hỗ trợ SQL login và login đó phải có quyền đọc database. Cách này **chưa được kiểm thử thực tế** trong các lần bàn giao hiện tại. Không đưa thông tin đăng nhập thật vào file mẫu, README hoặc Git.

Biến môi trường **ghi đè file local**, kể cả biến đang để rỗng:

| Thuộc tính | Biến môi trường |
|---|---|
| server / port / database | COURIER_DB_SERVER / COURIER_DB_PORT / COURIER_DB_DATABASE |
| integratedSecurity | COURIER_DB_INTEGRATED_SECURITY |
| encrypt / trustServerCertificate | COURIER_DB_ENCRYPT / COURIER_DB_TRUST_SERVER_CERTIFICATE |
| loginTimeout | COURIER_DB_LOGIN_TIMEOUT |
| username / password | COURIER_DB_USERNAME / COURIER_DB_PASSWORD |

`COURIER_DB_CONFIG` chọn một file cấu hình UTF-8 khác. Nếu không chỉ định, code tìm `config.properties` theo working directory. Có thể chỉ dùng env mà không có file mặc định; nếu chỉ định COURIER_DB_CONFIG tới file không tồn tại thì báo lỗi. Xem [config.example.properties](config.example.properties) và [báo cáo B05](docs/planning/B05_JDBC_NOTES.md).

### DLL cho Windows Authentication

Với JAR hiện tại **13.6.0.jre11** và **JDK Windows x64**, cần đúng **`mssql-jdbc_auth-13.6.0.x64.dll`**. Maven tải JAR không tự cấu hình DLL cho JVM.

1. Lấy DLL đúng phiên bản/kiến trúc từ bộ Microsoft JDBC Driver hoặc [artifact Microsoft trên Maven Central](https://repo.maven.apache.org/maven2/com/microsoft/sqlserver/mssql-jdbc_auth/13.6.0.x64/mssql-jdbc_auth-13.6.0.x64.dll). Nên kiểm tra chữ ký số Microsoft khi dùng Windows.
2. Lưu ngoài repository, ví dụ `C:\Tools\courier-jdbc\13.6.0\x64\mssql-jdbc_auth-13.6.0.x64.dll`. Đường dẫn này chỉ là ví dụ, có thể chọn thư mục khác trên máy mình.
3. Trong IntelliJ, mở **Run → Edit Configurations → chọn cấu hình chạy → Modify options → Add VM options** (một số bản hiển thị là VM options).
4. Thêm tùy chọn sau, trỏ tới **thư mục chứa DLL**, không phải chính file DLL:

```text
-Djava.library.path=C:\Tools\courier-jdbc\13.6.0\x64
-Dfile.encoding=UTF-8
-Dstdout.encoding=UTF-8
```

Nếu thư mục có dấu cách, đặt toàn bộ tùy chọn `-Djava.library.path=...` trong dấu ngoặc kép. Chọn JVM x64 tương ứng với DLL x64; đổi phiên bản driver thì cần đối chiếu lại DLL tương ứng. Sau khi sửa VM options, dừng và chạy lại JVM. Thư mục trên máy chủ dự án không phải đường dẫn bắt buộc cho thành viên khác. [Hướng dẫn integrated authentication của Microsoft](https://learn.microsoft.com/en-us/sql/connect/jdbc/building-the-connection-url#connecting-with-integrated-authentication-on-windows).

## 6. Build, kiểm tra Swing và JDBC

### Maven Verify

Trong IntelliJ: **Maven → Lifecycle → verify**. Hoặc từ terminal đã có Maven/JDK 21 trong PATH:

```powershell
mvn verify
```

Mong đợi **BUILD SUCCESS**. Lệnh này biên dịch cả source chính và test source; hai smoke chương trình main hiện có **không tự chạy qua Maven Verify**. Build thành công chưa chứng minh JDBC kết nối được.

### Swing nền

Mở [Main.java](src/main/java/com/courier/Main.java), chạy main `com.courier.Main`. Mong đợi LoginFrame; nhấn Đăng nhập mở MainFrame có 9 menu. Nút này hiện chưa kiểm tra tài khoản/mật khẩu trong DB. CustomerPanel/Dashboard đang dùng dữ liệu minh họa, không dùng chúng làm bằng chứng đã đọc SQL Server.

### CustomerJdbcSmoke — chạy riêng để kiểm tra dữ liệu thật

Sau Verify, mở [CustomerJdbcSmoke.java](src/test/java/com/courier/dao/CustomerJdbcSmoke.java) và chạy main. Trong **Run → Edit Configurations**, đặt:

| Mục | Giá trị |
|---|---|
| Main class | com.courier.dao.CustomerJdbcSmoke |
| Module/classpath | Module Maven của project, có cả test classes và JDBC dependency; tạo cấu hình từ main trong src/test/java để IntelliJ nhận đúng |
| JRE | JDK 21 |
| Program arguments | `CourierManagement_B04_Test_Setup01` — thay bằng đúng tên database đã seed của mình, không kèm USE hoặc dấu chấm phẩy |
| Working directory | Thư mục gốc project chứa pom.xml và config.properties |
| VM options | Các tùy chọn DLL/UTF-8 ở mục 5 khi dùng Windows Authentication |

`db.database` và Program arguments phải trùng nhau: chương trình so tên database kết nối thực tế trước khi query khách hàng. Chạy và kiểm tra console hiện đúng tên database/driver, 5 dòng khách hàng từ DAO và:

```text
B05 PASS: five real rows; Unicode/NULL/inactive/timestamps correct; connection closed; DAO error propagated.
```

Chương trình kiểm tra đủ năm hồ sơ mẫu, dấu tiếng Việt ở tên/địa chỉ, SĐT, email (hai NULL), trạng thái (một inactive), timestamp đến giây, đóng kết nối và truyền lỗi DAO. Các giá trị expected trong test chỉ dùng đối chiếu ResultSet thật. Đây là smoke cho **đúng bộ dữ liệu B04 ban đầu**; nếu thêm/sửa khách hàng sau này thì có thể FAIL dù kết nối vẫn hoạt động. Không sửa dữ liệu thật để ép test PASS; dùng database cài mới với seed nguyên bản.

## 7. Kiểm tra enum B06

Mở [CommonEnumsSmoke.java](src/test/java/com/courier/model/enums/CommonEnumsSmoke.java), chạy main **`com.courier.model.enums.CommonEnumsSmoke`** với JDK 21 và classpath có test classes. **Working directory = thư mục gốc project** để đọc `sql/01_schema.sql` và quét `src`. Không cần database hoặc DLL cho phép thử này. Có thể truyền đường dẫn gốc project làm argument nếu chạy từ thư mục khác; mặc định không cần argument.

Sau Verify, cũng có thể chạy terminal:

```powershell
java -cp 'target/classes;target/test-classes' com.courier.model.enums.CommonEnumsSmoke
```

Kết quả mong đợi:

```text
B06 PASS: 9 unique enums, 33 exact codes, 12 SQL domains; values/name/valueOf and invalid codes checked.
```

Đây là đối chiếu enum với file schema local và kiểm tra khai báo trùng; không chạy lại constraint tests trong SQL Server. Không dùng ordinal làm mã DB; dùng name()/valueOf() đúng bộ mã, UI sẽ xử lý nhãn tiếng Việt sau.

## 8. Xử lý lỗi thường gặp

| Hiện tượng | Kiểm tra và cách xử lý |
|---|---|
| mvn command not found / không nhận mvn | Dùng Maven bundled qua tool window IntelliJ, hoặc cài Maven và thêm bin vào PATH; kiểm tra mvn -version và JDK 21 |
| release version 21 not supported | Project SDK, Maven Runner JRE và JAVA_HOME phải trỏ JDK 21 |
| SSMS vào được nhưng Java không kết nối | SSMS có thể dùng Shared Memory; kiểm tra TCP/IP của đúng instance, port đang lắng nghe và thử SSMS dạng tcp:host,port |
| SQLState 08S01 | Là lỗi kết nối; kiểm tra server/port, dịch vụ, mạng/firewall và TLS. Dùng cause gốc trong debugger khi cần; không chỉ đổi mật khẩu hoặc tắt mã hóa để thử mù |
| integrated authentication / thiếu hoặc sai DLL | Đúng tên mssql-jdbc_auth-13.6.0.x64.dll, đúng JAR/JVM x64; java.library.path là thư mục chứa DLL; chạy lại JVM |
| Sai tên database / Unexpected target database | So db.database, Program arguments và DB_NAME() trong SSMS; không dùng nhầm database B02/B03 chưa seed |
| Missing JDBC setting / không tìm config | Đặt working directory ở gốc; sao chép mẫu nếu chưa có, điền server/database, kiểm tra env override và COURIER_DB_CONFIG. Code không đọc db.url cũ |
| db.port hoặc boolean không hợp lệ | Port là số 1–65535; boolean chỉ true/false; loginTimeout 1–120 giây |
| Cấu hình đã sửa nhưng chạy vẫn dùng giá trị cũ | Kiểm tra biến COURIER_DB_* trong Run configuration và môi trường Windows; chúng ưu tiên hơn file |
| Unicode hiển thị lỗi | SQL NVARCHAR phải có đúng dữ liệu gốc; mở SQL bằng UTF-8, giữ N'...'; console chọn UTF-8 và VM options ở mục 5. Nếu lỗi ngay trong dữ liệu DB, dùng database cài mới để chẩn đoán, không vá seed gốc |
| BUILD SUCCESS nhưng chưa thấy B05/B06 PASS | Chạy riêng hai main smoke; Verify chỉ build, không tự chạy chúng |
| Expected exactly five B04 customers / dữ liệu khác expected | Chọn database mới đã seed đúng B04, chưa sửa hồ sơ; kiểm tra 2 NULL và 1 inactive |
| CommonEnumsSmoke không tìm sql/01_schema.sql | Đặt working directory ở gốc repository, hoặc truyền đường dẫn gốc làm argument |
| Không tìm class smoke | Reload Maven, chạy verify, chọn đúng module có test classes; không chỉ dùng target/classes cho chương trình trong src/test/java |
| Seed báo 54001 / 54003 hoặc test B04 báo sai tên | Dùng database mới CourierManagement_B04_Test_<hậu_tố>, chưa có dữ liệu; xem điều kiện từng script trong SQL README |

## 9. Cấu trúc và kiến trúc

```text
Courier-Management-System/
├── pom.xml
├── config.example.properties
├── docs/                       # Đặc tả, thiết kế, kế hoạch và báo cáo
├── sql/                        # Schema, seed và test tách riêng B03/B04
├── src/main/java/com/courier/
│   ├── Main.java
│   ├── ui/                     # Swing hiện có
│   ├── config/                 # ConnectionFactory
│   ├── dao/                    # CustomerDAO
│   ├── model/                  # Customer và enums/
│   └── service/, strategy/, factory/, util/  # Package định hướng, chưa thêm nghiệp vụ
└── src/test/java/com/courier/    # Hai main smoke chạy riêng
```

Kiến trúc đã chốt cho việc triển khai tiếp theo:

```mermaid
flowchart LR
    UI[Java Swing UI] --> Service
    Service --> DAO
    DAO --> DB[(Microsoft SQL Server)]
    Service --> Model[Model / Strategy / Factory]
```

Service và phần lớn module trong sơ đồ còn là thiết kế; hiện có ví dụ CustomerDAO đọc dữ liệu. Không đặt SQL vào UI. Phần kế thừa Java không làm phát sinh bảng SQL mới.

## 10. Git Workflow và bảo mật

- `main`: bản ổn định phục vụ demo/bàn giao; `develop`: nhánh tích hợp.
- Tạo `feature/*`, `fix/*`, `docs/*` từ develop đã cập nhật; đưa PR vào **develop**. Khi tích hợp ổn định, tạo PR develop → main.
- Tác giả kiểm tra build/chạy thử và có thể tự merge nếu quy tắc repository cho phép; **không yêu cầu peer review bắt buộc**. Không push trực tiếp vào main/develop.
- Không commit config.properties, mật khẩu DB/token, DLL xác thực, backup/file dữ liệu SQL Server, output target hoặc cấu hình IDE cá nhân. DLL nên nằm ngoài repository; hiện .gitignore không có quy tắc *.dll nên phải tự kiểm tra git status.
- Xem [Git Workflow](docs/planning/GIT_WORKFLOW.md) và [quyết định mới tại D01 mục F](docs/design/decisions.md#f-git-workflow-chính-thức-của-nhóm-cập-nhật-sau-bản-implementation-plan-v10). Một số tài liệu lịch sử như [CONTRIBUTING.md](CONTRIBUTING.md) và phần quy trình cũ trong kế hoạch còn nhắc v1.2/PR vào main/review bắt buộc; quy ước đã chốt tại D01 mục F và nội dung trên được ưu tiên.

## 11. Tài liệu nội bộ

| Nội dung | Tài liệu |
|---|---|
| Đặc tả chính thức | [Project Description v1.3](docs/specifications/Courier_Management_System_Project_Description_v1.3_SQLServer.md) |
| D01 | [Quyết định và phạm vi](docs/design/decisions.md) |
| D02 | [ERD Peter Chen đang lưu](docs/erd/Courier_System.drawio) |
| D03 | [Mô hình quan hệ](docs/erd/relational-model.md) |
| D04 | [Từ điển dữ liệu](docs/design/data-dictionary.md) |
| D05 | [UML Class Diagram đang lưu](docs/erd/class-diagram%20%281%29.drawio) |
| D06 | [Hợp đồng UI/Service/DAO](docs/design/api-contracts.md) |
| Quy tắc nghiệp vụ | [Business rules](docs/design/business-rules.md) |
| Kế hoạch | [Implementation Plan v1.0](docs/planning/Planning_v1.md) |
| Phân công class/package | [CLASS_OWNERSHIP](docs/planning/CLASS_OWNERSHIP.md) |
| B03 | [Constraint/index và kết quả 153 ca](docs/planning/B03_CONSTRAINTS_NOTES.md) |
| B04 | [Dữ liệu mẫu và kết quả 13 kiểm tra](docs/planning/B04_SAMPLE_DATA_NOTES.md) |
| B05 | [JDBC, cấu hình và bằng chứng đọc DB](docs/planning/B05_JDBC_NOTES.md) |
| B06 | [Package/enum và kiểm thử](docs/planning/B06_PACKAGE_ENUM_NOTES.md) |
| SQL | [Thứ tự chạy và tách database kiểm thử](sql/README.md) |
| Tài liệu lịch sử | [Decision Log](docs/planning/DECISION_LOG.md), [Design Checklist](docs/planning/DESIGN_CHECKLIST.md) |

Một số báo cáo giữ nhãn tiến độ tại thời điểm soạn. Bối cảnh hiện hành do chủ dự án xác nhận: D01–D06 và B01–B06 đã được triển khai theo các kết quả nêu ở mục 1, B06 đã merge vào develop; Giai đoạn 3 chưa bắt đầu.

## 12. Kiểm chứng hướng dẫn và bàn giao máy thứ hai

Ngày **13/11/2026**, hướng dẫn được đối chiếu với source/config/script local: class/package, argument, env, native DLL, guard tên database, thứ tự schema → seed → test B04 và liên kết tới file nội bộ. Kết quả kiểm chứng trong lượt cập nhật tài liệu:

| Nội dung | Kết quả trên máy chủ dự án |
|---|---|
| Java/Maven | JDK 21.0.12 x64, Maven bundled 3.9.9; Verify đạt BUILD SUCCESS |
| CustomerJdbcSmoke chạy riêng | PASS: đọc 5 khách hàng thật, 2 email NULL, 1 inactive, tiếng Việt/timestamp đúng; Windows Authentication, database B04 có sẵn, cổng local 1434 |
| CommonEnumsSmoke chạy riêng | PASS: 9 enum, 33 mã, 12 miền mã SQL, không định nghĩa trùng |
| Liên kết tài liệu | Kiểm tra 48 liên kết tương đối tới file trong hai README, tất cả tồn tại |
| Phạm vi thay đổi | Chỉ hai README; không chạy lại DDL/seed hoặc thay dữ liệu DB; git diff --check đạt |

Các kết quả SQL B03/B04 lịch sử nằm trong báo cáo tương ứng; chưa chạy lại luồng tạo database/seed trên máy mới trong lượt chỉ sửa tài liệu này. Hướng dẫn Main/Swing được đối chiếu với source và kết quả B01 đã xác nhận, chưa mở lại GUI trong lượt này. Các thao tác giao diện IntelliJ được mô tả để thành viên thực hiện; build và hai smoke lần này được chạy từ terminal với cùng class/JDK, không thao tác lại giao diện IDE.

Trên máy thành viên khác, cần ghi lại đủ các kết quả sau trước khi chốt điều kiện Giai đoạn 2:

- [ ] Clone develop, dùng JDK 21 và Maven Verify đạt BUILD SUCCESS.
- [ ] Tạo database mới theo mục 4, schema có 9 bảng/71 cột, seed/test B04 đạt 13/13 và tiếng Việt chính xác.
- [ ] Cấu hình server/port/database và DLL của chính máy đó; CustomerJdbcSmoke đọc đủ 5 khách hàng, 2 email NULL, 1 inactive, báo B05 PASS.
- [ ] CommonEnumsSmoke đạt 9 enum/33 mã/12 miền SQL.
- [ ] Main mở được Swing nền; phân biệt UI demo với chức năng dữ liệu thật.

**Chưa có bằng chứng chạy toàn bộ quy trình trên máy thành viên khác.** Không suy ra việc nghiệm thu chung từ README hoặc chỉ từ Maven Verify.
