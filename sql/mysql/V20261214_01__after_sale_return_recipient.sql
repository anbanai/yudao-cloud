-- 本次售后的退货收件地址快照；不修改订单或商家默认退货地址。可重复执行。
SET @return_recipient_ddl = IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'trade_after_sale'
             AND COLUMN_NAME = 'return_recipient_override'),
    'SELECT 1',
    'ALTER TABLE `trade_after_sale` ADD COLUMN `return_recipient_override` json DEFAULT NULL COMMENT ''本次售后退货地址覆盖快照'''
);
PREPARE return_recipient_statement FROM @return_recipient_ddl;
EXECUTE return_recipient_statement;
DEALLOCATE PREPARE return_recipient_statement;
