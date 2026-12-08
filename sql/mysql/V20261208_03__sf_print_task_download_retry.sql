SET @sf_task_retry_count_exists = (
  SELECT COUNT(*) FROM `information_schema`.`columns`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'trade_logistics_print_task'
    AND `column_name` = 'auto_retry_count'
);
SET @sf_task_retry_count_sql = IF(
  @sf_task_retry_count_exists = 0,
  'ALTER TABLE `trade_logistics_print_task` ADD COLUMN `auto_retry_count` int NOT NULL DEFAULT 0 COMMENT ''自动下载重试次数''',
  'SELECT 1'
);
PREPARE sf_task_retry_count_stmt FROM @sf_task_retry_count_sql;
EXECUTE sf_task_retry_count_stmt;
DEALLOCATE PREPARE sf_task_retry_count_stmt;

SET @sf_task_retry_parent_exists = (
  SELECT COUNT(*) FROM `information_schema`.`columns`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'trade_logistics_print_task'
    AND `column_name` = 'retry_of_task_id'
);
SET @sf_task_retry_parent_sql = IF(
  @sf_task_retry_parent_exists = 0,
  'ALTER TABLE `trade_logistics_print_task` ADD COLUMN `retry_of_task_id` bigint DEFAULT NULL COMMENT ''自动重试来源任务''',
  'SELECT 1'
);
PREPARE sf_task_retry_parent_stmt FROM @sf_task_retry_parent_sql;
EXECUTE sf_task_retry_parent_stmt;
DEALLOCATE PREPARE sf_task_retry_parent_stmt;

SET @sf_task_retry_index_exists = (
  SELECT COUNT(*) FROM `information_schema`.`statistics`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'trade_logistics_print_task'
    AND `index_name` = 'uk_logistics_retry_of_task'
);
SET @sf_task_retry_index_sql = IF(
  @sf_task_retry_index_exists = 0,
  'ALTER TABLE `trade_logistics_print_task` ADD UNIQUE KEY `uk_logistics_retry_of_task` (`retry_of_task_id`)',
  'SELECT 1'
);
PREPARE sf_task_retry_index_stmt FROM @sf_task_retry_index_sql;
EXECUTE sf_task_retry_index_stmt;
DEALLOCATE PREPARE sf_task_retry_index_stmt;
