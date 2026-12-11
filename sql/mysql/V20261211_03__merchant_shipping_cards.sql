-- 执行期间暂停商品和模板写入。历史月结卡沿用原字段的加密格式。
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
                    AND b.merchant_id=c.merchant_id AND b.monthly_card=c.monthly_card);

DROP PROCEDURE IF EXISTS migrate_merchant_shipping_templates;
DELIMITER $$
CREATE PROCEDURE migrate_merchant_shipping_templates()
BEGIN
    DECLARE finished BOOLEAN DEFAULT FALSE;
    DECLARE tenant, merchant, old_id, new_id BIGINT;
    DECLARE used_templates CURSOR FOR
        SELECT DISTINCT s.tenant_id,s.merchant_id,s.delivery_template_id FROM product_spu s
        JOIN trade_delivery_express_template t ON t.id=s.delivery_template_id AND t.tenant_id=s.tenant_id
        WHERE t.merchant_id IS NULL AND t.deleted=0 AND s.merchant_id IS NOT NULL AND s.deleted=0;
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET finished=TRUE;
    DECLARE EXIT HANDLER FOR SQLEXCEPTION BEGIN ROLLBACK; RESIGNAL; END;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE()
                   AND table_name='trade_delivery_express_template' AND column_name='merchant_id') THEN
        ALTER TABLE trade_delivery_express_template ADD merchant_id bigint, ADD billing_card_id bigint,
            ADD sender_city varchar(64), ADD INDEX idx_template_merchant (tenant_id,merchant_id);
    END IF;
    START TRANSACTION;
    OPEN used_templates;
    migration: LOOP
        FETCH used_templates INTO tenant,merchant,old_id;
        IF finished THEN LEAVE migration; END IF;
        INSERT INTO trade_delivery_express_template (tenant_id,merchant_id,name,charge_mode,sort,billing_card_id,sender_city)
        SELECT tenant,merchant,t.name,t.charge_mode,t.sort,b.id,b.sender_city FROM trade_delivery_express_template t
        LEFT JOIN trade_merchant_logistics_config c ON c.tenant_id=tenant AND c.merchant_id=merchant AND c.deleted=0
        LEFT JOIN trade_merchant_shipping_card b ON b.tenant_id=tenant AND b.merchant_id=merchant
              AND b.monthly_card=c.monthly_card AND b.deleted=0 WHERE t.id=old_id;
        SET new_id=LAST_INSERT_ID();
        INSERT INTO trade_delivery_express_template_charge
          (tenant_id,template_id,area_ids,charge_mode,start_count,start_price,extra_count,extra_price)
          SELECT tenant,new_id,area_ids,charge_mode,start_count,start_price,extra_count,extra_price
          FROM trade_delivery_express_template_charge WHERE tenant_id=tenant AND template_id=old_id AND deleted=0;
        INSERT INTO trade_delivery_express_template_free (tenant_id,template_id,area_ids,free_price,free_count)
          SELECT tenant,new_id,area_ids,free_price,free_count FROM trade_delivery_express_template_free
          WHERE tenant_id=tenant AND template_id=old_id AND deleted=0;
        UPDATE product_spu SET delivery_template_id=new_id
        WHERE tenant_id=tenant AND merchant_id=merchant AND delivery_template_id=old_id AND deleted=0;
    END LOOP;
    CLOSE used_templates;
    COMMIT;
END$$
DELIMITER ;
CALL migrate_merchant_shipping_templates();
DROP PROCEDURE migrate_merchant_shipping_templates;
