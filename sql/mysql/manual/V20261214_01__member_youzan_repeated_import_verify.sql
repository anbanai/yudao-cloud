-- 有赞会员重复导入迁移：只读最终核验
-- 本文件不会修改任何数据或表结构，可以在单 SQL 控制台中逐条执行。

-- 1. 结构核验：actual_value 应全部等于 expected_value（均为 1）。
SELECT 'snapshot.update_points exists' AS check_item,
       EXISTS(SELECT 1 FROM information_schema.columns
              WHERE table_schema = DATABASE()
                AND table_name = 'member_youzan_point_snapshot'
                AND column_name = 'update_points') AS actual_value,
       1 AS expected_value
UNION ALL
SELECT 'snapshot.update_level exists',
       EXISTS(SELECT 1 FROM information_schema.columns
              WHERE table_schema = DATABASE()
                AND table_name = 'member_youzan_point_snapshot'
                AND column_name = 'update_level'), 1
UNION ALL
SELECT 'snapshot.direct_batch_mobile_key exists',
       EXISTS(SELECT 1 FROM information_schema.columns
              WHERE table_schema = DATABASE()
                AND table_name = 'member_youzan_point_snapshot'
                AND column_name = 'direct_batch_mobile_key'), 1
UNION ALL
SELECT 'legacy uk_youzan_snapshot_tenant_mobile absent',
       NOT EXISTS(SELECT 1 FROM information_schema.statistics
                  WHERE table_schema = DATABASE()
                    AND table_name = 'member_youzan_point_snapshot'
                    AND index_name = 'uk_youzan_snapshot_tenant_mobile'), 1
UNION ALL
SELECT 'legacy uk_youzan_direct_mobile absent',
       NOT EXISTS(SELECT 1 FROM information_schema.statistics
                  WHERE table_schema = DATABASE()
                    AND table_name = 'member_youzan_point_snapshot'
                    AND index_name = 'uk_youzan_direct_mobile'), 1
UNION ALL
SELECT 'uk_youzan_batch_merchant_mobile exists',
       EXISTS(SELECT 1 FROM information_schema.statistics
              WHERE table_schema = DATABASE()
                AND table_name = 'member_youzan_point_snapshot'
                AND index_name = 'uk_youzan_batch_merchant_mobile'), 1
UNION ALL
SELECT 'uk_youzan_direct_batch_mobile exists',
       EXISTS(SELECT 1 FROM information_schema.statistics
              WHERE table_schema = DATABASE()
                AND table_name = 'member_youzan_point_snapshot'
                AND index_name = 'uk_youzan_direct_batch_mobile'), 1
UNION ALL
SELECT 'idx_youzan_snapshot_batch_mobile exists',
       EXISTS(SELECT 1 FROM information_schema.statistics
              WHERE table_schema = DATABASE()
                AND table_name = 'member_youzan_point_snapshot'
                AND index_name = 'idx_youzan_snapshot_batch_mobile'), 1
UNION ALL
SELECT 'batch.update_points exists',
       EXISTS(SELECT 1 FROM information_schema.columns
              WHERE table_schema = DATABASE()
                AND table_name = 'member_youzan_import_batch'
                AND column_name = 'update_points'), 1
UNION ALL
SELECT 'batch.update_level exists',
       EXISTS(SELECT 1 FROM information_schema.columns
              WHERE table_schema = DATABASE()
                AND table_name = 'member_youzan_import_batch'
                AND column_name = 'update_level'), 1
UNION ALL
SELECT 'member_youzan_member_binding exists',
       EXISTS(SELECT 1 FROM information_schema.tables
              WHERE table_schema = DATABASE()
                AND table_name = 'member_youzan_member_binding'), 1;

-- 2. 历史认领自身冲突：必须返回 0 行。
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

-- 3. 已有绑定与历史认领冲突：必须返回 0 行。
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

-- 4. 尚未回填的历史绑定数量：期望为 0。
SELECT COUNT(*) AS missing_binding_rows
FROM (
    SELECT DISTINCT s.tenant_id,
                    COALESCE(s.merchant_id, 0) AS merchant_id,
                    s.mobile_hash,
                    s.claimed_user_id
    FROM member_youzan_point_snapshot s
    LEFT JOIN member_youzan_member_binding b
      ON b.tenant_id = s.tenant_id
     AND b.merchant_id = COALESCE(s.merchant_id, 0)
     AND b.mobile_hash = s.mobile_hash
     AND b.user_id = s.claimed_user_id
    WHERE s.restore_status = 1
      AND s.claimed_user_id IS NOT NULL
      AND s.deleted = b'0'
      AND b.id IS NULL
) missing;
