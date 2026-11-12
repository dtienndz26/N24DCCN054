/*
 * Courier Management System v1.3 - Implementation Plan v1.0 - B02+B03
 * Microsoft SQL Server (T-SQL), SQL Server 2012 tro len.
 *
 * Nguon: docs/erd/relational-model.md,
 *        docs/design/data-dictionary.md, docs/design/decisions.md.
 * Pham vi: 9 bang, 71 cot; kieu/NULL/IDENTITY/computed/DEFAULT da chot.
 * B03: PK, FK NO ACTION, CHECK, UNIQUE va index theo D03/D04.
 * DEFAULT duoc khai bao tai B02 theo tu dien; khong thay the CHECK.
 * B04 CHUA THUC HIEN: khong INSERT du lieu mau/tai khoan/dich vu.
 *
 * Cach chay: mo cua so query moi, chon database du an TRONG trong SSMS,
 * roi chay TOAN BO file. Khong chay trong transaction cua lenh khac.
 * Khong tu tao/chuyen database, khong DROP/sua bang co san, khong seed.
 * File dung mot batch, khong co GO; khong chay tung doan CREATE TABLE.
 * Thoi gian mac dinh lay tu SQL Server; server demo phai dung UTC+7.
 * Kiem thu/rang gioi Service: docs/planning/B03_CONSTRAINTS_NOTES.md.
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

    -- 1. admins: 4 cot. Cac rang buoc B03 duoc them sau CREATE TABLE.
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
        -- Khong PERSISTED; UNIQUE thong thuong duoc them o phan B03.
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

    -- 9. payments: 9 cot. B03 ap dieu kien assignment theo loai giao dich.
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

    -- B03: chi bo sung rang buoc/index; giu nguyen 71 cot cua B02.
    ALTER TABLE dbo.admins ADD CONSTRAINT PK_admins PRIMARY KEY (admin_id);
    ALTER TABLE dbo.customers ADD CONSTRAINT PK_customers PRIMARY KEY (customer_id);
    ALTER TABLE dbo.vehicles ADD CONSTRAINT PK_vehicles PRIMARY KEY (vehicle_id);
    ALTER TABLE dbo.service_types ADD CONSTRAINT PK_service_types PRIMARY KEY (service_type_id);
    ALTER TABLE dbo.shippers ADD CONSTRAINT PK_shippers PRIMARY KEY (shipper_id);
    ALTER TABLE dbo.shipments ADD CONSTRAINT PK_shipments PRIMARY KEY (shipment_id);
    ALTER TABLE dbo.assignments ADD CONSTRAINT PK_assignments PRIMARY KEY (assignment_id);
    ALTER TABLE dbo.tracking_logs ADD CONSTRAINT PK_tracking_logs PRIMARY KEY (tracking_id);
    ALTER TABLE dbo.payments ADD CONSTRAINT PK_payments PRIMARY KEY (payment_id);

    ALTER TABLE dbo.admins ADD CONSTRAINT UQ_admins_username UNIQUE (username);
    ALTER TABLE dbo.vehicles ADD CONSTRAINT UQ_vehicles_plate_number UNIQUE (plate_number);
    ALTER TABLE dbo.service_types ADD CONSTRAINT UQ_service_types_service_code UNIQUE (service_code);
    ALTER TABLE dbo.service_types ADD CONSTRAINT UQ_service_types_name UNIQUE (name);
    ALTER TABLE dbo.shipments ADD CONSTRAINT UQ_shipments_tracking_code UNIQUE (tracking_code);
    ALTER TABLE dbo.assignments ADD CONSTRAINT UQ_assignments_assignment_shipment
        UNIQUE (assignment_id, shipment_id);
    ALTER TABLE dbo.payments ADD CONSTRAINT UQ_payments_shipment_type
        UNIQUE (shipment_id, transaction_type);

    -- FK rieng shipment cua payments van can khi assignment_id IS NULL.
    -- FK assignment_id don la du thua: FK ghep da bao ve ca hai cot.
    ALTER TABLE dbo.shippers WITH CHECK ADD CONSTRAINT FK_shippers_vehicle
        FOREIGN KEY (vehicle_id) REFERENCES dbo.vehicles (vehicle_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
    ALTER TABLE dbo.shipments WITH CHECK ADD CONSTRAINT FK_shipments_customer
        FOREIGN KEY (sender_customer_id) REFERENCES dbo.customers (customer_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
    ALTER TABLE dbo.shipments WITH CHECK ADD CONSTRAINT FK_shipments_service_type
        FOREIGN KEY (service_type_id) REFERENCES dbo.service_types (service_type_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
    ALTER TABLE dbo.assignments WITH CHECK ADD CONSTRAINT FK_assignments_shipment
        FOREIGN KEY (shipment_id) REFERENCES dbo.shipments (shipment_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
    ALTER TABLE dbo.assignments WITH CHECK ADD CONSTRAINT FK_assignments_shipper
        FOREIGN KEY (shipper_id) REFERENCES dbo.shippers (shipper_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
    ALTER TABLE dbo.assignments WITH CHECK ADD CONSTRAINT FK_assignments_vehicle
        FOREIGN KEY (vehicle_id) REFERENCES dbo.vehicles (vehicle_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
    ALTER TABLE dbo.tracking_logs WITH CHECK ADD CONSTRAINT FK_tracking_logs_shipment
        FOREIGN KEY (shipment_id) REFERENCES dbo.shipments (shipment_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
    ALTER TABLE dbo.tracking_logs WITH CHECK ADD CONSTRAINT FK_tracking_logs_admin
        FOREIGN KEY (admin_id) REFERENCES dbo.admins (admin_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
    ALTER TABLE dbo.payments WITH CHECK ADD CONSTRAINT FK_payments_shipment
        FOREIGN KEY (shipment_id) REFERENCES dbo.shipments (shipment_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
    ALTER TABLE dbo.payments WITH CHECK ADD CONSTRAINT FK_payments_admin
        FOREIGN KEY (admin_id) REFERENCES dbo.admins (admin_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;
    ALTER TABLE dbo.payments WITH CHECK ADD CONSTRAINT FK_payments_assignment_shipment
        FOREIGN KEY (assignment_id, shipment_id)
        REFERENCES dbo.assignments (assignment_id, shipment_id)
        ON DELETE NO ACTION ON UPDATE NO ACTION;

    ALTER TABLE dbo.customers WITH CHECK ADD CONSTRAINT CK_customers_required_text
        CHECK (LEN(LTRIM(RTRIM(name))) > 0 AND LEN(LTRIM(RTRIM(phone))) > 0
            AND LEN(LTRIM(RTRIM(address))) > 0);
    ALTER TABLE dbo.shippers WITH CHECK ADD CONSTRAINT CK_shippers_required_text
        CHECK (LEN(LTRIM(RTRIM(name))) > 0 AND LEN(LTRIM(RTRIM(phone))) > 0);
    ALTER TABLE dbo.shipments WITH CHECK ADD CONSTRAINT CK_shipments_required_text
        CHECK (LEN(LTRIM(RTRIM(recipient_name))) > 0
            AND LEN(LTRIM(RTRIM(recipient_phone))) > 0
            AND LEN(LTRIM(RTRIM(pickup_address))) > 0
            AND LEN(LTRIM(RTRIM(delivery_address))) > 0
            AND LEN(LTRIM(RTRIM(goods_description))) > 0);

    ALTER TABLE dbo.vehicles WITH CHECK ADD CONSTRAINT CK_vehicles_type
        CHECK (vehicle_type IN ('MOTORBIKE', 'VAN', 'TRUCK'));
    ALTER TABLE dbo.vehicles WITH CHECK ADD CONSTRAINT CK_vehicles_capacity
        CHECK (capacity_kg > 0);
    ALTER TABLE dbo.vehicles WITH CHECK ADD CONSTRAINT CK_vehicles_status
        CHECK (status IN ('ACTIVE', 'MAINTENANCE', 'INACTIVE'));
    ALTER TABLE dbo.shippers WITH CHECK ADD CONSTRAINT CK_shippers_work_status
        CHECK (work_status IN ('ACTIVE', 'ON_LEAVE'));
    ALTER TABLE dbo.shippers WITH CHECK ADD CONSTRAINT CK_shippers_max_active
        CHECK (max_active_shipments >= 1);
    ALTER TABLE dbo.service_types WITH CHECK ADD CONSTRAINT CK_service_types_code
        CHECK (service_code IN ('STANDARD', 'EXPRESS', 'SAME_DAY'));
    ALTER TABLE dbo.service_types WITH CHECK ADD CONSTRAINT CK_service_types_base_fee CHECK (base_fee > 0);
    ALTER TABLE dbo.service_types WITH CHECK ADD CONSTRAINT CK_service_types_extra_fee CHECK (extra_kg_fee >= 0);
    ALTER TABLE dbo.service_types WITH CHECK ADD CONSTRAINT CK_service_types_surcharge CHECK (surcharge_amount >= 0);
    ALTER TABLE dbo.service_types WITH CHECK ADD CONSTRAINT CK_service_types_threshold
        CHECK (surcharge_threshold_kg IS NULL OR surcharge_threshold_kg > 0);
    ALTER TABLE dbo.service_types WITH CHECK ADD CONSTRAINT CK_service_types_max_weight CHECK (max_weight_kg > 0);
    ALTER TABLE dbo.shipments WITH CHECK ADD CONSTRAINT CK_shipments_weight CHECK (weight_kg > 0);
    ALTER TABLE dbo.shipments WITH CHECK ADD CONSTRAINT CK_shipments_shipping_fee CHECK (shipping_fee > 0);
    ALTER TABLE dbo.shipments WITH CHECK ADD CONSTRAINT CK_shipments_cod_amount CHECK (cod_amount >= 0);
    ALTER TABLE dbo.shipments WITH CHECK ADD CONSTRAINT CK_shipments_status
        CHECK (status IN ('CHO_PHAN_CONG', 'DA_PHAN_CONG', 'DA_LAY_HANG', 'DANG_GIAO',
            'DA_GIAO', 'GIAO_THAT_BAI', 'CHO_HOAN_HANG', 'DA_HOAN_HANG', 'DA_HUY'));

    -- IS NOT NULL la bat buoc: IN(NULL) cho UNKNOWN, CHECK khong tu choi UNKNOWN.
    ALTER TABLE dbo.assignments WITH CHECK ADD CONSTRAINT CK_assignments_lifecycle CHECK
    (
        (status = 'ACTIVE' AND ended_at IS NULL AND end_reason IS NULL)
        OR (status = 'CLOSED' AND ended_at IS NOT NULL AND end_reason IS NOT NULL
            AND end_reason IN ('UNASSIGNED', 'CANCELED'))
        OR (status = 'COMPLETED' AND ended_at IS NOT NULL AND end_reason IS NOT NULL
            AND end_reason IN ('DELIVERED', 'RETURNED'))
    );
    ALTER TABLE dbo.assignments WITH CHECK ADD CONSTRAINT CK_assignments_time
        CHECK (ended_at IS NULL OR ended_at >= assigned_at);
    ALTER TABLE dbo.tracking_logs WITH CHECK ADD CONSTRAINT CK_tracking_logs_old_status
        CHECK (old_status IS NULL OR old_status IN ('CHO_PHAN_CONG', 'DA_PHAN_CONG',
            'DA_LAY_HANG', 'DANG_GIAO', 'DA_GIAO', 'GIAO_THAT_BAI',
            'CHO_HOAN_HANG', 'DA_HOAN_HANG', 'DA_HUY'));
    ALTER TABLE dbo.tracking_logs WITH CHECK ADD CONSTRAINT CK_tracking_logs_new_status
        CHECK (new_status IN ('CHO_PHAN_CONG', 'DA_PHAN_CONG', 'DA_LAY_HANG', 'DANG_GIAO',
            'DA_GIAO', 'GIAO_THAT_BAI', 'CHO_HOAN_HANG', 'DA_HOAN_HANG', 'DA_HUY'));
    -- Chi bao ve hinh dang mot log; ma tran chuyen/timeline thuoc TrackingService.
    ALTER TABLE dbo.tracking_logs WITH CHECK ADD CONSTRAINT CK_tracking_logs_event CHECK
    (
        (old_status IS NULL AND new_status = 'CHO_PHAN_CONG')
        OR (old_status IS NOT NULL AND old_status <> new_status)
    );
    ALTER TABLE dbo.payments WITH CHECK ADD CONSTRAINT CK_payments_transaction_type
        CHECK (transaction_type IN ('SHIPPING_FEE', 'COD_COLLECTED', 'COD_REMITTED'));
    ALTER TABLE dbo.payments WITH CHECK ADD CONSTRAINT CK_payments_amount CHECK (amount > 0);
    ALTER TABLE dbo.payments WITH CHECK ADD CONSTRAINT CK_payments_method
        CHECK (payment_method IN ('CASH', 'BANK_TRANSFER', 'E_WALLET'));
    ALTER TABLE dbo.payments WITH CHECK ADD CONSTRAINT CK_payments_assignment CHECK
    (
        (transaction_type = 'SHIPPING_FEE' AND assignment_id IS NULL)
        OR (transaction_type IN ('COD_COLLECTED', 'COD_REMITTED') AND assignment_id IS NOT NULL)
    );
    ALTER TABLE dbo.payments WITH CHECK ADD CONSTRAINT CK_payments_reference
        CHECK (payment_method = 'CASH'
            OR NULLIF(LTRIM(RTRIM(reference_code)), N'') IS NOT NULL);

    CREATE UNIQUE INDEX UX_assignments_active_shipment
        ON dbo.assignments (shipment_id) WHERE status = 'ACTIVE';
    CREATE UNIQUE INDEX UX_shippers_current_vehicle
        ON dbo.shippers (vehicle_id) WHERE vehicle_id IS NOT NULL;

    -- D04 muc 14: khong lap lai index cua PK/UQ, phone/reference khong UNIQUE.
    CREATE INDEX IX_shipments_status_created ON dbo.shipments (status, created_at);
    CREATE INDEX IX_assignments_shipper_status ON dbo.assignments (shipper_id, status);
    CREATE INDEX IX_assignments_vehicle_status ON dbo.assignments (vehicle_id, status);
    CREATE INDEX IX_tracking_logs_timeline ON dbo.tracking_logs (shipment_id, changed_at, tracking_id);
    CREATE INDEX IX_tracking_logs_status_changed ON dbo.tracking_logs (new_status, changed_at);
    CREATE INDEX IX_payments_type_recorded ON dbo.payments (transaction_type, recorded_at);
    CREATE INDEX IX_payments_assignment_type ON dbo.payments (assignment_id, transaction_type);
    CREATE INDEX IX_customers_phone ON dbo.customers (phone);

    COMMIT TRANSACTION;
END TRY
BEGIN CATCH
    IF XACT_STATE() <> 0
        ROLLBACK TRANSACTION;

    THROW;
END CATCH;

PRINT N'B02+B03: Da tao 9 bang / 71 cot cung rang buoc va index. Khong co du lieu mau B04.';
