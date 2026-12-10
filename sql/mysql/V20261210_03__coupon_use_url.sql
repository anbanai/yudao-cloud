-- 优惠券使用按钮的应用内跳转地址。
SET @add_coupon_template_use_url = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'promotion_coupon_template' AND column_name = 'use_url'
), 'SELECT 1', 'ALTER TABLE promotion_coupon_template ADD COLUMN use_url varchar(512) DEFAULT NULL COMMENT ''优惠券使用跳转地址''');
PREPARE add_coupon_template_use_url FROM @add_coupon_template_use_url;
EXECUTE add_coupon_template_use_url;
DEALLOCATE PREPARE add_coupon_template_use_url;

SET @add_coupon_use_url = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'promotion_coupon' AND column_name = 'use_url'
), 'SELECT 1', 'ALTER TABLE promotion_coupon ADD COLUMN use_url varchar(512) DEFAULT NULL COMMENT ''优惠券使用跳转地址''');
PREPARE add_coupon_use_url FROM @add_coupon_use_url;
EXECUTE add_coupon_use_url;
DEALLOCATE PREPARE add_coupon_use_url;
