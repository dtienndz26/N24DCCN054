/*
 * Courier Management System v1.3 - Implementation Plan v1.0 - B02
 * Microsoft SQL Server (T-SQL), SQL Server 2012 tro len.
 *
 * Nguon: docs/erd/relational-model.md,
 *        docs/design/data-dictionary.md, docs/design/decisions.md.
 * Pham vi: 9 bang, 71 cot; kieu/NULL/IDENTITY/computed/DEFAULT da chot.
 * B03 CHUA THUC HIEN: PK, FK, CHECK, UNIQUE, index va test du lieu sai.
 * DEFAULT duoc khai bao tai B02 theo tu dien; khong thay the CHECK.
 * B04 CHUA THUC HIEN: khong INSERT du lieu mau/tai khoan/dich vu.
 *
 * Cach chay: mo cua so query moi, chon database du an TRONG trong SSMS,
 * roi chay TOAN BO file. Khong chay trong transaction cua lenh khac.
 * Khong tu tao/chuyen database, khong DROP/ALTER bang cu, khong seed.
 * File dung mot batch, khong co GO; khong chay tung doan CREATE TABLE.
 * Thoi gian mac dinh lay tu SQL Server; server demo phai dung UTC+7.
 * Da doi chieu tinh; CHUA chay thu tren SQL Server trong moi truong nay.
 */

SET NOCOUNT ON;
SET ANSI_NULLS ON;
SET QUOTED_IDENTIFIER ON;
SET ANSI_PADDING ON;
SET ANSI_WARNINGS ON;
SET ARITHABORT ON;
SET CONCAT_NULL_YIELDS_NULL ON;
SET NUMERIC_ROUNDABORT OFF;

-- Tu choi transaction co san; RAISERROR khong ap dung XACT_ABORT cua caller.
IF @@TRANCOUNT <> 0
BEGIN
    RAISERROR(N'B02: Hay chay file trong cua so query moi, khong co transaction dang mo.', 16, 1);
    RETURN;
END;

SET XACT_ABORT ON;

-- Tranh tao nham bang du an trong database he thong.
IF DB_NAME() IN (N'master', N'model', N'msdb', N'tempdb')
BEGIN
    THROW 50001, N'B02: Hay chon database du an trong, khong dung database he thong.', 1;
END;

-- Dung toan bo neu co doi tuong trung ten, khong bo qua tung bang/ghi de.
IF EXISTS
(
    SELECT 1
    FROM sys.objects AS o
    WHERE o.schema_id = SCHEMA_ID(N'dbo')
      AND o.name IN
      (
          N'admins', N'customers', N'vehicles', N'service_types', N'shippers',
          N'shipments', N'assignments', N'tracking_logs', N'payments'
      )
)
BEGIN
    THROW 50002, N'B02: Da co doi tuong du an trong dbo. Dung lai de kiem tra, khong ghi de.', 1;
END;

BEGIN TRY
    BEGIN TRANSACTION;

    -- 1. admins: 4 cot. PK/UNIQUE se bo sung o B03.
    CREATE TABLE dbo.admins
    (
        admin_id       INT IDENTITY(1,1) NOT NULL,
        username       VARCHAR(50) NOT NULL,
        password_hash  VARCHAR(255) NOT NULL,
        is_active      BIT NOT NULL
            CONSTRAINT DF_admins_is_active DEFAULT (1)
    );

    -- 2. customers: 7 cot. Phone khong tu duoc coi la UNIQUE.
    CREATE TABLE dbo.customers
    (
        customer_id  INT IDENTITY(1,1) NOT NULL,
        name         NVARCHAR(100) NOT NULL,
        phone        VARCHAR(20) NOT NULL,
        email        VARCHAR(150) NULL,
        address      NVARCHAR(255) NOT NULL,
        is_active    BIT NOT NULL
            CONSTRAINT DF_customers_is_active DEFAULT (1),
        created_at   DATETIME2(0) NOT NULL
            CONSTRAINT DF_customers_created_at DEFAULT (SYSDATETIME())
    );

    -- 3. vehicles: 5 cot. Khong them current_shipper_id.
    CREATE TABLE dbo.vehicles
    (
        vehicle_id    INT IDENTITY(1,1) NOT NULL,
        plate_number  VARCHAR(20) NOT NULL,
        vehicle_type  VARCHAR(16) NOT NULL,
        capacity_kg   DECIMAL(8,2) NOT NULL,
        status        VARCHAR(16) NOT NULL
    );

    -- 4. service_types: 9 cot. Khong seed/calculate phi trong file nay.
    CREATE TABLE dbo.service_types
    (
        service_type_id         INT IDENTITY(1,1) NOT NULL,
        service_code            VARCHAR(20) NOT NULL,
        name                    NVARCHAR(50) NOT NULL,
        base_fee                DECIMAL(12,0) NOT NULL,
        extra_kg_fee            DECIMAL(12,0) NOT NULL,
        surcharge_amount        DECIMAL(12,0) NOT NULL
            CONSTRAINT DF_service_types_surcharge_amount DEFAULT (0),
        surcharge_threshold_kg  DECIMAL(8,2) NULL,
        max_weight_kg           DECIMAL(8,2) NOT NULL,
        is_active               BIT NOT NULL
            CONSTRAINT DF_service_types_is_active DEFAULT (1)
    );

    -- 5. shippers: 7 cot. vehicle_id la xe hien tai, cho phep chua gan xe.
    CREATE TABLE dbo.shippers
    (
        shipper_id            INT IDENTITY(1,1) NOT NULL,
        name                  NVARCHAR(100) NOT NULL,
        phone                 VARCHAR(20) NOT NULL,
        service_area          NVARCHAR(100) NULL,
        work_status           VARCHAR(16) NOT NULL,
        max_active_shipments  INT NOT NULL,
        vehicle_id            INT NULL
    );

    -- 6. shipments: 15 cot, bao gom tracking_code computed theo Q02.
    CREATE TABLE dbo.shipments
    (
        shipment_id         INT IDENTITY(1,1) NOT NULL,
        -- CAST ngoai co dinh kieu VARCHAR(20), giu du chu so INT, VD123.
        -- N* trong tu dien khong phai lenh NOT NULL thu cong cho computed.
        -- Khong PERSISTED; metadata can xac minh local, UNIQUE thuoc B03.
        tracking_code AS
            (CONVERT(VARCHAR(20), 'VD' + CONVERT(VARCHAR(11), shipment_id))),
        sender_customer_id  INT NOT NULL,
        recipient_name      NVARCHAR(100) NOT NULL,
        recipient_phone     VARCHAR(20) NOT NULL,
        pickup_address      NVARCHAR(255) NOT NULL,
        delivery_address    NVARCHAR(255) NOT NULL,
        goods_description   NVARCHAR(255) NOT NULL,
        weight_kg           DECIMAL(8,2) NOT NULL,
        service_type_id     INT NOT NULL,
        shipping_fee        DECIMAL(12,0) NOT NULL,
        cod_amount          DECIMAL(12,0) NOT NULL
            CONSTRAINT DF_shipments_cod_amount DEFAULT (0),
        status              VARCHAR(20) NOT NULL
            CONSTRAINT DF_shipments_status DEFAULT ('CHO_PHAN_CONG'),
        notes               NVARCHAR(500) NULL,
        created_at          DATETIME2(0) NOT NULL
            CONSTRAINT DF_shipments_created_at DEFAULT (SYSDATETIME())
    );

    -- 7. assignments: 8 cot. vehicle_id luu xe lich su, khong thay the xe hien tai.
    CREATE TABLE dbo.assignments
    (
        assignment_id  INT IDENTITY(1,1) NOT NULL,
        shipment_id    INT NOT NULL,
        shipper_id     INT NOT NULL,
        vehicle_id     INT NOT NULL,
        assigned_at    DATETIME2(0) NOT NULL
            CONSTRAINT DF_assignments_assigned_at DEFAULT (SYSDATETIME()),
        ended_at       DATETIME2(0) NULL,
        status         VARCHAR(12) NOT NULL,
        end_reason     VARCHAR(16) NULL
    );

    -- 8. tracking_logs: 7 cot. old_status NULL danh cho log tao don.
    CREATE TABLE dbo.tracking_logs
    (
        tracking_id  INT IDENTITY(1,1) NOT NULL,
        shipment_id  INT NOT NULL,
        old_status   VARCHAR(20) NULL,
        new_status   VARCHAR(20) NOT NULL,
        note         NVARCHAR(500) NULL,
        changed_at   DATETIME2(0) NOT NULL
            CONSTRAINT DF_tracking_logs_changed_at DEFAULT (SYSDATETIME()),
        admin_id     INT NOT NULL
    );

    -- 9. payments: 9 cot. B03 moi ap dieu kien assignment theo loai giao dich.
    CREATE TABLE dbo.payments
    (
        payment_id        INT IDENTITY(1,1) NOT NULL,
        shipment_id       INT NOT NULL,
        assignment_id     INT NULL,
        transaction_type  VARCHAR(20) NOT NULL,
        amount            DECIMAL(12,0) NOT NULL,
        payment_method    VARCHAR(20) NOT NULL,
        reference_code    NVARCHAR(100) NULL,
        recorded_at       DATETIME2(0) NOT NULL
            CONSTRAINT DF_payments_recorded_at DEFAULT (SYSDATETIME()),
        admin_id          INT NOT NULL
    );

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0
        ROLLBACK TRANSACTION;

    THROW;
END CATCH;

PRINT N'B02: Da tao 9 bang / 71 cot. Chua co rang buoc B03 va du lieu mau B04.';
