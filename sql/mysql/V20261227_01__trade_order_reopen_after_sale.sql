-- 上线前核对已完成订单中超期和缺少收货时间的数量。
SELECT tenant_id, SUM(receive_time <= DATE_SUB(NOW(), INTERVAL 15 DAY)) AS expired_count,
       SUM(receive_time IS NULL) AS missing_receive_time_count
FROM trade_order WHERE deleted = FALSE AND status = 30 GROUP BY tenant_id;

SET @add_reopen_until = IF(EXISTS(
    SELECT 1 FROM information_schema.columns
    WHERE table_schema = DATABASE() AND table_name = 'trade_order' AND column_name = 'after_sale_reopen_until'
), 'SELECT 1', 'ALTER TABLE trade_order ADD COLUMN after_sale_reopen_until datetime DEFAULT NULL COMMENT ''管理员重新开放售后的截止时间''');
PREPARE add_reopen_until FROM @add_reopen_until;
EXECUTE add_reopen_until;
DEALLOCATE PREPARE add_reopen_until;

INSERT INTO system_menu (name, permission, type, sort, parent_id, path, icon)
SELECT '重新开放售后', 'trade:order:reopen-after-sale', 3, 4, page.id, '', ''
FROM system_menu page
WHERE page.component = 'mall/trade/order/index' AND page.type = 2 AND page.deleted = FALSE
  AND NOT EXISTS (
    SELECT 1 FROM system_menu existing
    WHERE existing.permission = 'trade:order:reopen-after-sale' AND existing.deleted = FALSE
  );
