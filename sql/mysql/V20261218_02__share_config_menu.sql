-- 更新分享配置菜单名称，覆盖已安装旧版本的“小程序分享封面”菜单。
UPDATE system_menu
SET name = '小程序分享配置', update_time = NOW()
WHERE component = 'infra/share-cover/index'
  AND deleted = b'0';

UPDATE system_menu
SET name = '保存分享配置', update_time = NOW()
WHERE permission = 'infra:share-cover:save'
  AND type = 3
  AND deleted = b'0';
