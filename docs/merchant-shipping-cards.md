# 商家多发货地上线与验收

## 商家操作

1. 在商家工作台的顺丰设置中配置工作站，按仓库新增月结卡，填写寄件资料、选择工作站。卡名建议包含能识别仓库的信息，例如「峨眉仓」或「凤庆 2027 春茶」。
2. 首次使用生产卡时，由有权限的应用管理员进入顺丰开放平台控制台，在「开发者/ERP 对接 → 应用详情 → 绑定月结」完成绑定。商家在本系统登记或重新核验月结卡，待顺丰返回已认证、寄件资料完整后即可选用。
3. 在商家工作台「运费模板」中选择月结卡，设置计费方式、配送地区、首件及续件价格或包邮条件。未覆盖地区无法下单。上品时选择该商家的模板，快递商品继承模板的月结卡。自提商品可单独配置。
4. 同一商家同时销售峨眉仓红饼和凤庆专场茶时，分别选择两个仓的模板。买家一次付款，结算页按仓展示包裹及运费。支付后可分别出单、打印、发货、查轨迹。
5. 同一仓更换月结卡时新增卡记录。如果只有部分商品换卡，新建模板并调整这些商品。如果模板下所有商品换卡，直接编辑该模板。变更对新订单生效。历史订单保留成交时的寄件资料、卡和工作站。

## 顺丰接入

顺丰公开的下单文档指定控制台绑定生产月结卡。查询接口 `COM_RECE_PLATFORM_CUSTOMERNO_QUERY_AUDIT_RESP` 接收渠道编码、平台用户编号和月结账号，返回认证审核结果。本系统在登记卡、模板选卡和创建新运单时调用它。无肯定答复时界面保留待确认状态，商家可重试。

配置 `SF_LOGISTICS_CHANNEL_CODE` 和已开通对应服务的顺丰开放平台账号。查询使用商家编号的十进制字符串作为 `userID`，需与顺丰登记的平台用户一致。正式出单的扩展属性包含 ISV 渠道编码。顺丰对控制台绑定、渠道认证记录和用户编号的对应关系仍需用本应用的真实授权验证。核验接口默认使用顺丰文档指定的生产网关 `https://sfapi.sf-express.com/std/service`，沙箱联调时将 `yudao.trade.logistics.sf.card-authorization-endpoint` 设置为 `https://sfapi-sbox.sf-express.com/std/service`。下单网关通过 `yudao.trade.logistics.sf.endpoint` 单独配置。

[顺丰常见问题「一个应用是否可以同时绑定多个月结账号」](https://qiao.sf-express.com/customerService/395002) · [顺丰下单文档](https://open.sf-express.com/Api/ApiDetails?level3=393) · [平台使用月结账号的认证审核结果](https://open.sf-express.com/Api/ApiDetails?level3=1333)

## 数据切换

商品服务与交易服务使用同一主库。商品服务需要读取并锁定运费模板及月结卡记录，确保上品与删除模板并发时仍保留有效关联。

1. 备份数据库，在切换窗口暂停商品、月结卡、运费模板写入和新增订单。先确认既有多商家与顺丰物流升级已执行，含 `trade_order_sub`、`trade_merchant_logistics_config` 和 `trade_logistics_print_device`。
2. 依次执行 `sql/mysql/V20261211_03__merchant_shipping_cards.sql` 和 `sql/mysql/V20261211_04__trade_order_shipping_origin.sql`，再部署新后端和管理端、买家端。历史共享模板按实际使用它的商家复制，计费与包邮规则一同迁移。旧卡迁移为待确认。
3. 核对每个仓的寄件资料和工作站，按实际合同核验历史卡。对缺卡或缺模板的快递商品补配置；无归属商品需先确认归属。下面查询列出仍需处理的在售快递商品。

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
  AND (c.id IS NULL OR c.status <> 'VERIFIED');
```

4. 开放下单前，以两个仓各一件商品验收。核对结算运费与两张模板、两个包裹的寄件人和月结账号、各工作站的面单与运单号，再分别查询买家轨迹。在其中一个模板换卡后，检查原订单重印仍取原包裹。迁移前的订单继续使用原履约流程。
