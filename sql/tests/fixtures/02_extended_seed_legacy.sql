/*
 * LEGACY TEST FIXTURE (25 customers / 40 shipments), not the official demo seed.
 * Run only on a NEW, EMPTY CourierManagement_Seed_Test_<suffix> database
 * after 01_schema.sql when reproducing tests that require this exact baseline.
 * Seed 9 bang: 1 Admin, 3 dich vu, 25 khach, 12 xe, 10 shipper,
 * 40 van don, 22 phan cong, 79 tracking log, 10 giao dich.
 * Chi co 3 service_code duoc schema B03 cho phep; khong doi schema.
 * Khong idempotent: lan chay thu hai se bi tu choi, khong ghi de/chen them.
 * Khong tu CREATE DATABASE/USE/DROP. Chon DB moi rieng trong SSMS.
 * Khong chay tren CourierManagementDB hoac database kiem thu B03 da co.
 * File UTF-8; chuoi tieng Viet dung N'...'. sqlcmd: them -f 65001.
 * Mot batch, khong GO; mot transaction cho toan bo du lieu mau.
 * Tai khoan demo: admin_demo. Chi luu BCrypt hash, khong ghi mat khau ro.
 * Hash tao bang at.favre.lib:bcrypt:0.10.2, prefix 2b, cost 12, salt ngau nhien.
 * Thong tin dang nhap duoc giao rieng cho chu du an, khong luu trong repository.
 * Ho so/so dien thoai/bien so la du lieu gia lap; email dung example.com.
 */
SET NOCOUNT ON;
SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET NUMERIC_ROUNDABORT OFF;

IF @@TRANCOUNT <> 0
BEGIN
    RAISERROR(N'B04: Hay dung cua so query moi, khong co transaction dang mo.', 16, 1);
    RETURN;
END;
SET XACT_ABORT ON;

IF DB_NAME() NOT LIKE N'CourierManagement[_]Seed[_]Test[_]%'
    THROW 54001, N'Legacy fixture: chi chay tren CourierManagement_Seed_Test_<suffix> moi.', 1;

IF EXISTS
(
    SELECT 1 FROM (VALUES
        (N'admins'), (N'service_types'), (N'customers'), (N'vehicles'), (N'shippers'),
        (N'shipments'), (N'assignments'), (N'tracking_logs'), (N'payments')
    ) AS expected(table_name)
    WHERE OBJECT_ID(N'dbo.' + expected.table_name, N'U') IS NULL
)
    THROW 54002, N'B04: Thieu bang. Hay chay 01_schema.sql B02+B03 tren database moi truoc.', 1;

IF (SELECT COUNT(*) FROM sys.key_constraints WHERE type = 'PK') <> 9
    OR (SELECT COUNT(*) FROM sys.key_constraints WHERE type = 'UQ') <> 7
    OR (SELECT COUNT(*) FROM sys.foreign_keys) <> 11
    OR (SELECT COUNT(*) FROM sys.check_constraints) <> 28
    OR EXISTS (SELECT 1 FROM sys.foreign_keys WHERE is_disabled = 1 OR is_not_trusted = 1)
    OR EXISTS (SELECT 1 FROM sys.check_constraints WHERE is_disabled = 1 OR is_not_trusted = 1)
    OR NOT EXISTS (SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(N'dbo.shippers')
        AND name = N'UX_shippers_current_vehicle' AND is_unique = 1 AND has_filter = 1 AND is_disabled = 0)
    THROW 54002, N'B04: Schema chua du rang buoc B03 dang bat/trusted. Dung lai de kiem tra.', 1;

BEGIN TRY
    BEGIN TRANSACTION;

    -- Khoa bang trong luc seed, kiem tra rong truoc bat ky INSERT nao.
    -- Khong xoa/upsert du lieu co san; ca bon bang nghiep vu cung phai trong.
    IF EXISTS (SELECT 1 FROM dbo.admins WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.service_types WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.customers WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.vehicles WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.shippers WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.shipments WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.assignments WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.tracking_logs WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.payments WITH (TABLOCKX, HOLDLOCK))
        THROW 54003, N'B04: Database da co du lieu. Khong chay seed lan hai/ghi de; hay dung database moi.', 1;

    INSERT INTO dbo.admins (username, password_hash, is_active)
    VALUES ('admin_demo', '$2b$12$VNMjqiixR/hIFBhXF9d5aet6XaLWQ9kXI51j7eJ7qH84P2OAIoIjO', 1);

    -- D04 muc 5: giu dung ca 5 tham so gia/nguong, khong tinh phi trong SQL.
    INSERT INTO dbo.service_types
        (service_code, name, base_fee, extra_kg_fee, surcharge_amount,
         surcharge_threshold_kg, max_weight_kg, is_active)
    VALUES
        ('STANDARD', N'Tiêu chuẩn',      25000,  5000,     0, NULL, 30, 1),
        ('EXPRESS',  N'Chuyển phát nhanh', 35000, 10000, 10000, 3,    20, 1),
        ('SAME_DAY', N'Giao trong ngày', 50000, 15000, 20000, NULL,  5, 1);

    -- created_at lay DEFAULT SYSDATETIME(); khong hard-code ID/thoi diem.
    INSERT INTO dbo.customers (name, phone, email, address, is_active)
    VALUES
        (N'Nguyễn Văn An', '0901000001', 'an.nguyen@example.com',
            N'12 Nguyễn Đình Chiểu, TP. Hồ Chí Minh', 1),
        (N'Trần Thị Bích', '0901000002', NULL,
            N'85 Lê Văn Sỹ, TP. Hồ Chí Minh', 1),
        (N'Lê Minh Đức', '0901000003', 'duc.le@example.com',
            N'27 Võ Văn Ngân, TP. Hồ Chí Minh', 1),
        (N'Phạm Ngọc Hà', '0901000004', 'ha.pham@example.com',
            N'46 Nguyễn Văn Cừ, TP. Hồ Chí Minh', 1),
        (N'Đặng Thu Thảo', '0901000005', NULL,
            N'109 Quang Trung, TP. Hồ Chí Minh', 0);

    -- Ho so gia lap bo sung, giu nguyen nam khach hang B04 dau tien.
    INSERT INTO dbo.customers (name, phone, email, address, is_active)
    VALUES
        (N'Bùi Minh Khang', '0901000006', 'khang.bui@example.com', N'18 Lê Lợi, TP. Hồ Chí Minh', 1),
        (N'Vũ Thị Lan', '0901000007', NULL, N'23 Trần Hưng Đạo, Hà Nội', 1),
        (N'Hoàng Gia Bảo', '0901000008', 'bao.hoang@example.com', N'42 Nguyễn Huệ, Đà Nẵng', 1),
        (N'Đỗ Ngọc Mai', '0901000009', 'mai.do@example.com', N'15 Phan Chu Trinh, Huế', 1),
        (N'Phan Quốc Việt', '0901000010', NULL, N'66 Điện Biên Phủ, TP. Hồ Chí Minh', 1),
        (N'Lý Thu Hương', '0901000011', 'huong.ly@example.com', N'31 Hai Bà Trưng, Hà Nội', 1),
        (N'Ngô Thành Đạt', '0901000012', NULL, N'78 Võ Văn Kiệt, Cần Thơ', 1),
        (N'Nguyễn Ngọc Yến', '0901000013', 'yen.nguyen@example.com', N'9 Quang Trung, Đà Nẵng', 0),
        (N'Trần Minh Quân', '0901000014', NULL, N'54 Lý Thường Kiệt, Hải Phòng', 1),
        (N'Lê Thị Ánh', '0901000015', 'anh.le@example.com', N'12 Nguyễn Trãi, Hà Nội', 1),
        (N'Phạm Hữu Phúc', '0901000016', NULL, N'37 Pasteur, TP. Hồ Chí Minh', 1),
        (N'Đặng Thị Trúc', '0901000017', 'truc.dang@example.com', N'20 Hùng Vương, Nha Trang', 1),
        (N'Bùi Quốc Anh', '0901000018', NULL, N'81 Lạc Long Quân, Hà Nội', 1),
        (N'Võ Thanh Thủy', '0901000019', 'thuy.vo@example.com', N'6 Trần Phú, Đà Lạt', 0),
        (N'Hồ Minh Tâm', '0901000020', NULL, N'45 Nguyễn Văn Linh, Đà Nẵng', 1),
        (N'Đinh Thị Như', '0901000021', 'nhu.dinh@example.com', N'28 Cách Mạng Tháng Tám, Cần Thơ', 1),
        (N'Quách Văn Sơn', '0901000022', NULL, N'16 Lê Duẩn, Huế', 1),
        (N'Mai Thị Hạnh', '0901000023', 'hanh.mai@example.com', N'70 Lê Hồng Phong, Hải Phòng', 1),
        (N'Tạ Đức Long', '0901000024', NULL, N'39 Nguyễn Thị Minh Khai, TP. Hồ Chí Minh', 1),
        (N'Cao Thu Giang', '0901000025', 'giang.cao@example.com', N'5 Bạch Đằng, Đà Nẵng', 0);

    -- Giu ba xe B04 ban dau; xe bo sung co du trang thai de demo C05.
    INSERT INTO dbo.vehicles (plate_number, vehicle_type, capacity_kg, status)
    VALUES
        ('59A1-123.45', 'MOTORBIKE',   50.00, 'ACTIVE'),
        ('51D-234.56',  'VAN',       500.00, 'ACTIVE'),
        ('51C-345.67',  'TRUCK',    1500.00, 'ACTIVE');

    INSERT INTO dbo.vehicles (plate_number, vehicle_type, capacity_kg, status)
    VALUES
        ('59A1-900.04', 'MOTORBIKE', 50.00, 'ACTIVE'),
        ('51D-900.05', 'VAN', 500.00, 'ACTIVE'),
        ('51C-900.06', 'TRUCK', 1500.00, 'ACTIVE'),
        ('59A1-900.07', 'MOTORBIKE', 50.00, 'ACTIVE'),
        ('51D-900.08', 'VAN', 500.00, 'ACTIVE'),
        ('59A1-900.09', 'MOTORBIKE', 50.00, 'MAINTENANCE'),
        ('51D-900.10', 'VAN', 500.00, 'INACTIVE'),
        ('51C-900.11', 'TRUCK', 1500.00, 'ACTIVE'),
        ('59A1-900.12', 'MOTORBIKE', 50.00, 'ACTIVE');

    -- Tra ID bang plate_number UNIQUE; van dung neu IDENTITY khong bat dau tu 1.
    DECLARE @motorbike_id INT = (SELECT vehicle_id FROM dbo.vehicles WHERE plate_number = '59A1-123.45');
    DECLARE @van_id INT = (SELECT vehicle_id FROM dbo.vehicles WHERE plate_number = '51D-234.56');
    DECLARE @truck_id INT = (SELECT vehicle_id FROM dbo.vehicles WHERE plate_number = '51C-345.67');
    IF @motorbike_id IS NULL OR @van_id IS NULL OR @truck_id IS NULL
        THROW 54004, N'B04: Khong tim thay xe mau theo bien so. Rollback toan bo seed.', 1;

    INSERT INTO dbo.shippers (name, phone, service_area, work_status, max_active_shipments, vehicle_id)
    VALUES
        (N'Lê Văn Cường', '0912000001', N'Khu vực trung tâm', 'ACTIVE',  5, @motorbike_id),
        (N'Nguyễn Hoàng Nam', '0912000002', N'Khu vực phía đông', 'ACTIVE', 10, @van_id),
        (N'Trần Quốc Huy', '0912000003', N'Khu vực phía tây', 'ACTIVE', 15, @truck_id),
        (N'Võ Thị Mai', '0912000004', NULL, 'ON_LEAVE', 5, NULL);

    INSERT INTO dbo.shippers (name, phone, service_area, work_status, max_active_shipments, vehicle_id)
    VALUES
        (N'Bùi Tuấn Kiệt', '0912000005', N'Khu vực phía nam', 'ACTIVE', 5,
            (SELECT vehicle_id FROM dbo.vehicles WHERE plate_number = '59A1-900.04')),
        (N'Hoàng Thị Ly', '0912000006', N'Khu vực phía bắc', 'ACTIVE', 5,
            (SELECT vehicle_id FROM dbo.vehicles WHERE plate_number = '51D-900.05')),
        (N'Đỗ Thanh Bình', '0912000007', N'Khu vực phía đông', 'ACTIVE', 5,
            (SELECT vehicle_id FROM dbo.vehicles WHERE plate_number = '51C-900.06')),
        (N'Vũ Ngọc Hà', '0912000008', N'Khu vực trung tâm', 'ACTIVE', 5,
            (SELECT vehicle_id FROM dbo.vehicles WHERE plate_number = '59A1-900.07')),
        (N'Phan Đức Minh', '0912000009', N'Khu vực phía tây', 'ACTIVE', 5,
            (SELECT vehicle_id FROM dbo.vehicles WHERE plate_number = '51D-900.08')),
        (N'Trần Thị Vy', '0912000010', N'Khu vực phía nam', 'ON_LEAVE', 5, NULL);

    -- Ma so n dung de ket noi du lieu mau, khong phu thuoc IDENTITY bat dau tu 1.
    DECLARE @numbers TABLE (n INT PRIMARY KEY);
    INSERT INTO @numbers (n) VALUES
        (1),(2),(3),(4),(5),(6),(7),(8),(9),(10),
        (11),(12),(13),(14),(15),(16),(17),(18),(19),(20),
        (21),(22),(23),(24),(25),(26),(27),(28),(29),(30),
        (31),(32),(33),(34),(35),(36),(37),(38),(39),(40);

    ;WITH senders AS
    (
        SELECT customer_id, ROW_NUMBER() OVER (ORDER BY customer_id) AS rn,
               COUNT(*) OVER () AS sender_count
        FROM dbo.customers WHERE is_active = 1
    )
    INSERT INTO dbo.shipments
        (sender_customer_id, recipient_name, recipient_phone, pickup_address,
         delivery_address, goods_description, weight_kg, service_type_id,
         shipping_fee, cod_amount, status, notes, created_at)
    SELECT sender.customer_id,
           CASE n.n % 5
               WHEN 0 THEN N'Người nhận An' WHEN 1 THEN N'Người nhận Bình'
               WHEN 2 THEN N'Người nhận Chi' WHEN 3 THEN N'Người nhận Dũng'
               ELSE N'Người nhận Hạnh' END,
           '093000' + RIGHT('0000' + CONVERT(VARCHAR(4), n.n), 4),
           N'Kho gửi mẫu, TP. Hồ Chí Minh',
           CASE n.n % 4
               WHEN 0 THEN N'15 Lê Lợi, Hà Nội' WHEN 1 THEN N'8 Trần Phú, Đà Nẵng'
               WHEN 2 THEN N'27 Nguyễn Trãi, Cần Thơ' ELSE N'33 Hùng Vương, Huế' END,
           CASE n.n % 3 WHEN 0 THEN N'Tài liệu' WHEN 1 THEN N'Quần áo'
               ELSE N'Đồ dùng gia đình' END,
           CONVERT(DECIMAL(8,2), n.n % 5 + 1), st.service_type_id,
           st.base_fee + (n.n % 5) * st.extra_kg_fee
               + CASE WHEN st.service_code = 'SAME_DAY' THEN st.surcharge_amount
                      WHEN st.service_code = 'EXPRESS'
                           AND n.n % 5 + 1 > st.surcharge_threshold_kg THEN st.surcharge_amount
                      ELSE 0 END,
           CASE WHEN n.n BETWEEN 18 AND 21 THEN 100000 + n.n * 1000
                WHEN n.n % 3 = 0 THEN 0 ELSE 50000 + n.n * 1000 END,
           CASE WHEN n.n BETWEEN 1 AND 15 THEN 'DA_PHAN_CONG'
                WHEN n.n BETWEEN 16 AND 17 THEN 'DANG_GIAO'
                WHEN n.n BETWEEN 18 AND 21 THEN 'DA_GIAO'
                WHEN n.n = 22 THEN 'DA_HUY' ELSE 'CHO_PHAN_CONG' END,
           N'Dữ liệu demo giả lập', DATEADD(DAY, -(n.n % 6 + 4), SYSDATETIME())
    FROM @numbers AS n
    JOIN senders AS sender ON sender.rn = (n.n - 1) % sender.sender_count + 1
    JOIN dbo.service_types AS st
        ON st.service_code = CASE WHEN n.n IN (2, 5) THEN 'STANDARD'
            ELSE CASE n.n % 3 WHEN 0 THEN 'STANDARD'
                WHEN 1 THEN 'EXPRESS' ELSE 'SAME_DAY' END END;

    DECLARE @orders TABLE (n INT PRIMARY KEY, shipment_id INT NOT NULL UNIQUE);
    INSERT INTO @orders (n, shipment_id)
    SELECT n.n, s.shipment_id
    FROM @numbers AS n
    JOIN dbo.shipments AS s
        ON s.recipient_phone = '093000' + RIGHT('0000' + CONVERT(VARCHAR(4), n.n), 4);
    IF (SELECT COUNT(*) FROM @orders) <> 40
        THROW 54005, N'B04: Khong anh xa du 40 van don mau. Rollback.', 1;

    -- 17 ACTIVE, 4 COMPLETED/DELIVERED, 1 CLOSED/CANCELED.
    -- SP1 chi co lich su; SP4 khong co xe va khong co don ACTIVE.
    INSERT INTO dbo.assignments
        (shipment_id, shipper_id, vehicle_id, assigned_at, ended_at, status, end_reason)
    SELECT o.shipment_id, sp.shipper_id, sp.vehicle_id,
           DATEADD(HOUR, 2, s.created_at),
           CASE WHEN o.n <= 17 THEN NULL ELSE DATEADD(DAY, 1, s.created_at) END,
           CASE WHEN o.n <= 17 THEN 'ACTIVE'
                WHEN o.n <= 21 THEN 'COMPLETED' ELSE 'CLOSED' END,
           CASE WHEN o.n <= 17 THEN NULL
                WHEN o.n <= 21 THEN 'DELIVERED' ELSE 'CANCELED' END
    FROM @orders AS o
    JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
    JOIN dbo.shippers AS sp
        ON sp.phone = CASE WHEN o.n >= 18 THEN '0912000001'
            ELSE CASE (o.n - 1) % 7
                WHEN 0 THEN '0912000002' WHEN 1 THEN '0912000003'
                WHEN 2 THEN '0912000005' WHEN 3 THEN '0912000006'
                WHEN 4 THEN '0912000007' WHEN 5 THEN '0912000008'
                ELSE '0912000009' END END
    WHERE o.n <= 22;
    IF @@ROWCOUNT <> 22
        THROW 54006, N'B04: Khong tao du 22 assignment. Rollback.', 1;

    -- Moi don co su kien tao; cac moc sau di theo thoi gian tang dan.
    INSERT INTO dbo.tracking_logs (shipment_id, old_status, new_status, note, changed_at, admin_id)
    SELECT o.shipment_id, NULL, 'CHO_PHAN_CONG', N'Tạo vận đơn mẫu', s.created_at, a.admin_id
    FROM @orders AS o JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
    CROSS JOIN dbo.admins AS a WHERE a.username = 'admin_demo';

    INSERT INTO dbo.tracking_logs (shipment_id, old_status, new_status, note, changed_at, admin_id)
    SELECT o.shipment_id, 'CHO_PHAN_CONG', 'DA_PHAN_CONG', N'Đã phân công mẫu',
           DATEADD(HOUR, 2, s.created_at), a.admin_id
    FROM @orders AS o JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
    CROSS JOIN dbo.admins AS a WHERE o.n <= 22 AND a.username = 'admin_demo';

    INSERT INTO dbo.tracking_logs (shipment_id, old_status, new_status, note, changed_at, admin_id)
    SELECT o.shipment_id, 'DA_PHAN_CONG', 'DA_LAY_HANG', N'Đã lấy hàng mẫu',
           DATEADD(HOUR, 4, s.created_at), a.admin_id
    FROM @orders AS o JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
    CROSS JOIN dbo.admins AS a WHERE o.n BETWEEN 16 AND 21 AND a.username = 'admin_demo';

    INSERT INTO dbo.tracking_logs (shipment_id, old_status, new_status, note, changed_at, admin_id)
    SELECT o.shipment_id, 'DA_LAY_HANG', 'DANG_GIAO', N'Đang giao mẫu',
           DATEADD(HOUR, 6, s.created_at), a.admin_id
    FROM @orders AS o JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
    CROSS JOIN dbo.admins AS a WHERE o.n BETWEEN 16 AND 21 AND a.username = 'admin_demo';

    INSERT INTO dbo.tracking_logs (shipment_id, old_status, new_status, note, changed_at, admin_id)
    SELECT o.shipment_id, 'DANG_GIAO', 'DA_GIAO', N'Đã giao mẫu',
           DATEADD(DAY, 1, s.created_at), a.admin_id
    FROM @orders AS o JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
    CROSS JOIN dbo.admins AS a WHERE o.n BETWEEN 18 AND 21 AND a.username = 'admin_demo';

    INSERT INTO dbo.tracking_logs (shipment_id, old_status, new_status, note, changed_at, admin_id)
    SELECT o.shipment_id, 'DA_PHAN_CONG', 'DA_HUY', N'Đã hủy mẫu',
           DATEADD(DAY, 1, s.created_at), a.admin_id
    FROM @orders AS o JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
    CROSS JOIN dbo.admins AS a WHERE o.n = 22 AND a.username = 'admin_demo';

    -- 4 phi da thu, 4 COD da thu, 2 COD da nop; recorded_at lay DEFAULT cua SQL Server.
    INSERT INTO dbo.payments
        (shipment_id, assignment_id, transaction_type, amount, payment_method, reference_code, admin_id)
    SELECT o.shipment_id, NULL, 'SHIPPING_FEE', s.shipping_fee,
           CASE WHEN o.n % 2 = 0 THEN 'CASH' ELSE 'BANK_TRANSFER' END,
           CASE WHEN o.n % 2 = 0 THEN NULL ELSE N'SEED-FEE-' + CONVERT(NVARCHAR(4), o.n) END,
           ad.admin_id
    FROM @orders AS o JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
    CROSS JOIN dbo.admins AS ad WHERE o.n BETWEEN 18 AND 21 AND ad.username = 'admin_demo';

    INSERT INTO dbo.payments
        (shipment_id, assignment_id, transaction_type, amount, payment_method, reference_code, admin_id)
    SELECT o.shipment_id, a.assignment_id, 'COD_COLLECTED', s.cod_amount,
           CASE WHEN o.n % 2 = 0 THEN 'CASH' ELSE 'E_WALLET' END,
           CASE WHEN o.n % 2 = 0 THEN NULL ELSE N'SEED-COD-' + CONVERT(NVARCHAR(4), o.n) END,
           ad.admin_id
    FROM @orders AS o JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
    JOIN dbo.assignments AS a ON a.shipment_id = s.shipment_id
        AND a.status = 'COMPLETED' AND a.end_reason = 'DELIVERED'
    CROSS JOIN dbo.admins AS ad WHERE o.n BETWEEN 18 AND 21 AND ad.username = 'admin_demo';

    INSERT INTO dbo.payments
        (shipment_id, assignment_id, transaction_type, amount, payment_method, reference_code, admin_id)
    SELECT o.shipment_id, a.assignment_id, 'COD_REMITTED', s.cod_amount,
           'BANK_TRANSFER', N'SEED-REMIT-01', ad.admin_id
    FROM @orders AS o JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
    JOIN dbo.assignments AS a ON a.shipment_id = s.shipment_id
        AND a.status = 'COMPLETED' AND a.end_reason = 'DELIVERED'
    CROSS JOIN dbo.admins AS ad WHERE o.n BETWEEN 18 AND 19 AND ad.username = 'admin_demo';

    -- Kiem tra them nghiep vu lien bang ma CHECK/FK khong bao phu.
    IF EXISTS
    (
        SELECT 1 FROM dbo.assignments AS a
        JOIN dbo.shipments AS s ON s.shipment_id = a.shipment_id
        JOIN dbo.service_types AS st ON st.service_type_id = s.service_type_id
        JOIN dbo.shippers AS sp ON sp.shipper_id = a.shipper_id
        JOIN dbo.vehicles AS v ON v.vehicle_id = a.vehicle_id
        WHERE a.status = 'ACTIVE'
          AND (sp.vehicle_id <> a.vehicle_id OR sp.work_status <> 'ACTIVE'
               OR v.status <> 'ACTIVE'
               OR (v.vehicle_type = 'MOTORBIKE' AND s.weight_kg > 20)
               OR (v.vehicle_type = 'TRUCK' AND st.service_code = 'SAME_DAY'))
    )
        THROW 54008, N'B04: Assignment ACTIVE khong hop xe/shipper/dich vu. Rollback.', 1;

    IF EXISTS
    (
        SELECT 1 FROM dbo.assignments AS a
        JOIN dbo.shippers AS sp ON sp.shipper_id = a.shipper_id
        WHERE a.status = 'ACTIVE'
        GROUP BY a.shipper_id, sp.max_active_shipments
        HAVING COUNT(*) > sp.max_active_shipments
    ) OR EXISTS
    (
        SELECT 1 FROM dbo.assignments AS a
        JOIN dbo.shipments AS s ON s.shipment_id = a.shipment_id
        JOIN dbo.vehicles AS v ON v.vehicle_id = a.vehicle_id
        WHERE a.status = 'ACTIVE'
        GROUP BY a.vehicle_id, v.capacity_kg
        HAVING SUM(s.weight_kg) > v.capacity_kg
    ) OR EXISTS
    (
        SELECT 1 FROM dbo.shipments AS s
        JOIN dbo.service_types AS st ON st.service_type_id = s.service_type_id
        WHERE s.weight_kg > st.max_weight_kg
    )
        THROW 54009, N'B04: Vuot gioi han don hoac tai trong. Rollback.', 1;

    IF (SELECT COUNT(*) FROM dbo.admins) <> 1
        OR (SELECT COUNT(*) FROM dbo.customers) <> 25
        OR (SELECT COUNT(*) FROM dbo.shippers) <> 10
        OR (SELECT COUNT(*) FROM dbo.vehicles) <> 12
        OR (SELECT COUNT(*) FROM dbo.service_types) <> 3
        OR (SELECT COUNT(*) FROM dbo.shipments) <> 40
        OR (SELECT COUNT(*) FROM dbo.assignments) <> 22
        OR (SELECT COUNT(*) FROM dbo.tracking_logs) <> 79
        OR (SELECT COUNT(*) FROM dbo.payments) <> 10
        THROW 54007, N'B04: So luong ban ghi seed khong dung. Rollback.', 1;

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0
        ROLLBACK TRANSACTION;
    THROW;
END CATCH;

PRINT N'B04 mo rong: Da seed 1 Admin, 3 dich vu, 25 khach, 12 xe, 10 shipper, 40 don, 22 phan cong, 79 tracking, 10 giao dich.';
