-- 茶引力易宝 ptssfk 多商家合单支付：MySQL 升级 SQL
--
-- 仅用于 pay_fund_order、pay_fund_detail、pay_divide_request 已存在，且尚未包含本次新增字段的环境。
-- 执行前先选择目标数据库并备份。执行一次即可，不要重复执行。
-- 全新环境使用 yeepay_fund.sql 中的完整建表结构，不执行本升级 SQL。
-- MySQL DDL 会隐式提交，不能通过事务回滚。

SELECT DATABASE() AS target_database;

-- 1. 合单支付凭证及平台分账比例快照
ALTER TABLE `pay_fund_order`
  ADD COLUMN `combine_sub_order_detail` text DEFAULT NULL COMMENT '易宝合单子单明细请求快照' AFTER `collection_merchant_no`,
  ADD COLUMN `combine_order_token` varchar(256) DEFAULT NULL COMMENT '易宝合单交易 token' AFTER `combine_sub_order_detail`,
  ADD COLUMN `combine_unique_order_no` varchar(64) DEFAULT NULL COMMENT '易宝合单交易唯一订单号' AFTER `combine_order_token`,
  ADD COLUMN `platform_divide_proportion` decimal(5,2) NOT NULL DEFAULT 1.00 COMMENT '平台分账比例快照，百分比' AFTER `divide_plan_data`;

-- 2. 商家子单清算状态及清算金额
ALTER TABLE `pay_fund_detail`
  ADD COLUMN `clearing_status` tinyint DEFAULT NULL COMMENT '子单清算状态' AFTER `divide_detail_no`,
  ADD COLUMN `clearing_retry_count` int NOT NULL DEFAULT 0 COMMENT '子单清算查询重试次数' AFTER `clearing_status`,
  ADD COLUMN `clearing_next_retry_time` datetime DEFAULT NULL COMMENT '子单下次清算查询时间' AFTER `clearing_retry_count`,
  ADD COLUMN `clearing_success_time` datetime DEFAULT NULL COMMENT '子单清算成功时间' AFTER `clearing_next_retry_time`,
  ADD COLUMN `channel_order_no` varchar(64) DEFAULT NULL COMMENT '易宝子单流水号' AFTER `clearing_success_time`,
  ADD COLUMN `settle_amount` bigint DEFAULT NULL COMMENT '易宝子单清算金额，单位分' AFTER `channel_order_no`,
  ADD COLUMN `un_split_amount` bigint DEFAULT NULL COMMENT '易宝子单待分账金额，单位分' AFTER `settle_amount`;

-- 3. 比例分账实际金额；改为允许同一资金主单按商家子单分别申请分账
ALTER TABLE `pay_divide_request`
  ADD COLUMN `platform_amount` bigint DEFAULT NULL COMMENT '平台实际分账金额，单位分' AFTER `price`,
  ADD COLUMN `merchant_amount` bigint DEFAULT NULL COMMENT '商家实际分账金额，单位分' AFTER `platform_amount`,
  DROP INDEX `uk_pay_divide_request_fund_order`;

-- 4. 升级后核对：字段查询应返回 13 行，索引查询应返回 0 行。
SELECT `table_name`, `column_name`, `column_type`, `column_default`
FROM `information_schema`.`columns`
WHERE `table_schema` = DATABASE()
  AND ((`table_name` = 'pay_fund_order' AND `column_name` IN (
          'combine_sub_order_detail', 'combine_order_token', 'combine_unique_order_no', 'platform_divide_proportion'))
    OR (`table_name` = 'pay_fund_detail' AND `column_name` IN (
          'clearing_status', 'clearing_retry_count', 'clearing_next_retry_time', 'clearing_success_time',
          'channel_order_no', 'settle_amount', 'un_split_amount'))
    OR (`table_name` = 'pay_divide_request' AND `column_name` IN ('platform_amount', 'merchant_amount')))
ORDER BY `table_name`, `ordinal_position`;

SELECT `index_name`
FROM `information_schema`.`statistics`
WHERE `table_schema` = DATABASE()
  AND `table_name` = 'pay_divide_request'
  AND `index_name` = 'uk_pay_divide_request_fund_order';
