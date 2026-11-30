-- 将原平台就地改名，使按租户 ID 关联的商家继续归属同一平台。
UPDATE system_tenant AS old_tenant
LEFT JOIN system_tenant AS existing
       ON existing.name = '好茶引力' AND existing.deleted = 0
SET old_tenant.name = '好茶引力', old_tenant.update_time = NOW()
WHERE old_tenant.name = '不忍独享' AND old_tenant.deleted = 0
  AND existing.id IS NULL;
