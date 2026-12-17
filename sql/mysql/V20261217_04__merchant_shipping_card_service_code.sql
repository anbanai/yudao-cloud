-- MySQL 8. Existing cards keep the current ecommerce standard product.
ALTER TABLE trade_merchant_shipping_card
    ADD COLUMN service_code varchar(16) NOT NULL DEFAULT '247';
