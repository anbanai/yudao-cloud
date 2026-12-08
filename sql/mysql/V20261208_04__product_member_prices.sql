SET @member_prices_column_exists = (
  SELECT COUNT(*) FROM `information_schema`.`columns`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'product_sku'
    AND `column_name` = 'member_prices'
);
SET @member_prices_column_sql = IF(
  @member_prices_column_exists = 0,
  'ALTER TABLE `product_sku` ADD COLUMN `member_prices` json DEFAULT NULL COMMENT ''会员等级价格映射，key 为会员等级 ID''',
  'SELECT 1'
);
PREPARE member_prices_column_stmt FROM @member_prices_column_sql;
EXECUTE member_prices_column_stmt;
DEALLOCATE PREPARE member_prices_column_stmt;

SET @member_shop_column_exists = (
  SELECT COUNT(*) FROM `information_schema`.`columns`
  WHERE `table_schema` = DATABASE()
    AND `table_name` = 'product_spu'
    AND `column_name` = 'member_shop_enabled'
);
SET @member_shop_column_sql = IF(
  @member_shop_column_exists = 0,
  'ALTER TABLE `product_spu` ADD COLUMN `member_shop_enabled` bit(1) NOT NULL DEFAULT b''0'' COMMENT ''是否加入会员商城''',
  'SELECT 1'
);
PREPARE member_shop_column_stmt FROM @member_shop_column_sql;
EXECUTE member_shop_column_stmt;
DEALLOCATE PREPARE member_shop_column_stmt;
