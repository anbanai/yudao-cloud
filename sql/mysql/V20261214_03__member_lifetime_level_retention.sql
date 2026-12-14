-- 配置化会员等级：终身净消费升级，等级变更起算的配置周期保级。
SET @has_review_period := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member_config'
      AND COLUMN_NAME = 'level_review_period_days'
);
SET @ddl := IF(@has_review_period = 0,
    'ALTER TABLE member_config ADD COLUMN level_review_period_days int NOT NULL DEFAULT 365 COMMENT ''会员等级保级评定周期，单位天''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_lifetime := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member_user'
      AND COLUMN_NAME = 'lifetime_consumption'
);
SET @ddl := IF(@has_lifetime = 0,
    'ALTER TABLE member_user ADD COLUMN lifetime_consumption bigint NOT NULL DEFAULT 0 COMMENT ''终身累计净消费，单位分''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_cycle_start := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member_user'
      AND COLUMN_NAME = 'level_cycle_start_time'
);
SET @ddl := IF(@has_cycle_start = 0,
    'ALTER TABLE member_user ADD COLUMN level_cycle_start_time datetime DEFAULT NULL COMMENT ''当前会员等级保级周期起点''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- Initial historical recovery. Operational writers should be paused during this migration.
UPDATE member_user u
SET u.lifetime_consumption = COALESCE((
    SELECT SUM(r.experience) FROM member_experience_record r
    WHERE r.user_id = u.id AND r.tenant_id = u.tenant_id AND r.deleted = 0
      AND r.biz_type IN (11, 12, 13, 14)
), 0);

UPDATE member_user u
LEFT JOIN (
    SELECT user_id, tenant_id, MAX(create_time) AS changed_at
    FROM member_level_record
    WHERE deleted = 0
    GROUP BY user_id, tenant_id
) lr ON lr.user_id = u.id AND lr.tenant_id = u.tenant_id
SET u.level_cycle_start_time = COALESCE(lr.changed_at, u.create_time)
WHERE u.level_id IS NOT NULL AND u.level_id <> 0 AND u.level_cycle_start_time IS NULL;
SET @has_column := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member_level_record'
      AND COLUMN_NAME = 'review_period_start'
);
SET @ddl := IF(@has_column = 0,
    'ALTER TABLE member_level_record ADD COLUMN review_period_start datetime DEFAULT NULL COMMENT ''保级评定周期开始时间''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_column := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member_level_record'
      AND COLUMN_NAME = 'review_period_end'
);
SET @ddl := IF(@has_column = 0,
    'ALTER TABLE member_level_record ADD COLUMN review_period_end datetime DEFAULT NULL COMMENT ''保级评定周期结束时间''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_column := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member_level_record'
      AND COLUMN_NAME = 'review_consumption'
);
SET @ddl := IF(@has_column = 0,
    'ALTER TABLE member_level_record ADD COLUMN review_consumption bigint DEFAULT NULL COMMENT ''周期净消费，单位分''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_column := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member_level_record'
      AND COLUMN_NAME = 'review_threshold'
);
SET @ddl := IF(@has_column = 0,
    'ALTER TABLE member_level_record ADD COLUMN review_threshold int DEFAULT NULL COMMENT ''评定门槛快照，单位分''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_column := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member_level_record'
      AND COLUMN_NAME = 'review_period_days'
);
SET @ddl := IF(@has_column = 0,
    'ALTER TABLE member_level_record ADD COLUMN review_period_days int DEFAULT NULL COMMENT ''评定周期快照，单位天''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @has_column := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member_level_record'
      AND COLUMN_NAME = 'review_result'
);
SET @ddl := IF(@has_column = 0,
    'ALTER TABLE member_level_record ADD COLUMN review_result varchar(32) DEFAULT NULL COMMENT ''保级评定结果''',
    'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
-- Register the daily scanner if it does not exist; the CRON remains editable in the admin UI.
INSERT INTO infra_job (name, status, handler_name, handler_param, cron_expression,
                       retry_count, retry_interval, monitor_timeout, creator, create_time,
                       updater, update_time, deleted)
SELECT '会员权益与等级周期评定', 1, 'memberBenefitPeriodJob', '', '0 0 2 * * ?',
       1, 60000, 1800000, 'system', NOW(), 'system', NOW(), 0
WHERE NOT EXISTS (SELECT 1 FROM infra_job WHERE handler_name = 'memberBenefitPeriodJob' AND deleted = 0);
