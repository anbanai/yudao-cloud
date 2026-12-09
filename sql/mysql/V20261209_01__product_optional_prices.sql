ALTER TABLE `product_sku`
    MODIFY COLUMN `market_price` int NULL DEFAULT NULL COMMENT '市场价，单位：分',
    MODIFY COLUMN `cost_price` int NULL DEFAULT NULL COMMENT '成本价，单位：分';

ALTER TABLE `product_spu`
    MODIFY COLUMN `market_price` int NULL DEFAULT NULL COMMENT '市场价，单位：分',
    MODIFY COLUMN `cost_price` int NULL DEFAULT NULL COMMENT '成本价，单位：分';

-- 旧版 cost_price 用 -1 表示未填写。保留显式填写的 0。
UPDATE product_sku SET cost_price = NULL WHERE cost_price = -1;

UPDATE product_spu AS spu
SET cost_price = (
    SELECT MIN(sku.cost_price) FROM product_sku AS sku
    WHERE sku.spu_id = spu.id AND sku.deleted = 0
)
WHERE spu.cost_price = -1;
