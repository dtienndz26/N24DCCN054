/*
 * Courier Management System v1.3 - Implementation Plan v1.0 - B04
 * Chay TOAN BO file sau 01_schema.sql tren database MOI, ca 9 bang TRONG.
 * Chi seed admins/service_types/customers/vehicles/shippers (1/3/5/3/4 dong).
 * Khong seed shipments/assignments/tracking_logs/payments; khong doi schema.
 * Khong idempotent: lan chay thu hai se bi tu choi, khong ghi de/chen them.
 * Khong tu CREATE DATABASE/USE/DROP. Chon DB moi rieng trong SSMS.
 * Khong chay tren CourierManagementDB hoac database kiem thu B03 da co.
 * File UTF-8; chuoi tieng Viet dung N'...'. sqlcmd: them -f 65001.
 * Mot batch, khong GO; mot transaction cho toan bo du lieu mau.
 * Tai khoan demo: admin_demo. Chi luu BCrypt hash, khong ghi mat khau ro.
 * Hash tao/kiem chung bang pyca/bcrypt 5.0.0, prefix 2b, cost 12, salt ngau nhien.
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

IF DB_NAME() IN (N'master', N'model', N'msdb', N'tempdb', N'CourierManagementDB')
    OR DB_NAME() LIKE N'CourierManagement[_]B03[_]%'
    THROW 54001, N'B04: Chi chay tren database moi rieng; khong dung database chinh/he thong/B03.', 1;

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
    VALUES ('admin_demo', '$2b$12$0tqMYObvO.SPATXp8qByW.Yp6KCnYO31RMVXFGh3JBwWrGlCO2R9.', 1);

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

    -- Ba loai xe deu hoat dong de san sang demo dieu phoi o giai doan sau.
    INSERT INTO dbo.vehicles (plate_number, vehicle_type, capacity_kg, status)
    VALUES
        ('59A1-123.45', 'MOTORBIKE',   50.00, 'ACTIVE'),
        ('51D-234.56',  'VAN',       500.00, 'ACTIVE'),
        ('51C-345.67',  'TRUCK',    1500.00, 'ACTIVE');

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

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0
        ROLLBACK TRANSACTION;
    THROW;
END CATCH;

PRINT N'B04: Da seed 1 Admin, 3 dich vu, 5 khach hang, 3 xe, 4 shipper. Bon bang nghiep vu van trong.';
