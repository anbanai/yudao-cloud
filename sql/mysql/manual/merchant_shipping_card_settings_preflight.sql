-- 在工单选定与应用一致的目标库后执行。查询只生成缺列的 DDL。
SELECT DATABASE() AS target_schema, table_name
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name = 'trade_merchant_shipping_card'
  AND table_type = 'BASE TABLE';

-- 确认上一条查到了目标库的月结卡表，再执行结果中的 ddl 并重查。
SELECT CONCAT('ALTER TABLE trade_merchant_shipping_card ',
              GROUP_CONCAT(CONCAT('ADD COLUMN ', column_name, ' ', definition)
                           ORDER BY seq SEPARATOR ', '), ';') AS ddl
FROM (
    SELECT 1 AS seq, 'default_weight_kg' AS column_name, 'decimal(10,3) DEFAULT NULL' AS definition
    UNION ALL SELECT 2, 'paper_width_mm', 'int DEFAULT NULL'
    UNION ALL SELECT 3, 'paper_height_mm', 'int DEFAULT NULL'
    UNION ALL SELECT 4, 'dpi', 'int DEFAULT NULL'
    UNION ALL SELECT 5, 'return_same_as_sender', 'bit NOT NULL DEFAULT b''1'''
    UNION ALL SELECT 6, 'return_name', 'varchar(64) DEFAULT NULL'
    UNION ALL SELECT 7, 'return_phone', 'varchar(64) DEFAULT NULL'
    UNION ALL SELECT 8, 'return_province', 'varchar(64) DEFAULT NULL'
    UNION ALL SELECT 9, 'return_city', 'varchar(64) DEFAULT NULL'
    UNION ALL SELECT 10, 'return_district', 'varchar(64) DEFAULT NULL'
    UNION ALL SELECT 11, 'return_address', 'varchar(512) DEFAULT NULL'
    UNION ALL SELECT 12, 'service_code', 'varchar(16) NOT NULL DEFAULT ''247'''
    UNION ALL SELECT 13, 'return_service_code', 'varchar(16) NOT NULL DEFAULT ''2'''
) expected
WHERE EXISTS (
    SELECT 1 FROM information_schema.tables t
    WHERE t.table_schema = DATABASE()
      AND t.table_name = 'trade_merchant_shipping_card'
      AND t.table_type = 'BASE TABLE'
)
AND NOT EXISTS (
    SELECT 1 FROM information_schema.columns c
    WHERE c.table_schema = DATABASE()
      AND c.table_name = 'trade_merchant_shipping_card'
      AND c.column_name = expected.column_name
)
HAVING COUNT(*) > 0;
