-- 成交时保存子单发货地。历史履约单保留空快照，继续使用原物流路径。
DROP PROCEDURE IF EXISTS upgrade_trade_order_shipping_origin;
DELIMITER $$
CREATE PROCEDURE upgrade_trade_order_shipping_origin()
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND column_name = 'shipping_card_id') THEN
        ALTER TABLE trade_order_sub ADD COLUMN shipping_card_id bigint DEFAULT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND column_name = 'shipping_card_name') THEN
        ALTER TABLE trade_order_sub ADD COLUMN shipping_card_name varchar(128) DEFAULT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND column_name = 'monthly_card') THEN
        ALTER TABLE trade_order_sub ADD COLUMN monthly_card varchar(512) DEFAULT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND column_name = 'sender_name') THEN
        ALTER TABLE trade_order_sub ADD COLUMN sender_name varchar(128) DEFAULT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND column_name = 'sender_phone') THEN
        ALTER TABLE trade_order_sub ADD COLUMN sender_phone varchar(64) DEFAULT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND column_name = 'sender_province') THEN
        ALTER TABLE trade_order_sub ADD COLUMN sender_province varchar(128) DEFAULT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND column_name = 'sender_city') THEN
        ALTER TABLE trade_order_sub ADD COLUMN sender_city varchar(128) DEFAULT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND column_name = 'sender_district') THEN
        ALTER TABLE trade_order_sub ADD COLUMN sender_district varchar(128) DEFAULT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND column_name = 'sender_address') THEN
        ALTER TABLE trade_order_sub ADD COLUMN sender_address varchar(512) DEFAULT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND column_name = 'default_device_id') THEN
        ALTER TABLE trade_order_sub ADD COLUMN default_device_id bigint DEFAULT NULL;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE()
                   AND table_name = 'trade_order_sub' AND index_name = 'uk_trade_order_sub_origin') THEN
        ALTER TABLE trade_order_sub ADD UNIQUE INDEX uk_trade_order_sub_origin (order_id, merchant_id, shipping_card_id);
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.statistics WHERE table_schema = DATABASE()
               AND table_name = 'trade_order_sub' AND index_name = 'uk_trade_order_sub_order_merchant') THEN
        ALTER TABLE trade_order_sub DROP INDEX uk_trade_order_sub_order_merchant;
    END IF;
END$$
DELIMITER ;
CALL upgrade_trade_order_shipping_origin();
DROP PROCEDURE upgrade_trade_order_shipping_origin;
