/* B04 lich su - Kiem tra CHI DOC tren database co seed B04 goc (5 khach, 0 don).
 * Chay toan bo tren database CourierManagement_B04_Test_<suffix> trong SSMS.
 * Khong seed/sua/xoa du lieu; khong chay bo test B03 tren DB da seed.
 * BCrypt o day chi kiem tra dinh dang; checkpw that duoc ghi rieng trong bao cao.
 * Kiem thu rollback va chay seed lan hai: xem B04_SAMPLE_DATA_NOTES.md.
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
    RAISERROR(N'B04 tests: Hay dung cua so khong co transaction dang mo.', 16, 1);
    RETURN;
END;
IF DB_NAME() NOT LIKE N'CourierManagement[_]B04[_]Test[_]%'
    THROW 54101, N'B04 tests: Hay chon database thu nghiem B04 rieng.', 1;

DECLARE @checks TABLE (test_id INT IDENTITY, test_name NVARCHAR(150), passed BIT);

INSERT @checks VALUES (N'01 - So dong 5 bang: 1/3/5/3/4', CASE WHEN
    (SELECT COUNT(*) FROM dbo.admins) = 1
    AND (SELECT COUNT(*) FROM dbo.service_types) = 3
    AND (SELECT COUNT(*) FROM dbo.customers) = 5
    AND (SELECT COUNT(*) FROM dbo.vehicles) = 3
    AND (SELECT COUNT(*) FROM dbo.shippers) = 4 THEN 1 ELSE 0 END);

INSERT @checks VALUES (N'02 - Ba dich vu: du code/ten/gia/nguong D04', CASE WHEN NOT EXISTS
(
    SELECT service_code, name COLLATE Latin1_General_100_BIN2, base_fee, extra_kg_fee,
        surcharge_amount, surcharge_threshold_kg, max_weight_kg, is_active FROM dbo.service_types
    EXCEPT
    SELECT * FROM (VALUES
        ('STANDARD', N'Tiêu chuẩn', 25000, 5000, 0, NULL, 30, 1),
        ('EXPRESS', N'Chuyển phát nhanh', 35000, 10000, 10000, 3, 20, 1),
        ('SAME_DAY', N'Giao trong ngày', 50000, 15000, 20000, NULL, 5, 1)
    ) AS expected(code, name, base_fee, extra_fee, surcharge, threshold_kg, max_kg, active)
) AND (SELECT COUNT(*) FROM dbo.service_types) = 3 THEN 1 ELSE 0 END);

INSERT @checks VALUES (N'03 - Ho so khach hang va Unicode tieng Viet', CASE WHEN NOT EXISTS
(
    SELECT name COLLATE Latin1_General_100_BIN2, phone, email,
        address COLLATE Latin1_General_100_BIN2, is_active FROM dbo.customers
    EXCEPT
    SELECT * FROM (VALUES
        (N'Nguyễn Văn An', '0901000001', 'an.nguyen@example.com', N'12 Nguyễn Đình Chiểu, TP. Hồ Chí Minh', 1),
        (N'Trần Thị Bích', '0901000002', NULL, N'85 Lê Văn Sỹ, TP. Hồ Chí Minh', 1),
        (N'Lê Minh Đức', '0901000003', 'duc.le@example.com', N'27 Võ Văn Ngân, TP. Hồ Chí Minh', 1),
        (N'Phạm Ngọc Hà', '0901000004', 'ha.pham@example.com', N'46 Nguyễn Văn Cừ, TP. Hồ Chí Minh', 1),
        (N'Đặng Thu Thảo', '0901000005', NULL, N'109 Quang Trung, TP. Hồ Chí Minh', 0)
    ) AS expected(name, phone, email, address, active)
) AND (SELECT COUNT(DISTINCT phone) FROM dbo.customers) = 5 THEN 1 ELSE 0 END);

INSERT @checks VALUES (N'04 - Du MOTORBIKE/VAN/TRUCK va tai trong/trang thai', CASE WHEN NOT EXISTS
(
    SELECT plate_number, vehicle_type, capacity_kg, status FROM dbo.vehicles
    EXCEPT
    SELECT * FROM (VALUES
        ('59A1-123.45', 'MOTORBIKE', 50.00, 'ACTIVE'),
        ('51D-234.56', 'VAN', 500.00, 'ACTIVE'),
        ('51C-345.67', 'TRUCK', 1500.00, 'ACTIVE')
    ) AS expected(plate, type, capacity, status)
) AND (SELECT COUNT(*) FROM dbo.vehicles) = 3 THEN 1 ELSE 0 END);

INSERT @checks VALUES (N'05 - Shipper dung xe theo bien so, Unicode va NULL', CASE WHEN NOT EXISTS
(
    SELECT s.name COLLATE Latin1_General_100_BIN2, s.phone,
        s.service_area COLLATE Latin1_General_100_BIN2, s.work_status, s.max_active_shipments, v.plate_number
    FROM dbo.shippers s LEFT JOIN dbo.vehicles v ON v.vehicle_id = s.vehicle_id
    EXCEPT
    SELECT * FROM (VALUES
        (N'Lê Văn Cường', '0912000001', N'Khu vực trung tâm', 'ACTIVE', 5, '59A1-123.45'),
        (N'Nguyễn Hoàng Nam', '0912000002', N'Khu vực phía đông', 'ACTIVE', 10, '51D-234.56'),
        (N'Trần Quốc Huy', '0912000003', N'Khu vực phía tây', 'ACTIVE', 15, '51C-345.67'),
        (N'Võ Thị Mai', '0912000004', NULL, 'ON_LEAVE', 5, NULL)
    ) AS expected(name, phone, area, status, max_active, plate)
) AND (SELECT COUNT(DISTINCT phone) FROM dbo.shippers) = 4 THEN 1 ELSE 0 END);

INSERT @checks VALUES (N'06 - Email NULL va shipper chua xe hop le', CASE WHEN
    (SELECT COUNT(*) FROM dbo.customers WHERE email IS NULL) = 2
    AND (SELECT COUNT(*) FROM dbo.shippers WHERE vehicle_id IS NULL) = 1
    AND EXISTS (SELECT 1 FROM dbo.shippers WHERE vehicle_id IS NULL AND service_area IS NULL)
    THEN 1 ELSE 0 END);

INSERT @checks VALUES (N'07 - Khong gan trung xe hien tai', CASE WHEN NOT EXISTS
    (SELECT vehicle_id FROM dbo.shippers WHERE vehicle_id IS NOT NULL
     GROUP BY vehicle_id HAVING COUNT(*) > 1) THEN 1 ELSE 0 END);

DECLARE @violations TABLE ([Table] NVARCHAR(512), [Constraint] NVARCHAR(512), [Where] NVARCHAR(MAX));
INSERT @violations EXEC (N'DBCC CHECKCONSTRAINTS WITH ALL_CONSTRAINTS, NO_INFOMSGS;');
INSERT @checks VALUES (N'08 - DBCC: khong vi pham FK/CHECK', CASE WHEN
    NOT EXISTS (SELECT 1 FROM @violations) THEN 1 ELSE 0 END);

INSERT @checks VALUES (N'09 - FK/CHECK va filtered index B03 van bat/trusted', CASE WHEN
    (SELECT COUNT(*) FROM sys.foreign_keys) = 11
    AND (SELECT COUNT(*) FROM sys.check_constraints) = 28
    AND NOT EXISTS (SELECT 1 FROM sys.foreign_keys WHERE is_disabled = 1 OR is_not_trusted = 1)
    AND NOT EXISTS (SELECT 1 FROM sys.check_constraints WHERE is_disabled = 1 OR is_not_trusted = 1)
    AND (SELECT COUNT(*) FROM sys.indexes WHERE object_id IN
        (SELECT object_id FROM sys.tables WHERE is_ms_shipped = 0)
        AND is_unique = 1 AND has_filter = 1 AND is_disabled = 0) = 2 THEN 1 ELSE 0 END);

-- Khong coi kiem tra prefix/do dai la bang chung BCrypt dung mat khau.
INSERT @checks VALUES (N'10 - Admin active, dinh dang BCrypt 2b/cost12 (khong phai checkpw)', CASE WHEN
    EXISTS (SELECT 1 FROM dbo.admins WHERE username = 'admin_demo' AND is_active = 1
        AND DATALENGTH(password_hash) = 60 AND LEFT(password_hash, 7) = '$2b$12$'
        AND SUBSTRING(password_hash, 8, 53) COLLATE Latin1_General_100_BIN2 NOT LIKE '%[^./A-Za-z0-9]%')
    THEN 1 ELSE 0 END);

INSERT @checks VALUES (N'11 - Bon bang nghiep vu khong co du lieu mau', CASE WHEN
    NOT EXISTS (SELECT 1 FROM dbo.shipments) AND NOT EXISTS (SELECT 1 FROM dbo.assignments)
    AND NOT EXISTS (SELECT 1 FROM dbo.tracking_logs) AND NOT EXISTS (SELECT 1 FROM dbo.payments)
    THEN 1 ELSE 0 END);

INSERT @checks VALUES (N'12 - created_at cua khach hang duoc sinh', CASE WHEN
    NOT EXISTS (SELECT 1 FROM dbo.customers WHERE created_at IS NULL)
    AND (SELECT COUNT(*) FROM dbo.customers) = 5 THEN 1 ELSE 0 END);

INSERT @checks VALUES (N'13 - Giu nguyen 9 bang / 71 cot', CASE WHEN
    (SELECT COUNT(*) FROM sys.tables WHERE is_ms_shipped = 0) = 9
    AND (SELECT COUNT(*) FROM sys.columns WHERE object_id IN
        (SELECT object_id FROM sys.tables WHERE is_ms_shipped = 0)) = 71 THEN 1 ELSE 0 END);

SELECT test_id, test_name, CASE WHEN passed = 1 THEN 'PASS' ELSE 'FAIL' END AS result FROM @checks ORDER BY test_id;
SELECT COUNT(*) AS total_checks, SUM(CONVERT(INT, passed)) AS passed,
    SUM(CASE WHEN passed = 0 THEN 1 ELSE 0 END) AS failed, @@TRANCOUNT AS open_transactions FROM @checks;
IF EXISTS (SELECT 1 FROM @violations) SELECT * FROM @violations;
IF EXISTS (SELECT 1 FROM @checks WHERE passed = 0)
    THROW 54102, N'B04 tests FAILED: xem cac dong FAIL.', 1;

-- Hien thi du lieu de nghiem thu; khong in hash/mat khau.
SELECT admin_id, username, is_active FROM dbo.admins;
SELECT service_code, name, base_fee, extra_kg_fee, surcharge_amount, surcharge_threshold_kg, max_weight_kg FROM dbo.service_types ORDER BY service_code;
SELECT customer_id, name, phone, email, address, is_active, created_at FROM dbo.customers ORDER BY customer_id;
SELECT s.shipper_id, s.name, s.service_area, s.work_status, s.max_active_shipments, s.vehicle_id, v.plate_number, v.vehicle_type, v.capacity_kg
FROM dbo.shippers s LEFT JOIN dbo.vehicles v ON v.vehicle_id = s.vehicle_id ORDER BY s.shipper_id;
PRINT N'PASS: 13 kiem tra du lieu B04; khong thay doi du lieu; BCrypt checkpw va rollback xem bao cao.';
