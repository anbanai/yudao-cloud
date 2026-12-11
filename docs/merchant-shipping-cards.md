# 商家多发货地上线与验收

## 商家操作

1. 在商家工作台的顺丰设置中配置工作站，按仓库新增月结卡，填写寄件资料、选择工作站。卡名建议包含能识别仓库的信息，例如「峨眉仓」或「凤庆 2027 春茶」。
2. 首次使用生产卡时，由有权限的应用管理员进入顺丰开放平台控制台，在「开发者/ERP 对接 → 应用详情 → 绑定月结」完成绑定。商家登记月结卡后即可选用。授权核验可在月结卡列表手动执行，未核验不阻断配置、商品、结算或出单；实际出单时仍由顺丰验证月结卡和账号权限。
3. 在商家工作台「运费模板」中选择月结卡，设置计费方式、配送地区、首件及续件价格或包邮条件。旧模板尚未绑定卡时，结算可使用本商家唯一一张寄件资料完整的已登记卡（已登记多张卡时须在模板中指定）。商品缺少有效模板时，在商品中选择运费模板。未覆盖地区无法下单。上品时选择该商家的模板，快递商品继承模板的月结卡。自提商品可单独配置。
4. 同一商家同时销售峨眉仓红饼和凤庆专场茶时，分别选择两个仓的模板。买家一次付款，结算页按仓展示包裹及运费。支付后可分别出单、打印、发货、查轨迹。
5. 同一仓更换月结卡时新增卡记录。如果只有部分商品换卡，新建模板并调整这些商品。如果模板下所有商品换卡，直接编辑该模板。变更对新订单生效。历史订单保留成交时的寄件资料、卡和工作站。

## 顺丰接入

顺丰公开的下单文档指定控制台绑定生产月结卡。查询接口 `COM_RECE_PLATFORM_CUSTOMERNO_QUERY_AUDIT_RESP` 接收渠道编码、平台用户编号和月结账号，返回认证审核结果。本系统仅在用户手动核验时调用它。无肯定答复时卡片保留待确认状态，不影响后续配置和出单；顺丰下单接口仍会按月结卡号及开放平台账号权限接受或拒绝运单。

如需手动核验，配置 `SF_LOGISTICS_CHANNEL_CODE` 和已开通对应服务的顺丰开放平台账号。查询使用商家编号的十进制字符串作为 `userID`，需与顺丰登记的平台用户一致。渠道编码由顺丰分配，公开的接口说明未列出自助领取入口。配置渠道编码后，带发货卡的运单会附带该编码。顺丰对控制台绑定、渠道认证记录和用户编号的对应关系仍需用本应用的真实授权验证。核验接口默认使用顺丰文档指定的生产网关 `https://sfapi.sf-express.com/std/service`，沙箱联调时将 `yudao.trade.logistics.sf.card-authorization-endpoint` 设置为 `https://sfapi-sbox.sf-express.com/std/service`。下单网关通过 `yudao.trade.logistics.sf.endpoint` 单独配置。

在 `yudao-server/src/main/resources/application.yaml` 中已有以下配置。未取得渠道编码时可保持环境变量为空。已有卡可直接在列表中编辑寄件资料，毋须重新输入完整卡号。

```yaml
yudao:
  trade:
    logistics:
      sf:
        channel-code: ${SF_LOGISTICS_CHANNEL_CODE:}
```

[顺丰常见问题「一个应用是否可以同时绑定多个月结账号」](https://qiao.sf-express.com/customerService/395002) · [顺丰下单文档](https://open.sf-express.com/Api/ApiDetails?level3=393) · [平台使用月结账号的认证审核结果](https://open.sf-express.com/Api/ApiDetails?level3=1333)

## 数据切换

商品服务与交易服务使用同一主库。商品服务需要读取并锁定运费模板及月结卡记录，确保上品与删除模板并发时仍保留有效关联。

1. 备份目标库。在 MySQL 8 主库确认既有多商家与顺丰物流升级已执行，包括 `trade_order_sub`、`trade_merchant_logistics_config` 和 `trade_logistics_print_device`。暂停商品、模板（含计费和包邮规则）、月结卡、旧物流配置、工作站及订单写入，直到数据迁移完成。恢复对外下单前，仅放行管理员补配置及受控验收订单。同一时间只运行一份迁移，工单按顺序逐条执行，遇错停止。
2. 全新升级时，依次执行 `sql/mysql/V20261211_03__merchant_shipping_cards.sql` 和 `sql/mysql/V20261211_04__trade_order_shipping_origin.sql`。如果已经尝试过升级，使用下方的「工单失败后续跑」步骤。共享模板按实际使用它的租户和商家复制，之后才切换商品引用。
3. 部署新后端、管理端和买家端。核对每个仓的寄件资料和工作站。按需手动核验历史卡。对缺卡或缺模板的快递商品补配置，无归属商品需先确认归属。下面查询列出缺少发货卡或运费模板的在售快递商品。

```sql
SELECT s.tenant_id, s.merchant_id, s.id AS product_id, s.delivery_template_id,
       t.billing_card_id, c.status AS authorization_status
FROM product_spu s
LEFT JOIN trade_delivery_express_template t
  ON t.id = s.delivery_template_id AND t.tenant_id = s.tenant_id
 AND t.merchant_id = s.merchant_id AND t.deleted = 0
LEFT JOIN trade_merchant_shipping_card c
  ON c.id = t.billing_card_id AND c.tenant_id = s.tenant_id
 AND c.merchant_id = s.merchant_id AND c.deleted = 0
WHERE s.deleted = 0 AND s.status = 1 AND FIND_IN_SET('1', s.delivery_types)
  AND (t.id IS NULL OR t.billing_card_id IS NULL OR c.id IS NULL);
```

4. 开放下单前，以两个仓各一件商品验收。核对结算运费与两张模板、两个包裹的寄件人和月结账号、各工作站的面单与运单号，再分别查询买家轨迹。在其中一个模板换卡后，检查原订单重印仍取原包裹。迁移前的订单继续使用原履约流程。

### 工单失败后续跑

原脚本的 3050 错误发生在创建存储过程时，后续两条 5030 分别来自调用和清理该过程。此前建表、导入旧卡的语句可能已经成功。保留已有月结卡和迁移映射表，在同一停写窗口内按以下顺序恢复。

1. 在工单中选定目标库（此次为 `cyl`），执行 `sql/mysql/manual/merchant_shipping_schema_preflight.sql` 中的两条只读查询。
2. 将各查询返回的 `ddl` 整行分别作为单条 SQL 执行。每条只包含当前缺少的字段、索引或仍需移除的旧索引。重新运行两条查询，确认均返回零行。此时已完成 03 的首条结构变更和 04 的全部结构变更。
3. 在修正版 03 中从「可重跑的数据迁移从此处开始」下一行的 `CREATE TABLE IF NOT EXISTS trade_merchant_shipping_card` 起，顺序执行到文件末尾。即使中断在规则复制之后，也从这个位置重跑。已导入卡的编号和核验状态保留，完成的模板及规则复制可安全跳过，映射表在最后一步清理。
4. 回到「数据切换」第 3、4 步，补齐缺少发货卡或运费模板的商品并验收分仓下单。存量库恢复只执行上述增量 SQL。
