-- 历史内部备注仅在后台保留，不回填到装箱明细。
SET @add_merchant_remark = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'trade_order_sub' AND column_name = 'merchant_remark'
), 'SELECT 1', 'ALTER TABLE trade_order_sub ADD COLUMN merchant_remark varchar(200) DEFAULT NULL COMMENT ''装箱明细商家备注''');
PREPARE add_merchant_remark FROM @add_merchant_remark;
EXECUTE add_merchant_remark;
DEALLOCATE PREPARE add_merchant_remark;
