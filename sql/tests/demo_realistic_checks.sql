/* Read-only acceptance checks for sql/02_sample_data.sql.
 * Use the same ApprovedDatabase value as the seed on the new demo database.
 * This script only SELECTs metadata/data and THROWs on a failed assertion.
 */
SET NOCOUNT ON;
DECLARE @ApprovedDatabase SYSNAME = N'$(ApprovedDatabase)';
IF @ApprovedDatabase NOT LIKE N'CourierManagement[_]Demo[_]%'
    OR DB_NAME() <> @ApprovedDatabase
    THROW 57101, N'Demo audit: specify the exact CourierManagement_Demo_ database with ApprovedDatabase.', 1;
IF DATEPART(TZOFFSET, SYSDATETIMEOFFSET()) <> 420
    THROW 57102, N'Demo audit: SQL Server clock is not UTC+7.', 1;
IF UNICODE(SUBSTRING(N'Nguyễn', 5, 1)) <> 7877
    OR UNICODE(SUBSTRING(N'Địa chỉ', 1, 1)) <> 272
    THROW 57128, N'Demo audit: SQL client did not decode the UTF-8 file correctly.', 1;
-- Compare Unicode code points, not a literal that a non-UTF-8 sqlcmd could
-- misdecode in the same way as the seed file.
IF NOT EXISTS (
    SELECT 1 FROM dbo.customers
    WHERE phone = '0918247365' AND UNICODE(SUBSTRING(name, 5, 1)) = 7877
)
    THROW 57127, N'Demo audit: Vietnamese Unicode was decoded incorrectly.', 1;

DECLARE @Now DATETIME2(0) = CONVERT(DATETIME2(0), SYSDATETIME());
IF (SELECT COUNT(*) FROM sys.tables WHERE schema_id = SCHEMA_ID(N'dbo')
        AND name IN (N'admins', N'customers', N'vehicles', N'service_types',
                     N'shippers', N'shipments', N'assignments', N'tracking_logs', N'payments')) <> 9
    OR (SELECT COUNT(*) FROM sys.tables WHERE schema_id = SCHEMA_ID(N'dbo')) <> 9
    OR (SELECT COUNT(*) FROM sys.columns WHERE object_id IN
        (SELECT object_id FROM sys.tables WHERE schema_id = SCHEMA_ID(N'dbo')
         AND name IN (N'admins', N'customers', N'vehicles', N'service_types',
                      N'shippers', N'shipments', N'assignments', N'tracking_logs', N'payments'))) <> 71
    OR EXISTS (SELECT 1 FROM sys.foreign_keys WHERE is_disabled = 1 OR is_not_trusted = 1)
    OR EXISTS (SELECT 1 FROM sys.check_constraints WHERE is_disabled = 1 OR is_not_trusted = 1)
    THROW 57103, N'Demo audit: schema, columns or trusted constraints differ.', 1;

IF (SELECT COUNT(*) FROM dbo.admins WHERE username = 'admin_demo' AND is_active = 1) <> 1
    OR (SELECT COUNT(*) FROM dbo.customers) <> 40
    OR (SELECT COUNT(*) FROM dbo.shippers) <> 12
    OR (SELECT COUNT(*) FROM dbo.vehicles) <> 14
    OR (SELECT COUNT(*) FROM dbo.service_types) <> 3
    OR (SELECT COUNT(*) FROM dbo.shipments) <> 150
    OR (SELECT COUNT(*) FROM dbo.assignments) <> 142
    OR (SELECT COUNT(*) FROM dbo.tracking_logs WHERE old_status IS NULL) <> 150
    THROW 57104, N'Demo audit: master or shipment counts differ.', 1;

IF EXISTS (
    SELECT 1 FROM (VALUES
        ('DA_GIAO', 90), ('DA_HOAN_HANG', 14), ('DANG_GIAO', 9),
        ('DA_LAY_HANG', 6), ('DA_PHAN_CONG', 6), ('CHO_PHAN_CONG', 10),
        ('GIAO_THAT_BAI', 4), ('CHO_HOAN_HANG', 3), ('DA_HUY', 8)
    ) AS expected(status, quantity)
    LEFT JOIN (SELECT status, COUNT(*) AS quantity FROM dbo.shipments GROUP BY status) AS actual
        ON actual.status = expected.status
    WHERE actual.quantity IS NULL OR actual.quantity <> expected.quantity
)
    THROW 57105, N'Demo audit: final-status distribution differs.', 1;

-- First event, continuity, time order, and exact state-machine transitions.
IF EXISTS (
    SELECT 1 FROM (
        SELECT shipment_id, old_status, new_status, changed_at,
               ROW_NUMBER() OVER (PARTITION BY shipment_id ORDER BY changed_at, tracking_id) AS rn,
               LAG(new_status) OVER (PARTITION BY shipment_id ORDER BY changed_at, tracking_id) AS previous_status,
               LAG(changed_at) OVER (PARTITION BY shipment_id ORDER BY changed_at, tracking_id) AS previous_time
        FROM dbo.tracking_logs
    ) AS timeline
    WHERE (rn = 1 AND (old_status IS NOT NULL OR new_status <> 'CHO_PHAN_CONG'))
       OR (rn > 1 AND (old_status IS NULL OR old_status <> previous_status
                        OR changed_at <= previous_time))
       OR changed_at > @Now
)
    THROW 57106, N'Demo audit: initial log, continuity or time order is invalid.', 1;
IF EXISTS (
    SELECT 1 FROM dbo.shipments AS s
    OUTER APPLY (SELECT TOP (1) new_status FROM dbo.tracking_logs AS t
                 WHERE t.shipment_id = s.shipment_id
                 ORDER BY t.changed_at DESC, t.tracking_id DESC) AS last_event
    WHERE last_event.new_status IS NULL OR last_event.new_status <> s.status
)
    THROW 57107, N'Demo audit: last tracking event differs from shipment status.', 1;
IF EXISTS (
    SELECT 1 FROM dbo.tracking_logs
    WHERE old_status IS NOT NULL AND NOT (
        (old_status = 'CHO_PHAN_CONG' AND new_status IN ('DA_PHAN_CONG', 'DA_HUY'))
        OR (old_status = 'DA_PHAN_CONG' AND new_status IN ('CHO_PHAN_CONG', 'DA_LAY_HANG', 'DA_HUY'))
        OR (old_status = 'DA_LAY_HANG' AND new_status = 'DANG_GIAO')
        OR (old_status = 'DANG_GIAO' AND new_status IN ('DA_GIAO', 'GIAO_THAT_BAI'))
        OR (old_status = 'GIAO_THAT_BAI' AND new_status IN ('DANG_GIAO', 'CHO_HOAN_HANG'))
        OR (old_status = 'CHO_HOAN_HANG' AND new_status = 'DA_HOAN_HANG')
    )
)
    THROW 57108, N'Demo audit: invalid state transition.', 1;
IF EXISTS (SELECT 1 FROM dbo.tracking_logs GROUP BY shipment_id, changed_at HAVING COUNT(*) > 1)
    THROW 57109, N'Demo audit: two events on one shipment share a second.', 1;
IF EXISTS (SELECT 1 FROM dbo.shipments AS s JOIN dbo.tracking_logs AS t
           ON t.shipment_id = s.shipment_id WHERE t.changed_at < s.created_at)
    OR EXISTS (SELECT 1 FROM dbo.shipments AS s JOIN dbo.tracking_logs AS t
               ON t.shipment_id = s.shipment_id
               WHERE t.old_status IS NULL AND t.changed_at <> s.created_at)
    OR EXISTS (SELECT 1 FROM dbo.shipments WHERE created_at > @Now)
    OR EXISTS (SELECT 1 FROM dbo.customers WHERE created_at > @Now)
    THROW 57110, N'Demo audit: creation or tracking time is invalid.', 1;
IF EXISTS (
    SELECT 1 FROM (
        SELECT created_at, LAG(created_at) OVER (ORDER BY shipment_id) AS previous_created
        FROM dbo.shipments
    ) AS ordered_shipments WHERE created_at < previous_created
)
    THROW 57126, N'Demo audit: shipment IDs are not in creation-time order.', 1;

-- Assignment history, ACTIVE capacity, vehicle suitability and lifecycle.
IF EXISTS (
    SELECT 1 FROM dbo.shipments AS s
    LEFT JOIN dbo.assignments AS a ON a.shipment_id = s.shipment_id AND a.status = 'ACTIVE'
    GROUP BY s.shipment_id, s.status
    HAVING COUNT(a.assignment_id) <>
        CASE WHEN s.status IN ('DA_PHAN_CONG', 'DA_LAY_HANG', 'DANG_GIAO',
                               'GIAO_THAT_BAI', 'CHO_HOAN_HANG') THEN 1 ELSE 0 END
)
    THROW 57111, N'Demo audit: ACTIVE assignment count does not match shipment status.', 1;
IF EXISTS (
    SELECT 1 FROM dbo.assignments AS a
    JOIN dbo.shipments AS s ON s.shipment_id = a.shipment_id
    WHERE a.assigned_at < s.created_at OR a.assigned_at > @Now
       OR a.ended_at > @Now
       OR NOT EXISTS (SELECT 1 FROM dbo.tracking_logs AS t
                      WHERE t.shipment_id = a.shipment_id
                        AND t.new_status = 'DA_PHAN_CONG' AND t.changed_at = a.assigned_at)
       OR (a.status = 'CLOSED' AND NOT EXISTS
            (SELECT 1 FROM dbo.tracking_logs AS t WHERE t.shipment_id = a.shipment_id
             AND t.changed_at = a.ended_at
             AND ((a.end_reason = 'UNASSIGNED' AND t.new_status = 'CHO_PHAN_CONG')
               OR (a.end_reason = 'CANCELED' AND t.new_status = 'DA_HUY'))))
       OR (a.status = 'COMPLETED' AND NOT EXISTS
            (SELECT 1 FROM dbo.tracking_logs AS t WHERE t.shipment_id = a.shipment_id
             AND t.changed_at = a.ended_at
             AND ((a.end_reason = 'DELIVERED' AND t.new_status = 'DA_GIAO')
               OR (a.end_reason = 'RETURNED' AND t.new_status = 'DA_HOAN_HANG'))))
)
    THROW 57112, N'Demo audit: assignment dates or completion history differ.', 1;
IF EXISTS (
    SELECT 1 FROM dbo.assignments AS a
    JOIN dbo.shipments AS s ON s.shipment_id = a.shipment_id
    JOIN dbo.service_types AS st ON st.service_type_id = s.service_type_id
    JOIN dbo.shippers AS sp ON sp.shipper_id = a.shipper_id
    JOIN dbo.vehicles AS v ON v.vehicle_id = a.vehicle_id
    WHERE a.status = 'ACTIVE' AND
        (sp.work_status <> 'ACTIVE' OR sp.vehicle_id <> a.vehicle_id OR v.status <> 'ACTIVE'
         OR s.weight_kg > v.capacity_kg
         OR (v.vehicle_type = 'MOTORBIKE' AND s.weight_kg > 20)
         OR (v.vehicle_type = 'TRUCK' AND st.service_code = 'SAME_DAY'))
)
    THROW 57113, N'Demo audit: ACTIVE shipper or vehicle is unsuitable.', 1;
IF EXISTS (
    SELECT 1 FROM dbo.assignments AS a JOIN dbo.shippers AS sp ON sp.shipper_id = a.shipper_id
    WHERE a.status = 'ACTIVE' GROUP BY a.shipper_id, sp.max_active_shipments
    HAVING COUNT(*) > sp.max_active_shipments
)
    OR EXISTS (
    SELECT 1 FROM dbo.assignments AS a JOIN dbo.shipments AS s ON s.shipment_id = a.shipment_id
    JOIN dbo.vehicles AS v ON v.vehicle_id = a.vehicle_id
    WHERE a.status = 'ACTIVE' GROUP BY a.vehicle_id, v.capacity_kg
    HAVING SUM(s.weight_kg) > v.capacity_kg
)
    THROW 57114, N'Demo audit: ACTIVE count or combined vehicle load exceeds limit.', 1;
-- Check historical peaks at every assignment start, not just the current ACTIVE rows.
IF EXISTS (
    SELECT 1 FROM dbo.assignments AS a
    JOIN dbo.shippers AS sp ON sp.shipper_id = a.shipper_id
    JOIN dbo.vehicles AS v ON v.vehicle_id = a.vehicle_id
    CROSS APPLY (
        SELECT COUNT(*) AS active_count
        FROM dbo.assignments AS peer
        WHERE peer.shipper_id = a.shipper_id AND peer.assigned_at <= a.assigned_at
          AND (peer.ended_at IS NULL OR peer.ended_at > a.assigned_at)
    ) AS shipper_load
    CROSS APPLY (
        SELECT SUM(s.weight_kg) AS total_kg
        FROM dbo.assignments AS peer
        JOIN dbo.shipments AS s ON s.shipment_id = peer.shipment_id
        WHERE peer.vehicle_id = a.vehicle_id AND peer.assigned_at <= a.assigned_at
          AND (peer.ended_at IS NULL OR peer.ended_at > a.assigned_at)
    ) AS vehicle_load
    WHERE shipper_load.active_count > sp.max_active_shipments
       OR vehicle_load.total_kg > v.capacity_kg
)
    THROW 57122, N'Demo audit: historical shipper or vehicle peak exceeds limit.', 1;
IF EXISTS (
    SELECT 1 FROM dbo.assignments AS old_a
    WHERE old_a.status = 'CLOSED' AND old_a.end_reason = 'UNASSIGNED'
      AND NOT EXISTS (
          SELECT 1 FROM dbo.assignments AS next_a
          WHERE next_a.shipment_id = old_a.shipment_id
            AND next_a.assigned_at > old_a.ended_at
            AND next_a.shipper_id <> old_a.shipper_id
      )
)
    THROW 57123, N'Demo audit: reassignment did not change shipper.', 1;
IF EXISTS (
    SELECT 1 FROM dbo.shipments AS s JOIN dbo.service_types AS st
        ON st.service_type_id = s.service_type_id
    WHERE s.weight_kg > st.max_weight_kg OR s.shipping_fee <>
        st.base_fee
        + CASE WHEN s.weight_kg > 1 THEN CONVERT(INT, CEILING(s.weight_kg - 1)) ELSE 0 END * st.extra_kg_fee
        + CASE WHEN st.service_code = 'SAME_DAY' THEN st.surcharge_amount
               WHEN st.service_code = 'EXPRESS' AND s.weight_kg > st.surcharge_threshold_kg
               THEN st.surcharge_amount ELSE 0 END
)
    THROW 57115, N'Demo audit: shipment fee differs from the approved Strategy/rate.', 1;

-- No COD may be linked to the wrong historical delivery assignment.
IF EXISTS (
    SELECT 1 FROM dbo.payments AS p JOIN dbo.shipments AS s ON s.shipment_id = p.shipment_id
    WHERE p.recorded_at > @Now OR p.recorded_at < s.created_at
       OR (p.payment_method <> 'CASH'
           AND NULLIF(LTRIM(RTRIM(p.reference_code)), N'') IS NULL)
       OR (p.transaction_type = 'SHIPPING_FEE'
           AND (p.assignment_id IS NOT NULL OR p.amount <> s.shipping_fee
                OR s.status NOT IN ('DA_LAY_HANG', 'DANG_GIAO', 'GIAO_THAT_BAI',
                                     'CHO_HOAN_HANG', 'DA_GIAO', 'DA_HOAN_HANG')
                OR NOT EXISTS (SELECT 1 FROM dbo.tracking_logs AS t
                   WHERE t.shipment_id = s.shipment_id AND t.new_status = 'DA_LAY_HANG'
                     AND t.changed_at <= p.recorded_at)))
       OR (p.transaction_type IN ('COD_COLLECTED', 'COD_REMITTED')
           AND (s.status <> 'DA_GIAO' OR s.cod_amount <= 0 OR p.amount <> s.cod_amount
                OR NOT EXISTS (SELECT 1 FROM dbo.assignments AS a
                    WHERE a.assignment_id = p.assignment_id AND a.shipment_id = s.shipment_id
                      AND a.status = 'COMPLETED' AND a.end_reason = 'DELIVERED'
                      AND a.ended_at <= p.recorded_at)))
)
    THROW 57116, N'Demo audit: payment amount, eligibility, date or assignment differs.', 1;
IF EXISTS (
    SELECT 1 FROM dbo.payments AS remitted
    LEFT JOIN dbo.payments AS collected
        ON collected.shipment_id = remitted.shipment_id
       AND collected.transaction_type = 'COD_COLLECTED'
    WHERE remitted.transaction_type = 'COD_REMITTED'
      AND (collected.payment_id IS NULL
           OR remitted.assignment_id <> collected.assignment_id
           OR remitted.amount <> collected.amount
           OR remitted.recorded_at < collected.recorded_at)
)
    THROW 57117, N'Demo audit: COD remittance does not match the collected payment.', 1;
IF EXISTS (SELECT 1 FROM dbo.payments GROUP BY shipment_id, transaction_type HAVING COUNT(*) > 1)
    THROW 57118, N'Demo audit: duplicate payment type on a shipment.', 1;

-- Required demo scenarios are hard assertions; naturalness measures below are warnings.
IF (SELECT COUNT(DISTINCT service_type_id) FROM dbo.shipments) <> 3
    OR (SELECT COUNT(DISTINCT payment_method) FROM dbo.payments) <> 3
    OR (SELECT COUNT(*) FROM dbo.assignments WHERE status = 'CLOSED' AND end_reason = 'UNASSIGNED') NOT BETWEEN 4 AND 8
    THROW 57119, N'Demo audit: required service, payment or reassignment scenario absent.', 1;
IF (SELECT COUNT(*) FROM dbo.shipments AS s WHERE s.status = 'DA_GIAO' AND s.cod_amount > 0
    AND NOT EXISTS (SELECT 1 FROM dbo.payments AS p WHERE p.shipment_id = s.shipment_id
                    AND p.transaction_type = 'COD_COLLECTED')) < 5
    OR (SELECT COUNT(*) FROM dbo.payments AS c WHERE c.transaction_type = 'COD_COLLECTED'
        AND NOT EXISTS (SELECT 1 FROM dbo.payments AS r WHERE r.shipment_id = c.shipment_id
                        AND r.transaction_type = 'COD_REMITTED')) < 5
    OR (SELECT COUNT(*) FROM dbo.shipments AS s
        WHERE s.status IN ('DA_LAY_HANG', 'DANG_GIAO', 'GIAO_THAT_BAI',
                           'CHO_HOAN_HANG', 'DA_GIAO', 'DA_HOAN_HANG')
          AND NOT EXISTS (SELECT 1 FROM dbo.payments AS p
                          WHERE p.shipment_id = s.shipment_id
                            AND p.transaction_type = 'SHIPPING_FEE')) < 5
    OR NOT EXISTS (SELECT 1 FROM dbo.payments AS c JOIN dbo.payments AS r
                   ON r.shipment_id = c.shipment_id AND r.transaction_type = 'COD_REMITTED'
                   WHERE c.transaction_type = 'COD_COLLECTED'
                     AND CAST(c.recorded_at AS DATE) < CAST(r.recorded_at AS DATE))
    THROW 57120, N'Demo audit: required incomplete-payment scenarios are absent.', 1;
IF EXISTS (SELECT 1 FROM dbo.shipments WHERE notes = N'Dữ liệu demo giả lập')
    OR EXISTS (SELECT 1 FROM dbo.customers WHERE LEN(phone) <> 10 OR phone LIKE '%[^0-9]%'
               OR LEFT(phone, 2) NOT IN ('03','05','07','08','09'))
    OR EXISTS (SELECT 1 FROM dbo.shippers WHERE LEN(phone) <> 10 OR phone LIKE '%[^0-9]%'
               OR LEFT(phone, 2) NOT IN ('03','05','07','08','09'))
    OR EXISTS (SELECT 1 FROM dbo.shipments WHERE LEN(recipient_phone) <> 10
               OR recipient_phone LIKE '%[^0-9]%'
               OR LEFT(recipient_phone, 2) NOT IN ('03','05','07','08','09'))
    OR EXISTS (SELECT 1 FROM dbo.customers WHERE email IS NOT NULL AND email NOT LIKE '%@gmail.com')
    OR EXISTS (SELECT 1 FROM dbo.vehicles WHERE plate_number LIKE 'DEMO%'
               OR (vehicle_type = 'MOTORBIKE' AND plate_number NOT LIKE
                   '[0-9][0-9]-[A-Z][0-9A-Z]-[0-9][0-9][0-9].[0-9][0-9]')
               OR (vehicle_type IN ('VAN','TRUCK') AND plate_number NOT LIKE
                   '[0-9][0-9][A-Z]-[0-9][0-9][0-9].[0-9][0-9]'))
    THROW 57121, N'Demo audit: synthetic contact or plate format is invalid.', 1;
IF EXISTS (SELECT 1 FROM dbo.shipments GROUP BY recipient_phone
           HAVING COUNT(DISTINCT recipient_name) <> 1
               OR COUNT(DISTINCT delivery_address) <> 1)
    OR EXISTS (SELECT 1 FROM dbo.customers GROUP BY phone HAVING COUNT(*) > 1)
    OR EXISTS (SELECT 1 FROM dbo.shippers GROUP BY phone HAVING COUNT(*) > 1)
    THROW 57124, N'Demo audit: a synthetic person has inconsistent contact data.', 1;
IF NOT EXISTS (SELECT 1 FROM dbo.payments AS c JOIN dbo.payments AS r
               ON r.shipment_id = c.shipment_id AND r.transaction_type = 'COD_REMITTED'
               WHERE c.transaction_type = 'COD_COLLECTED'
                 AND CAST(c.recorded_at AS DATE) = CAST(r.recorded_at AS DATE))
    THROW 57125, N'Demo audit: same-day COD remittance scenario is absent.', 1;

SELECT DB_NAME() AS database_name, SYSDATETIMEOFFSET() AS checked_at,
       (SELECT COUNT(*) FROM dbo.customers) AS customers,
       (SELECT COUNT(*) FROM dbo.shippers) AS shippers,
       (SELECT COUNT(*) FROM dbo.vehicles) AS vehicles,
       (SELECT COUNT(*) FROM dbo.shipments) AS shipments,
       (SELECT COUNT(*) FROM dbo.assignments) AS assignments,
       (SELECT COUNT(*) FROM dbo.tracking_logs) AS tracking_logs,
       (SELECT COUNT(*) FROM dbo.payments) AS payments;
SELECT status, COUNT(*) AS shipments FROM dbo.shipments GROUP BY status ORDER BY status;
SELECT MIN(created_at) AS first_created, MAX(created_at) AS last_created,
       COUNT(DISTINCT CAST(created_at AS DATE)) AS active_dates,
       COUNT(DISTINCT CONVERT(CHAR(7), created_at, 120)) AS active_months
FROM dbo.shipments;
-- Quality diagnostics are not business failures. Inspect WARNING rows before demo sign-off.
DECLARE @Quality TABLE (metric NVARCHAR(80), observed INT, minimum_expected INT);
INSERT INTO @Quality VALUES
    (N'Số tên khách hàng khác nhau', (SELECT COUNT(DISTINCT name) FROM dbo.customers), 35),
    (N'Số địa chỉ khách hàng khác nhau', (SELECT COUNT(DISTINCT address) FROM dbo.customers), 35),
    (N'Số email khác nhau', (SELECT COUNT(DISTINCT email) FROM dbo.customers), 30),
    (N'Số tên người nhận khác nhau', (SELECT COUNT(DISTINCT recipient_name) FROM dbo.shipments), 30),
    (N'Số mô tả hàng khác nhau', (SELECT COUNT(DISTINCT goods_description) FROM dbo.shipments), 12),
    (N'Số mô tả phù hợp nhóm cân nặng',
        (SELECT COUNT(*) FROM dbo.shipments WHERE
            (weight_kg > 20 AND goods_description IN
                (N'Máy in văn phòng, thùng chống sốc', N'Bộ kệ lắp ráp đóng kiện',
                 N'Thùng dụng cụ gia đình'))
            OR (weight_kg > 5 AND weight_kg <= 20 AND goods_description IN
                (N'Bộ sách giáo khoa đóng thùng', N'Linh kiện máy tính đóng hộp',
                 N'Quần áo mùa đông đóng túi', N'Đồ dùng nhà bếp đóng kiện'))
            OR (weight_kg <= 5 AND goods_description IN
                (N'Hồ sơ hợp đồng niêm phong', N'Giày thể thao đóng hộp',
                 N'Sách tham khảo và sổ tay', N'Phụ kiện điện thoại',
                 N'Trà và thực phẩm khô', N'Mỹ phẩm đóng gói chống vỡ',
                 N'Áo sơ mi và quần dài', N'Linh kiện điện gia dụng nhỏ'))), 150),
    (N'Số ghi chú đơn khác nhau', (SELECT COUNT(DISTINCT notes) FROM dbo.shipments), 6),
    (N'Số lý do giao thất bại khác nhau',
        (SELECT COUNT(DISTINCT note) FROM dbo.tracking_logs WHERE new_status = 'GIAO_THAT_BAI'), 4),
    (N'Số lý do chờ hoàn khác nhau',
        (SELECT COUNT(DISTINCT note) FROM dbo.tracking_logs WHERE new_status = 'CHO_HOAN_HANG'), 3),
    (N'Số lý do hủy khác nhau',
        (SELECT COUNT(DISTINCT note) FROM dbo.tracking_logs WHERE new_status = 'DA_HUY'), 3),
    (N'Số mức tải trọng xe khác nhau', (SELECT COUNT(DISTINCT capacity_kg) FROM dbo.vehicles), 8),
    (N'Số mức giới hạn đơn shipper khác nhau',
        (SELECT COUNT(DISTINCT max_active_shipments) FROM dbo.shippers), 4),
    (N'Số shipper hiện đã đạt giới hạn nhận đơn',
        (SELECT COUNT(*) FROM dbo.shippers AS sp
         WHERE sp.vehicle_id IS NOT NULL AND
           (SELECT COUNT(*) FROM dbo.assignments AS a
            WHERE a.shipper_id = sp.shipper_id AND a.status = 'ACTIVE') = sp.max_active_shipments), 1),
    (N'Số ngày có đơn', (SELECT COUNT(DISTINCT CAST(created_at AS DATE)) FROM dbo.shipments), 50),
    (N'Số tháng có đơn',
        (SELECT COUNT(DISTINCT CONVERT(CHAR(7), created_at, 120)) FROM dbo.shipments), 3),
    (N'Số thời điểm tạo đơn khác nhau',
        (SELECT COUNT(DISTINCT created_at) FROM dbo.shipments), 145),
    (N'Số giờ tạo đơn khác nhau',
        (SELECT COUNT(DISTINCT DATEPART(HOUR, created_at)) FROM dbo.shipments), 9),
    (N'Số phút tạo đơn khác nhau trong giờ',
        (SELECT COUNT(DISTINCT DATEPART(MINUTE, created_at)) FROM dbo.shipments), 40),
    (N'Số giây tạo đơn khác nhau',
        (SELECT COUNT(DISTINCT DATEPART(SECOND, created_at)) FROM dbo.shipments), 40),
    (N'Số giây sự kiện tracking khác nhau',
        (SELECT COUNT(DISTINCT DATEPART(SECOND, changed_at)) FROM dbo.tracking_logs), 40),
    (N'Số nhóm nhiều đơn cùng giờ nhưng khác phút',
        (SELECT COUNT(*) FROM (
            SELECT CAST(created_at AS DATE) AS created_date, DATEPART(HOUR, created_at) AS created_hour
            FROM dbo.shipments
            GROUP BY CAST(created_at AS DATE), DATEPART(HOUR, created_at)
            HAVING COUNT(DISTINCT DATEPART(MINUTE, created_at)) >= 2
        ) AS same_hour), 5),
    (N'Số khoản COD nộp cùng ngày thu',
        (SELECT COUNT(*) FROM dbo.payments AS c JOIN dbo.payments AS r
         ON r.shipment_id = c.shipment_id AND r.transaction_type = 'COD_REMITTED'
         WHERE c.transaction_type = 'COD_COLLECTED'
           AND CAST(c.recorded_at AS DATE) = CAST(r.recorded_at AS DATE)), 8),
    (N'Số khoản COD nộp sau ít nhất hai ngày',
        (SELECT COUNT(*) FROM dbo.payments AS c JOIN dbo.payments AS r
         ON r.shipment_id = c.shipment_id AND r.transaction_type = 'COD_REMITTED'
         WHERE c.transaction_type = 'COD_COLLECTED'
           AND DATEDIFF(DAY, c.recorded_at, r.recorded_at) >= 2), 8),
    (N'Số đơn Same-day đã giao trong ngày tạo',
        (SELECT COUNT(*) FROM dbo.shipments AS s JOIN dbo.service_types AS st
            ON st.service_type_id = s.service_type_id
         JOIN dbo.tracking_logs AS t ON t.shipment_id = s.shipment_id AND t.new_status = 'DA_GIAO'
         WHERE st.service_code = 'SAME_DAY'
           AND CAST(s.created_at AS DATE) = CAST(t.changed_at AS DATE)), 6);
SELECT metric, observed, minimum_expected,
       CASE WHEN observed >= minimum_expected THEN N'OK' ELSE N'WARNING' END AS quality_result
FROM @Quality ORDER BY metric;
SELECT DATEPART(HOUR, created_at) AS created_hour, COUNT(*) AS shipments
FROM dbo.shipments GROUP BY DATEPART(HOUR, created_at) ORDER BY created_hour;
SELECT TOP (10) DATEPART(MINUTE, created_at) AS created_minute, COUNT(*) AS shipments
FROM dbo.shipments GROUP BY DATEPART(MINUTE, created_at)
ORDER BY shipments DESC, created_minute;
SELECT TOP (10) DATEPART(SECOND, created_at) AS created_second, COUNT(*) AS shipments
FROM dbo.shipments GROUP BY DATEPART(SECOND, created_at)
ORDER BY shipments DESC, created_second;
WITH RemitLags AS (
    SELECT DATEDIFF(MINUTE, c.recorded_at, r.recorded_at) AS delay_minutes,
           CASE WHEN CAST(c.recorded_at AS DATE) = CAST(r.recorded_at AS DATE)
                THEN N'Cùng ngày' WHEN DATEDIFF(DAY, c.recorded_at, r.recorded_at) = 1
                THEN N'Ngày sau' ELSE N'Sau nhiều ngày' END AS remit_group
    FROM dbo.payments AS c JOIN dbo.payments AS r ON r.shipment_id = c.shipment_id
    WHERE c.transaction_type = 'COD_COLLECTED' AND r.transaction_type = 'COD_REMITTED'
)
SELECT remit_group, COUNT(*) AS payments, MIN(delay_minutes) AS shortest_minutes,
       AVG(delay_minutes) AS average_minutes, MAX(delay_minutes) AS longest_minutes
FROM RemitLags GROUP BY remit_group ORDER BY shortest_minutes;
SELECT st.service_code, COUNT(*) AS delivered_orders,
       MIN(DATEDIFF(MINUTE, s.created_at, t.changed_at)) AS fastest_minutes,
       AVG(DATEDIFF(MINUTE, s.created_at, t.changed_at)) AS average_minutes,
       MAX(DATEDIFF(MINUTE, s.created_at, t.changed_at)) AS slowest_minutes
FROM dbo.shipments AS s JOIN dbo.service_types AS st ON st.service_type_id = s.service_type_id
JOIN dbo.tracking_logs AS t ON t.shipment_id = s.shipment_id AND t.new_status = 'DA_GIAO'
GROUP BY st.service_code ORDER BY st.service_code;
SELECT N'PASS — business invariants and required scenarios passed; inspect quality warnings above' AS audit_result;
