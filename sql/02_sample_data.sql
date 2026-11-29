/*
 * Official synthetic sample data for schema v1.3. Run once on a NEW, EMPTY
 * CourierManagement_Demo_<member> database after sql/01_schema.sql.
 * Use sqlcmd -v ApprovedDatabase="<exact database name>" -f 65001 -b,
 * or set the same variable in SSMS SQLCMD mode before including this file.
 * Unlike the application, this seed supplies historical DATETIME2(0) values.
 * No USE, CREATE DATABASE, DROP, DELETE from permanent tables, or constraint bypass.
 * Set @RequestedAnchor to a fixed past Vietnam-local time for a repeatable snapshot.
 */
SET NOCOUNT ON;
SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET NUMERIC_ROUNDABORT OFF;
SET XACT_ABORT ON;

IF @@TRANCOUNT <> 0
BEGIN
    RAISERROR(N'Demo seed: open a new query window without an active transaction.', 16, 1);
    RETURN;
END;
DECLARE @ApprovedDatabase SYSNAME = N'$(ApprovedDatabase)';
IF @ApprovedDatabase NOT LIKE N'CourierManagement[_]Demo[_]%'
    OR DB_NAME() <> @ApprovedDatabase
    THROW 57001, N'Demo seed: specify the exact new CourierManagement_Demo_ database with ApprovedDatabase. No data was written.', 1;
IF DATEPART(TZOFFSET, SYSDATETIMEOFFSET()) <> 420
    THROW 57002, N'Demo seed: SQL Server local time is not UTC+7.', 1;

-- NULL = server clock. A fixed value must be in the past on this server.
DECLARE @RequestedAnchor DATETIME2(0) = NULL;
DECLARE @Seed INT = 20261124;
DECLARE @Now DATETIME2(0) = CONVERT(DATETIME2(0), SYSDATETIME());
DECLARE @Anchor DATETIME2(0) = COALESCE(@RequestedAnchor, @Now);
IF @Anchor > @Now OR @Anchor < '2020-01-01'
    THROW 57003, N'Demo seed: anchor must be between 2020-01-01 and the server clock.', 1;

-- This must run before any DML. NCHAR supplies a numeric reference that cannot
-- become mojibake when an external SQL client decodes this UTF-8 file wrongly.
IF UNICODE(NCHAR(7877)) <> 7877
    OR UNICODE(SUBSTRING(N'Nguyễn', 5, 1)) <> 7877
    OR UNICODE(SUBSTRING(N'Địa chỉ', 1, 1)) <> 272
    THROW 57015, N'Demo seed: Unicode preflight failed. Use UTF-8 input (-f 65001).', 1;

IF (SELECT COUNT(*) FROM sys.tables WHERE schema_id = SCHEMA_ID(N'dbo')
        AND name IN (N'admins', N'customers', N'vehicles', N'service_types',
                     N'shippers', N'shipments', N'assignments', N'tracking_logs', N'payments')) <> 9
    OR (SELECT COUNT(*) FROM sys.tables WHERE schema_id = SCHEMA_ID(N'dbo')) <> 9
    OR (SELECT COUNT(*) FROM sys.columns WHERE object_id IN
        (SELECT object_id FROM sys.tables WHERE schema_id = SCHEMA_ID(N'dbo')
         AND name IN (N'admins', N'customers', N'vehicles', N'service_types',
                      N'shippers', N'shipments', N'assignments', N'tracking_logs', N'payments'))) <> 71
    OR (SELECT COUNT(*) FROM sys.key_constraints WHERE type = 'PK') <> 9
    OR (SELECT COUNT(*) FROM sys.key_constraints WHERE type = 'UQ') <> 7
    OR (SELECT COUNT(*) FROM sys.foreign_keys) <> 11
    OR (SELECT COUNT(*) FROM sys.check_constraints) <> 28
    OR EXISTS (SELECT 1 FROM sys.foreign_keys WHERE is_disabled = 1 OR is_not_trusted = 1)
    OR EXISTS (SELECT 1 FROM sys.check_constraints WHERE is_disabled = 1 OR is_not_trusted = 1)
    THROW 57004, N'Demo seed: schema v1.3 is missing or constraints are not trusted.', 1;

BEGIN TRY
    BEGIN TRANSACTION;
    -- Locks also prevent a second seed process from passing the empty check.
    IF EXISTS (SELECT 1 FROM dbo.admins WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.customers WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.vehicles WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.service_types WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.shippers WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.shipments WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.assignments WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.tracking_logs WITH (TABLOCKX, HOLDLOCK))
        OR EXISTS (SELECT 1 FROM dbo.payments WITH (TABLOCKX, HOLDLOCK))
        THROW 57005, N'Demo seed: one or more tables already contain data. Nothing was replaced.', 1;

    -- Reuse the approved B04 bcrypt $2b$ cost-12 hash; never store a plaintext password.
    INSERT INTO dbo.admins (username, password_hash, is_active)
    VALUES ('admin_demo', '$2b$12$VNMjqiixR/hIFBhXF9d5aet6XaLWQ9kXI51j7eJ7qH84P2OAIoIjO', 1);
    DECLARE @AdminId INT = CONVERT(INT, SCOPE_IDENTITY());

    DECLARE @Services TABLE (service_code VARCHAR(20) PRIMARY KEY, service_type_id INT NOT NULL);
    INSERT INTO dbo.service_types
        (service_code, name, base_fee, extra_kg_fee, surcharge_amount,
         surcharge_threshold_kg, max_weight_kg, is_active)
    OUTPUT inserted.service_code, inserted.service_type_id INTO @Services
    VALUES ('STANDARD', N'Tiêu chuẩn', 25000, 5000, 0, NULL, 30, 1),
           ('EXPRESS', N'Chuyển phát nhanh', 35000, 10000, 10000, 3, 20, 1),
           ('SAME_DAY', N'Giao trong ngày', 50000, 15000, 20000, NULL, 5, 1);

    -- Curated, wholly synthetic profiles. The Gmail-style addresses below were invented solely for this demo;
    -- the mobile-looking numbers are fictional and must never be used for contact.
    DECLARE @CustomerProfiles TABLE
        (slot INT PRIMARY KEY, name NVARCHAR(100), phone VARCHAR(20),
         email VARCHAR(150) NULL, address NVARCHAR(255));
    INSERT INTO @CustomerProfiles VALUES
        (1,N'Nguyễn Khánh Vy','0918247365','khanhvy.nguyen@gmail.com',N'18 Nguyễn Thị Minh Khai, Quận 1, TP. Hồ Chí Minh'),
        (2,N'Trần Đức Hoàng','0385719426','duchoang.tran@gmail.com',N'62 Lê Văn Sỹ, Quận 3, TP. Hồ Chí Minh'),
        (3,N'Lê Bảo Ngọc','0973625184','baongoc.le@gmail.com',N'41 Võ Văn Tần, Quận 3, TP. Hồ Chí Minh'),
        (4,N'Phạm Quang Huy','0864159732','quanghuy.pham@gmail.com',N'127 Phan Xích Long, Phú Nhuận, TP. Hồ Chí Minh'),
        (5,N'Đỗ Thảo My','0359271648',NULL,N'9 Hoa Lan, Phú Nhuận, TP. Hồ Chí Minh'),
        (6,N'Võ Minh Khoa','0937462815','minhkhoa.vo@gmail.com',N'55 Bạch Đằng, Bình Thạnh, TP. Hồ Chí Minh'),
        (7,N'Bùi Thanh Hà','0782694153','thanhha.bui@gmail.com',N'203 Điện Biên Phủ, Bình Thạnh, TP. Hồ Chí Minh'),
        (8,N'Hoàng Nhật Nam','0965381427','nhatnam.hoang@gmail.com',N'36 Nguyễn Gia Trí, Bình Thạnh, TP. Hồ Chí Minh'),
        (9,N'Đặng Thu Hương','0839174526','thuhuong.dang@gmail.com',N'74 Cộng Hòa, Tân Bình, TP. Hồ Chí Minh'),
        (10,N'Phan Gia Bảo','0346829715',NULL,N'119 Trường Chinh, Tân Bình, TP. Hồ Chí Minh'),
        (11,N'Vũ Hải Yến','0905762348','haiyen.vu@gmail.com',N'28 Tân Kỳ Tân Quý, Tân Phú, TP. Hồ Chí Minh'),
        (12,N'Ngô Thành Đạt','0371948562','thanhdat.ngo@gmail.com',N'86 Lũy Bán Bích, Tân Phú, TP. Hồ Chí Minh'),
        (13,N'Đinh Ngọc Trâm','0984715362','ngoctram.dinh@gmail.com',N'14 Nguyễn Văn Linh, Quận 7, TP. Hồ Chí Minh'),
        (14,N'Cao Tuấn Anh','0856329741','tuananh.cao@gmail.com',N'67 Huỳnh Tấn Phát, Quận 7, TP. Hồ Chí Minh'),
        (15,N'Mai Phương Linh','0327481965',NULL,N'92 Nguyễn Hữu Thọ, Quận 7, TP. Hồ Chí Minh'),
        (16,N'Tạ Minh Châu','0946158273','minhchau.ta@gmail.com',N'23 Nguyễn Thị Thập, Quận 7, TP. Hồ Chí Minh'),
        (17,N'Lý Quốc Việt','0763592841','quocviet.ly@gmail.com',N'45 Võ Chí Công, Thủ Đức, TP. Hồ Chí Minh'),
        (18,N'Chu Ánh Dương','0897241635','anhduong.chu@gmail.com',N'163 Đỗ Xuân Hợp, Thủ Đức, TP. Hồ Chí Minh'),
        (19,N'Huỳnh Gia Hân','0365819274','giahan.huynh@gmail.com',N'31 Lê Văn Việt, Thủ Đức, TP. Hồ Chí Minh'),
        (20,N'Trịnh Công Minh','0924376185',NULL,N'78 Kha Vạn Cân, Thủ Đức, TP. Hồ Chí Minh'),
        (21,N'Nguyễn Hoài An','0816597432','hoaian.nguyen@gmail.com',N'12 Phạm Văn Đồng, Thủ Đức, TP. Hồ Chí Minh'),
        (22,N'Trần Mạnh Hùng','0392467158','manhhung.tran@gmail.com',N'48 Đồng Khởi, Biên Hòa, Đồng Nai'),
        (23,N'Lê Kim Oanh','0971856342','kimoanh.le@gmail.com',N'105 Phạm Văn Thuận, Biên Hòa, Đồng Nai'),
        (24,N'Phạm Tấn Phát','0846279513','tanphat.pham@gmail.com',N'37 Võ Thị Sáu, Biên Hòa, Đồng Nai'),
        (25,N'Đỗ Quỳnh Như','0338591627',NULL,N'56 Nguyễn Ái Quốc, Biên Hòa, Đồng Nai'),
        (26,N'Võ Hồng Sơn','0957318462','hongson.vo@gmail.com',N'19 Bùi Văn Hòa, Biên Hòa, Đồng Nai'),
        (27,N'Bùi Lan Chi','0774286159','lanchi.bui@gmail.com',N'81 Trần Quốc Toản, Biên Hòa, Đồng Nai'),
        (28,N'Hoàng Đức Tín','0885617342','ductin.hoang@gmail.com',N'24 Cách Mạng Tháng Tám, Biên Hòa, Đồng Nai'),
        (29,N'Đặng Minh Thư','0351748269','minhthu.dang@gmail.com',N'68 Lý Thường Kiệt, Vũng Tàu, Bà Rịa - Vũng Tàu'),
        (30,N'Phan Anh Khoa','0932857146',NULL,N'102 Trương Công Định, Vũng Tàu, Bà Rịa - Vũng Tàu'),
        (31,N'Vũ Bích Ngân','0826941573','bichngan.vu@gmail.com',N'17 Hoàng Hoa Thám, Vũng Tàu, Bà Rịa - Vũng Tàu'),
        (32,N'Ngô Hải Đăng','0349176285','haidang.ngo@gmail.com',N'73 Lê Hồng Phong, Vũng Tàu, Bà Rịa - Vũng Tàu'),
        (33,N'Đinh Mỹ Duyên','0962518437','myduyen.dinh@gmail.com',N'39 Bình Giã, Vũng Tàu, Bà Rịa - Vũng Tàu'),
        (34,N'Cao Phúc Lâm','0785362941','phuclam.cao@gmail.com',N'118 Nguyễn An Ninh, Vũng Tàu, Bà Rịa - Vũng Tàu'),
        (35,N'Mai Thị Hạnh','0871945623',NULL,N'26 Lê Lợi, Bà Rịa, Bà Rịa - Vũng Tàu'),
        (36,N'Tạ Quốc Khánh','0376284159','quockhanh.ta@gmail.com',N'52 Nguyễn Thanh Đằng, Bà Rịa, Bà Rịa - Vũng Tàu'),
        (37,N'Lý Ngọc Phương','0915638274','ngocphuong.ly@gmail.com',N'8 Phạm Hùng, Bà Rịa, Bà Rịa - Vũng Tàu'),
        (38,N'Chu Văn Long','0834729651','vanlong.chu@gmail.com',N'64 Lê Thành Duy, Bà Rịa, Bà Rịa - Vũng Tàu'),
        (39,N'Huỳnh Thảo Nhi','0982637415',NULL,N'21 Nguyễn Hữu Cảnh, Long Hải, Bà Rịa - Vũng Tàu'),
        (40,N'Trịnh Gia Huy','0869573124','giahuy.trinh@gmail.com',N'97 Võ Thị Sáu, Long Hải, Bà Rịa - Vũng Tàu');
    DECLARE @Customers TABLE (slot INT PRIMARY KEY, customer_id INT NOT NULL);
    DECLARE @i INT = 1, @Id INT;
    WHILE @i <= 40
    BEGIN
        INSERT INTO dbo.customers (name, phone, email, address, is_active, created_at)
        SELECT name, phone, email, address, CASE WHEN slot IN (39,40) THEN 0 ELSE 1 END,
               DATEADD(DAY, -(220 + slot % 31), @Anchor)
        FROM @CustomerProfiles WHERE slot = @i;
        SET @Id = CONVERT(INT, SCOPE_IDENTITY());
        INSERT INTO @Customers VALUES (@i, @Id);
        SET @i += 1;
    END;

    DECLARE @VehicleProfiles TABLE
        (slot INT PRIMARY KEY, plate VARCHAR(20), kind VARCHAR(20), capacity DECIMAL(8,2), state VARCHAR(20));
    INSERT INTO @VehicleProfiles VALUES
        (1,'69-B2-592.22','MOTORBIKE',48,'ACTIVE'),
        (2,'51D-382.16','VAN',260,'ACTIVE'),
        (3,'60C-247.83','TRUCK',820,'ACTIVE'),
        (4,'59-C1-232.19','MOTORBIKE',52,'ACTIVE'),
        (5,'61D-739.42','VAN',320,'ACTIVE'),
        (6,'72C-415.68','TRUCK',960,'ACTIVE'),
        (7,'66-AB-965.19','MOTORBIKE',45,'ACTIVE'),
        (8,'51D-628.74','VAN',280,'ACTIVE'),
        (9,'59C-813.27','TRUCK',1100,'ACTIVE'),
        (10,'67-B1-384.62','MOTORBIKE',57,'ACTIVE'),
        (11,'60D-516.93','VAN',350,'ACTIVE'),
        (12,'72C-964.15','TRUCK',900,'ACTIVE'),
        (13,'51-F2-741.28','MOTORBIKE',50,'MAINTENANCE'),
        (14,'61D-284.57','VAN',300,'INACTIVE');
    DECLARE @Vehicles TABLE (slot INT PRIMARY KEY, vehicle_id INT NOT NULL);
    SET @i = 1;
    WHILE @i <= 14
    BEGIN
        INSERT INTO dbo.vehicles (plate_number, vehicle_type, capacity_kg, status)
        SELECT plate, kind, capacity, state FROM @VehicleProfiles WHERE slot = @i;
        SET @Id = CONVERT(INT, SCOPE_IDENTITY());
        INSERT INTO @Vehicles VALUES (@i, @Id);
        SET @i += 1;
    END;

    DECLARE @ShipperProfiles TABLE
        (slot INT PRIMARY KEY, name NVARCHAR(100), phone VARCHAR(20), area NVARCHAR(100),
         work_state VARCHAR(20), max_orders INT);
    INSERT INTO @ShipperProfiles VALUES
        (1,N'Bùi Tuấn Kiệt','0917463825',N'Thủ Đức, TP. Hồ Chí Minh','ACTIVE',4),
        (2,N'Hoàng Thị Ly','0386259174',N'Biên Hòa, Đồng Nai','ACTIVE',5),
        (3,N'Trần Quốc Huy','0975341862',N'Vũng Tàu, Bà Rịa - Vũng Tàu','ACTIVE',4),
        (4,N'Vũ Ngọc Hà','0862917453',N'Quận 7, TP. Hồ Chí Minh','ACTIVE',4),
        (5,N'Phan Đức Minh','0358642719',N'Tân Bình, TP. Hồ Chí Minh','ACTIVE',6),
        (6,N'Đỗ Thanh Bình','0936725481',N'Bà Rịa, Bà Rịa - Vũng Tàu','ACTIVE',4),
        (7,N'Nguyễn Hoàng Nam','0784139652',N'Bình Thạnh, TP. Hồ Chí Minh','ACTIVE',4),
        (8,N'Lê Văn Cường','0962547381',N'Biên Hòa, Đồng Nai','ACTIVE',5),
        (9,N'Tạ Minh Phúc','0837619254',N'Vũng Tàu, Bà Rịa - Vũng Tàu','ACTIVE',5),
        (10,N'Võ Thị Mai','0345928176',N'Quận 1, TP. Hồ Chí Minh','ACTIVE',4),
        (11,N'Đặng Văn Khôi','0906372485',N'Thủ Đức, TP. Hồ Chí Minh','ON_LEAVE',2),
        (12,N'Cao Thu Trang','0378254619',N'Biên Hòa, Đồng Nai','ACTIVE',3);
    DECLARE @Shippers TABLE (slot INT PRIMARY KEY, shipper_id INT NOT NULL, vehicle_id INT NULL);
    SET @i = 1;
    WHILE @i <= 12
    BEGIN
        DECLARE @VehicleId INT = (SELECT vehicle_id FROM @Vehicles WHERE slot = @i AND @i <= 10);
        INSERT INTO dbo.shippers
            (name, phone, service_area, work_status, max_active_shipments, vehicle_id)
        SELECT name, phone, area, work_state, max_orders, @VehicleId
        FROM @ShipperProfiles WHERE slot = @i;
        SET @Id = CONVERT(INT, SCOPE_IDENTITY());
        INSERT INTO @Shippers VALUES (@i, @Id, @VehicleId);
        SET @i += 1;
    END;

    -- n is a reproducible scenario key, never a database ID. Insert shipments
    -- by created_at so IDENTITY codes follow a natural chronological order.
    DECLARE @Orders TABLE (n INT PRIMARY KEY, shipment_id INT NOT NULL UNIQUE);
    DECLARE @Scenarios TABLE (n INT PRIMARY KEY, created_at DATETIME2(0) NOT NULL,
        target_status VARCHAR(20) NOT NULL, weight_kg DECIMAL(8,2) NOT NULL,
        service_code VARCHAR(20) NOT NULL);
    DECLARE @InsertOrder TABLE (position INT PRIMARY KEY, n INT NOT NULL UNIQUE);
    DECLARE @Events TABLE (seq INT PRIMARY KEY, next_status VARCHAR(20) NOT NULL,
                           note NVARCHAR(500) NULL, delay_minutes INT NOT NULL);
    DECLARE @n INT = 1, @Position INT = 1, @AgeDays INT,
            @Created DATETIME2(0), @NowDate DATE = CAST(@Anchor AS DATE);
    DECLARE @Target VARCHAR(20), @ServiceCode VARCHAR(20), @ServiceId INT;
    DECLARE @Weight DECIMAL(8,2), @Cod DECIMAL(12,0), @Fee DECIMAL(12,0);
    DECLARE @CustomerId INT, @ShipmentId INT, @AssignmentId INT, @FinalAssignmentId INT;
    DECLARE @PickupAt DATETIME2(0), @DeliveredAt DATETIME2(0), @EventAt DATETIME2(0);
    DECLARE @Previous VARCHAR(20), @Next VARCHAR(20), @Note NVARCHAR(500);
    DECLARE @Delay INT, @Seq INT, @k INT, @Slot INT, @ShipperId INT;
    DECLARE @Reassign BIT, @AssignCount INT, @PaymentAt DATETIME2(0), @Method VARCHAR(20);
    DECLARE @Reference NVARCHAR(100), @Goods NVARCHAR(255), @Recipient NVARCHAR(100);
    DECLARE @RecipientSlot INT, @RecipientPhone VARCHAR(20), @PickupAddress NVARCHAR(255);
    DECLARE @DeliveryAddress NVARCHAR(255), @Jitter INT, @CollectedAt DATETIME2(0);

    -- Calculate the same scenario attributes once, then sort them before DML.
    WHILE @n <= 150
    BEGIN
        SET @Target = CASE WHEN @n <= 90 THEN 'DA_GIAO'
            WHEN @n <= 104 THEN 'DA_HOAN_HANG'
            WHEN @n <= 113 THEN 'DANG_GIAO'
            WHEN @n <= 119 THEN 'DA_LAY_HANG'
            WHEN @n <= 125 THEN 'DA_PHAN_CONG'
            WHEN @n <= 135 THEN 'CHO_PHAN_CONG'
            WHEN @n <= 139 THEN 'GIAO_THAT_BAI'
            WHEN @n <= 142 THEN 'CHO_HOAN_HANG' ELSE 'DA_HUY' END;
        SET @AgeDays = CASE WHEN @n <= 84 THEN 5 + (@n * 37 + @Seed % 17) % 151
            WHEN @n <= 104 THEN 6 + (@n * 11) % 21
            WHEN @n <= 125 THEN 4 + (@n * 3) % 9
            WHEN @n <= 135 THEN (@n * 7 + @Seed) % 3
            WHEN @n <= 142 THEN 3 + (@n * 5) % 7
            ELSE 4 + (@n * 13) % 90 END;
        -- Separate day, minute and second permutations prevent a repeating :33 pattern.
        SET @Created = DATEADD(SECOND, (@n * 47 + @AgeDays * 13 + @Seed) % 60,
            DATEADD(MINUTE, 8 * 60 + (@n * 113 + @AgeDays * 41 + @Seed) % 650,
                CAST(DATEADD(DAY, -@AgeDays, @NowDate) AS DATETIME2(0))));
        IF @Created > @Anchor SET @Created = DATEADD(DAY, -1, @Created);

        SET @Weight = CASE WHEN @n <= 104 AND @n % 23 = 0
            THEN CONVERT(DECIMAL(8,2), 21 + (@n % 8) + 0.25)
            WHEN @n <= 104 AND @n % 11 = 0
            THEN CONVERT(DECIMAL(8,2), 5 + (@n % 13) + 0.50)
            ELSE CONVERT(DECIMAL(8,2), (20 + (@n * 37) % 480) / 100.0) END;
        SET @ServiceCode = CASE WHEN @Weight > 20 THEN 'STANDARD'
            WHEN @Weight > 5 THEN CASE WHEN @n % 2 = 0 THEN 'EXPRESS' ELSE 'STANDARD' END
            WHEN @n % 7 = 0 THEN 'SAME_DAY'
            WHEN @n % 3 = 0 THEN 'EXPRESS' ELSE 'STANDARD' END;
        -- Completed same-day deliveries start in the morning; retries may run later.
        IF @ServiceCode = 'SAME_DAY' AND @Target = 'DA_GIAO'
            SET @Created = DATEADD(SECOND, (@n * 47 + @AgeDays * 13 + @Seed) % 60,
                DATEADD(MINUTE, 7 * 60 + (@n * 37 + @AgeDays * 41 + @Seed) % 180,
                    CAST(DATEADD(DAY, -@AgeDays, @NowDate) AS DATETIME2(0))));
        IF @Created > @Anchor THROW 57006, N'Demo seed: future creation time.', 1;
        INSERT INTO @Scenarios (n, created_at, target_status, weight_kg, service_code)
        VALUES (@n, @Created, @Target, @Weight, @ServiceCode);
        SET @n += 1;
    END;
    INSERT INTO @InsertOrder (position, n)
    SELECT ROW_NUMBER() OVER (ORDER BY created_at, n), n FROM @Scenarios;

    WHILE @Position <= 150
    BEGIN
        SELECT @n = s.n, @Created = s.created_at, @Target = s.target_status,
               @Weight = s.weight_kg, @ServiceCode = s.service_code
        FROM @InsertOrder AS o JOIN @Scenarios AS s ON s.n = o.n
        WHERE o.position = @Position;
        SELECT @ServiceId = service_type_id FROM @Services WHERE service_code = @ServiceCode;
        SELECT @CustomerId = customer_id FROM @Customers WHERE slot = (@n * 7) % 38 + 1;
        SELECT @Fee = st.base_fee
            + CASE WHEN @Weight > 1 THEN CONVERT(INT, CEILING(@Weight - 1)) ELSE 0 END * st.extra_kg_fee
            + CASE WHEN @ServiceCode = 'SAME_DAY' THEN st.surcharge_amount
                   WHEN @ServiceCode = 'EXPRESS' AND @Weight > st.surcharge_threshold_kg
                   THEN st.surcharge_amount ELSE 0 END
        FROM dbo.service_types AS st WHERE st.service_type_id = @ServiceId;
        SET @Cod = CASE WHEN @n % 4 = 0 THEN 0
            WHEN @Weight > 20 THEN 350000 + (@n * 37000) % 850000
            WHEN @Weight > 5 THEN 180000 + (@n * 23000) % 520000
            ELSE 60000 + (@n * 19000) % 440000 END;
        SET @Goods = CASE WHEN @Weight > 20 THEN
                CASE @n % 3 WHEN 0 THEN N'Máy in văn phòng, thùng chống sốc'
                    WHEN 1 THEN N'Bộ kệ lắp ráp đóng kiện' ELSE N'Thùng dụng cụ gia đình' END
            WHEN @Weight > 5 THEN
                CASE @n % 4 WHEN 0 THEN N'Bộ sách giáo khoa đóng thùng'
                    WHEN 1 THEN N'Linh kiện máy tính đóng hộp'
                    WHEN 2 THEN N'Quần áo mùa đông đóng túi' ELSE N'Đồ dùng nhà bếp đóng kiện' END
            ELSE CASE @n % 8 WHEN 0 THEN N'Hồ sơ hợp đồng niêm phong'
                    WHEN 1 THEN N'Giày thể thao đóng hộp'
                    WHEN 2 THEN N'Sách tham khảo và sổ tay'
                    WHEN 3 THEN N'Phụ kiện điện thoại'
                    WHEN 4 THEN N'Trà và thực phẩm khô'
                    WHEN 5 THEN N'Mỹ phẩm đóng gói chống vỡ'
                    WHEN 6 THEN N'Áo sơ mi và quần dài'
                    ELSE N'Linh kiện điện gia dụng nhỏ' END END;
        SET @RecipientSlot = (@n * 11) % 40 + 1;
        IF @RecipientSlot = (@n * 7) % 38 + 1
            SET @RecipientSlot = @RecipientSlot % 40 + 1;
        SELECT @Recipient = name, @RecipientPhone = phone, @DeliveryAddress = address
        FROM @CustomerProfiles WHERE slot = @RecipientSlot;
        SELECT @PickupAddress = address FROM @CustomerProfiles WHERE slot = (@n * 7) % 38 + 1;
        INSERT INTO dbo.shipments
            (sender_customer_id, recipient_name, recipient_phone, pickup_address,
             delivery_address, goods_description, weight_kg, service_type_id,
             shipping_fee, cod_amount, status, notes, created_at)
        VALUES (@CustomerId, @Recipient, @RecipientPhone,
                @PickupAddress, @DeliveryAddress,
                @Goods, @Weight, @ServiceId, @Fee, @Cod, @Target,
                CASE @n % 9 WHEN 0 THEN NULL WHEN 1 THEN N'Gọi trước khoảng 15 phút'
                    WHEN 2 THEN N'Gửi tại quầy bảo vệ nếu người nhận vắng'
                    WHEN 3 THEN N'Giao sau 14 giờ, người nhận đi làm buổi sáng'
                    WHEN 4 THEN N'Kiểm tra hộp ngoài khi nhận'
                    WHEN 5 THEN N'Liên hệ số điện thoại trước khi lên tầng'
                    WHEN 6 THEN N'Để ở quầy lễ tân, ghi tên người nhận'
                    WHEN 7 THEN N'Hàng dễ vỡ, không xếp chồng'
                    ELSE N'Người nhận nhận hàng tại cổng chính' END,
                @Created);
        SET @ShipmentId = CONVERT(INT, SCOPE_IDENTITY());
        INSERT INTO @Orders VALUES (@n, @ShipmentId);
        INSERT INTO dbo.tracking_logs
            (shipment_id, old_status, new_status, note, changed_at, admin_id)
        VALUES (@ShipmentId, NULL, 'CHO_PHAN_CONG', N'Đã tiếp nhận vận đơn', @Created, @AdminId);

        -- Build the same state transitions owned by Shipment/Dispatch/Tracking Service.
        DELETE FROM @Events;
        SET @Seq = 0;
        SET @Reassign = CASE WHEN @n IN (3, 14, 25, 36, 47, 58) THEN 1 ELSE 0 END;
        IF @Target <> 'CHO_PHAN_CONG'
        BEGIN
            IF @Target = 'DA_HUY' AND @n <= 146
            BEGIN
                SET @Seq += 1;
                INSERT INTO @Events VALUES (@Seq, 'DA_HUY',
                    CASE @n % 3 WHEN 0 THEN N'Người gửi đổi kế hoạch gửi hàng'
                        WHEN 1 THEN N'Người gửi nhập sai địa chỉ người nhận'
                        ELSE N'Người nhận đề nghị không gửi kiện hàng' END, 65);
            END
            ELSE
            BEGIN
                SET @Seq += 1;
                INSERT INTO @Events VALUES (@Seq, 'DA_PHAN_CONG', N'Đã phân công nhân viên giao', 70);
                IF @Reassign = 1
                BEGIN
                    SET @Seq += 1;
                    INSERT INTO @Events VALUES (@Seq, 'CHO_PHAN_CONG', N'Điều chỉnh người giao trước khi lấy hàng', 55);
                    SET @Seq += 1;
                    INSERT INTO @Events VALUES (@Seq, 'DA_PHAN_CONG', N'Đã phân công nhân viên thay thế', 85);
                END;
                IF @Target = 'DA_HUY'
                BEGIN
                    SET @Seq += 1;
                    INSERT INTO @Events VALUES (@Seq, 'DA_HUY',
                        CASE @n % 2 WHEN 0 THEN N'Người gửi đổi lịch nhận hàng'
                            ELSE N'Người gửi xác nhận hủy trước khi lấy hàng' END, 95);
                END
                ELSE IF @Target <> 'DA_PHAN_CONG'
                BEGIN
                    SET @Seq += 1;
                    INSERT INTO @Events VALUES (@Seq, 'DA_LAY_HANG', N'Đã nhận kiện hàng tại điểm lấy', 240);
                    IF @Target <> 'DA_LAY_HANG'
                    BEGIN
                        SET @Seq += 1;
                        INSERT INTO @Events VALUES (@Seq, 'DANG_GIAO', N'Kiện hàng đang trên đường giao', 165);
                        IF @Target IN ('GIAO_THAT_BAI', 'CHO_HOAN_HANG', 'DA_HOAN_HANG')
                            OR @Target = 'DA_GIAO' AND @n IN (5, 11, 17, 23, 29, 35, 41, 53, 65, 77)
                        BEGIN
                            SET @Seq += 1;
                            INSERT INTO @Events VALUES (@Seq, 'GIAO_THAT_BAI',
                                CASE @n % 5 WHEN 0 THEN N'Người nhận vắng nhà'
                                    WHEN 1 THEN N'Không liên lạc được người nhận'
                                    WHEN 2 THEN N'Người nhận hẹn giao vào ngày khác'
                                    WHEN 3 THEN N'Địa chỉ giao thiếu số nhà, đang xác minh'
                                    ELSE N'Người nhận từ chối nhận lần đầu' END, 210);
                        END;
                        IF @Target = 'DA_GIAO'
                        BEGIN
                            IF @Seq > 0 AND (SELECT next_status FROM @Events WHERE seq = @Seq) = 'GIAO_THAT_BAI'
                            BEGIN
                                SET @Seq += 1;
                                INSERT INTO @Events VALUES (@Seq, 'DANG_GIAO', N'Giao lại theo lịch hẹn', 390);
                            END;
                            SET @Seq += 1;
                            INSERT INTO @Events VALUES (@Seq, 'DA_GIAO', N'Người nhận đã nhận kiện hàng', 255);
                        END
                        ELSE IF @Target = 'DA_HOAN_HANG'
                        BEGIN
                            IF @n % 2 = 0
                            BEGIN
                                SET @Seq += 1;
                                INSERT INTO @Events VALUES (@Seq, 'DANG_GIAO', N'Thử giao lại theo lịch hẹn', 330);
                                SET @Seq += 1;
                                INSERT INTO @Events VALUES (@Seq, 'GIAO_THAT_BAI',
                                    CASE @n % 3 WHEN 0 THEN N'Người nhận tiếp tục vắng mặt'
                                        WHEN 1 THEN N'Người nhận đổi lịch vào phút cuối'
                                        ELSE N'Không liên lạc được khi giao lại' END, 190);
                            END;
                            SET @Seq += 1;
                            INSERT INTO @Events VALUES (@Seq, 'CHO_HOAN_HANG',
                                CASE @n % 3 WHEN 0 THEN N'Quá số lần giao, chuyển hoàn về điểm gửi'
                                    WHEN 1 THEN N'Người nhận từ chối, chờ hoàn về người gửi'
                                    ELSE N'Không thể liên hệ người nhận, chờ hoàn' END, 105);
                            SET @Seq += 1;
                            INSERT INTO @Events VALUES (@Seq, 'DA_HOAN_HANG', N'Đã hoàn về điểm gửi', 370);
                        END
                        ELSE IF @Target = 'CHO_HOAN_HANG'
                        BEGIN
                            SET @Seq += 1;
                            INSERT INTO @Events VALUES (@Seq, 'CHO_HOAN_HANG',
                                N'Chờ sắp xếp chuyến hoàn về điểm gửi', 105);
                        END;
                    END;
                END;
            END;
        END;

        SET @EventAt = @Created;
        SET @Previous = 'CHO_PHAN_CONG';
        SET @AssignmentId = NULL;
        SET @FinalAssignmentId = NULL;
        SET @PickupAt = NULL;
        SET @DeliveredAt = NULL;
        SET @AssignCount = 0;
        SET @k = 1;
        WHILE @k <= @Seq
        BEGIN
            SELECT @Next = next_status, @Note = note, @Delay = delay_minutes
            FROM @Events WHERE seq = @k;
            SET @Jitter = (@n * 7919 + @n * @n * 37 + @k * 104729 + @Seed) % 997;
            -- The same deterministic seed yields different pace by service and step.
            SET @Delay = CASE
                WHEN @Next = 'DA_PHAN_CONG' AND @ServiceCode = 'SAME_DAY' THEN 5 + @Jitter % 41
                WHEN @Next = 'DA_PHAN_CONG' AND @ServiceCode = 'EXPRESS' THEN 8 + @Jitter % 82
                WHEN @Next = 'DA_PHAN_CONG' THEN 12 + @Jitter % 169
                WHEN @Next = 'CHO_PHAN_CONG' THEN 15 + @Jitter % 111
                WHEN @Next = 'DA_LAY_HANG' AND @ServiceCode = 'SAME_DAY' THEN 20 + @Jitter % 77
                WHEN @Next = 'DA_LAY_HANG' AND @ServiceCode = 'EXPRESS' THEN 45 + @Jitter % 166
                WHEN @Next = 'DA_LAY_HANG' THEN 90 + @Jitter % 311
                WHEN @Next = 'DANG_GIAO' AND @Previous = 'GIAO_THAT_BAI' THEN 210 + @Jitter % 1081
                WHEN @Next = 'DANG_GIAO' AND @ServiceCode = 'SAME_DAY' THEN 15 + @Jitter % 69
                WHEN @Next = 'DANG_GIAO' AND @ServiceCode = 'EXPRESS' THEN 35 + @Jitter % 131
                WHEN @Next = 'DANG_GIAO' THEN 70 + @Jitter % 261
                WHEN @Next = 'GIAO_THAT_BAI' THEN 35 + @Jitter % 206
                WHEN @Next = 'DA_GIAO' AND @ServiceCode = 'SAME_DAY' THEN 45 + @Jitter % 151
                WHEN @Next = 'DA_GIAO' AND @ServiceCode = 'EXPRESS' THEN 80 + @Jitter % 301
                WHEN @Next = 'DA_GIAO' THEN 480 + @Jitter % 961
                WHEN @Next = 'CHO_HOAN_HANG' THEN 60 + @Jitter % 301
                WHEN @Next = 'DA_HOAN_HANG' THEN 240 + @Jitter % 901
                WHEN @Next = 'DA_HUY' THEN 10 + @Jitter % 171
                ELSE @Delay END;
            -- Seconds vary by event, while assignment and tracking still share @EventAt.
            SET @EventAt = DATEADD(SECOND, (@n * 17 + @k * 23 + @Seed) % 59,
                DATEADD(MINUTE, @Delay, @EventAt));
            -- Move after-hours operations to the next realistic working window.
            IF CONVERT(TIME(0), @EventAt) >= '20:00:00'
                SET @EventAt = DATEADD(SECOND, (@n * 17 + @k * 23 + @Seed) % 59,
                    DATEADD(MINUTE, 8 * 60 + @Jitter % 125,
                        CAST(DATEADD(DAY, 1, CAST(@EventAt AS DATE)) AS DATETIME2(0))));
            ELSE IF CONVERT(TIME(0), @EventAt) < '08:00:00'
                SET @EventAt = DATEADD(SECOND, (@n * 17 + @k * 23 + @Seed) % 59,
                    DATEADD(MINUTE, 8 * 60 + @Jitter % 125,
                        CAST(CAST(@EventAt AS DATE) AS DATETIME2(0))));
            IF @EventAt > @Anchor THROW 57007, N'Demo seed: event time exceeds anchor.', 1;

            IF @Next = 'DA_PHAN_CONG'
            BEGIN
                SET @AssignCount += 1;
                SET @Slot = (@n * 7 + CASE WHEN @Reassign = 1 AND @AssignCount = 1 THEN 3 ELSE 0 END) % 10 + 1;
                IF @ServiceCode = 'SAME_DAY' AND @Slot IN (3, 6, 9)
                    SET @Slot = CASE @Slot WHEN 3 THEN 4 WHEN 6 THEN 7 ELSE 10 END;
                IF @Weight > 20 AND @Slot IN (1, 4, 7, 10)
                    SET @Slot = CASE @Slot WHEN 1 THEN 2 WHEN 4 THEN 5 WHEN 7 THEN 8 ELSE 9 END;
                SELECT @ShipperId = shipper_id, @VehicleId = vehicle_id
                FROM @Shippers WHERE slot = @Slot;
                INSERT INTO dbo.assignments
                    (shipment_id, shipper_id, vehicle_id, assigned_at, status)
                VALUES (@ShipmentId, @ShipperId, @VehicleId, @EventAt, 'ACTIVE');
                SET @AssignmentId = CONVERT(INT, SCOPE_IDENTITY());
                SET @FinalAssignmentId = @AssignmentId;
            END;
            IF @Previous = 'DA_PHAN_CONG' AND @Next = 'CHO_PHAN_CONG'
            BEGIN
                UPDATE dbo.assignments SET status = 'CLOSED', end_reason = 'UNASSIGNED', ended_at = @EventAt
                WHERE assignment_id = @AssignmentId AND status = 'ACTIVE';
                IF @@ROWCOUNT <> 1 THROW 57008, N'Demo seed: unassign mismatch.', 1;
                SET @AssignmentId = NULL;
            END;
            IF @Next = 'DA_LAY_HANG' SET @PickupAt = @EventAt;
            IF @Next IN ('DA_GIAO', 'DA_HOAN_HANG')
            BEGIN
                UPDATE dbo.assignments
                SET status = 'COMPLETED',
                    end_reason = CASE WHEN @Next = 'DA_GIAO' THEN 'DELIVERED' ELSE 'RETURNED' END,
                    ended_at = @EventAt
                WHERE assignment_id = @AssignmentId AND status = 'ACTIVE';
                IF @@ROWCOUNT <> 1 THROW 57009, N'Demo seed: completion mismatch.', 1;
                IF @Next = 'DA_GIAO' SET @DeliveredAt = @EventAt;
                SET @AssignmentId = NULL;
            END;
            IF @Next = 'DA_HUY' AND @AssignmentId IS NOT NULL
            BEGIN
                UPDATE dbo.assignments
                SET status = 'CLOSED', end_reason = 'CANCELED', ended_at = @EventAt
                WHERE assignment_id = @AssignmentId AND status = 'ACTIVE';
                IF @@ROWCOUNT <> 1 THROW 57010, N'Demo seed: cancellation mismatch.', 1;
                SET @AssignmentId = NULL;
            END;
            INSERT INTO dbo.tracking_logs
                (shipment_id, old_status, new_status, note, changed_at, admin_id)
            VALUES (@ShipmentId, @Previous, @Next, @Note, @EventAt, @AdminId);
            SET @Previous = @Next;
            SET @k += 1;
        END;
        IF @Previous <> @Target THROW 57011, N'Demo seed: final status does not match timeline.', 1;

        -- Historical payment dates are deliberate seed-only exceptions to the DB default.
        IF @PickupAt IS NOT NULL AND @n % 13 <> 2
        BEGIN
            SET @PaymentAt = DATEADD(MINUTE, 25 + (@n * 43 + @Seed) % 340, @PickupAt);
            IF @PaymentAt <= @Anchor
            BEGIN
                SET @Method = CASE @n % 3 WHEN 0 THEN 'CASH'
                    WHEN 1 THEN 'BANK_TRANSFER' ELSE 'E_WALLET' END;
                SET @Reference = CASE WHEN @Method = 'CASH' THEN NULL
                     ELSE CASE WHEN @Method = 'BANK_TRANSFER' THEN N'CK-PHI-'
                               ELSE N'VI-PHI-' END
                          + CONVERT(NVARCHAR(10), @Seed % 10000)
                          + N'-' + CONVERT(NVARCHAR(10), (@n * 7919 + @Seed) % 100000) END;
                INSERT INTO dbo.payments
                    (shipment_id, assignment_id, transaction_type, amount, payment_method,
                     reference_code, recorded_at, admin_id)
                VALUES (@ShipmentId, NULL, 'SHIPPING_FEE', @Fee, @Method,
                        @Reference, @PaymentAt, @AdminId);
            END;
        END;
        IF @Target = 'DA_GIAO' AND @Cod > 0
            AND @n NOT IN (5, 10, 15, 21, 26, 31)
        BEGIN
            SET @PaymentAt = DATEADD(MINUTE, 25 + (@n * 53 + @Seed) % 330, @DeliveredAt);
            IF @PaymentAt <= @Anchor
            BEGIN
                SET @Method = CASE @n % 3 WHEN 0 THEN 'CASH'
                    WHEN 1 THEN 'BANK_TRANSFER' ELSE 'E_WALLET' END;
                SET @Reference = CASE WHEN @Method = 'CASH' THEN NULL
                     ELSE CASE WHEN @Method = 'BANK_TRANSFER' THEN N'CK-THU-'
                               ELSE N'VI-THU-' END
                          + CONVERT(NVARCHAR(10), @Seed % 10000)
                          + N'-' + CONVERT(NVARCHAR(10), (@n * 3571 + @Seed) % 100000) END;
                INSERT INTO dbo.payments
                    (shipment_id, assignment_id, transaction_type, amount, payment_method,
                     reference_code, recorded_at, admin_id)
                VALUES (@ShipmentId, @FinalAssignmentId, 'COD_COLLECTED', @Cod,
                        @Method, @Reference, @PaymentAt, @AdminId);
                IF @n NOT IN (7, 14, 19, 23, 27, 33, 38, 42)
                BEGIN
                    SET @CollectedAt = @PaymentAt;
                    SET @PaymentAt = CASE @n % 3
                        WHEN 0 THEN DATEADD(MINUTE, 35 + (@n * 37 + @Seed) % 211, @CollectedAt)
                        WHEN 1 THEN DATEADD(MINUTE, 9 * 60 + (@n * 41) % 360,
                            CAST(DATEADD(DAY, 1, CAST(@CollectedAt AS DATE)) AS DATETIME2(0)))
                        ELSE DATEADD(MINUTE, 9 * 60 + (@n * 41) % 360,
                            CAST(DATEADD(DAY, 2 + @n % 2, CAST(@CollectedAt AS DATE)) AS DATETIME2(0))) END;
                    IF @PaymentAt <= @CollectedAt
                        SET @PaymentAt = DATEADD(MINUTE, 45, @CollectedAt);
                    IF @PaymentAt <= @Anchor
                    BEGIN
                        SET @Method = CASE (@n + 1) % 3 WHEN 0 THEN 'CASH'
                            WHEN 1 THEN 'BANK_TRANSFER' ELSE 'E_WALLET' END;
                        SET @Reference = CASE WHEN @Method = 'CASH' THEN NULL
                             ELSE CASE WHEN @Method = 'BANK_TRANSFER' THEN N'CK-NOP-'
                                       ELSE N'VI-NOP-' END
                                  + CONVERT(NVARCHAR(10), @Seed % 10000)
                                  + N'-' + CONVERT(NVARCHAR(10), (@n * 5471 + @Seed) % 100000) END;
                        INSERT INTO dbo.payments
                            (shipment_id, assignment_id, transaction_type, amount, payment_method,
                             reference_code, recorded_at, admin_id)
                        VALUES (@ShipmentId, @FinalAssignmentId, 'COD_REMITTED', @Cod,
                                @Method, @Reference, @PaymentAt, @AdminId);
                    END;
                END;
            END;
        END;
        SET @Position += 1;
    END;

    IF (SELECT COUNT(*) FROM @Orders) <> 150
        OR (SELECT COUNT(*) FROM dbo.shipments) <> 150
        OR (SELECT COUNT(*) FROM dbo.assignments) <> 142
        OR (SELECT COUNT(*) FROM dbo.tracking_logs WHERE old_status IS NULL) <> 150
        THROW 57012, N'Demo seed: generated row counts are inconsistent.', 1;
    IF EXISTS (SELECT 1 FROM dbo.assignments AS a JOIN dbo.shipments AS s
               ON s.shipment_id = a.shipment_id WHERE a.status = 'ACTIVE'
               AND s.status NOT IN ('DA_PHAN_CONG', 'DA_LAY_HANG', 'DANG_GIAO',
                                    'GIAO_THAT_BAI', 'CHO_HOAN_HANG'))
        THROW 57013, N'Demo seed: ACTIVE assignment on a final/waiting shipment.', 1;
    IF EXISTS (
        SELECT 1 FROM (
            SELECT created_at, LAG(created_at) OVER (ORDER BY shipment_id) AS previous_created
            FROM dbo.shipments
        ) AS ordered_shipments WHERE created_at < previous_created
    ) THROW 57014, N'Demo seed: shipment IDs are not in creation-time order.', 1;

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0 ROLLBACK TRANSACTION;
    THROW;
END CATCH;

SELECT DB_NAME() AS database_name, @Anchor AS seed_anchor,
       (SELECT COUNT(*) FROM dbo.customers) AS customers,
       (SELECT COUNT(*) FROM dbo.shippers) AS shippers,
       (SELECT COUNT(*) FROM dbo.vehicles) AS vehicles,
       (SELECT COUNT(*) FROM dbo.shipments) AS shipments,
       (SELECT COUNT(*) FROM dbo.assignments) AS assignments,
       (SELECT COUNT(*) FROM dbo.tracking_logs) AS tracking_logs,
       (SELECT COUNT(*) FROM dbo.payments) AS payments;
-- Save this result for the scenario guide: n is intentionally not shipment_id.
SELECT o.n AS scenario_n, s.shipment_id, s.tracking_code, s.created_at, s.status
FROM @Orders AS o JOIN dbo.shipments AS s ON s.shipment_id = o.shipment_id
WHERE o.n IN (1,3,5,7,11,35,91,92,105,126,136,140,143,147)
ORDER BY o.n;
