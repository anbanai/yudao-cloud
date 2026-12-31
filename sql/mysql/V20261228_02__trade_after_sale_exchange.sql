ALTER TABLE `trade_after_sale`
    ADD COLUMN `exchange_logistics_id` bigint NULL COMMENT '换货替换品物流公司编号' AFTER `receive_reason`,
    ADD COLUMN `exchange_logistics_no` varchar(64) NULL COMMENT '换货替换品运单号' AFTER `exchange_logistics_id`,
    ADD COLUMN `exchange_delivery_time` datetime NULL COMMENT '商家登记换货运单时间' AFTER `exchange_logistics_no`,
    ADD COLUMN `exchange_receive_time` datetime NULL COMMENT '买家确认收到换货商品时间' AFTER `exchange_delivery_time`;

INSERT INTO `system_dict_data` (`sort`, `label`, `value`, `dict_type`, `status`, `color_type`, `css_class`, `remark`, `creator`, `create_time`, `updater`, `update_time`, `deleted`)
SELECT 30, '换货', '30', 'trade_after_sale_way', 0, 'warning', '', '交易售后的方式 - 换货', '1', NOW(), '1', NOW(), b'0'
WHERE NOT EXISTS (SELECT 1 FROM `system_dict_data` WHERE `dict_type` = 'trade_after_sale_way' AND `value` = '30' AND `deleted` = b'0');

INSERT INTO `system_dict_data` (`sort`, `label`, `value`, `dict_type`, `status`, `color_type`, `css_class`, `remark`, `creator`, `create_time`, `updater`, `update_time`, `deleted`)
SELECT 41, '待商家寄出', '41', 'trade_after_sale_status', 0, 'warning', '', '交易售后状态 - 待商家寄出换货商品', '1', NOW(), '1', NOW(), b'0'
WHERE NOT EXISTS (SELECT 1 FROM `system_dict_data` WHERE `dict_type` = 'trade_after_sale_status' AND `value` = '41' AND `deleted` = b'0');

INSERT INTO `system_dict_data` (`sort`, `label`, `value`, `dict_type`, `status`, `color_type`, `css_class`, `remark`, `creator`, `create_time`, `updater`, `update_time`, `deleted`)
SELECT 42, '待买家收货', '42', 'trade_after_sale_status', 0, 'primary', '', '交易售后状态 - 待买家确认换货收货', '1', NOW(), '1', NOW(), b'0'
WHERE NOT EXISTS (SELECT 1 FROM `system_dict_data` WHERE `dict_type` = 'trade_after_sale_status' AND `value` = '42' AND `deleted` = b'0');

INSERT INTO `system_dict_data` (`sort`, `label`, `value`, `dict_type`, `status`, `color_type`, `css_class`, `remark`, `creator`, `create_time`, `updater`, `update_time`, `deleted`)
SELECT 30, '已换货', '30', 'trade_order_item_after_sale_status', 0, 'success', '', '交易订单项的售后状态 - 已换货', '1', NOW(), '1', NOW(), b'0'
WHERE NOT EXISTS (SELECT 1 FROM `system_dict_data` WHERE `dict_type` = 'trade_order_item_after_sale_status' AND `value` = '30' AND `deleted` = b'0');
