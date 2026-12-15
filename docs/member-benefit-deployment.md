# 会员权益数据库升级

会员信息接口会读取 `member_level.point_trade_give_multiplier`。生产库必须先完成这项增量迁移，再发布包含会员权益代码的后端；否则 `/app-api/member/user/get` 会因缺少列返回 500，商城“我的”页面无法加载。

发布后请在管理端会员等级中为需要启用自动升级的等级填写年度累计消费门槛。旧升级经验阈值不会自动换算成消费金额，会员个人的签到经验流水仍保留。

## 发布顺序

1. 备份目标 MySQL 数据库。
2. 如果现有数据库缺少年度消费门槛列，执行 [消费门槛迁移](../sql/mysql/V20261208_01__member_level_consumption_threshold.sql)。
3. 发布包含“有赞资产恢复状态”查询的会员服务前，执行 [有赞重复导入迁移](../sql/mysql/V20261214_01__member_youzan_repeated_import.sql)。该迁移会创建 `member_youzan_member_binding`，并同步升级 `member_youzan_point_snapshot`、`member_youzan_import_batch`；缺少该表时 `/app-api/member/benefits/overview` 会查询失败。执行前确认文件头列出的前置有赞迁移均已完成。如果数据库控制台一次只能执行一条 SQL、不支持 `DELIMITER`/存储过程，请改用 [逐条执行版](../sql/mysql/manual/V20261214_01__member_youzan_repeated_import_console.sql)，先运行预检查询并确认返回 0 行，再按编号逐条执行。
4. 在与应用相同的数据库上执行 [member_benefit.sql](../sql/mysql/member_benefit.sql)。脚本按字段、表和索引存在性判断，支持重复执行。
   如果旧版本脚本曾在 `member_level_benefit` 报“表不存在”处中断，直接使用当前版本重新执行；前置 DDL 已完成的部分会跳过，缺失的会员权益表会继续创建。
5. 先发布会员服务。暂停交易退款回调，执行[历史订单部分退款补账](../sql/mysql/V20261211_02__member_level_partial_refund_history.sql)。脚本按退款单号去重，跨库部署时需为支付表和交易表指定实际库名。随后发布交易服务并恢复回调。单体部署可在服务停机升级期间执行补账。
6. 所有旧版本后端下线后，再执行 [旧升级经验字段清理脚本](../sql/mysql/V20261211_01__member_level_drop_experience.sql)。
7. 用实际租户登录，确认 `/app-api/member/user/get` 和 `/app-api/member/benefits/overview` 均返回 200；再检查会员等级、积分和权益接口。

执行后可以用下面的查询做最小预检：

```sql
SELECT COUNT(*) AS column_exists
FROM information_schema.COLUMNS
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME = 'member_level'
  AND COLUMN_NAME = 'point_trade_give_multiplier';
```

`column_exists` 必须为 `1`。同时确认年度消费门槛字段存在、旧升级经验字段已删除，再检查 1 至 5 级的倍率：

```sql
SELECT level, point_trade_give_multiplier
FROM member_level
WHERE level BETWEEN 1 AND 5
ORDER BY level;
```

如果仍为 `0`，或倍率不完整，不要启动新版后端，先检查脚本执行的数据库连接、权限和后续 DDL 错误。迁移脚本可以重跑，会补齐缺失的默认倍率和未完成的结构变更；它不会覆盖已经设置成非默认值的倍率。应用端保留接口错误并显示重试入口，不会用空的会员数据掩盖迁移失败。

同时确认会员权益核心表已经全部存在：

```sql
SELECT TABLE_NAME
FROM information_schema.TABLES
WHERE TABLE_SCHEMA = DATABASE()
  AND TABLE_NAME IN ('member_benefit_definition', 'member_level_benefit',
                     'member_user_benefit', 'member_benefit_ledger')
ORDER BY TABLE_NAME;
```

结果必须包含上述 4 张表；缺少任意一张都说明迁移没有完成，应先重跑脚本并检查执行器返回的第一条错误。
