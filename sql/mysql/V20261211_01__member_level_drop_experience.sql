-- 会员等级不再依赖成长值门槛。旧阈值不自动转换为消费金额。
SET @member_level_experience_exists := (
    SELECT COUNT(*) FROM information_schema.COLUMNS
    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'member_level'
      AND COLUMN_NAME = 'experience'
);
SET @member_level_experience_sql := IF(@member_level_experience_exists > 0,
    'ALTER TABLE member_level DROP COLUMN experience',
    'SELECT 1');
PREPARE member_level_experience_stmt FROM @member_level_experience_sql;
EXECUTE member_level_experience_stmt;
DEALLOCATE PREPARE member_level_experience_stmt;
