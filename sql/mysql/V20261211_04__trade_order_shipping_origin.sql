-- Add immutable fulfillment-origin snapshots to merchant suborders.
ALTER TABLE trade_order_sub
    ADD COLUMN shipping_card_id bigint DEFAULT NULL,
    ADD COLUMN shipping_card_name varchar(128) DEFAULT NULL,
    ADD COLUMN monthly_card varchar(512) DEFAULT NULL,
    ADD COLUMN sender_name varchar(128) DEFAULT NULL,
    ADD COLUMN sender_phone varchar(64) DEFAULT NULL,
    ADD COLUMN sender_province varchar(128) DEFAULT NULL,
    ADD COLUMN sender_city varchar(128) DEFAULT NULL,
    ADD COLUMN sender_district varchar(128) DEFAULT NULL,
    ADD COLUMN sender_address varchar(512) DEFAULT NULL,
    ADD COLUMN default_device_id bigint DEFAULT NULL,
    ADD UNIQUE INDEX uk_trade_order_sub_origin (order_id, merchant_id, shipping_card_id),
    DROP INDEX uk_trade_order_sub_order_merchant;
