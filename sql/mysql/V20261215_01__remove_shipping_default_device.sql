-- 删除月结卡及履约单中的默认工作站，打印时由操作人员选择在线工作站。
-- 支持已完成或未完成历史字段迁移的数据库重复执行。
SET @drop_card_device = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'trade_merchant_shipping_card' AND column_name = 'default_device_id'),
    'ALTER TABLE trade_merchant_shipping_card DROP COLUMN default_device_id', 'SELECT 1');
PREPARE drop_card_device_stmt FROM @drop_card_device;
EXECUTE drop_card_device_stmt;
DEALLOCATE PREPARE drop_card_device_stmt;

SET @drop_order_device = IF(EXISTS(SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'trade_order_sub' AND column_name = 'default_device_id'),
    'ALTER TABLE trade_order_sub DROP COLUMN default_device_id', 'SELECT 1');
PREPARE drop_order_device_stmt FROM @drop_order_device;
EXECUTE drop_order_device_stmt;
DEALLOCATE PREPARE drop_order_device_stmt;
