-- 在交易服务使用的业务库执行。旧运单默认按“未确认拒单”处理，保留原有重试语义。
SELECT CONCAT_WS(', ',
    IF(COUNT(CASE WHEN column_name = 'creation_rejected' THEN 1 END) = 0,
       'ADD COLUMN creation_rejected bit(1) NOT NULL DEFAULT b''0'' COMMENT ''顺丰明确拒绝下单''', NULL),
    IF(COUNT(CASE WHEN column_name = 'create_request_snapshot' THEN 1 END) = 0,
       'ADD COLUMN create_request_snapshot mediumtext', NULL),
    IF(MAX(CASE WHEN column_name = 'template_code' THEN character_maximum_length END) < 96,
       'MODIFY COLUMN template_code varchar(96) DEFAULT NULL', NULL)
) INTO @sf_waybill_changes
FROM information_schema.columns
WHERE table_schema = DATABASE() AND table_name = 'trade_logistics_waybill';

SET @sf_waybill_sql = IF(@sf_waybill_changes = '', 'SELECT 1',
    CONCAT('ALTER TABLE trade_logistics_waybill ', @sf_waybill_changes));
PREPARE sf_waybill_stmt FROM @sf_waybill_sql;
EXECUTE sf_waybill_stmt;
DEALLOCATE PREPARE sf_waybill_stmt;
