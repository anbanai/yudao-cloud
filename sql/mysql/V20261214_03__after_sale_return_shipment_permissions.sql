-- Backfill reverse-shipment permissions for databases upgraded from earlier releases.
-- The full-install db/yudao.sql already contains these menu entries.
START TRANSACTION;

SET @after_sale_menu_id = (
    SELECT id FROM system_menu
    WHERE component = 'mall/trade/afterSale/index' AND type = 2 AND deleted = b'0'
    ORDER BY id LIMIT 1
);

INSERT INTO system_menu
    (name, permission, type, sort, parent_id, path, icon, component, component_name,
     status, visible, keep_alive, always_show, creator, create_time, updater, update_time, deleted)
SELECT permission.name, permission.permission, 3, permission.sort, @after_sale_menu_id, '', '', '', NULL,
       0, b'1', b'1', b'1', '', NOW(), '', NOW(), b'0'
FROM (
    SELECT '逆向物流查询' AS name, 'trade:after-sale:return-shipment:query' AS permission, 6 AS sort
    UNION ALL SELECT '逆向物流创建', 'trade:after-sale:return-shipment:create', 7
    UNION ALL SELECT '逆向物流取消', 'trade:after-sale:return-shipment:cancel', 8
    UNION ALL SELECT '逆向物流重试', 'trade:after-sale:return-shipment:retry', 9
    UNION ALL SELECT '逆向物流人工补录', 'trade:after-sale:return-shipment:manual', 10
) permission
WHERE @after_sale_menu_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM system_menu existing
      WHERE existing.permission = permission.permission AND existing.deleted = b'0'
  );

-- Grant trace viewing/refresh only to roles that already have after-sale query access.
INSERT INTO system_role_menu
    (role_id, menu_id, creator, create_time, updater, update_time, deleted, tenant_id)
SELECT DISTINCT after_sale_role.role_id, return_query_menu.id, '1', NOW(), '1', NOW(), b'0',
                after_sale_role.tenant_id
FROM system_menu after_sale_query_menu
JOIN system_role_menu after_sale_role
  ON after_sale_role.menu_id = after_sale_query_menu.id AND after_sale_role.deleted = b'0'
JOIN system_menu return_query_menu
  ON return_query_menu.permission = 'trade:after-sale:return-shipment:query'
 AND return_query_menu.deleted = b'0'
LEFT JOIN system_role_menu existing
  ON existing.role_id = after_sale_role.role_id
 AND existing.menu_id = return_query_menu.id
 AND existing.tenant_id = after_sale_role.tenant_id
 AND existing.deleted = b'0'
WHERE after_sale_query_menu.permission = 'trade:after-sale:query'
  AND after_sale_query_menu.deleted = b'0'
  AND existing.id IS NULL;

COMMIT;
