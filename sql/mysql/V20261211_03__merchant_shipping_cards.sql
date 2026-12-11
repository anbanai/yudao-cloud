-- MySQL 8. For a partial upgrade or a replay, see docs/merchant-shipping-cards.md.
ALTER TABLE trade_delivery_express_template
    ADD COLUMN merchant_id bigint DEFAULT NULL,
    ADD COLUMN billing_card_id bigint DEFAULT NULL,
    ADD COLUMN sender_city varchar(64) DEFAULT NULL,
    ADD INDEX idx_template_merchant (tenant_id, merchant_id);

-- 可重跑的数据迁移从此处开始。停写期间按顺序逐条执行，遇错停止。
CREATE TABLE IF NOT EXISTS trade_merchant_shipping_card (
    id bigint NOT NULL AUTO_INCREMENT PRIMARY KEY,
    tenant_id bigint NOT NULL, merchant_id bigint NOT NULL, name varchar(64) NOT NULL,
    monthly_card varchar(512) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    default_device_id bigint, sender_name varchar(64), sender_phone varchar(64),
    sender_province varchar(64), sender_city varchar(64), sender_district varchar(64), sender_address varchar(512),
    status varchar(16) NOT NULL DEFAULT 'PENDING', verification_message varchar(255),
    creator varchar(64) DEFAULT '', updater varchar(64) DEFAULT '',
    create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted bit NOT NULL DEFAULT 0,
    UNIQUE KEY uk_merchant_card (tenant_id, merchant_id, monthly_card)
) ENGINE=InnoDB;

INSERT INTO trade_merchant_shipping_card
    (tenant_id, merchant_id, name, monthly_card, default_device_id, sender_name, sender_phone,
     sender_province, sender_city, sender_district, sender_address, verification_message)
SELECT c.tenant_id, c.merchant_id, '原顺丰月结卡', c.monthly_card,
       (SELECT MIN(d.id) FROM trade_logistics_print_device d
         WHERE d.tenant_id=c.tenant_id AND d.merchant_id=c.merchant_id
           AND d.default_flag=1 AND d.enrollment_key IS NULL AND d.status=0 AND d.deleted=0),
       c.sender_name,c.sender_phone,c.sender_province,c.sender_city,c.sender_district,c.sender_address,
       '请核对发件地址、默认工作站并核验顺丰授权'
  FROM trade_merchant_logistics_config c
 WHERE c.deleted=0 AND c.monthly_card IS NOT NULL AND c.monthly_card <> ''
   AND NOT EXISTS (SELECT 1 FROM trade_merchant_shipping_card b WHERE b.tenant_id=c.tenant_id
                    AND b.merchant_id=c.merchant_id AND b.monthly_card=CONVERT(c.monthly_card USING ascii) COLLATE ascii_bin);

-- Keep the source-to-copy IDs between statements so each SQL-plan step can run
-- on its own connection. The maintenance window must prevent concurrent inserts.
CREATE TABLE IF NOT EXISTS shipping_template_migration_map (
    old_template_id bigint NOT NULL,
    tenant_id bigint NOT NULL,
    merchant_id bigint NOT NULL,
    new_template_id bigint NOT NULL,
    PRIMARY KEY (old_template_id, tenant_id, merchant_id),
    UNIQUE KEY uk_shipping_template_migration_new_id (new_template_id)
) ENGINE=InnoDB;

INSERT INTO shipping_template_migration_map
    (old_template_id, tenant_id, merchant_id, new_template_id)
SELECT candidates.old_template_id, candidates.tenant_id, candidates.merchant_id,
       id_range.max_id + ROW_NUMBER() OVER (
           ORDER BY candidates.tenant_id, candidates.merchant_id, candidates.old_template_id
       )
  FROM (
        SELECT DISTINCT s.delivery_template_id AS old_template_id, s.tenant_id, s.merchant_id
          FROM product_spu s
          JOIN trade_delivery_express_template t
            ON t.id=s.delivery_template_id AND t.tenant_id=s.tenant_id
         WHERE t.merchant_id IS NULL AND t.deleted=0 AND s.merchant_id IS NOT NULL AND s.deleted=0
       ) candidates
 CROSS JOIN (
       SELECT GREATEST(
           COALESCE((SELECT MAX(id) FROM trade_delivery_express_template), 0),
           COALESCE((SELECT MAX(delivery_template_id) FROM product_spu), 0),
           COALESCE((SELECT MAX(template_id) FROM trade_delivery_express_template_charge), 0),
           COALESCE((SELECT MAX(template_id) FROM trade_delivery_express_template_free), 0),
           COALESCE((SELECT MAX(new_template_id) FROM shipping_template_migration_map), 0)
       ) AS max_id
 ) id_range
  LEFT JOIN shipping_template_migration_map existing
    ON existing.old_template_id=candidates.old_template_id
   AND existing.tenant_id=candidates.tenant_id AND existing.merchant_id=candidates.merchant_id
 WHERE existing.old_template_id IS NULL;

INSERT INTO trade_delivery_express_template
    (id, tenant_id, merchant_id, name, charge_mode, sort, billing_card_id, sender_city)
SELECT m.new_template_id, m.tenant_id, m.merchant_id, t.name, t.charge_mode, t.sort,
       b.id, b.sender_city
  FROM shipping_template_migration_map m
  JOIN trade_delivery_express_template t ON t.id=m.old_template_id AND t.tenant_id=m.tenant_id
  LEFT JOIN trade_merchant_logistics_config c
    ON c.tenant_id=m.tenant_id AND c.merchant_id=m.merchant_id AND c.deleted=0
  LEFT JOIN trade_merchant_shipping_card b
    ON b.tenant_id=m.tenant_id AND b.merchant_id=m.merchant_id
   AND b.monthly_card=CONVERT(c.monthly_card USING ascii) COLLATE ascii_bin AND b.deleted=0
 WHERE NOT EXISTS (
       SELECT 1 FROM trade_delivery_express_template dest
        WHERE dest.id=m.new_template_id AND dest.tenant_id=m.tenant_id AND dest.merchant_id=m.merchant_id
          AND dest.deleted=0 AND dest.name=t.name AND dest.charge_mode=t.charge_mode AND dest.sort=t.sort
          AND dest.billing_card_id <=> b.id AND CAST(dest.sender_city AS BINARY) <=> CAST(b.sender_city AS BINARY)
 );

INSERT INTO trade_delivery_express_template_charge
    (tenant_id,template_id,area_ids,charge_mode,start_count,start_price,extra_count,extra_price)
SELECT m.tenant_id,m.new_template_id,r.area_ids,r.charge_mode,r.start_count,r.start_price,r.extra_count,r.extra_price
  FROM shipping_template_migration_map m
  JOIN trade_delivery_express_template_charge r
    ON r.tenant_id=m.tenant_id AND r.template_id=m.old_template_id AND r.deleted=0
 WHERE NOT EXISTS (
       SELECT 1 FROM trade_delivery_express_template_charge dest
        WHERE dest.tenant_id=m.tenant_id AND dest.template_id=m.new_template_id AND dest.deleted=0
 );

INSERT INTO trade_delivery_express_template_free
    (tenant_id,template_id,area_ids,free_price,free_count)
SELECT m.tenant_id,m.new_template_id,r.area_ids,r.free_price,r.free_count
  FROM shipping_template_migration_map m
  JOIN trade_delivery_express_template_free r
    ON r.tenant_id=m.tenant_id AND r.template_id=m.old_template_id AND r.deleted=0
 WHERE NOT EXISTS (
       SELECT 1 FROM trade_delivery_express_template_free dest
        WHERE dest.tenant_id=m.tenant_id AND dest.template_id=m.new_template_id AND dest.deleted=0
 );

UPDATE product_spu s
JOIN shipping_template_migration_map m
  ON m.old_template_id=s.delivery_template_id AND m.tenant_id=s.tenant_id AND m.merchant_id=s.merchant_id
SET s.delivery_template_id=m.new_template_id
WHERE s.deleted=0;

DROP TABLE shipping_template_migration_map;
