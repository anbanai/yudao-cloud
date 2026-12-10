-- 兼容旧库及通过 multi_merchant.sql 初始化的新库。
SET @add_buyer_remark = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'trade_order_sub' AND column_name = 'buyer_remark'
), 'SELECT 1', 'ALTER TABLE trade_order_sub ADD COLUMN buyer_remark varchar(200) DEFAULT NULL COMMENT ''给本商家的买家备注''');
PREPARE add_buyer_remark FROM @add_buyer_remark;
EXECUTE add_buyer_remark;
DEALLOCATE PREPARE add_buyer_remark;
