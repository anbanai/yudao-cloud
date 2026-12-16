-- 通用券继续使用 product_scope = 1，指定的 SPU 编号存放在 product_scope_values。
-- 老模板和已发券默认全部商品可用，发券时复制模板的适用规则。
SET @coupon_scope_ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'promotion_coupon_template' AND column_name = 'general_product_scope'
), 'SELECT 1', 'ALTER TABLE promotion_coupon_template ADD COLUMN general_product_scope tinyint NOT NULL DEFAULT 1
    COMMENT ''通用券适用商品：1 全部商品可用，2 指定商品可用，3 指定商品不可用'' AFTER product_scope');
PREPARE coupon_scope_statement FROM @coupon_scope_ddl;
EXECUTE coupon_scope_statement;
DEALLOCATE PREPARE coupon_scope_statement;

SET @coupon_scope_ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'promotion_coupon' AND column_name = 'general_product_scope'
), 'SELECT 1', 'ALTER TABLE promotion_coupon ADD COLUMN general_product_scope tinyint NOT NULL DEFAULT 1
    COMMENT ''通用券适用商品：1 全部商品可用，2 指定商品可用，3 指定商品不可用'' AFTER product_scope');
PREPARE coupon_scope_statement FROM @coupon_scope_ddl;
EXECUTE coupon_scope_statement;
DEALLOCATE PREPARE coupon_scope_statement;
