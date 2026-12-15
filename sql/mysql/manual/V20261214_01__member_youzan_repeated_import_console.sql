-- 有赞会员重复导入迁移：单 SQL 控制台 / 半迁移状态续跑版
--
-- 适用场景：
-- 1. 数据库控制台一次只能执行一条 SQL，不支持 DELIMITER / CREATE PROCEDURE；
-- 2. 原迁移已经执行过一部分，出现“索引不存在 / 列重复 / 表已存在 / 唯一键重复”等错误。
--
-- 重要：按编号执行。检查项不满足时不要继续修改数据。

-- 1. 历史认领冲突预检：必须返回 0 行。
-- 同一个租户 + 来源商家 + 手机号不能对应多个已认领会员。
SELECT tenant_id,
       COALESCE(merchant_id, 0) AS merchant_id,
       mobile_hash,
       COUNT(DISTINCT claimed_user_id) AS claimant_count,
       GROUP_CONCAT(DISTINCT claimed_user_id ORDER BY claimed_user_id) AS claimant_user_ids
FROM member_youzan_point_snapshot
WHERE restore_status = 1
  AND claimed_user_id IS NOT NULL
  AND deleted = b'0'
GROUP BY tenant_id, COALESCE(merchant_id, 0), mobile_hash
HAVING COUNT(DISTINCT claimed_user_id) > 1;

-- 2. 查看当前迁移状态。
-- 这一步只读，用于判断后面的 ALTER 哪些需要执行。
SELECT 'COLUMN' AS object_type, column_name AS object_name
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'member_youzan_point_snapshot'
  AND column_name IN ('update_points', 'update_level', 'direct_batch_mobile_key')
UNION ALL
SELECT 'INDEX', index_name
FROM information_schema.statistics
WHERE table_schema = DATABASE()
  AND table_name = 'member_youzan_point_snapshot'
  AND index_name IN (
      'uk_youzan_snapshot_tenant_mobile',
      'uk_youzan_direct_mobile',
      'uk_youzan_batch_merchant_mobile',
      'uk_youzan_direct_batch_mobile',
      'idx_youzan_snapshot_batch_mobile'
  )
UNION ALL
SELECT 'BATCH_COLUMN', column_name
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'member_youzan_import_batch'
  AND column_name IN ('update_points', 'update_level')
UNION ALL
SELECT 'TABLE', table_name
FROM information_schema.tables
WHERE table_schema = DATABASE()
  AND table_name = 'member_youzan_member_binding'
ORDER BY object_type, object_name;

-- 3A. 仅当 member_youzan_point_snapshot 缺少 update_points 时执行。
ALTER TABLE member_youzan_point_snapshot
    ADD COLUMN update_points tinyint(1) NOT NULL DEFAULT 1 COMMENT '本批是否更新积分';

-- 3B. 仅当 member_youzan_point_snapshot 缺少 update_level 时执行。
ALTER TABLE member_youzan_point_snapshot
    ADD COLUMN update_level tinyint(1) NOT NULL DEFAULT 1 COMMENT '本批是否更新等级';

-- 3C. 仅当 member_youzan_point_snapshot 缺少 direct_batch_mobile_key 时执行。
ALTER TABLE member_youzan_point_snapshot
    ADD COLUMN direct_batch_mobile_key varchar(96) GENERATED ALWAYS AS
        (CASE WHEN merchant_id IS NULL THEN CONCAT(batch_id, ':', mobile_hash) ELSE NULL END) VIRTUAL;

-- 3D. 仅当旧索引 uk_youzan_snapshot_tenant_mobile 仍存在时执行。
ALTER TABLE member_youzan_point_snapshot
    DROP INDEX uk_youzan_snapshot_tenant_mobile;

-- 3E. 仅当旧索引 uk_youzan_direct_mobile 仍存在时执行。
ALTER TABLE member_youzan_point_snapshot
    DROP INDEX uk_youzan_direct_mobile;

-- 3F. 仅当新索引 uk_youzan_batch_merchant_mobile 不存在时执行。
ALTER TABLE member_youzan_point_snapshot
    ADD UNIQUE KEY uk_youzan_batch_merchant_mobile (tenant_id, batch_id, merchant_id, mobile_hash);

-- 3G. 仅当新索引 uk_youzan_direct_batch_mobile 不存在时执行。
ALTER TABLE member_youzan_point_snapshot
    ADD UNIQUE KEY uk_youzan_direct_batch_mobile (tenant_id, direct_batch_mobile_key);

-- 3H. 仅当新索引 idx_youzan_snapshot_batch_mobile 不存在时执行。
ALTER TABLE member_youzan_point_snapshot
    ADD KEY idx_youzan_snapshot_batch_mobile (tenant_id, batch_id, mobile_hash);

-- 4A. 仅当 member_youzan_import_batch 缺少 update_points 时执行。
ALTER TABLE member_youzan_import_batch
    ADD COLUMN update_points tinyint(1) NOT NULL DEFAULT 1 COMMENT '本批是否更新积分';

-- 4B. 仅当 member_youzan_import_batch 缺少 update_level 时执行。
ALTER TABLE member_youzan_import_batch
    ADD COLUMN update_level tinyint(1) NOT NULL DEFAULT 1 COMMENT '本批是否更新等级';

-- 5. 创建绑定表。IF NOT EXISTS 允许半迁移状态安全续跑。
CREATE TABLE IF NOT EXISTS member_youzan_member_binding (
    id bigint NOT NULL AUTO_INCREMENT,
    tenant_id bigint NOT NULL,
    merchant_id bigint NOT NULL DEFAULT 0 COMMENT '来源商家，0表示无指定商家',
    mobile_hash char(64) NOT NULL,
    user_id bigint NOT NULL,
    creator varchar(64) DEFAULT '',
    create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updater varchar(64) DEFAULT '',
    update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted bit(1) NOT NULL DEFAULT b'0',
    PRIMARY KEY (id),
    UNIQUE KEY uk_youzan_member_binding (tenant_id, merchant_id, mobile_hash),
    KEY idx_youzan_member_binding_user (tenant_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已验证的有赞来源手机号会员关联';

-- 6. 回填前检查：必须返回 0 行。
-- 如果已有绑定与历史已认领会员不一致，不能用 INSERT IGNORE 掩盖，需要人工核查。
SELECT b.tenant_id,
       b.merchant_id,
       b.mobile_hash,
       b.user_id AS existing_user_id,
       s.claimed_user_id AS historical_user_id
FROM member_youzan_member_binding b
JOIN member_youzan_point_snapshot s
  ON s.tenant_id = b.tenant_id
 AND COALESCE(s.merchant_id, 0) = b.merchant_id
 AND s.mobile_hash = b.mobile_hash
WHERE s.restore_status = 1
  AND s.claimed_user_id IS NOT NULL
  AND s.deleted = b'0'
  AND b.user_id <> s.claimed_user_id
GROUP BY b.tenant_id, b.merchant_id, b.mobile_hash, b.user_id, s.claimed_user_id;

-- 7. 第 1、6 步都返回 0 行后执行。
-- INSERT IGNORE 允许已经回填过的绑定跳过，因此可安全续跑。
INSERT IGNORE INTO member_youzan_member_binding (tenant_id, merchant_id, mobile_hash, user_id)
SELECT DISTINCT tenant_id, COALESCE(merchant_id, 0), mobile_hash, claimed_user_id
FROM member_youzan_point_snapshot
WHERE restore_status = 1
  AND claimed_user_id IS NOT NULL
  AND deleted = b'0';

-- 8. 最终结构校验。
-- 期望：三个 missing_* 都为 0；两个 legacy_* 都为 0；binding_table_exists 为 1。
SELECT
    NOT EXISTS(SELECT 1 FROM information_schema.columns
               WHERE table_schema = DATABASE()
                 AND table_name = 'member_youzan_point_snapshot'
                 AND column_name = 'update_points') AS missing_snapshot_update_points,
    NOT EXISTS(SELECT 1 FROM information_schema.columns
               WHERE table_schema = DATABASE()
                 AND table_name = 'member_youzan_point_snapshot'
                 AND column_name = 'update_level') AS missing_snapshot_update_level,
    NOT EXISTS(SELECT 1 FROM information_schema.columns
               WHERE table_schema = DATABASE()
                 AND table_name = 'member_youzan_point_snapshot'
                 AND column_name = 'direct_batch_mobile_key') AS missing_direct_batch_mobile_key,
    EXISTS(SELECT 1 FROM information_schema.statistics
           WHERE table_schema = DATABASE()
             AND table_name = 'member_youzan_point_snapshot'
             AND index_name = 'uk_youzan_snapshot_tenant_mobile') AS legacy_snapshot_index_exists,
    EXISTS(SELECT 1 FROM information_schema.statistics
           WHERE table_schema = DATABASE()
             AND table_name = 'member_youzan_point_snapshot'
             AND index_name = 'uk_youzan_direct_mobile') AS legacy_direct_index_exists,
    EXISTS(SELECT 1 FROM information_schema.tables
           WHERE table_schema = DATABASE()
             AND table_name = 'member_youzan_member_binding') AS binding_table_exists,
    (SELECT COUNT(*) FROM member_youzan_member_binding) AS binding_rows;
