SET @member_price_enabled_column_exists = (
  SELECT COUNT(*) FROM `information_schema`.`columns`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'product_spu'
    AND `column_name` = 'member_price_enabled'
);
SET @member_price_enabled_column_sql = IF(
  @member_price_enabled_column_exists = 0,
  'ALTER TABLE `product_spu` ADD COLUMN `member_price_enabled` bit(1) NOT NULL DEFAULT b''0'' COMMENT ''是否启用平台会员等级折扣''',
  'SELECT 1'
);
PREPARE member_price_enabled_column_stmt FROM @member_price_enabled_column_sql;
EXECUTE member_price_enabled_column_stmt;
DEALLOCATE PREPARE member_price_enabled_column_stmt;

SET @legacy_member_prices_column_exists = (
  SELECT COUNT(*) FROM `information_schema`.`columns`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'product_sku'
    AND `column_name` = 'member_prices'
);
SET @migrate_legacy_member_prices_sql = IF(
  @legacy_member_prices_column_exists = 1,
  'UPDATE `product_spu` spu SET spu.`member_price_enabled` = b''1'' WHERE EXISTS (SELECT 1 FROM `product_sku` sku WHERE sku.`spu_id` = spu.`id` AND JSON_VALID(sku.`member_prices`) AND JSON_LENGTH(sku.`member_prices`) > 0)',
  'SELECT 1'
);
PREPARE migrate_legacy_member_prices_stmt FROM @migrate_legacy_member_prices_sql;
EXECUTE migrate_legacy_member_prices_stmt;
DEALLOCATE PREPARE migrate_legacy_member_prices_stmt;
