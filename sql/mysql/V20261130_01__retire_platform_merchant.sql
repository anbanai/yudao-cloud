-- 适用于已完成多商家升级的共库环境。在商城写入暂停期间执行，可重复执行。
-- 两类有赞导入授权表随模块安装。仅清理已退役商家的授权。
DROP PROCEDURE IF EXISTS tmp_revoke_retired_merchant_grants;
DELIMITER $$
CREATE PROCEDURE tmp_revoke_retired_merchant_grants()
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables
               WHERE table_schema = DATABASE() AND table_name = 'product_yz_import_grant') THEN
        DELETE g FROM product_yz_import_grant g JOIN product_merchant m ON m.id = g.merchant_id
        WHERE m.tenant_id = 0 AND m.name = '平台自营商家' AND m.owner_account_id IS NULL;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.tables
               WHERE table_schema = DATABASE() AND table_name = 'member_youzan_import_grant') THEN
        DELETE g FROM member_youzan_import_grant g JOIN product_merchant m ON m.id = g.merchant_id
        WHERE m.tenant_id = 0 AND m.name = '平台自营商家' AND m.owner_account_id IS NULL;
    END IF;
END$$
DELIMITER ;

-- 商品和品牌允许历史记录暂缺归属，后台首次绑定时校验真实商家与品牌。
ALTER TABLE product_spu MODIFY merchant_id bigint DEFAULT NULL COMMENT '商品销售商家编号';
ALTER TABLE product_brand MODIFY merchant_id bigint DEFAULT NULL COMMENT '品牌默认归属商家编号';
ALTER TABLE trade_order_item ALTER COLUMN merchant_name DROP DEFAULT;

START TRANSACTION;
UPDATE product_merchant
SET deleted = b'1', status = 40
WHERE tenant_id = 0 AND name = '平台自营商家' AND owner_account_id IS NULL AND deleted = b'0';

UPDATE product_spu s
JOIN product_merchant m ON m.id = s.merchant_id
SET s.merchant_id = NULL, s.status = IF(s.status = 1, 0, s.status)
WHERE m.tenant_id = 0 AND m.name = '平台自营商家' AND m.owner_account_id IS NULL;

UPDATE product_brand b
JOIN product_merchant m ON m.id = b.merchant_id
SET b.merchant_id = NULL
WHERE m.tenant_id = 0 AND m.name = '平台自营商家' AND m.owner_account_id IS NULL;

UPDATE product_spu SET status = 0 WHERE merchant_id IS NULL AND status = 1;

CALL tmp_revoke_retired_merchant_grants();
COMMIT;
DROP PROCEDURE tmp_revoke_retired_merchant_grants;

-- 按租户核实以下记录的商家，先绑定品牌，再编辑商品并重新上架。
SELECT tenant_id, id, name FROM product_brand WHERE deleted = 0 AND merchant_id IS NULL ORDER BY tenant_id, id;
SELECT tenant_id, id, name, brand_id FROM product_spu WHERE deleted = 0 AND merchant_id IS NULL ORDER BY tenant_id, id;
-- 原订单金额、售后、结算和商家快照保留，输出仍需核对履约主体的子单。
SELECT s.tenant_id, s.order_id, s.id AS sub_order_id, s.status, s.merchant_id
FROM trade_order_sub s JOIN product_merchant m ON m.id = s.merchant_id
WHERE m.tenant_id = 0 AND m.name = '平台自营商家' AND m.owner_account_id IS NULL AND s.deleted = 0
ORDER BY s.tenant_id, s.order_id, s.id;
-- 已绑定账号或其他租户的同名主体，使用真实商家资料更名后再恢复经营。
SELECT id, tenant_id, name, store_name FROM product_merchant
WHERE deleted = 0 AND (TRIM(name) IN ('平台自营', '平台自营商家') OR TRIM(store_name) IN ('平台自营', '平台自营商家'));
