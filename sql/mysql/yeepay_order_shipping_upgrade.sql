-- MySQL 8，适用于已初始化易宝资金表且尚未执行本次升级的业务库。
-- 支付和交易分库部署时，在各自业务库执行对应部分。

-- 支付库
ALTER TABLE `pay_fund_order`
  ADD COLUMN `wx_app_id` varchar(64) DEFAULT NULL,
  ADD COLUMN `fund_control_status` varchar(16) DEFAULT NULL,
  ADD COLUMN `fund_unfrozen_time` datetime DEFAULT NULL;

ALTER TABLE `pay_fund_detail`
  ADD COLUMN `fund_control_status` varchar(16) DEFAULT NULL,
  ADD COLUMN `fund_unfrozen_time` datetime DEFAULT NULL;

ALTER TABLE `pay_refund_fund_detail`
  ADD COLUMN `during_fund_control` tinyint DEFAULT NULL;

-- 交易库
CREATE TABLE IF NOT EXISTS `trade_wechat_shipping_task` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `order_id` bigint NOT NULL,
  `sub_order_id` bigint NOT NULL DEFAULT 0 COMMENT '0 表示历史整单或自提核销整单',
  `pay_order_id` bigint NOT NULL,
  `app_id` varchar(64) NOT NULL,
  `transaction_id` varchar(128) DEFAULT NULL COMMENT '已核验、用于收货的微信支付单号',
  `merchant_id` varchar(64) DEFAULT NULL,
  `merchant_trade_no` varchar(128) DEFAULT NULL,
  `receipt_transaction_id` varchar(128) DEFAULT NULL COMMENT '微信回查单号，合单使用实际微信子单',
  `receipt_merchant_id` varchar(64) DEFAULT NULL,
  `receipt_merchant_trade_no` varchar(128) DEFAULT NULL,
  `payer_open_id` varchar(128) DEFAULT NULL COMMENT '用于服务端校验回查归属',
  `logistics_type` int NOT NULL,
  `express_company` varchar(128) DEFAULT NULL,
  `tracking_no` varchar(128) DEFAULT NULL,
  `item_desc` varchar(120) NOT NULL,
  `receiver_contact` varchar(64) DEFAULT NULL COMMENT '掩码联系方式',
  `status` varchar(24) NOT NULL,
  `attempts` int NOT NULL DEFAULT 0,
  `error_code` varchar(64) DEFAULT NULL,
  `next_retry_time` datetime DEFAULT NULL,
  `creator` varchar(64) DEFAULT '',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  `tenant_id` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_trade_wechat_shipping_order` (`tenant_id`, `order_id`, `sub_order_id`),
  KEY `idx_trade_wechat_shipping_retry` (`tenant_id`, `status`, `next_retry_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='易宝小程序微信发货同步任务';
