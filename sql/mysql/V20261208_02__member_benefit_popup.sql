ALTER TABLE `member_benefit_definition`
    ADD COLUMN `popup_enabled` tinyint(1) NOT NULL DEFAULT 0 COMMENT '是否启用权益图片弹框' AFTER `icon`,
    ADD COLUMN `popup_image_url` varchar(255) NOT NULL DEFAULT '' COMMENT '权益弹框图片' AFTER `popup_enabled`;
