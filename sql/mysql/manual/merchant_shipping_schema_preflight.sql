-- 在目标库执行两条只读查询。逐行执行返回的 DDL 后重查，两条查询均应返回零行。
SELECT CONCAT('ALTER TABLE trade_delivery_express_template ', GROUP_CONCAT(clause ORDER BY seq SEPARATOR ', ')) AS ddl
FROM (
    SELECT seq, CONCAT('ADD COLUMN ', col, ' ', sql_type, ' DEFAULT NULL') AS clause
      FROM (
        SELECT 0 AS seq, 'merchant_id' AS col, 'bigint' AS sql_type
        UNION ALL SELECT 1, 'billing_card_id', 'bigint'
        UNION ALL SELECT 2, 'sender_city', 'varchar(64)'
      ) expected
     WHERE NOT EXISTS (
        SELECT 1 FROM information_schema.columns c
         WHERE c.table_schema=DATABASE() AND c.table_name='trade_delivery_express_template' AND c.column_name=expected.col
     )
    UNION ALL
    SELECT 3, 'ADD INDEX idx_template_merchant (tenant_id, merchant_id)'
     WHERE NOT EXISTS (
        SELECT 1 FROM information_schema.statistics
         WHERE table_schema=DATABASE() AND table_name='trade_delivery_express_template' AND index_name='idx_template_merchant'
     )
) changes
HAVING COUNT(*) > 0;

SELECT CONCAT('ALTER TABLE trade_order_sub ', GROUP_CONCAT(clause ORDER BY seq SEPARATOR ', ')) AS ddl
FROM (
    SELECT seq, CONCAT('ADD COLUMN ', col, ' ', sql_type, ' DEFAULT NULL') AS clause
      FROM (
        SELECT 0 AS seq, 'shipping_card_id' AS col, 'bigint' AS sql_type
        UNION ALL SELECT 1, 'shipping_card_name', 'varchar(128)'
        UNION ALL SELECT 2, 'monthly_card', 'varchar(512)'
        UNION ALL SELECT 3, 'sender_name', 'varchar(128)'
        UNION ALL SELECT 4, 'sender_phone', 'varchar(64)'
        UNION ALL SELECT 5, 'sender_province', 'varchar(128)'
        UNION ALL SELECT 6, 'sender_city', 'varchar(128)'
        UNION ALL SELECT 7, 'sender_district', 'varchar(128)'
        UNION ALL SELECT 8, 'sender_address', 'varchar(512)'
        UNION ALL SELECT 9, 'default_device_id', 'bigint'
      ) expected
     WHERE NOT EXISTS (
        SELECT 1 FROM information_schema.columns c
         WHERE c.table_schema=DATABASE() AND c.table_name='trade_order_sub' AND c.column_name=expected.col
     )
    UNION ALL
    SELECT 10, 'ADD UNIQUE INDEX uk_trade_order_sub_origin (order_id, merchant_id, shipping_card_id)'
     WHERE NOT EXISTS (
        SELECT 1 FROM information_schema.statistics
         WHERE table_schema=DATABASE() AND table_name='trade_order_sub' AND index_name='uk_trade_order_sub_origin'
     )
    UNION ALL
    SELECT 11, 'DROP INDEX uk_trade_order_sub_order_merchant'
     WHERE EXISTS (
        SELECT 1 FROM information_schema.statistics
         WHERE table_schema=DATABASE() AND table_name='trade_order_sub' AND index_name='uk_trade_order_sub_order_merchant'
     )
) changes
HAVING COUNT(*) > 0;
