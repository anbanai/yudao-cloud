-- 在平台 system 服务使用的 MySQL 库执行，修复商家管理菜单和权限按钮。
START TRANSACTION;

SET @merchant_product_menu_id = NULL;
SELECT product.`id` INTO @merchant_product_menu_id
FROM `system_menu` product
JOIN `system_menu` mall ON mall.`id` = product.`parent_id`
WHERE mall.`path` = '/mall' AND mall.`parent_id` = 0 AND mall.`deleted` = b'0'
  AND product.`path` = 'product' AND product.`type` = 1 AND product.`deleted` = b'0'
ORDER BY product.`id`
LIMIT 1 FOR UPDATE;

-- 由 MySQL 分配新菜单编号，已有菜单和按钮保留原编号。
INSERT INTO `system_menu`
    (`name`, `type`, `sort`, `parent_id`, `path`, `icon`, `component`, `component_name`, `creator`, `updater`)
SELECT '商家管理', 2, 2, @merchant_product_menu_id, 'merchant', 'ep:shop',
       'mall/product/merchant/index', 'ProductMerchant', '1', '1'
WHERE @merchant_product_menu_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM `system_menu`
      WHERE `type` = 2 AND `component` = 'mall/product/merchant/index' AND `deleted` = b'0'
  );

SET @merchant_admin_menu_id = (
    SELECT `id` FROM `system_menu`
    WHERE `type` = 2 AND `component` = 'mall/product/merchant/index' AND `deleted` = b'0'
    ORDER BY (`parent_id` = @merchant_product_menu_id) DESC, `id`
    LIMIT 1
);

UPDATE `system_menu`
SET `parent_id` = @merchant_product_menu_id, `updater` = '1'
WHERE `id` = @merchant_admin_menu_id AND @merchant_product_menu_id IS NOT NULL
  AND `parent_id` <> @merchant_product_menu_id;

UPDATE `system_menu`
SET `parent_id` = @merchant_admin_menu_id, `updater` = '1'
WHERE @merchant_product_menu_id IS NOT NULL AND @merchant_admin_menu_id IS NOT NULL
  AND `type` = 3 AND `deleted` = b'0' AND `parent_id` <> @merchant_admin_menu_id
  AND `permission` IN ('product:merchant:query', 'product:merchant:update',
                       'product:merchant:review', 'product:merchant-qualification:query');

INSERT INTO `system_menu` (`name`, `permission`, `type`, `sort`, `parent_id`, `icon`, `creator`, `updater`)
SELECT button.`name`, button.`permission`, 3, button.`sort`, @merchant_admin_menu_id, '', '1', '1'
FROM (
    SELECT '商家查询' AS `name`, 'product:merchant:query' AS `permission`, 1 AS `sort`
    UNION ALL SELECT '商家更新', 'product:merchant:update', 2
    UNION ALL SELECT '商家审核', 'product:merchant:review', 3
    UNION ALL SELECT '资质查询', 'product:merchant-qualification:query', 4
) button
WHERE @merchant_product_menu_id IS NOT NULL AND @merchant_admin_menu_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM `system_menu` existing
      WHERE existing.`type` = 3 AND existing.`deleted` = b'0' AND existing.`permission` = button.`permission`
  );

COMMIT;

SELECT `id`, `name`, `parent_id`, `permission`
FROM `system_menu`
WHERE @merchant_product_menu_id IS NOT NULL AND `deleted` = b'0'
  AND (`id` = @merchant_admin_menu_id OR `parent_id` = @merchant_admin_menu_id)
ORDER BY `type`, `sort`, `id`;
