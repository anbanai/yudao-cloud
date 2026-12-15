-- 优惠券模型收敛：模板仅保留「普通优惠券 / 新人券」，指定发放改为发券动作。
-- 旧模板合并后先停用，防止原定向券未经运营确认就出现在公开领券入口。
UPDATE `promotion_coupon_template`
SET `take_type` = 1, `status` = 1
WHERE `take_type` = 2;

UPDATE `promotion_coupon_template`
SET `take_limit_count` = 1, `newcomer_only` = b'0'
WHERE `take_type` = 3;

ALTER TABLE `promotion_coupon`
    CHANGE COLUMN `take_type` `issue_type` tinyint NOT NULL COMMENT '发放来源：1 用户领取，2 后台发放，3 注册赠送';

UPDATE `system_dict_type`
SET `name` = '优惠券模板类型', `remark` = '优惠券模板类型'
WHERE `type` = 'promotion_coupon_take_type';

UPDATE `system_dict_data`
SET `label` = '普通优惠券', `remark` = '优惠券模板类型 - 普通优惠券'
WHERE `dict_type` = 'promotion_coupon_take_type' AND `value` = '1';

DELETE FROM `system_dict_data`
WHERE `dict_type` = 'promotion_coupon_take_type' AND `value` = '2';

UPDATE `system_dict_data`
SET `remark` = '新人注册后自动发放，无需领取'
WHERE `dict_type` = 'promotion_coupon_take_type' AND `value` = '3';
