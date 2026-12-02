-- 会员等级数值为 INT，预留 L 前缀和完整的十进制数值。
ALTER TABLE product_spu
    MODIFY COLUMN buy_limit_level VARCHAR(11) NOT NULL DEFAULT 'ALL' COMMENT 'Eligible member tier';
