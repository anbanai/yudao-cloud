-- 每人限领个数与发放数量使用相同的整数范围，-1 表示不限领。
ALTER TABLE promotion_coupon_template
    MODIFY COLUMN take_limit_count INT NOT NULL COMMENT '每人限领个数, -1 - 则表示不限制';
