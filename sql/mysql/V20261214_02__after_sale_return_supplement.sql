SET @return_ddl = IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'trade_after_sale'
             AND COLUMN_NAME = 'return_description'),
    'SELECT 1',
    'ALTER TABLE `trade_after_sale` ADD COLUMN `return_description` varchar(200) DEFAULT NULL COMMENT ''寄回商品补充描述'''
);
PREPARE return_statement FROM @return_ddl;
EXECUTE return_statement;
DEALLOCATE PREPARE return_statement;

SET @return_ddl = IF(
    EXISTS(SELECT 1 FROM information_schema.COLUMNS
           WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'trade_after_sale'
             AND COLUMN_NAME = 'return_media_urls'),
    'SELECT 1',
    'ALTER TABLE `trade_after_sale` ADD COLUMN `return_media_urls` json DEFAULT NULL COMMENT ''寄回商品补充凭证'''
);
PREPARE return_statement FROM @return_ddl;
EXECUTE return_statement;
DEALLOCATE PREPARE return_statement;
