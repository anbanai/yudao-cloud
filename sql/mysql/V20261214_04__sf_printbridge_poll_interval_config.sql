-- PrintBridge 官方远程任务轮询间隔，由系统参数控制并写入导出的配置文件。
INSERT INTO infra_config (category, type, name, config_key, value, visible, remark, creator, updater)
SELECT 'trade', 2, 'PrintBridge 任务轮询间隔（秒）', 'trade.logistics.printbridge.poll-interval-seconds', '3', b'1',
       'PrintBridge 官方 remote.poll_interval_seconds，必须是大于等于 3 的整数。数值越小，任务发现越及时。', '1', '1'
WHERE NOT EXISTS (SELECT 1 FROM infra_config WHERE config_key = 'trade.logistics.printbridge.poll-interval-seconds' AND deleted = b'0');
