-- MySQL 8.0.13+。在部署后端前执行，封面配置允许 100 个自定义页面，JSON 可能超过 TEXT 的 64 KiB。
SET @share_cover_ddl = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'infra_config' AND column_name = 'value'
      AND data_type IN ('mediumtext', 'longtext')
), 'SELECT 1', 'ALTER TABLE infra_config MODIFY COLUMN `value` mediumtext CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT ('''') COMMENT ''参数键值''');
PREPARE share_cover_statement FROM @share_cover_ddl;
EXECUTE share_cover_statement;
DEALLOCATE PREPARE share_cover_statement;
