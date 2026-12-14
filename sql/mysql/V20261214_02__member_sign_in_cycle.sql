-- 签到活动规则、周期连签奖励和奖励领取记录
-- 该脚本适用于 MySQL，支持重复执行。
-- 已存在的字段、索引和数据表会自动跳过。

CREATE TABLE IF NOT EXISTS member_sign_in_rule (
    id bigint NOT NULL AUTO_INCREMENT,
    mode tinyint NOT NULL COMMENT '1日签到 2周期签到',
    cycle_type tinyint NOT NULL COMMENT '1自然月 2自定义天数',
    cycle_days int NULL COMMENT '自定义周期天数',
    daily_point int NOT NULL DEFAULT 0 COMMENT '每日签到积分',
    daily_experience int NOT NULL DEFAULT 0 COMMENT '每日签到经验',
    rule_description varchar(2000) NULL COMMENT '规则说明',
    entry_enabled tinyint NOT NULL DEFAULT 1 COMMENT '首页每日首次访问弹窗，0开启 1关闭',
    status tinyint NOT NULL DEFAULT 0 COMMENT '状态',
    creator varchar(64) DEFAULT '',
    create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updater varchar(64) DEFAULT '',
    update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted bit(1) NOT NULL DEFAULT b'0',
    tenant_id bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    KEY idx_sign_in_rule_status (status, tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='签到活动规则';

CREATE TABLE IF NOT EXISTS member_sign_in_reward (
    id bigint NOT NULL AUTO_INCREMENT,
    rule_id bigint NOT NULL,
    continuous_day int NOT NULL COMMENT '连续签到天数',
    point int NOT NULL DEFAULT 0 COMMENT '额外积分',
    experience int NOT NULL DEFAULT 0 COMMENT '额外经验',
    claim_limit tinyint NOT NULL DEFAULT 1 COMMENT '0无限次 1每周期一次',
    status tinyint NOT NULL DEFAULT 0,
    creator varchar(64) DEFAULT '',
    create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updater varchar(64) DEFAULT '',
    update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted bit(1) NOT NULL DEFAULT b'0',
    tenant_id bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sign_in_reward_day (rule_id, continuous_day, tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='签到连签奖励';

SET @has_period_start := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'member_sign_in_record'
      AND COLUMN_NAME = 'period_start'
);
SET @ddl := IF(@has_period_start = 0,
    'ALTER TABLE member_sign_in_record ADD COLUMN period_start date NULL COMMENT ''签到周期开始日期''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_period_end := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'member_sign_in_record'
      AND COLUMN_NAME = 'period_end'
);
SET @ddl := IF(@has_period_end = 0,
    'ALTER TABLE member_sign_in_record ADD COLUMN period_end date NULL COMMENT ''签到周期结束日期''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_sign_date := (
    SELECT COUNT(*)
    FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'member_sign_in_record'
      AND COLUMN_NAME = 'sign_date'
);
SET @ddl := IF(@has_sign_date = 0,
    'ALTER TABLE member_sign_in_record ADD COLUMN sign_date date NULL COMMENT ''签到日期''',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @has_sign_in_user_date_key := (
    SELECT COUNT(*)
    FROM information_schema.STATISTICS
    WHERE TABLE_SCHEMA = DATABASE()
      AND TABLE_NAME = 'member_sign_in_record'
      AND INDEX_NAME = 'uk_sign_in_user_date'
);
SET @ddl := IF(@has_sign_in_user_date_key = 0,
    'ALTER TABLE member_sign_in_record ADD UNIQUE KEY uk_sign_in_user_date (user_id, sign_date, tenant_id)',
    'SELECT 1');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS member_sign_in_reward_record (
    id bigint NOT NULL AUTO_INCREMENT,
    user_id bigint NOT NULL,
    reward_id bigint NOT NULL,
    period_start date NOT NULL,
    period_end date NOT NULL,
    sign_in_record_id bigint NOT NULL,
    creator varchar(64) DEFAULT '',
    create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updater varchar(64) DEFAULT '',
    update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted bit(1) NOT NULL DEFAULT b'0',
    tenant_id bigint NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sign_in_reward_claim (user_id, reward_id, period_start, period_end, tenant_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='签到连签奖励领取记录';
