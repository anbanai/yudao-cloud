-- PrintBridge 连接参数由平台统一维护，供顺丰打印工作站注册时生成配置文件。
INSERT INTO infra_config (category, type, name, config_key, value, visible, remark, creator, updater)
SELECT 'trade', 2, 'PrintBridge 任务接口地址', 'trade.logistics.printbridge.task-endpoint', '', b'1',
       '必填 HTTPS 完整地址，例如 https://api.example.com/internal-api/trade/logistics/printbridge/tasks。', '1', '1'
WHERE NOT EXISTS (SELECT 1 FROM infra_config WHERE config_key = 'trade.logistics.printbridge.task-endpoint' AND deleted = b'0');

INSERT INTO infra_config (category, type, name, config_key, value, visible, remark, creator, updater)
SELECT 'trade', 2, 'PrintBridge 商家工作台来源地址', 'trade.logistics.printbridge.merchant-origin', '', b'1',
       '必填标准 Origin，例如 https://merchant.example.com。只能填写协议、域名和可选端口，不得带路径或尾斜杠。', '1', '1'
WHERE NOT EXISTS (SELECT 1 FROM infra_config WHERE config_key = 'trade.logistics.printbridge.merchant-origin' AND deleted = b'0');
