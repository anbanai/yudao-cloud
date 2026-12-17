-- 退货新单产品独立配置。已有店铺未配置时兼容旧寄件产品。
SET @ddl = IF(EXISTS (SELECT 1 FROM information_schema.columns
                      WHERE table_schema = DATABASE() AND table_name = 'trade_merchant_logistics_config'
                        AND column_name = 'return_service_code'), 'SELECT 1',
              'ALTER TABLE trade_merchant_logistics_config ADD COLUMN return_service_code VARCHAR(32) DEFAULT NULL COMMENT ''顺丰退货新单产品编码''');
PREPARE sf_stmt FROM @ddl;
EXECUTE sf_stmt;
DEALLOCATE PREPARE sf_stmt;
