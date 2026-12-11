-- 交易配置增加结算页运费提醒。可重复执行，适用于已部署旧版本数据库。
-- 发布更新后的交易服务前，请先在目标 MySQL 数据库执行本脚本。
SET @trade_delivery_shipping_notice_exists := (
  SELECT COUNT(*)
  FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = DATABASE()
    AND TABLE_NAME = 'trade_config'
    AND COLUMN_NAME = 'delivery_shipping_notice'
);
SET @trade_delivery_shipping_notice_sql := IF(
  @trade_delivery_shipping_notice_exists = 0,
  'ALTER TABLE `trade_config` ADD COLUMN `delivery_shipping_notice` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL COMMENT ''结算页运费提醒'' AFTER `delivery_pick_up_enabled`',
  'SELECT 1'
);
PREPARE trade_delivery_shipping_notice_stmt FROM @trade_delivery_shipping_notice_sql;
EXECUTE trade_delivery_shipping_notice_stmt;
DEALLOCATE PREPARE trade_delivery_shipping_notice_stmt;
