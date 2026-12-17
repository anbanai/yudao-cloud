-- MySQL 8. 在旧物流设置与月结卡写入暂停期间执行，先升级数据库，再上线应用。
ALTER TABLE trade_merchant_shipping_card
    ADD COLUMN default_weight_kg decimal(10,3) DEFAULT NULL,
    ADD COLUMN paper_width_mm int DEFAULT NULL,
    ADD COLUMN paper_height_mm int DEFAULT NULL,
    ADD COLUMN dpi int DEFAULT NULL,
    ADD COLUMN return_same_as_sender bit NOT NULL DEFAULT b'1',
    ADD COLUMN return_name varchar(64) DEFAULT NULL,
    ADD COLUMN return_phone varchar(64) DEFAULT NULL,
    ADD COLUMN return_province varchar(64) DEFAULT NULL,
    ADD COLUMN return_city varchar(64) DEFAULT NULL,
    ADD COLUMN return_district varchar(64) DEFAULT NULL,
    ADD COLUMN return_address varchar(512) DEFAULT NULL;

-- 把此前店铺共用的设置复制给同租户、同商家的现有卡。
UPDATE trade_merchant_shipping_card b
  JOIN trade_merchant_logistics_config c
    ON c.tenant_id = b.tenant_id AND c.merchant_id = b.merchant_id AND c.deleted = b'0'
   SET b.default_weight_kg = c.default_weight_kg,
       b.paper_width_mm = c.paper_width_mm, b.paper_height_mm = c.paper_height_mm, b.dpi = c.dpi,
       b.return_same_as_sender = COALESCE(c.return_same_as_sender, b'1'),
       b.return_name = c.return_name, b.return_phone = c.return_phone,
       b.return_province = c.return_province, b.return_city = c.return_city,
       b.return_district = c.return_district, b.return_address = c.return_address
 WHERE b.deleted = b'0';
