-- 顺丰代发按店铺开启，已有店铺默认关闭。运单记录实际使用的代发商家。
SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.columns
                      WHERE table_schema = DATABASE() AND table_name = 'trade_merchant_logistics_config'
                        AND column_name = 'delegate_enabled'), 'SELECT 1',
              'ALTER TABLE trade_merchant_logistics_config ADD COLUMN delegate_enabled BIT(1) NOT NULL DEFAULT 0');
PREPARE sf_stmt FROM @ddl;
EXECUTE sf_stmt;
DEALLOCATE PREPARE sf_stmt;

SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.columns
                      WHERE table_schema = DATABASE() AND table_name = 'trade_logistics_waybill'
                        AND column_name = 'sf_delegate_merchant_id'), 'SELECT 1',
              'ALTER TABLE trade_logistics_waybill ADD COLUMN sf_delegate_merchant_id BIGINT DEFAULT NULL');
PREPARE sf_stmt FROM @ddl;
EXECUTE sf_stmt;
DEALLOCATE PREPARE sf_stmt;
