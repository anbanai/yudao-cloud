-- Register the export permission so administrators can assign it to the appropriate roles.
INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '订单导出', 'trade:order:export', 3, 3, page.id, '', ''
FROM system_menu page
WHERE page.component = 'mall/trade/order/index' AND page.type = 2 AND page.deleted = FALSE
  AND NOT EXISTS (
    SELECT 1 FROM system_menu existing
    WHERE existing.permission = 'trade:order:export' AND existing.deleted = FALSE
  );
