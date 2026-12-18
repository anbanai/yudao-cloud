-- 已有卡和新增卡的退货新单默认顺丰标快。原单拒收、已预约运单不受影响。
ALTER TABLE trade_merchant_shipping_card
    ADD COLUMN return_service_code varchar(16) NOT NULL DEFAULT '2';
