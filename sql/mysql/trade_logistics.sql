-- 顺丰直连 + PrintBridge 打单（MySQL 8）
-- 不删除、不修改 trade_wechat_logistics_* 历史表。

CREATE TABLE IF NOT EXISTS `trade_logistics_account` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `name` varchar(64) NOT NULL,
  `logistics_id` bigint NOT NULL COMMENT 'trade_delivery_express.id（顺丰）',
  `endpoint` varchar(255) NOT NULL,
  `partner_id` varchar(512) NOT NULL COMMENT '加密保存',
  `check_word` varchar(512) NOT NULL COMMENT '加密保存',
  `signing_mode` varchar(24) NOT NULL DEFAULT 'STANDARD_MD5' COMMENT '顺丰数字签名模式',
  `service_code` varchar(32) DEFAULT NULL,
  `template_code` varchar(64) DEFAULT NULL,
  `sender_name` varchar(64) DEFAULT NULL,
  `sender_phone` varchar(32) DEFAULT NULL,
  `sender_province` varchar(64) DEFAULT NULL,
  `sender_city` varchar(64) DEFAULT NULL,
  `sender_district` varchar(64) DEFAULT NULL,
  `sender_address` varchar(512) DEFAULT NULL,
  `default_weight_kg` decimal(10,3) DEFAULT NULL,
  `paper_width_mm` int DEFAULT NULL,
  `paper_height_mm` int DEFAULT NULL,
  `dpi` int DEFAULT NULL,
  `default_flag` bit(1) NOT NULL DEFAULT b'0',
  `status` tinyint NOT NULL DEFAULT 0,
  `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  KEY `idx_logistics_account_tenant_status` (`tenant_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='顺丰开放平台账号';

CREATE TABLE IF NOT EXISTS `trade_merchant_logistics_config` (
  `delegate_enabled` bit(1) NOT NULL DEFAULT 0 COMMENT '允许平台使用本店顺丰配置代发',
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `merchant_id` bigint NOT NULL COMMENT '商家编号',
  `monthly_card` varchar(512) NOT NULL COMMENT '顺丰月结卡，加密保存',
  `service_code` varchar(32) DEFAULT NULL,
  `return_service_code` varchar(32) DEFAULT NULL COMMENT '顺丰退货新单产品编码',
  `default_weight_kg` decimal(10,3) DEFAULT NULL,
  `paper_width_mm` int DEFAULT NULL,
  `paper_height_mm` int DEFAULT NULL,
  `dpi` int DEFAULT NULL,
  `sender_name` varchar(64) DEFAULT NULL,
  `sender_phone` varchar(32) DEFAULT NULL,
  `sender_province` varchar(64) DEFAULT NULL,
  `sender_city` varchar(64) DEFAULT NULL,
  `sender_district` varchar(64) DEFAULT NULL,
  `sender_address` varchar(512) DEFAULT NULL,
  `return_same_as_sender` bit(1) NOT NULL DEFAULT b'1',
  `return_name` varchar(64) DEFAULT NULL,
  `return_phone` varchar(32) DEFAULT NULL,
  `return_province` varchar(64) DEFAULT NULL,
  `return_city` varchar(64) DEFAULT NULL,
  `return_district` varchar(64) DEFAULT NULL,
  `return_address` varchar(512) DEFAULT NULL,
  `creator` varchar(64) DEFAULT '',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '',
  `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_merchant_logistics_config` (`tenant_id`,`merchant_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='商家顺丰物流配置';

CREATE TABLE IF NOT EXISTS `trade_logistics_waybill` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `order_id` bigint NOT NULL,
  `sub_order_id` bigint DEFAULT NULL COMMENT '商家履约订单编号',
  `merchant_id` bigint DEFAULT NULL COMMENT '商家编号快照',
  `sf_delegate_merchant_id` bigint DEFAULT NULL COMMENT '本运单顺丰代发商家',
  `order_no` varchar(64) NOT NULL,
  `account_id` bigint NOT NULL,
  `logistics_id` bigint NOT NULL,
  `requested_device_id` bigint DEFAULT NULL,
  `provider_order_no` varchar(128) NOT NULL,
  `waybill_no` varchar(64) DEFAULT NULL,
  `status` varchar(16) NOT NULL COMMENT 'CREATING/CREATED/UNKNOWN/FAILED/CANCELLING/CANCEL_UNKNOWN/CANCELLED',
  `creation_rejected` bit(1) NOT NULL DEFAULT b'0' COMMENT '顺丰明确拒绝下单',
  `active_order_id` bigint GENERATED ALWAYS AS (CASE WHEN `deleted` = b'0' AND `status` <> 'CANCELLED' THEN `order_id` ELSE NULL END) STORED,
  `label_file_id` bigint DEFAULT NULL COMMENT 'infra_file.id',
  `label_url` varchar(1024) DEFAULT NULL,
  `label_content_type` varchar(32) DEFAULT NULL,
  `label_checksum` varchar(64) DEFAULT NULL,
  `label_size` bigint DEFAULT NULL,
  `template_code` varchar(96) DEFAULT NULL,
  `paper_width_mm` int DEFAULT NULL,
  `paper_height_mm` int DEFAULT NULL,
  `dpi` int DEFAULT NULL,
  `delivery_status` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/DELIVERED/CONFLICT',
  `error_code` varchar(64) DEFAULT NULL,
  `error_message` varchar(1024) DEFAULT NULL,
  `provider_response` longtext,
  `last_sync_time` datetime DEFAULT NULL,
  `delivered_time` datetime DEFAULT NULL,
  `cancelled_time` datetime DEFAULT NULL,
  `create_request_snapshot` mediumtext DEFAULT NULL,
  `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  KEY `idx_logistics_active_order` (`tenant_id`,`active_order_id`),
  UNIQUE KEY `uk_logistics_provider_order` (`tenant_id`,`provider_order_no`),
  UNIQUE KEY `uk_logistics_waybill_no` (`tenant_id`,`waybill_no`),
  KEY `idx_logistics_waybill_status` (`tenant_id`,`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='顺丰运单';

CREATE TABLE IF NOT EXISTS `trade_logistics_print_device` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `device_code` varchar(64) NOT NULL,
  `device_name` varchar(128) NOT NULL,
  `printer_name` varchar(255) DEFAULT NULL COMMENT 'Windows 打印机名称',
  `token_hash` char(64) NOT NULL,
  `enrollment_key` varchar(32) DEFAULT NULL COMMENT '首次连接占位键；连接成功后清空',
  `default_flag` bit(1) NOT NULL DEFAULT b'0',
  `status` tinyint NOT NULL DEFAULT 0,
  `version` varchar(32) DEFAULT NULL,
  `last_poll_time` datetime DEFAULT NULL,
  `token_created_time` datetime NOT NULL,
  `disabled_time` datetime DEFAULT NULL,
  `merchant_id` bigint DEFAULT NULL,
  `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_logistics_device_code` (`tenant_id`,`merchant_id`,`device_code`,`deleted`),
  UNIQUE KEY `uk_logistics_device_token` (`token_hash`),
  UNIQUE KEY `uk_logistics_device_enrollment` (`tenant_id`,`merchant_id`,`enrollment_key`,`deleted`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='PrintBridge 设备';

-- 兼容已执行旧版脚本的数据库。
SET @logistics_printer_name_count = (
  SELECT COUNT(*) FROM `information_schema`.`columns`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'trade_logistics_print_device'
    AND `column_name` = 'printer_name'
);
SET @logistics_printer_name_sql = IF(
  @logistics_printer_name_count = 0,
  'ALTER TABLE `trade_logistics_print_device` ADD COLUMN `printer_name` varchar(255) DEFAULT NULL COMMENT ''Windows 打印机名称'' AFTER `device_name`',
  'SELECT 1'
);
PREPARE logistics_printer_name_stmt FROM @logistics_printer_name_sql;
EXECUTE logistics_printer_name_stmt;
DEALLOCATE PREPARE logistics_printer_name_stmt;

SET @logistics_enrollment_key_count = (
  SELECT COUNT(*) FROM `information_schema`.`columns`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'trade_logistics_print_device'
    AND `column_name` = 'enrollment_key'
);
SET @logistics_enrollment_key_sql = IF(
  @logistics_enrollment_key_count = 0,
  'ALTER TABLE `trade_logistics_print_device` ADD COLUMN `enrollment_key` varchar(32) DEFAULT NULL COMMENT ''首次连接占位键；连接成功后清空'' AFTER `token_hash`',
  'SELECT 1'
);
PREPARE logistics_enrollment_key_stmt FROM @logistics_enrollment_key_sql;
EXECUTE logistics_enrollment_key_stmt;
DEALLOCATE PREPARE logistics_enrollment_key_stmt;

CREATE TABLE IF NOT EXISTS `trade_logistics_print_task` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `request_id` varchar(64) NOT NULL,
  `job_id` varchar(64) NOT NULL,
  `order_id` bigint DEFAULT NULL,
  `waybill_id` bigint DEFAULT NULL,
  `device_id` bigint NOT NULL,
  `status` varchar(16) NOT NULL COMMENT 'PENDING/DISPATCHED/ACCEPTED/SUCCESS/FAILED/UNKNOWN/CANCELLED',
  `format` varchar(16) NOT NULL DEFAULT 'image',
  `label_file_id` bigint DEFAULT NULL COMMENT 'infra_file.id',
  `label_url` varchar(1024) NOT NULL,
  `checksum` varchar(64) NOT NULL,
  `paper_width_mm` int NOT NULL DEFAULT 76,
  `paper_height_mm` int NOT NULL DEFAULT 130,
  `dpi` int NOT NULL DEFAULT 203,
  `copies` int NOT NULL DEFAULT 1,
  `test_flag` bit(1) NOT NULL DEFAULT b'0',
  `lease_expire_time` datetime DEFAULT NULL,
  `dispatched_time` datetime DEFAULT NULL,
  `accepted_time` datetime DEFAULT NULL,
  `completed_time` datetime DEFAULT NULL,
  `last_error` varchar(1024) DEFAULT NULL,
  `auto_retry_count` int NOT NULL DEFAULT 0 COMMENT '自动下载重试次数',
  `retry_of_task_id` bigint DEFAULT NULL COMMENT '自动重试来源任务',
  `merchant_id` bigint DEFAULT NULL,
  `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_logistics_request_id` (`request_id`),
  UNIQUE KEY `uk_logistics_job_id` (`job_id`),
  UNIQUE KEY `uk_logistics_retry_of_task` (`retry_of_task_id`),
  KEY `idx_logistics_task_pull` (`tenant_id`,`device_id`,`status`,`lease_expire_time`),
  KEY `idx_logistics_task_waybill` (`tenant_id`,`waybill_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='持久化打印任务';

-- 已有接入凭证、月结卡与打印任务保留原归属。旧设备不自动分给商家。
DROP PROCEDURE IF EXISTS `tmp_sf_add_column`;
DELIMITER $$
CREATE PROCEDURE `tmp_sf_add_column`(IN tbl varchar(64), IN col varchar(64), IN definition varchar(128))
BEGIN
  IF NOT EXISTS (SELECT 1 FROM information_schema.columns
                 WHERE table_schema = DATABASE() AND table_name = tbl AND column_name = col) THEN
    SET @sf_ddl = CONCAT('ALTER TABLE `', tbl, '` ADD COLUMN `', col, '` ', definition);
    PREPARE sf_stmt FROM @sf_ddl;
    EXECUTE sf_stmt;
    DEALLOCATE PREPARE sf_stmt;
  END IF;
END$$
DELIMITER ;
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'delegate_enabled', 'bit(1) NOT NULL DEFAULT 0');
CALL `tmp_sf_add_column`('trade_logistics_account', 'signing_mode', 'varchar(24) NOT NULL DEFAULT ''STANDARD_MD5'' COMMENT ''顺丰数字签名模式''');
CALL `tmp_sf_add_column`('trade_logistics_waybill', 'sf_delegate_merchant_id', 'bigint');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'service_code', 'varchar(32)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'return_service_code', 'varchar(32) DEFAULT NULL COMMENT ''顺丰退货新单产品编码''');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'default_weight_kg', 'decimal(10,3)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'paper_width_mm', 'int');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'paper_height_mm', 'int');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'dpi', 'int');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'sender_name', 'varchar(64)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'sender_phone', 'varchar(32)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'sender_province', 'varchar(64)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'sender_city', 'varchar(64)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'sender_district', 'varchar(64)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'sender_address', 'varchar(512)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'return_same_as_sender', 'bit(1) NOT NULL DEFAULT b''1''');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'return_name', 'varchar(64)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'return_phone', 'varchar(32)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'return_province', 'varchar(64)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'return_city', 'varchar(64)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'return_district', 'varchar(64)');
CALL `tmp_sf_add_column`('trade_merchant_logistics_config', 'return_address', 'varchar(512)');
CALL `tmp_sf_add_column`('trade_logistics_waybill', 'create_request_snapshot', 'mediumtext');
CALL `tmp_sf_add_column`('trade_logistics_waybill', 'creation_rejected', 'bit(1) NOT NULL DEFAULT b''0'' COMMENT ''顺丰明确拒绝下单''');
CALL `tmp_sf_add_column`('trade_logistics_print_device', 'merchant_id', 'bigint');
CALL `tmp_sf_add_column`('trade_logistics_print_task', 'merchant_id', 'bigint');
CALL `tmp_sf_add_column`('trade_logistics_print_task', 'auto_retry_count', 'int NOT NULL DEFAULT 0 COMMENT ''自动下载重试次数''');
CALL `tmp_sf_add_column`('trade_logistics_print_task', 'retry_of_task_id', 'bigint DEFAULT NULL COMMENT ''自动重试来源任务''');
DROP PROCEDURE `tmp_sf_add_column`;

SET @logistics_retry_index_count = (
  SELECT COUNT(*) FROM `information_schema`.`statistics`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'trade_logistics_print_task'
    AND `index_name` = 'uk_logistics_retry_of_task'
);
SET @logistics_retry_index_sql = IF(
  @logistics_retry_index_count = 0,
  'ALTER TABLE `trade_logistics_print_task` ADD UNIQUE KEY `uk_logistics_retry_of_task` (`retry_of_task_id`)',
  'SELECT 1'
);
PREPARE logistics_retry_index_stmt FROM @logistics_retry_index_sql;
EXECUTE logistics_retry_index_stmt;
DEALLOCATE PREPARE logistics_retry_index_stmt;

ALTER TABLE `trade_logistics_waybill`
  MODIFY COLUMN `template_code` varchar(96) DEFAULT NULL;

ALTER TABLE `trade_logistics_account`
  MODIFY COLUMN `service_code` varchar(32) DEFAULT NULL,
  MODIFY COLUMN `template_code` varchar(64) DEFAULT NULL,
  MODIFY COLUMN `sender_name` varchar(64) DEFAULT NULL,
  MODIFY COLUMN `sender_phone` varchar(32) DEFAULT NULL,
  MODIFY COLUMN `sender_province` varchar(64) DEFAULT NULL,
  MODIFY COLUMN `sender_city` varchar(64) DEFAULT NULL,
  MODIFY COLUMN `sender_district` varchar(64) DEFAULT NULL,
  MODIFY COLUMN `sender_address` varchar(512) DEFAULT NULL,
  MODIFY COLUMN `default_weight_kg` decimal(10,3) DEFAULT NULL,
  MODIFY COLUMN `paper_width_mm` int DEFAULT NULL,
  MODIFY COLUMN `paper_height_mm` int DEFAULT NULL,
  MODIFY COLUMN `dpi` int DEFAULT NULL;

SET @sf_index_cols = (
  SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'trade_logistics_print_device' AND index_name = 'uk_logistics_device_code'
);
SET @sf_ddl = IF(@sf_index_cols = 'tenant_id,merchant_id,device_code,deleted', 'SELECT 1',
  CONCAT('ALTER TABLE `trade_logistics_print_device` ', IF(@sf_index_cols IS NULL, '', 'DROP INDEX `uk_logistics_device_code`, '),
         'ADD UNIQUE KEY `uk_logistics_device_code` (`tenant_id`,`merchant_id`,`device_code`,`deleted`)'));
PREPARE sf_stmt FROM @sf_ddl;
EXECUTE sf_stmt;
DEALLOCATE PREPARE sf_stmt;

SET @sf_index_cols = (
  SELECT GROUP_CONCAT(column_name ORDER BY seq_in_index) FROM information_schema.statistics
  WHERE table_schema = DATABASE() AND table_name = 'trade_logistics_print_device' AND index_name = 'uk_logistics_device_enrollment'
);
SET @sf_ddl = IF(@sf_index_cols = 'tenant_id,merchant_id,enrollment_key,deleted', 'SELECT 1',
  CONCAT('ALTER TABLE `trade_logistics_print_device` ', IF(@sf_index_cols IS NULL, '', 'DROP INDEX `uk_logistics_device_enrollment`, '),
         'ADD UNIQUE KEY `uk_logistics_device_enrollment` (`tenant_id`,`merchant_id`,`enrollment_key`,`deleted`)'));
PREPARE sf_stmt FROM @sf_ddl;
EXECUTE sf_stmt;
DEALLOCATE PREPARE sf_stmt;

-- 兼容已经执行过旧版脚本的数据库：保存文件编号后可始终按原存储配置签名。
SET @logistics_waybill_label_file_id_count = (
  SELECT COUNT(*) FROM `information_schema`.`columns`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'trade_logistics_waybill'
    AND `column_name` = 'label_file_id'
);
SET @logistics_waybill_label_file_id_sql = IF(
  @logistics_waybill_label_file_id_count = 0,
  'ALTER TABLE `trade_logistics_waybill` ADD COLUMN `label_file_id` bigint DEFAULT NULL COMMENT ''infra_file.id'' AFTER `active_order_id`',
  'SELECT 1'
);
PREPARE logistics_waybill_label_file_id_stmt FROM @logistics_waybill_label_file_id_sql;
EXECUTE logistics_waybill_label_file_id_stmt;
DEALLOCATE PREPARE logistics_waybill_label_file_id_stmt;

SET @logistics_task_label_file_id_count = (
  SELECT COUNT(*) FROM `information_schema`.`columns`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'trade_logistics_print_task'
    AND `column_name` = 'label_file_id'
);
SET @logistics_task_label_file_id_sql = IF(
  @logistics_task_label_file_id_count = 0,
  'ALTER TABLE `trade_logistics_print_task` ADD COLUMN `label_file_id` bigint DEFAULT NULL COMMENT ''infra_file.id'' AFTER `format`',
  'SELECT 1'
);
PREPARE logistics_task_label_file_id_stmt FROM @logistics_task_label_file_id_sql;
EXECUTE logistics_task_label_file_id_stmt;
DEALLOCATE PREPARE logistics_task_label_file_id_stmt;

-- infra_file 与物流表可能使用不同 collation；历史 URL 必须按二进制精确匹配。
UPDATE `trade_logistics_waybill` w
SET w.`label_file_id` = (
  SELECT CASE WHEN COUNT(*) = 1 THEN MIN(f.`id`) END FROM `infra_file` f
  WHERE CONVERT(f.`url` USING binary) = CONVERT(w.`label_url` USING binary)
    AND f.`deleted` = b'0'
)
WHERE w.`label_file_id` IS NULL AND w.`label_url` IS NOT NULL;

UPDATE `trade_logistics_print_task` t
SET t.`label_file_id` = COALESCE(
  (SELECT w.`label_file_id` FROM `trade_logistics_waybill` w WHERE w.`id` = t.`waybill_id`),
  (SELECT CASE WHEN COUNT(*) = 1 THEN MIN(f.`id`) END FROM `infra_file` f
   WHERE CONVERT(f.`url` USING binary) = CONVERT(t.`label_url` USING binary)
     AND f.`deleted` = b'0')
)
WHERE t.`label_file_id` IS NULL;

CREATE TABLE IF NOT EXISTS `trade_logistics_print_event` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `event_id` varchar(128) NOT NULL,
  `task_id` bigint NOT NULL,
  `device_id` bigint NOT NULL,
  `job_id` varchar(64) NOT NULL,
  `event_type` varchar(32) NOT NULL,
  `status` varchar(32) NOT NULL,
  `message` varchar(1024) DEFAULT NULL,
  `event_time` datetime NOT NULL,
  `raw_payload` longtext,
  `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_logistics_event` (`tenant_id`,`event_id`),
  KEY `idx_logistics_event_task` (`tenant_id`,`task_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='PrintBridge 回执事件';

-- 兼容已经执行过旧版脚本的数据库：将全局 event_id 唯一约束升级为租户内唯一。
SET @logistics_event_index_columns = (
  SELECT GROUP_CONCAT(`column_name` ORDER BY `seq_in_index` SEPARATOR ',')
  FROM `information_schema`.`statistics`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'trade_logistics_print_event'
    AND `index_name` = 'uk_logistics_event'
);
SET @logistics_event_index_sql = IF(
  @logistics_event_index_columns = 'event_id',
  'ALTER TABLE `trade_logistics_print_event` DROP INDEX `uk_logistics_event`, ADD UNIQUE KEY `uk_logistics_event` (`tenant_id`,`event_id`)',
  'SELECT 1'
);
PREPARE logistics_event_index_stmt FROM @logistics_event_index_sql;
EXECUTE logistics_event_index_stmt;
DEALLOCATE PREPARE logistics_event_index_stmt;

CREATE TABLE IF NOT EXISTS `trade_logistics_trace` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `tenant_id` bigint NOT NULL DEFAULT 0,
  `waybill_id` bigint NOT NULL,
  `provider_event_id` varchar(128) DEFAULT NULL,
  `status` varchar(32) DEFAULT NULL,
  `content` varchar(1024) NOT NULL,
  `location` varchar(255) DEFAULT NULL,
  `operate_time` datetime NOT NULL,
  `raw_data` longtext,
  `creator` varchar(64) DEFAULT '', `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updater` varchar(64) DEFAULT '', `update_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `deleted` bit(1) NOT NULL DEFAULT b'0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_logistics_trace_event` (`tenant_id`,`waybill_id`,`provider_event_id`),
  KEY `idx_logistics_trace_waybill` (`tenant_id`,`waybill_id`,`operate_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='顺丰物流轨迹';

ALTER TABLE `trade_logistics_print_task`
  MODIFY COLUMN `paper_width_mm` int NOT NULL DEFAULT 76,
  MODIFY COLUMN `paper_height_mm` int NOT NULL DEFAULT 130;

SET @logistics_trace_event_index_count = (
  SELECT COUNT(*) FROM `information_schema`.`statistics`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'trade_logistics_trace'
    AND `index_name` = 'uk_logistics_trace_event'
);
-- 旧版本曾采用“删除后全量重建”轨迹；建唯一键前只清理同一顺丰事件的重复行。
DELETE duplicate_trace
FROM `trade_logistics_trace` duplicate_trace
JOIN `trade_logistics_trace` retained_trace
  ON retained_trace.`tenant_id` = duplicate_trace.`tenant_id`
 AND retained_trace.`waybill_id` = duplicate_trace.`waybill_id`
 AND retained_trace.`provider_event_id` = duplicate_trace.`provider_event_id`
 AND duplicate_trace.`provider_event_id` IS NOT NULL
 AND (retained_trace.`deleted` < duplicate_trace.`deleted`
   OR (retained_trace.`deleted` = duplicate_trace.`deleted` AND retained_trace.`id` < duplicate_trace.`id`))
WHERE @logistics_trace_event_index_count = 0;
SET @logistics_trace_event_index_sql = IF(
  @logistics_trace_event_index_count = 0,
  'ALTER TABLE `trade_logistics_trace` ADD UNIQUE KEY `uk_logistics_trace_event` (`tenant_id`,`waybill_id`,`provider_event_id`)',
  'SELECT 1'
);
PREPARE logistics_trace_event_index_stmt FROM @logistics_trace_event_index_sql;
EXECUTE logistics_trace_event_index_stmt;
DEALLOCATE PREPARE logistics_trace_event_index_stmt;

-- 物流打单目录
INSERT INTO `system_menu` (`name`,`permission`,`type`,`sort`,`parent_id`,`path`,`icon`,`component`,`component_name`,`status`,`visible`,`keep_alive`,`always_show`,`creator`,`create_time`,`updater`,`update_time`,`deleted`)
SELECT '物流打单','',1,67,id,'logistics','ep:printer','',NULL,0,b'1',b'1',b'1','1',NOW(),'1',NOW(),b'0'
FROM `system_menu` WHERE `name`='订单中心' AND `path`='trade' AND `type`=1
AND NOT EXISTS (SELECT 1 FROM `system_menu` WHERE `path`='logistics' AND `name`='物流打单' AND `deleted`=b'0');

UPDATE `system_menu`
SET `name`='微信物流历史',
    `path`='wechat-history',
    `parent_id`=(SELECT m.id FROM (SELECT id FROM `system_menu` WHERE `name`='物流打单' AND `path`='logistics' AND `deleted`=b'0' LIMIT 1) m),
    `updater`='1', `update_time`=NOW()
WHERE `component`='mall/trade/logistics/wechat/index' AND `deleted`=b'0';

-- 兼容旧版顺丰权限命名，并保留原菜单 ID 与角色授权关系；微信物流权限不调整。
UPDATE `system_menu` SET `permission`='trade:logistics:sf-waybill:query', `updater`='1', `update_time`=NOW()
WHERE `name`='顺丰运单查询' AND `permission`='trade:logistics:waybill:query' AND `deleted`=b'0';
UPDATE `system_menu` SET `permission`='trade:logistics:sf-waybill:create', `updater`='1', `update_time`=NOW()
WHERE `name`='创建顺丰运单' AND `permission`='trade:logistics:waybill:create' AND `deleted`=b'0';
UPDATE `system_menu` SET `permission`='trade:logistics:sf-waybill:cancel', `updater`='1', `update_time`=NOW()
WHERE `name`='取消顺丰运单' AND `permission`='trade:logistics:waybill:cancel' AND `deleted`=b'0';
UPDATE `system_menu` SET `permission`='trade:logistics:sf-waybill:reprint', `updater`='1', `update_time`=NOW()
WHERE `name`='人工重打' AND `permission`='trade:logistics:waybill:reprint' AND `deleted`=b'0';
UPDATE `system_menu` SET `permission`='trade:logistics:sf-trace:query', `updater`='1', `update_time`=NOW()
WHERE `name`='顺丰轨迹查询' AND `permission`='trade:logistics:trace:query' AND `deleted`=b'0';
UPDATE `system_menu` SET `permission`='trade:logistics:sf-trace:sync', `updater`='1', `update_time`=NOW()
WHERE `name`='顺丰轨迹同步' AND `permission`='trade:logistics:trace:sync' AND `deleted`=b'0';

INSERT INTO `system_menu` (`name`,`permission`,`type`,`sort`,`parent_id`,`path`,`icon`,`component`,`component_name`,`status`,`visible`,`keep_alive`,`always_show`,`creator`,`create_time`,`updater`,`update_time`,`deleted`)
SELECT p.name,'',2,p.sort,m.id,p.path,p.icon,p.component,p.component_name,0,b'1',b'1',b'1','1',NOW(),'1',NOW(),b'0'
FROM (SELECT '顺丰开放平台' name,1 sort,'accounts' path,'ep:key' icon,'mall/trade/logistics/sf/accounts/index' component,'TradeSfLogisticsAccounts' component_name
      UNION ALL SELECT '打印设备',2,'devices','ep:monitor','mall/trade/logistics/sf/devices/index','TradeSfLogisticsDevices'
      UNION ALL SELECT '运单管理',3,'waybills','ep:tickets','mall/trade/logistics/sf/waybills/index','TradeSfLogisticsWaybills'
      UNION ALL SELECT '打印任务',4,'tasks','ep:list','mall/trade/logistics/sf/tasks/index','TradeSfLogisticsTasks'
      UNION ALL SELECT '微信物流历史',5,'wechat-history','ep:clock','mall/trade/logistics/wechat/index','TradeWechatLogistics') p
JOIN `system_menu` m ON m.name='物流打单' AND m.path='logistics' AND m.deleted=b'0'
WHERE NOT EXISTS (SELECT 1 FROM `system_menu` x WHERE x.component=p.component AND x.deleted=b'0');

UPDATE `system_menu` SET `name`='顺丰开放平台'
WHERE `component`='mall/trade/logistics/sf/accounts/index' AND `name`='顺丰账号' AND `deleted`=b'0';

-- 将旧工作台角色迁移到订单列表，只补充查看和顺丰打单所需的最小访问路径。
INSERT INTO `system_role_menu`
    (`role_id`, `menu_id`, `creator`, `create_time`, `updater`, `update_time`, `deleted`, `tenant_id`)
SELECT DISTINCT legacy_role_menu.`role_id`, target_menu.`id`, '1', NOW(), '1', NOW(), b'0',
                legacy_role_menu.`tenant_id`
FROM `system_role_menu` legacy_role_menu
JOIN `system_menu` legacy_menu
  ON legacy_menu.`id`=legacy_role_menu.`menu_id`
 AND legacy_menu.`component`='mall/trade/logistics/sf/pending/index'
JOIN `system_menu` target_menu
  ON (target_menu.`component`='mall/trade/order/index'
      OR target_menu.`permission`='trade:order:query')
 AND target_menu.`deleted`=b'0'
WHERE legacy_role_menu.`deleted`=b'0'
  AND NOT EXISTS (
    SELECT 1
    FROM `system_role_menu` existing_role_menu
    WHERE existing_role_menu.`role_id`=legacy_role_menu.`role_id`
      AND existing_role_menu.`menu_id`=target_menu.`id`
      AND existing_role_menu.`tenant_id`=legacy_role_menu.`tenant_id`
      AND existing_role_menu.`deleted`=b'0'
  );

-- 待发货订单统一从订单列表打单；软删除旧菜单以保留历史角色授权记录。
UPDATE `system_menu`
SET `status`=1, `visible`=b'0', `deleted`=b'1', `updater`='1', `update_time`=NOW()
WHERE `component`='mall/trade/logistics/sf/pending/index' AND `deleted`=b'0';

INSERT INTO `system_menu` (`name`,`permission`,`type`,`sort`,`parent_id`,`path`,`icon`,`component`,`component_name`,`status`,`visible`,`keep_alive`,`always_show`,`creator`,`create_time`,`updater`,`update_time`,`deleted`)
SELECT p.name,p.permission,3,p.sort,m.id,'','','',NULL,0,b'1',b'1',b'1','1',NOW(),'1',NOW(),b'0'
FROM (SELECT '顺丰账号查询' name,'trade:logistics:sf-account:query' permission,1 sort
      UNION ALL SELECT '顺丰账号维护','trade:logistics:sf-account:update',2
      UNION ALL SELECT '商家顺丰月结卡查询','trade:logistics:merchant-config:query',3
      UNION ALL SELECT '打印设备查询','trade:logistics:device:query',5
      UNION ALL SELECT '打印设备维护','trade:logistics:device:update',6
      UNION ALL SELECT '本机打印诊断','trade:logistics:diagnostics',7
      UNION ALL SELECT '顺丰运单查询','trade:logistics:sf-waybill:query',8
      UNION ALL SELECT '创建顺丰运单','trade:logistics:sf-waybill:create',9
      UNION ALL SELECT '取消顺丰运单','trade:logistics:sf-waybill:cancel',10
      UNION ALL SELECT '人工重打','trade:logistics:sf-waybill:reprint',11
      UNION ALL SELECT '打印任务查询','trade:logistics:print-task:query',12
      UNION ALL SELECT '顺丰轨迹查询','trade:logistics:sf-trace:query',13
      UNION ALL SELECT '顺丰轨迹同步','trade:logistics:sf-trace:sync',14) p
JOIN `system_menu` m ON m.name='物流打单' AND m.path='logistics' AND m.deleted=b'0'
WHERE NOT EXISTS (SELECT 1 FROM `system_menu` x WHERE x.permission=p.permission AND x.deleted=b'0');
