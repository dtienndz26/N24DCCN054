/* B03 constraint tests - SSMS / sqlcmd; run the WHOLE file in a new query.
 * Only on a NEW, EMPTY test DB named CourierManagement_B03_Test_<suffix>.
 * First run sql/01_schema.sql there. Never run on CourierManagementDB.
 * No database creation/drop, no persistent fixtures, no B04 seed.
 * Every case starts its own transaction/fixture and ALWAYS rolls back.
 * IDENTITY counters can advance despite rollback; this is expected.
 * PASS for a negative case requires the expected SQL error AND object name.
 * Unexpected acceptance/error or fixture failure => FAIL + final THROW.
 * Tests exercise database constraints only, not Java Service workflows.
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
    RAISERROR(N'B03 tests require a new query with no open transaction.',16,1);
    RETURN;
END;
IF DB_NAME() NOT LIKE N'CourierManagement[_]B03[_]Test[_]%'
    THROW 51001, 'Select a separate CourierManagement_B03_Test_<suffix> database.', 1;

-- Metadata checks run before any test writes.
IF (SELECT COUNT(*) FROM sys.tables WHERE is_ms_shipped=0) <> 9
    OR (SELECT COUNT(*) FROM sys.columns c JOIN sys.tables t ON t.object_id=c.object_id WHERE t.is_ms_shipped=0) <> 71
    THROW 51002, 'Expected exactly 9 tables / 71 columns.', 1;
IF (SELECT COUNT(*) FROM sys.identity_columns WHERE object_id IN (SELECT object_id FROM sys.tables WHERE is_ms_shipped=0)) <> 9
    OR (SELECT COUNT(*) FROM sys.default_constraints) <> 11
    OR (SELECT COUNT(*) FROM sys.computed_columns) <> 1
    THROW 51002, 'B02 identity/default/computed counts differ.', 1;
IF (SELECT COUNT(*) FROM sys.key_constraints WHERE type='PK') <> 9
    OR (SELECT COUNT(*) FROM sys.key_constraints WHERE type='UQ') <> 7
    OR (SELECT COUNT(*) FROM sys.foreign_keys) <> 11
    OR (SELECT COUNT(*) FROM sys.check_constraints) <> 28
    THROW 51002, 'B03 constraint inventory differs.', 1;
IF EXISTS (SELECT 1 FROM sys.foreign_keys WHERE is_disabled=1 OR is_not_trusted=1
    OR delete_referential_action<>0 OR update_referential_action<>0)
    OR EXISTS (SELECT 1 FROM sys.check_constraints WHERE is_disabled=1 OR is_not_trusted=1)
    THROW 51002, 'Constraints must be trusted, enabled and NO ACTION.', 1;
IF (SELECT COUNT(*) FROM sys.indexes WHERE object_id IN (SELECT object_id FROM sys.tables WHERE is_ms_shipped=0) AND has_filter=1 AND is_unique=1 AND is_disabled=0) <> 2
    OR (SELECT COUNT(*) FROM sys.indexes WHERE object_id IN (SELECT object_id FROM sys.tables WHERE is_ms_shipped=0) AND is_unique=0 AND type=2 AND is_disabled=0) <> 8
    THROW 51002, 'Filtered / secondary index inventory differs.', 1;
IF NOT EXISTS (SELECT 1 FROM sys.indexes i JOIN sys.index_columns ic
    ON ic.object_id=i.object_id AND ic.index_id=i.index_id
    JOIN sys.columns c ON c.object_id=ic.object_id AND c.column_id=ic.column_id
    WHERE i.object_id=OBJECT_ID(N'dbo.shipments') AND i.name=N'UQ_shipments_tracking_code'
    AND i.is_unique=1 AND i.has_filter=0 AND i.is_disabled=0 AND ic.key_ordinal=1 AND c.name=N'tracking_code')
    THROW 51002, 'Computed tracking_code requires an ordinary UNIQUE index.', 1;
IF COLUMNPROPERTY(OBJECT_ID(N'dbo.shipments'),'tracking_code','IsDeterministic') <> 1
    OR COLUMNPROPERTY(OBJECT_ID(N'dbo.shipments'),'tracking_code','IsPrecise') <> 1
    THROW 51002, 'Computed tracking code must be deterministic and precise.', 1;
IF EXISTS (SELECT 1 FROM dbo.admins) OR EXISTS (SELECT 1 FROM dbo.customers)
    OR EXISTS (SELECT 1 FROM dbo.vehicles) OR EXISTS (SELECT 1 FROM dbo.service_types)
    OR EXISTS (SELECT 1 FROM dbo.shippers) OR EXISTS (SELECT 1 FROM dbo.shipments)
    OR EXISTS (SELECT 1 FROM dbo.assignments) OR EXISTS (SELECT 1 FROM dbo.tracking_logs)
    OR EXISTS (SELECT 1 FROM dbo.payments)
    THROW 51003, 'Test database must contain no business rows.', 1;

DECLARE @original_xact_abort bit=CASE WHEN (@@OPTIONS & 16384)=16384 THEN 1 ELSE 0 END;
-- Expected constraint errors must not doom the case transaction.
SET XACT_ABORT OFF;
DECLARE @cases TABLE (case_id int IDENTITY PRIMARY KEY, label nvarchar(200),
    command nvarchar(max), expected_error int, expected_object nvarchar(128));
DECLARE @results TABLE (case_id int, label nvarchar(200), result varchar(4),
    expected_error int, actual_error int, expected_object nvarchar(128), detail nvarchar(4000));

DECLARE @fixture nvarchar(max)=N'DECLARE @admin int, @customer int, @vehicle int, @vehicle2 int,
    @service int, @service2 int, @shipper int, @shipper2 int,
    @shipment int, @shipment2 int, @shipment3 int, @assignment int,
    @assignment2 int, @log int, @payment int;
INSERT dbo.admins(username,password_hash) VALUES (''b03_test_admin'',''test-only-not-a-login'');
SET @admin=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.customers(name,phone,address) VALUES (N''Khach kiem thu'',''0900000000'',N''Dia chi'');
SET @customer=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.vehicles(plate_number,vehicle_type,capacity_kg,status) VALUES (''B03-001'',''VAN'',100,''ACTIVE'');
SET @vehicle=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.vehicles(plate_number,vehicle_type,capacity_kg,status) VALUES (''B03-002'',''TRUCK'',200,''ACTIVE'');
SET @vehicle2=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.service_types(service_code,name,base_fee,extra_kg_fee,max_weight_kg)
VALUES (''STANDARD'',N''Test Standard'',25000,0,30);
SET @service=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.service_types(service_code,name,base_fee,extra_kg_fee,surcharge_threshold_kg,max_weight_kg)
VALUES (''EXPRESS'',N''Test Express'',35000,10000,3,20);
SET @service2=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.shippers(name,phone,work_status,max_active_shipments,vehicle_id)
VALUES (N''Shipper test'',''0900000001'',''ACTIVE'',10,@vehicle);
SET @shipper=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.shippers(name,phone,work_status,max_active_shipments)
VALUES (N''Shipper chua xe'',''0900000002'',''ON_LEAVE'',1);
SET @shipper2=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.shipments(sender_customer_id,recipient_name,recipient_phone,pickup_address,
    delivery_address,goods_description,weight_kg,service_type_id,shipping_fee,cod_amount,status)
VALUES (@customer,N''Nguoi nhan'',''0900000003'',N''Lay hang'',N''Giao hang'',N''Hang'',1,@service,25000,100000,''DA_GIAO'');
SET @shipment=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.shipments(sender_customer_id,recipient_name,recipient_phone,pickup_address,
    delivery_address,goods_description,weight_kg,service_type_id,shipping_fee,cod_amount,status)
VALUES (@customer,N''Nguoi nhan 2'',''0900000004'',N''Lay hang'',N''Giao hang'',N''Hang'',1,@service,25000,100000,''DA_PHAN_CONG'');
SET @shipment2=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.shipments(sender_customer_id,recipient_name,recipient_phone,pickup_address,
    delivery_address,goods_description,weight_kg,service_type_id,shipping_fee)
VALUES (@customer,N''Nguoi nhan 3'',''0900000005'',N''Lay hang'',N''Giao hang'',N''Hang'',0.01,@service,1);
SET @shipment3=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.assignments(shipment_id,shipper_id,vehicle_id,assigned_at,ended_at,status,end_reason)
VALUES (@shipment,@shipper,@vehicle,''20261112'',''20261112'',''COMPLETED'',''DELIVERED'');
SET @assignment=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.assignments(shipment_id,shipper_id,vehicle_id,status)
VALUES (@shipment2,@shipper,@vehicle,''ACTIVE'');
SET @assignment2=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.tracking_logs(shipment_id,old_status,new_status,admin_id)
VALUES (@shipment3,NULL,''CHO_PHAN_CONG'',@admin);
SET @log=CONVERT(int,SCOPE_IDENTITY());
INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,admin_id)
VALUES (@shipment,NULL,''SHIPPING_FEE'',25000,''CASH'',@admin);
SET @payment=CONVERT(int,SCOPE_IDENTITY());
SET @fixture_ready=1;
';

-- 001: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid fixture: all nine tables, IDs, defaults and computed code',N'
IF (SELECT tracking_code FROM dbo.shipments WHERE shipment_id=@shipment) <> ''VD''+CONVERT(varchar(11),@shipment)
    THROW 52000, ''Computed tracking code is incorrect.'', 1;
IF NOT EXISTS (SELECT 1 FROM dbo.shipments WHERE shipment_id=@shipment3 AND status=''CHO_PHAN_CONG''
    AND cod_amount=0 AND created_at IS NOT NULL) THROW 52000, ''Shipment defaults differ.'', 1;
IF NOT EXISTS (SELECT 1 FROM dbo.customers WHERE customer_id=@customer AND is_active=1 AND created_at IS NOT NULL)
    THROW 52000, ''Customer defaults differ.'', 1;
IF NOT EXISTS (SELECT 1 FROM dbo.service_types WHERE service_type_id=@service AND is_active=1
    AND surcharge_amount=0 AND surcharge_threshold_kg IS NULL) THROW 52000, ''Service defaults differ.'', 1;
IF NOT EXISTS (SELECT 1 FROM dbo.admins WHERE admin_id=@admin AND is_active=1)
    THROW 52000, ''Admin default differs.'', 1;
IF NOT EXISTS (SELECT 1 FROM dbo.assignments WHERE assignment_id=@assignment2 AND assigned_at IS NOT NULL)
    THROW 52000, ''Assignment timestamp missing.'', 1;
IF NOT EXISTS (SELECT 1 FROM dbo.tracking_logs WHERE tracking_id=@log AND changed_at IS NOT NULL)
    THROW 52000, ''Tracking timestamp missing.'', 1;
IF NOT EXISTS (SELECT 1 FROM dbo.payments WHERE payment_id=@payment AND recorded_at IS NOT NULL)
    THROW 52000, ''Payment timestamp missing.'', 1;',0,N'');

-- 002: expected REJECT 2627 / PK_admins
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'PK admins: duplicate ID',N'SET IDENTITY_INSERT dbo.admins ON;
BEGIN TRY
 INSERT dbo.admins(admin_id,username,password_hash) VALUES (@admin,''other_admin'',''test'');
 SET IDENTITY_INSERT dbo.admins OFF;
END TRY
BEGIN CATCH
 SET IDENTITY_INSERT dbo.admins OFF;
 THROW;
END CATCH;',2627,N'PK_admins');

-- 003: expected REJECT 2627 / PK_customers
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'PK customers: duplicate ID',N'SET IDENTITY_INSERT dbo.customers ON;
BEGIN TRY
 INSERT dbo.customers(customer_id,name,phone,address) VALUES (@customer,N''Other'',''0900000010'',N''Other'');
 SET IDENTITY_INSERT dbo.customers OFF;
END TRY
BEGIN CATCH
 SET IDENTITY_INSERT dbo.customers OFF;
 THROW;
END CATCH;',2627,N'PK_customers');

-- 004: expected REJECT 2627 / PK_vehicles
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'PK vehicles: duplicate ID',N'SET IDENTITY_INSERT dbo.vehicles ON;
BEGIN TRY
 INSERT dbo.vehicles(vehicle_id,plate_number,vehicle_type,capacity_kg,status) VALUES (@vehicle,''B03-003'',''VAN'',1,''ACTIVE'');
 SET IDENTITY_INSERT dbo.vehicles OFF;
END TRY
BEGIN CATCH
 SET IDENTITY_INSERT dbo.vehicles OFF;
 THROW;
END CATCH;',2627,N'PK_vehicles');

-- 005: expected REJECT 2627 / PK_service_types
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'PK service_types: duplicate ID',N'SET IDENTITY_INSERT dbo.service_types ON;
BEGIN TRY
 INSERT dbo.service_types(service_type_id,service_code,name,base_fee,extra_kg_fee,max_weight_kg) VALUES (@service,''SAME_DAY'',N''Other'',1,0,1);
 SET IDENTITY_INSERT dbo.service_types OFF;
END TRY
BEGIN CATCH
 SET IDENTITY_INSERT dbo.service_types OFF;
 THROW;
END CATCH;',2627,N'PK_service_types');

-- 006: expected REJECT 2627 / PK_shippers
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'PK shippers: duplicate ID',N'SET IDENTITY_INSERT dbo.shippers ON;
BEGIN TRY
 INSERT dbo.shippers(shipper_id,name,phone,work_status,max_active_shipments) VALUES (@shipper,N''Other'',''0900000010'',''ACTIVE'',1);
 SET IDENTITY_INSERT dbo.shippers OFF;
END TRY
BEGIN CATCH
 SET IDENTITY_INSERT dbo.shippers OFF;
 THROW;
END CATCH;',2627,N'PK_shippers');

-- 007: expected REJECT 2627 / PK_shipments
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'PK shipments: duplicate ID',N'SET IDENTITY_INSERT dbo.shipments ON;
BEGIN TRY
 INSERT dbo.shipments(shipment_id,sender_customer_id,recipient_name,recipient_phone,pickup_address,delivery_address,goods_description,weight_kg,service_type_id,shipping_fee) VALUES (@shipment,@customer,N''Other'',''0900000010'',N''P'',N''D'',N''G'',1,@service,1);
 SET IDENTITY_INSERT dbo.shipments OFF;
END TRY
BEGIN CATCH
 SET IDENTITY_INSERT dbo.shipments OFF;
 THROW;
END CATCH;',2627,N'PK_shipments');

-- 008: expected REJECT 2627 / PK_assignments
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'PK assignments: duplicate ID',N'SET IDENTITY_INSERT dbo.assignments ON;
BEGIN TRY
 INSERT dbo.assignments(assignment_id,shipment_id,shipper_id,vehicle_id,status) VALUES (@assignment,@shipment3,@shipper,@vehicle,''ACTIVE'');
 SET IDENTITY_INSERT dbo.assignments OFF;
END TRY
BEGIN CATCH
 SET IDENTITY_INSERT dbo.assignments OFF;
 THROW;
END CATCH;',2627,N'PK_assignments');

-- 009: expected REJECT 2627 / PK_tracking_logs
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'PK tracking_logs: duplicate ID',N'SET IDENTITY_INSERT dbo.tracking_logs ON;
BEGIN TRY
 INSERT dbo.tracking_logs(tracking_id,shipment_id,new_status,admin_id) VALUES (@log,@shipment3,''CHO_PHAN_CONG'',@admin);
 SET IDENTITY_INSERT dbo.tracking_logs OFF;
END TRY
BEGIN CATCH
 SET IDENTITY_INSERT dbo.tracking_logs OFF;
 THROW;
END CATCH;',2627,N'PK_tracking_logs');

-- 010: expected REJECT 2627 / PK_payments
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'PK payments: duplicate ID',N'SET IDENTITY_INSERT dbo.payments ON;
BEGIN TRY
 INSERT dbo.payments(payment_id,shipment_id,transaction_type,amount,payment_method,admin_id) VALUES (@payment,@shipment3,''SHIPPING_FEE'',1,''CASH'',@admin);
 SET IDENTITY_INSERT dbo.payments OFF;
END TRY
BEGIN CATCH
 SET IDENTITY_INSERT dbo.payments OFF;
 THROW;
END CATCH;',2627,N'PK_payments');

-- 011: expected REJECT 2627 / UQ_admins_username
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'UNIQUE admins.username',N'INSERT dbo.admins(username,password_hash) VALUES (''b03_test_admin'',''other'');',2627,N'UQ_admins_username');

-- 012: expected REJECT 2627 / UQ_vehicles_plate_number
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'UNIQUE vehicles.plate_number',N'UPDATE dbo.vehicles SET plate_number=''B03-001'' WHERE vehicle_id=@vehicle2;',2627,N'UQ_vehicles_plate_number');

-- 013: expected REJECT 2627 / UQ_service_types_service_code
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'UNIQUE service_types.service_code',N'UPDATE dbo.service_types SET service_code=''STANDARD'' WHERE service_type_id=@service2;',2627,N'UQ_service_types_service_code');

-- 014: expected REJECT 2627 / UQ_service_types_name
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'UNIQUE service_types.name',N'UPDATE dbo.service_types SET name=N''Test Standard'' WHERE service_type_id=@service2;',2627,N'UQ_service_types_name');

-- 015: expected REJECT 2627 / UQ_payments_shipment_type
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'UNIQUE payment shipment/type',N'INSERT dbo.payments(shipment_id,transaction_type,amount,payment_method,admin_id)
VALUES (@shipment,''SHIPPING_FEE'',25000,''CASH'',@admin);',2627,N'UQ_payments_shipment_type');

-- 016: expected REJECT 547 / FK_shippers_vehicle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shippers.vehicle_id rejects -1',N'UPDATE dbo.shippers SET vehicle_id=-1 WHERE shipper_id=@shipper;',547,N'FK_shippers_vehicle');

-- 017: expected REJECT 547 / FK_shipments_customer
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.sender_customer_id rejects -1',N'UPDATE dbo.shipments SET sender_customer_id=-1 WHERE shipment_id=@shipment;',547,N'FK_shipments_customer');

-- 018: expected REJECT 547 / FK_shipments_service_type
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.service_type_id rejects -1',N'UPDATE dbo.shipments SET service_type_id=-1 WHERE shipment_id=@shipment;',547,N'FK_shipments_service_type');

-- 019: expected REJECT 547 / FK_assignments_shipment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'assignments.shipment_id rejects -1',N'UPDATE dbo.assignments SET shipment_id=-1 WHERE assignment_id=@assignment;',547,N'FK_assignments_shipment');

-- 020: expected REJECT 547 / FK_assignments_shipper
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'assignments.shipper_id rejects -1',N'UPDATE dbo.assignments SET shipper_id=-1 WHERE assignment_id=@assignment;',547,N'FK_assignments_shipper');

-- 021: expected REJECT 547 / FK_assignments_vehicle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'assignments.vehicle_id rejects -1',N'UPDATE dbo.assignments SET vehicle_id=-1 WHERE assignment_id=@assignment;',547,N'FK_assignments_vehicle');

-- 022: expected REJECT 547 / FK_tracking_logs_shipment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'tracking_logs.shipment_id rejects -1',N'UPDATE dbo.tracking_logs SET shipment_id=-1 WHERE tracking_id=@log;',547,N'FK_tracking_logs_shipment');

-- 023: expected REJECT 547 / FK_tracking_logs_admin
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'tracking_logs.admin_id rejects -1',N'UPDATE dbo.tracking_logs SET admin_id=-1 WHERE tracking_id=@log;',547,N'FK_tracking_logs_admin');

-- 024: expected REJECT 547 / FK_payments_shipment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'payments.shipment_id rejects -1',N'UPDATE dbo.payments SET shipment_id=-1 WHERE payment_id=@payment;',547,N'FK_payments_shipment');

-- 025: expected REJECT 547 / FK_payments_admin
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'payments.admin_id rejects -1',N'UPDATE dbo.payments SET admin_id=-1 WHERE payment_id=@payment;',547,N'FK_payments_admin');

-- 026: expected REJECT 547 / FK_payments_assignment_shipment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Composite FK: nonexistent assignment',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,-1,''COD_COLLECTED'',100000,''CASH'',NULL,@admin);',547,N'FK_payments_assignment_shipment');

-- 027: expected REJECT 547 / FK_payments_assignment_shipment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Composite FK: COD_COLLECTED wrong shipment, both IDs exist',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment2,''COD_COLLECTED'',100000,''CASH'',NULL,@admin);',547,N'FK_payments_assignment_shipment');

-- 028: expected REJECT 547 / CK_payments_assignment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'COD_COLLECTED requires assignment (NULL trap)',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,NULL,''COD_COLLECTED'',100000,''CASH'',NULL,@admin);',547,N'CK_payments_assignment');

-- 029: expected REJECT 547 / FK_payments_assignment_shipment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Composite FK: COD_REMITTED wrong shipment, both IDs exist',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment2,''COD_REMITTED'',100000,''CASH'',NULL,@admin);',547,N'FK_payments_assignment_shipment');

-- 030: expected REJECT 547 / CK_payments_assignment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'COD_REMITTED requires assignment (NULL trap)',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,NULL,''COD_REMITTED'',100000,''CASH'',NULL,@admin);',547,N'CK_payments_assignment');

-- 031: expected REJECT 547 / CK_payments_assignment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'SHIPPING_FEE forbids assignment',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment2,@assignment2,''SHIPPING_FEE'',100000,''CASH'',NULL,@admin);',547,N'CK_payments_assignment');

-- 032: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid COD collection/remittance, same assignment, repeated reference',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''BANK_TRANSFER'',N''B03-REF'',@admin);INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_REMITTED'',100000,''E_WALLET'',N''B03-REF'',@admin);',0,N'');

-- 033: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid fee without any assignment',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment3,NULL,''SHIPPING_FEE'',1,''CASH'',NULL,@admin);',0,N'');

-- 034: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid CASH optional nonempty reference',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''CASH'',N''CASH-REF'',@admin);',0,N'');

-- 035: expected REJECT 2627 / UQ_payments_shipment_type
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Duplicate COD_COLLECTED',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''CASH'',NULL,@admin);INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''CASH'',NULL,@admin);',2627,N'UQ_payments_shipment_type');

-- 036: expected REJECT 2627 / UQ_payments_shipment_type
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Duplicate COD_REMITTED',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_REMITTED'',100000,''CASH'',NULL,@admin);INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_REMITTED'',100000,''CASH'',NULL,@admin);',2627,N'UQ_payments_shipment_type');

-- 037: expected REJECT 547 / FK_shipments_customer
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'NO ACTION blocks deleting referenced customer',N'DELETE dbo.customers WHERE customer_id=@customer;',547,N'FK_shipments_customer');

-- 038: expected REJECT 547 / FK_payments_assignment_shipment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'NO ACTION blocks deleting COD assignment',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''CASH'',NULL,@admin);DELETE dbo.assignments WHERE assignment_id=@assignment;',547,N'FK_payments_assignment_shipment');

-- 039: expected REJECT 547 / FK_payments_assignment_shipment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'NO ACTION blocks changing referenced assignment shipment',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''CASH'',NULL,@admin);UPDATE dbo.assignments SET shipment_id=@shipment3 WHERE assignment_id=@assignment;',547,N'FK_payments_assignment_shipment');

-- 040: expected REJECT 2601 / UX_assignments_active_shipment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Filtered index rejects second ACTIVE insert',N'INSERT dbo.assignments(shipment_id,shipper_id,vehicle_id,status)
VALUES (@shipment2,@shipper,@vehicle,''ACTIVE'');',2601,N'UX_assignments_active_shipment');

-- 041: expected REJECT 2601 / UX_assignments_active_shipment
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Filtered index rejects reactivating historical assignment',N'INSERT dbo.assignments(shipment_id,shipper_id,vehicle_id,assigned_at,ended_at,status,end_reason)
VALUES (@shipment2,@shipper,@vehicle,''20261112'',''20261112'',''CLOSED'',''UNASSIGNED'');
UPDATE dbo.assignments SET status=''ACTIVE'',ended_at=NULL,end_reason=NULL WHERE assignment_id=CONVERT(int,SCOPE_IDENTITY());',2601,N'UX_assignments_active_shipment');

-- 042: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Filtered index allows many closed histories and new ACTIVE after closing',N'
UPDATE dbo.assignments SET status=''CLOSED'',end_reason=''UNASSIGNED'',ended_at=assigned_at WHERE assignment_id=@assignment2;
INSERT dbo.assignments(shipment_id,shipper_id,vehicle_id,assigned_at,ended_at,status,end_reason)
VALUES (@shipment2,@shipper,@vehicle,''20261112'',''20261112'',''CLOSED'',''CANCELED'');
INSERT dbo.assignments(shipment_id,shipper_id,vehicle_id,status) VALUES (@shipment2,@shipper,@vehicle,''ACTIVE'');',0,N'');

-- 043: expected REJECT 2601 / UX_shippers_current_vehicle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Filtered vehicle index rejects duplicate UPDATE',N'UPDATE dbo.shippers SET vehicle_id=@vehicle WHERE shipper_id=@shipper2;',2601,N'UX_shippers_current_vehicle');

-- 044: expected REJECT 2601 / UX_shippers_current_vehicle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Filtered vehicle index rejects duplicate INSERT',N'INSERT dbo.shippers(name,phone,work_status,max_active_shipments,vehicle_id) VALUES (N''Other'',''0900000099'',''ACTIVE'',1,@vehicle);',2601,N'UX_shippers_current_vehicle');

-- 045: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Filtered vehicle index allows multiple NULL and reassignment',N'INSERT dbo.shippers(name,phone,work_status,max_active_shipments)
VALUES (N''Other'',''0900000099'',''ACTIVE'',1);
UPDATE dbo.shippers SET vehicle_id=NULL WHERE shipper_id=@shipper;
UPDATE dbo.shippers SET vehicle_id=@vehicle WHERE shipper_id=@shipper2;',0,N'');

-- 046: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Customer phone is not unique',N'INSERT dbo.customers(name,phone,address) VALUES (N''Other'',''0900000000'',N''Other'');',0,N'');

-- 047: expected REJECT 547 / CK_vehicles_capacity
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'vehicles.capacity_kg rejects 0',N'UPDATE dbo.vehicles SET capacity_kg=0 WHERE vehicle_id=@vehicle;',547,N'CK_vehicles_capacity');

-- 048: expected REJECT 547 / CK_vehicles_capacity
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'vehicles.capacity_kg rejects -1',N'UPDATE dbo.vehicles SET capacity_kg=-1 WHERE vehicle_id=@vehicle;',547,N'CK_vehicles_capacity');

-- 049: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary vehicles.capacity_kg',N'UPDATE dbo.vehicles SET capacity_kg=0.01 WHERE vehicle_id=@vehicle;',0,N'');

-- 050: expected REJECT 547 / CK_shippers_max_active
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shippers.max_active_shipments rejects 0',N'UPDATE dbo.shippers SET max_active_shipments=0 WHERE shipper_id=@shipper;',547,N'CK_shippers_max_active');

-- 051: expected REJECT 547 / CK_shippers_max_active
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shippers.max_active_shipments rejects -1',N'UPDATE dbo.shippers SET max_active_shipments=-1 WHERE shipper_id=@shipper;',547,N'CK_shippers_max_active');

-- 052: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary shippers.max_active_shipments',N'UPDATE dbo.shippers SET max_active_shipments=1 WHERE shipper_id=@shipper;',0,N'');

-- 053: expected REJECT 547 / CK_service_types_base_fee
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'service_types.base_fee rejects 0',N'UPDATE dbo.service_types SET base_fee=0 WHERE service_type_id=@service;',547,N'CK_service_types_base_fee');

-- 054: expected REJECT 547 / CK_service_types_base_fee
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'service_types.base_fee rejects -1',N'UPDATE dbo.service_types SET base_fee=-1 WHERE service_type_id=@service;',547,N'CK_service_types_base_fee');

-- 055: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary service_types.base_fee',N'UPDATE dbo.service_types SET base_fee=1 WHERE service_type_id=@service;',0,N'');

-- 056: expected REJECT 547 / CK_service_types_extra_fee
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'service_types.extra_kg_fee rejects -1',N'UPDATE dbo.service_types SET extra_kg_fee=-1 WHERE service_type_id=@service;',547,N'CK_service_types_extra_fee');

-- 057: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary service_types.extra_kg_fee',N'UPDATE dbo.service_types SET extra_kg_fee=0 WHERE service_type_id=@service;',0,N'');

-- 058: expected REJECT 547 / CK_service_types_surcharge
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'service_types.surcharge_amount rejects -1',N'UPDATE dbo.service_types SET surcharge_amount=-1 WHERE service_type_id=@service;',547,N'CK_service_types_surcharge');

-- 059: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary service_types.surcharge_amount',N'UPDATE dbo.service_types SET surcharge_amount=0 WHERE service_type_id=@service;',0,N'');

-- 060: expected REJECT 547 / CK_service_types_threshold
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'service_types.surcharge_threshold_kg rejects 0',N'UPDATE dbo.service_types SET surcharge_threshold_kg=0 WHERE service_type_id=@service;',547,N'CK_service_types_threshold');

-- 061: expected REJECT 547 / CK_service_types_threshold
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'service_types.surcharge_threshold_kg rejects -1',N'UPDATE dbo.service_types SET surcharge_threshold_kg=-1 WHERE service_type_id=@service;',547,N'CK_service_types_threshold');

-- 062: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary service_types.surcharge_threshold_kg',N'UPDATE dbo.service_types SET surcharge_threshold_kg=0.01 WHERE service_type_id=@service;',0,N'');

-- 063: expected REJECT 547 / CK_service_types_max_weight
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'service_types.max_weight_kg rejects 0',N'UPDATE dbo.service_types SET max_weight_kg=0 WHERE service_type_id=@service;',547,N'CK_service_types_max_weight');

-- 064: expected REJECT 547 / CK_service_types_max_weight
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'service_types.max_weight_kg rejects -1',N'UPDATE dbo.service_types SET max_weight_kg=-1 WHERE service_type_id=@service;',547,N'CK_service_types_max_weight');

-- 065: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary service_types.max_weight_kg',N'UPDATE dbo.service_types SET max_weight_kg=0.01 WHERE service_type_id=@service;',0,N'');

-- 066: expected REJECT 547 / CK_shipments_weight
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.weight_kg rejects 0',N'UPDATE dbo.shipments SET weight_kg=0 WHERE shipment_id=@shipment;',547,N'CK_shipments_weight');

-- 067: expected REJECT 547 / CK_shipments_weight
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.weight_kg rejects -1',N'UPDATE dbo.shipments SET weight_kg=-1 WHERE shipment_id=@shipment;',547,N'CK_shipments_weight');

-- 068: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary shipments.weight_kg',N'UPDATE dbo.shipments SET weight_kg=0.01 WHERE shipment_id=@shipment;',0,N'');

-- 069: expected REJECT 547 / CK_shipments_shipping_fee
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.shipping_fee rejects 0',N'UPDATE dbo.shipments SET shipping_fee=0 WHERE shipment_id=@shipment;',547,N'CK_shipments_shipping_fee');

-- 070: expected REJECT 547 / CK_shipments_shipping_fee
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.shipping_fee rejects -1',N'UPDATE dbo.shipments SET shipping_fee=-1 WHERE shipment_id=@shipment;',547,N'CK_shipments_shipping_fee');

-- 071: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary shipments.shipping_fee',N'UPDATE dbo.shipments SET shipping_fee=1 WHERE shipment_id=@shipment;',0,N'');

-- 072: expected REJECT 547 / CK_shipments_cod_amount
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.cod_amount rejects -1',N'UPDATE dbo.shipments SET cod_amount=-1 WHERE shipment_id=@shipment;',547,N'CK_shipments_cod_amount');

-- 073: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary shipments.cod_amount',N'UPDATE dbo.shipments SET cod_amount=0 WHERE shipment_id=@shipment;',0,N'');

-- 074: expected REJECT 547 / CK_payments_amount
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'payments.amount rejects 0',N'UPDATE dbo.payments SET amount=0 WHERE payment_id=@payment;',547,N'CK_payments_amount');

-- 075: expected REJECT 547 / CK_payments_amount
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'payments.amount rejects -1',N'UPDATE dbo.payments SET amount=-1 WHERE payment_id=@payment;',547,N'CK_payments_amount');

-- 076: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid lower boundary payments.amount',N'UPDATE dbo.payments SET amount=1 WHERE payment_id=@payment;',0,N'');

-- 077: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Nullable threshold stays valid',N'UPDATE dbo.service_types SET surcharge_threshold_kg=NULL WHERE service_type_id=@service2;',0,N'');

-- 078: expected REJECT 547 / CK_vehicles_type
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'vehicles.vehicle_type rejects ''INVALID''',N'UPDATE dbo.vehicles SET vehicle_type=''INVALID'' WHERE vehicle_id=@vehicle;',547,N'CK_vehicles_type');

-- 079: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum vehicles.vehicle_type=MOTORBIKE',N'UPDATE dbo.vehicles SET vehicle_type=''MOTORBIKE'' WHERE vehicle_id=@vehicle;',0,N'');

-- 080: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum vehicles.vehicle_type=VAN',N'UPDATE dbo.vehicles SET vehicle_type=''VAN'' WHERE vehicle_id=@vehicle;',0,N'');

-- 081: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum vehicles.vehicle_type=TRUCK',N'UPDATE dbo.vehicles SET vehicle_type=''TRUCK'' WHERE vehicle_id=@vehicle;',0,N'');

-- 082: expected REJECT 547 / CK_vehicles_status
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'vehicles.status rejects ''INVALID''',N'UPDATE dbo.vehicles SET status=''INVALID'' WHERE vehicle_id=@vehicle;',547,N'CK_vehicles_status');

-- 083: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum vehicles.status=ACTIVE',N'UPDATE dbo.vehicles SET status=''ACTIVE'' WHERE vehicle_id=@vehicle;',0,N'');

-- 084: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum vehicles.status=MAINTENANCE',N'UPDATE dbo.vehicles SET status=''MAINTENANCE'' WHERE vehicle_id=@vehicle;',0,N'');

-- 085: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum vehicles.status=INACTIVE',N'UPDATE dbo.vehicles SET status=''INACTIVE'' WHERE vehicle_id=@vehicle;',0,N'');

-- 086: expected REJECT 547 / CK_shippers_work_status
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shippers.work_status rejects ''INVALID''',N'UPDATE dbo.shippers SET work_status=''INVALID'' WHERE shipper_id=@shipper;',547,N'CK_shippers_work_status');

-- 087: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shippers.work_status=ACTIVE',N'UPDATE dbo.shippers SET work_status=''ACTIVE'' WHERE shipper_id=@shipper;',0,N'');

-- 088: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shippers.work_status=ON_LEAVE',N'UPDATE dbo.shippers SET work_status=''ON_LEAVE'' WHERE shipper_id=@shipper;',0,N'');

-- 089: expected REJECT 547 / CK_shipments_status
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.status rejects ''INVALID''',N'UPDATE dbo.shipments SET status=''INVALID'' WHERE shipment_id=@shipment;',547,N'CK_shipments_status');

-- 090: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shipments.status=CHO_PHAN_CONG',N'UPDATE dbo.shipments SET status=''CHO_PHAN_CONG'' WHERE shipment_id=@shipment;',0,N'');

-- 091: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shipments.status=DA_PHAN_CONG',N'UPDATE dbo.shipments SET status=''DA_PHAN_CONG'' WHERE shipment_id=@shipment;',0,N'');

-- 092: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shipments.status=DA_LAY_HANG',N'UPDATE dbo.shipments SET status=''DA_LAY_HANG'' WHERE shipment_id=@shipment;',0,N'');

-- 093: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shipments.status=DANG_GIAO',N'UPDATE dbo.shipments SET status=''DANG_GIAO'' WHERE shipment_id=@shipment;',0,N'');

-- 094: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shipments.status=DA_GIAO',N'UPDATE dbo.shipments SET status=''DA_GIAO'' WHERE shipment_id=@shipment;',0,N'');

-- 095: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shipments.status=GIAO_THAT_BAI',N'UPDATE dbo.shipments SET status=''GIAO_THAT_BAI'' WHERE shipment_id=@shipment;',0,N'');

-- 096: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shipments.status=CHO_HOAN_HANG',N'UPDATE dbo.shipments SET status=''CHO_HOAN_HANG'' WHERE shipment_id=@shipment;',0,N'');

-- 097: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shipments.status=DA_HOAN_HANG',N'UPDATE dbo.shipments SET status=''DA_HOAN_HANG'' WHERE shipment_id=@shipment;',0,N'');

-- 098: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid enum shipments.status=DA_HUY',N'UPDATE dbo.shipments SET status=''DA_HUY'' WHERE shipment_id=@shipment;',0,N'');

-- 099: expected REJECT 547 / CK_tracking_logs_new_status
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Invalid enum tracking_logs.new_status',N'UPDATE dbo.tracking_logs SET old_status=''DA_PHAN_CONG'',new_status=''INVALID'' WHERE tracking_id=@log;',547,N'CK_tracking_logs_new_status');

-- 100: expected REJECT 547 / CK_tracking_logs_old_status
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Invalid enum tracking_logs.old_status',N'UPDATE dbo.tracking_logs SET new_status=''DA_PHAN_CONG'',old_status=''INVALID'' WHERE tracking_id=@log;',547,N'CK_tracking_logs_old_status');

-- 101: expected REJECT 547 / CK_payments_method
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Invalid payment method',N'UPDATE dbo.payments SET payment_method=''INVALID'',reference_code=N''REF'' WHERE payment_id=@payment;',547,N'CK_payments_method');

-- 102: expected REJECT 547 / CK_service_types_code
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'service_types.service_code rejects ''INVALID''',N'UPDATE dbo.service_types SET service_code=''INVALID'' WHERE service_type_id=@service;',547,N'CK_service_types_code');

-- 103: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid SAME_DAY service code',N'INSERT dbo.service_types(service_code,name,base_fee,extra_kg_fee,max_weight_kg) VALUES (''SAME_DAY'',N''Test Same day'',1,0,5);',0,N'');

-- 104: expected REJECT 547 / CK_payments_
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Invalid transaction type (domain or conditional CHECK)',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''INVALID'',100000,''CASH'',NULL,@admin);',547,N'CK_payments_');

-- 105: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid assignment CLOSED/UNASSIGNED, equal timestamps',N'UPDATE dbo.assignments SET status=''CLOSED'',end_reason=''UNASSIGNED'',ended_at=assigned_at WHERE assignment_id=@assignment2;',0,N'');

-- 106: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid assignment CLOSED/CANCELED, equal timestamps',N'UPDATE dbo.assignments SET status=''CLOSED'',end_reason=''CANCELED'',ended_at=assigned_at WHERE assignment_id=@assignment2;',0,N'');

-- 107: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid assignment COMPLETED/DELIVERED, equal timestamps',N'UPDATE dbo.assignments SET status=''COMPLETED'',end_reason=''DELIVERED'',ended_at=assigned_at WHERE assignment_id=@assignment2;',0,N'');

-- 108: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid assignment COMPLETED/RETURNED, equal timestamps',N'UPDATE dbo.assignments SET status=''COMPLETED'',end_reason=''RETURNED'',ended_at=assigned_at WHERE assignment_id=@assignment2;',0,N'');

-- 109: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'CLOSED rejects NULL reason',N'UPDATE dbo.assignments SET status=''CLOSED'',ended_at=assigned_at,end_reason=NULL WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 110: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'CLOSED rejects both NULL',N'UPDATE dbo.assignments SET status=''CLOSED'',ended_at=NULL,end_reason=NULL WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 111: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'CLOSED rejects NULL ended_at',N'UPDATE dbo.assignments SET status=''CLOSED'',ended_at=NULL,end_reason=''CANCELED'' WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 112: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'COMPLETED rejects NULL reason',N'UPDATE dbo.assignments SET status=''COMPLETED'',ended_at=assigned_at,end_reason=NULL WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 113: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'COMPLETED rejects both NULL',N'UPDATE dbo.assignments SET status=''COMPLETED'',ended_at=NULL,end_reason=NULL WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 114: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'COMPLETED rejects NULL ended_at',N'UPDATE dbo.assignments SET status=''COMPLETED'',ended_at=NULL,end_reason=''DELIVERED'' WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 115: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'ACTIVE has end time',N'UPDATE dbo.assignments SET ended_at=assigned_at WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 116: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'ACTIVE has reason',N'UPDATE dbo.assignments SET end_reason=''DELIVERED'' WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 117: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'unknown status',N'UPDATE dbo.assignments SET status=''INVALID'' WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 118: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'CLOSED wrong reason',N'UPDATE dbo.assignments SET status=''CLOSED'',ended_at=assigned_at,end_reason=''DELIVERED'' WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 119: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'COMPLETED wrong reason',N'UPDATE dbo.assignments SET status=''COMPLETED'',ended_at=assigned_at,end_reason=''CANCELED'' WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 120: expected REJECT 547 / CK_assignments_lifecycle
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'misspelled CANCELED',N'UPDATE dbo.assignments SET status=''CLOSED'',ended_at=assigned_at,end_reason=''CANCELLED'' WHERE assignment_id=@assignment2;',547,N'CK_assignments_lifecycle');

-- 121: expected REJECT 547 / CK_assignments_time
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Assignment ended before assigned',N'UPDATE dbo.assignments SET ended_at=DATEADD(second,-1,assigned_at) WHERE assignment_id=@assignment;',547,N'CK_assignments_time');

-- 122: expected REJECT 547 / CK_tracking_logs_event
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Initial log cannot start at DA_GIAO',N'UPDATE dbo.tracking_logs SET new_status=''DA_GIAO'' WHERE tracking_id=@log;',547,N'CK_tracking_logs_event');

-- 123: expected REJECT 547 / CK_tracking_logs_event
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Tracking old/new cannot be equal',N'UPDATE dbo.tracking_logs SET old_status=''CHO_PHAN_CONG'' WHERE tracking_id=@log;',547,N'CK_tracking_logs_event');

-- 124: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Valid tracking state change',N'UPDATE dbo.tracking_logs SET old_status=''CHO_PHAN_CONG'',new_status=''DA_PHAN_CONG'' WHERE tracking_id=@log;',0,N'');

-- 125: expected REJECT 547 / CK_payments_reference
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'BANK_TRANSFER rejects reference NULL',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''BANK_TRANSFER'',NULL,@admin);',547,N'CK_payments_reference');

-- 126: expected REJECT 547 / CK_payments_reference
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'BANK_TRANSFER rejects reference N''''',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''BANK_TRANSFER'',N'''',@admin);',547,N'CK_payments_reference');

-- 127: expected REJECT 547 / CK_payments_reference
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'BANK_TRANSFER rejects reference N''   ''',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''BANK_TRANSFER'',N''   '',@admin);',547,N'CK_payments_reference');

-- 128: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'BANK_TRANSFER accepts trimmed nonempty reference',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''BANK_TRANSFER'',N'' REF '',@admin);',0,N'');

-- 129: expected REJECT 547 / CK_payments_reference
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'E_WALLET rejects reference NULL',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''E_WALLET'',NULL,@admin);',547,N'CK_payments_reference');

-- 130: expected REJECT 547 / CK_payments_reference
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'E_WALLET rejects reference N''''',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''E_WALLET'',N'''',@admin);',547,N'CK_payments_reference');

-- 131: expected REJECT 547 / CK_payments_reference
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'E_WALLET rejects reference N''   ''',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''E_WALLET'',N''   '',@admin);',547,N'CK_payments_reference');

-- 132: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'E_WALLET accepts trimmed nonempty reference',N'INSERT dbo.payments(shipment_id,assignment_id,transaction_type,amount,payment_method,reference_code,admin_id) VALUES (@shipment,@assignment,''COD_COLLECTED'',100000,''E_WALLET'',N'' REF '',@admin);',0,N'');

-- 133: expected REJECT 547 / CK_customers_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'customers.name rejects N''''',N'UPDATE dbo.customers SET name=N'''' WHERE customer_id=@customer;',547,N'CK_customers_required_text');

-- 134: expected REJECT 547 / CK_customers_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'customers.name rejects N''   ''',N'UPDATE dbo.customers SET name=N''   '' WHERE customer_id=@customer;',547,N'CK_customers_required_text');

-- 135: expected REJECT 547 / CK_customers_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'customers.phone rejects N''''',N'UPDATE dbo.customers SET phone=N'''' WHERE customer_id=@customer;',547,N'CK_customers_required_text');

-- 136: expected REJECT 547 / CK_customers_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'customers.phone rejects N''   ''',N'UPDATE dbo.customers SET phone=N''   '' WHERE customer_id=@customer;',547,N'CK_customers_required_text');

-- 137: expected REJECT 547 / CK_customers_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'customers.address rejects N''''',N'UPDATE dbo.customers SET address=N'''' WHERE customer_id=@customer;',547,N'CK_customers_required_text');

-- 138: expected REJECT 547 / CK_customers_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'customers.address rejects N''   ''',N'UPDATE dbo.customers SET address=N''   '' WHERE customer_id=@customer;',547,N'CK_customers_required_text');

-- 139: expected REJECT 547 / CK_shippers_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shippers.name rejects N''''',N'UPDATE dbo.shippers SET name=N'''' WHERE shipper_id=@shipper;',547,N'CK_shippers_required_text');

-- 140: expected REJECT 547 / CK_shippers_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shippers.name rejects N''   ''',N'UPDATE dbo.shippers SET name=N''   '' WHERE shipper_id=@shipper;',547,N'CK_shippers_required_text');

-- 141: expected REJECT 547 / CK_shippers_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shippers.phone rejects N''''',N'UPDATE dbo.shippers SET phone=N'''' WHERE shipper_id=@shipper;',547,N'CK_shippers_required_text');

-- 142: expected REJECT 547 / CK_shippers_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shippers.phone rejects N''   ''',N'UPDATE dbo.shippers SET phone=N''   '' WHERE shipper_id=@shipper;',547,N'CK_shippers_required_text');

-- 143: expected REJECT 547 / CK_shipments_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.recipient_name rejects N''''',N'UPDATE dbo.shipments SET recipient_name=N'''' WHERE shipment_id=@shipment;',547,N'CK_shipments_required_text');

-- 144: expected REJECT 547 / CK_shipments_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.recipient_name rejects N''   ''',N'UPDATE dbo.shipments SET recipient_name=N''   '' WHERE shipment_id=@shipment;',547,N'CK_shipments_required_text');

-- 145: expected REJECT 547 / CK_shipments_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.recipient_phone rejects N''''',N'UPDATE dbo.shipments SET recipient_phone=N'''' WHERE shipment_id=@shipment;',547,N'CK_shipments_required_text');

-- 146: expected REJECT 547 / CK_shipments_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.recipient_phone rejects N''   ''',N'UPDATE dbo.shipments SET recipient_phone=N''   '' WHERE shipment_id=@shipment;',547,N'CK_shipments_required_text');

-- 147: expected REJECT 547 / CK_shipments_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.pickup_address rejects N''''',N'UPDATE dbo.shipments SET pickup_address=N'''' WHERE shipment_id=@shipment;',547,N'CK_shipments_required_text');

-- 148: expected REJECT 547 / CK_shipments_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.pickup_address rejects N''   ''',N'UPDATE dbo.shipments SET pickup_address=N''   '' WHERE shipment_id=@shipment;',547,N'CK_shipments_required_text');

-- 149: expected REJECT 547 / CK_shipments_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.delivery_address rejects N''''',N'UPDATE dbo.shipments SET delivery_address=N'''' WHERE shipment_id=@shipment;',547,N'CK_shipments_required_text');

-- 150: expected REJECT 547 / CK_shipments_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.delivery_address rejects N''   ''',N'UPDATE dbo.shipments SET delivery_address=N''   '' WHERE shipment_id=@shipment;',547,N'CK_shipments_required_text');

-- 151: expected REJECT 547 / CK_shipments_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.goods_description rejects N''''',N'UPDATE dbo.shipments SET goods_description=N'''' WHERE shipment_id=@shipment;',547,N'CK_shipments_required_text');

-- 152: expected REJECT 547 / CK_shipments_required_text
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'shipments.goods_description rejects N''   ''',N'UPDATE dbo.shipments SET goods_description=N''   '' WHERE shipment_id=@shipment;',547,N'CK_shipments_required_text');

-- 153: expected ACCEPT
INSERT @cases(label,command,expected_error,expected_object) VALUES
    (N'Large computed ID keeps all digits',N'SET IDENTITY_INSERT dbo.shipments ON;
BEGIN TRY
INSERT dbo.shipments(shipment_id,sender_customer_id,recipient_name,recipient_phone,pickup_address,delivery_address,goods_description,weight_kg,service_type_id,shipping_fee)
VALUES (2000000000,@customer,N''Large ID'',''0900000010'',N''P'',N''D'',N''G'',1,@service,1);
SET IDENTITY_INSERT dbo.shipments OFF;
END TRY
BEGIN CATCH
SET IDENTITY_INSERT dbo.shipments OFF;
THROW;
END CATCH;
IF NOT EXISTS (SELECT 1 FROM dbo.shipments WHERE shipment_id=2000000000 AND tracking_code=''VD2000000000'')
    THROW 52000, ''Large computed code truncated.'', 1;',0,N'');

DECLARE @id int=1, @last int=(SELECT MAX(case_id) FROM @cases), @label nvarchar(200),
    @command nvarchar(max), @sql nvarchar(max), @expected int, @object nvarchar(128),
    @actual int, @detail nvarchar(4000), @ready bit, @pass bit;
WHILE @id<=@last
BEGIN
    SELECT @label=label,@command=command,@expected=expected_error,@object=expected_object
    FROM @cases WHERE case_id=@id;
    SELECT @actual=0,@detail=N'Accepted',@ready=0;
    -- Catch inside the dynamic batch so output parameters survive an expected error.
    -- A thrown error escaping sp_executesql does not reliably copy OUTPUT values back.
    SET @sql=N'BEGIN TRY'+NCHAR(10)+@fixture+NCHAR(10)+@command+NCHAR(10)
        +N'END TRY BEGIN CATCH SELECT @caught_error=ERROR_NUMBER(),'
        +N'@caught_detail=ERROR_MESSAGE(); END CATCH;';
    BEGIN TRY
        BEGIN TRANSACTION;
        EXEC sys.sp_executesql @sql,
            N'@fixture_ready bit OUTPUT, @caught_error int OUTPUT, @caught_detail nvarchar(4000) OUTPUT',
            @fixture_ready=@ready OUTPUT,@caught_error=@actual OUTPUT,@caught_detail=@detail OUTPUT;
        IF XACT_STATE()<>0 ROLLBACK TRANSACTION;
    END TRY
    BEGIN CATCH
        SELECT @actual=ERROR_NUMBER(),@detail=ERROR_MESSAGE();
        IF XACT_STATE()<>0 ROLLBACK TRANSACTION;
    END CATCH;
    SET @pass=CASE WHEN @ready=1 AND @actual=@expected
        AND (@expected=0 OR CHARINDEX(@object,@detail)>0) THEN 1 ELSE 0 END;
    IF @ready=0 SET @detail=N'FIXTURE FAILED: '+@detail;
    IF @expected<>0 AND @actual=0 SET @detail=N'Invalid data was unexpectedly accepted.';
    INSERT @results VALUES (@id,@label,CASE WHEN @pass=1 THEN 'PASS' ELSE 'FAIL' END,
        @expected,@actual,@object,@detail);
    SET @id+=1;
END;
IF @original_xact_abort=1 SET XACT_ABORT ON;
SELECT case_id,label,result,expected_error,actual_error,expected_object,detail FROM @results ORDER BY case_id;
SELECT COUNT(*) AS total_cases,SUM(CASE WHEN result='PASS' THEN 1 ELSE 0 END) AS passed,
    SUM(CASE WHEN result='FAIL' THEN 1 ELSE 0 END) AS failed,@@TRANCOUNT AS open_transactions FROM @results;
IF EXISTS (SELECT 1 FROM @results WHERE result='FAIL')
    THROW 51004, 'B03 tests FAILED: inspect FAIL rows above.', 1;
IF @@TRANCOUNT<>0 THROW 51005, 'Unexpected open transaction after tests.', 1;
IF EXISTS (SELECT 1 FROM dbo.admins) OR EXISTS (SELECT 1 FROM dbo.customers)
    OR EXISTS (SELECT 1 FROM dbo.vehicles) OR EXISTS (SELECT 1 FROM dbo.service_types)
    OR EXISTS (SELECT 1 FROM dbo.shippers) OR EXISTS (SELECT 1 FROM dbo.shipments)
    OR EXISTS (SELECT 1 FROM dbo.assignments) OR EXISTS (SELECT 1 FROM dbo.tracking_logs)
    OR EXISTS (SELECT 1 FROM dbo.payments)
    THROW 51006, 'Unexpected test rows remain after rollback.', 1;
PRINT N'PASS: B03 constraints; all test rows rolled back; no open transaction.';
