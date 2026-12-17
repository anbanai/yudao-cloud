-- Enable configurable fast refund for unshipped refund-only after-sales. Default off for safety.
SET @trade_fast_refund_exists := (
  SELECT COUNT(*)
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'trade_config'
    AND COLUMN_NAME = 'after_sale_fast_refund_enabled'
);
SET @trade_fast_refund_sql := IF(
  @trade_fast_refund_exists = 0,
  'ALTER TABLE `trade_config` ADD COLUMN `after_sale_fast_refund_enabled` bit(1) NOT NULL DEFAULT b''0'' COMMENT ''是否开启未发货订单快速退款'' AFTER `after_sale_return_reasons`',
  'SELECT 1'
);
PREPARE trade_fast_refund_stmt FROM @trade_fast_refund_sql;
EXECUTE trade_fast_refund_stmt;
DEALLOCATE PREPARE trade_fast_refund_stmt;
