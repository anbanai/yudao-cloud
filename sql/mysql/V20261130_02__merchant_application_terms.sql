-- 在运行商品服务的 MySQL 库执行。
CREATE TABLE IF NOT EXISTS `product_merchant_application_terms` (
    `id` bigint NOT NULL AUTO_INCREMENT,
    `tenant_id` bigint NOT NULL DEFAULT 0,
    `revision` int NOT NULL,
    `agreement_version` varchar(64) NOT NULL,
    `agreement_url` varchar(2048) NOT NULL,
    `privacy_policy_version` varchar(64) NOT NULL,
    `privacy_policy_url` varchar(2048) NOT NULL,
    `creator` varchar(64) DEFAULT '',
    `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
    `updater` varchar(64) DEFAULT '',
    `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    `deleted` bit NOT NULL DEFAULT b'0',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_merchant_terms_tenant_revision` (`tenant_id`, `revision`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商家入驻协议发布记录';
