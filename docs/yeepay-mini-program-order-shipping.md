# 易宝微信小程序订单发货管理接入方案

2026-12-07 · 开发评审稿

## 1. 接入方式

茶引力继续用易宝 `yeepay_wx_lite` 收款，由商城后台在实际发货后调用微信小程序发货 API。买家可从微信服务通知进入确认收货，也可在商城订单页拉起微信确认收货组件。对受控交易，易宝收到微信解冻信息并完成清算后，支付服务才按商家子单推进现有延迟分账。方案覆盖单商家订单及跨商家合单，以微信侧实际生成的支付单结构决定发货 API。 [微信发货服务](https://developers.weixin.qq.com/miniprogram/dev/platform-capabilities/business-capabilities/order-shipping/order-shipping.html) · [现有易宝合单方案](yeepay-mini-program-combined-payment.md)

附件《小程序资金管控（订单发货管理）——间连模式》第 1–3 节给出易宝业务口径。附件开头描述微信实时解冻通知和 D+1 文件兜底，后文也保留了只按 D+1 举例的旧说明。本方案按易宝实际通知或查单结果推进，到账时间依据实际解冻时间和商家的结算周期。附件中的白名单申请步骤作为上线事项，权限范围、申请入口及当前生效规则由易宝确认。

```mermaid
sequenceDiagram
    participant M as 茶引力商城
    participant P as 茶引力支付服务
    participant Y as 易宝支付
    participant W as 微信小程序发货管理
    participant U as 买家
    P->>Y: 发起小程序支付
    Y-->>P: 支付成功通知或查单结果
    P-->>M: 更新已支付，提供已验证的微信交易标识
    M->>M: 商家发货，落库物流与上传任务
    M->>W: 按微信支付单结构上传发货信息
    W-->>U: 推送发货或确认收货通知
    U->>W: 确认收货，或由微信自动确认
    M->>W: 后端查询确认收货结果
    W-->>Y: 推送解冻信息，或通过后续文件同步
    Y-->>P: 清算通知，或按子单查询确认解冻与清算
    P->>Y: 按原商家子单发起延迟分账
```

## 2. 现有实现与改动位置

| 位置 | 现状 | 开发改动 |
| --- | --- | --- |
| `pay` 的 `YeepayPayClient`、`PayOrderServiceImpl` | 易宝回调/查单将 `uniqueOrderNo` 优先映射到 `channelOrderNo`，部分路径还可用易宝请求号兜底。预支付从渠道配置取微信 AppID，传入支付者 OpenID | 保存已验证的微信交易标识和付款人快照。按支付单及商城子单提供受限内部查询，缺标识时走原易宝订单查询 |
| `pay` 的 `PayFundServiceImpl`、`PayFundDivideRetryJob` | 已有 `csUrl` 通知、验签后的事件处理、清算查询及子单分账补偿。目前主要以清算状态驱动分账 | 按实际资金粒度保存管控状态。在通知、查单、自动或人工分账入口共用放行条件 |
| `trade` 的 `TradeOrderUpdateServiceImpl`、`TradeStatusSyncToWxaOrderHandler` | 现有微信同步仅识别 `wx_lite`，直接透传 `channelOrderNo`，上报异常以日志记录 | 易宝订单发货后持久化上传任务。沿用统一的发货事实，覆盖后台、商家和顺丰批量路径，自提单在核销后入任务 |
| `system` 的 `SocialClientServiceImpl` | 已有 WxJava 单笔上传、提醒方法，按用户类型取小程序配置。单笔请求使用微信交易号、统一发货 | 复用微信 SDK 和 token 管理，校验实际客户端 AppID，补查单及联调确认所需的合单方法 |
| 小程序及 Vben 后台 | 小程序列表和详情已有 `weappOrderConfirm` 雏形。后台已有订单、资金页面 | 接通小程序组件参数及服务端核实。在订单详情展示同步状态和补录结果，在资金详情展示解冻状态和时间 |

## 3. 易宝订单如何找到微信支付单

| 标识 | 数据来源及用途 |
| --- | --- |
| `payOrderId`、`tradeOrderId` | 本地支付单及商家订单 ID。跨店合单通过支付资金明细 `PayFundDetailDO.tradeOrderId` 关联实际商家订单 |
| `merchantNo + orderId`、`uniqueOrderNo` | 易宝商编、易宝请求号及易宝流水，用于易宝交易查询、清算和退款。保留当前 `channelOrderNo` 语义 |
| `wxTransactionId` | 微信支付产生的 `transaction_id`。附件第 3 节交易查询截图描述易宝查询中存在微信或支付宝侧生成的单号，截图未展示字段名。现有代码将 `channelTrxId` 用作通用兜底，需用易宝正式报文确认实际字段、返回时点及主子单层级 |
| `wxMchId + wxOutTradeNo` | 微信侧下单商户号及商户订单号，作为微信明确支持的另一种订单键。易宝商编和本地单号需要有易宝提供的明确映射才能用于该方式 |
| `wxAppId`、`payerOpenId` | 从实际成功支付尝试关联的配置与预支付入参取值并固化。OpenID 与微信调用凭证都归属同一小程序 AppID |

1. 易宝回调验签或可信查单通过后，解析微信标识并按原支付尝试归属入库。标识缺失时，使用原易宝父商编、收款商编和请求号查询。用同一 AppID 调微信 `get_order`，校验订单存在、付款人及可获得的归属字段。保存标识冲突的失败原因供核查。
2. 普通微信支付单调用 `upload_shipping_info`。易宝有多笔商家子单且微信也有可独立发货的支付单时，按已验证的映射逐单调用。
3. 微信侧确实生成合单时，使用 `upload_combined_shipping_info`，主单和子单 `order_key` 类型一致。联调须验证子单先后发货能否逐次上报、完成状态如何推进，以及允许的子单规模。若只拿到一个普通微信支付单标识，但对应易宝多个商家子单，须先以真实跨店订单验证微信是否接受按该支付单分拆发货、物流类型及包裹限制、确认收货和解冻粒度，及退款子单如何处理。普通单分拆限快递且每笔支付单最多 15 个包裹，现有跨店合单方案的商城子单上限为 30，两者需按真实支付结构核对。
4. 无法验证订单键或跨店映射时，任务待补齐并告警。跨店订单上线以两商家错峰发货、部分退款及逐子单清算的实测结果为准。

[微信单笔发货](https://developers.weixin.qq.com/miniprogram/dev/server/API/order_shipping/api_uploadshippinginfo.html) · [微信合单发货](https://developers.weixin.qq.com/miniprogram/dev/server/API/order_shipping/api_uploadcombinedshippinginfo.html) · [微信订单查询](https://developers.weixin.qq.com/miniprogram/dev/server/API/order_shipping/api_getorder.html)

## 4. 发货、查询与确认收货

微信 API 由后端调用。自营小程序使用该 AppID 的 `access_token`，已授权的第三方平台可按微信要求使用 `authorizer_access_token`。间连收单和微信开放平台第三方授权是两项独立配置。微信发货使用小程序凭证，易宝支付与清算沿用已有的易宝凭证和回调。

单单快递发货示例，`transaction_id` 与 `openid` 为占位值。运力编码以微信快递公司列表为准，顺丰需填写收寄件一方的掩码联系方式并保留尾四位。商品描述最多 120 字。

```json
{
  "order_key": {
    "order_number_type": 2,
    "transaction_id": "<已核实的微信支付单号>"
  },
  "logistics_type": 1,
  "delivery_mode": 1,
  "shipping_list": [
    {
      "tracking_no": "<实际运单号>",
      "express_company": "SF",
      "item_desc": "茶叶 × 1",
      "contact": { "receiver_contact": "189****1234" }
    }
  ],
  "upload_time": "2026-12-07T15:30:00.000+08:00",
  "payer": { "openid": "<支付时的小程序 OpenID>" }
}
```

- **发货任务。** 在写入真实发货或核销事实的同一事务中按 `tenantId + tradeOrderId + 履约版本` 幂等登记任务。事务提交后解析微信订单键，对同一 `wxAppId` 下的微信主单或普通单串行上报，记录已同步的子单与版本。同步失败时订单仍展示真实商城履约状态，后台可查看同步失败原因。
- **物流字段。** 快递按运单号、微信运力编码和包裹商品填充。自提按实际核销上报 `logistics_type=4`。缺快递单号进入待补录。分拆发货使用 `delivery_mode=2`，按真实包裹填 `is_all_delivered`。
- **查询与重试。** 网络超时、进程中断或返回已发货时，先用 `get_order` 核实发货状态及可查的物流明细。平台已接受相同事实时关闭任务，存在差异时进入人工核对。微信允许在确认收货前更新发货信息一次，后台补录前先查单并提示可用次数。临时错误退避重试，`10060001` 短时间内补查并复核单号、AppID、权限和实际订单环境，`10060031` 进入身份核查。人工在微信后台应急发货后，回填为已核对并终止重复上报。
- **确认收货。** 微信服务通知可完成确认。小程序详情和列表可从仅对订单所有者返回的字段领取组件参数，回到 App `onShow` 后由后端用订单原支付标识查询核实，再幂等推进商城收货。对受控订单，本地定时收货任务在确认商城收货前先核实微信状态，微信侧手动、自动确认都走同一更新路径。可接入验签后的 `trade_manage_order_settlement` 提前触发核实，该事件在发货和结算时都会推送。
- **提醒收货。** 在物流明确签收后可用 `notify_confirm_receive` 发送一次提醒，时间取签收事实。首期可依赖微信发货通知和收货组件，提醒接口不纳入闭环验收。

[微信收货组件与回查要求](https://developers.weixin.qq.com/miniprogram/dev/platform-capabilities/business-capabilities/order-shipping/order-shipping-half.html) · [微信确认收货提醒](https://developers.weixin.qq.com/miniprogram/dev/server/API/order_shipping/api_notifyconfirmreceive.html)

## 5. 冻结、解冻、清算与退款

支付成功即更新商城已支付。微信发货、微信确认收货分别更新履约事实，易宝清算通知或查单更新资金事实。只有符合下列条件的子单进入现有分账申请。

| 易宝结果或商城事件 | 资金处理 |
| --- | --- |
| `fundControlCsStatus=INIT/FROZEN` | 记为等待解冻。按业务规则处理退款，延迟分账和结算继续等待 |
| 受控订单的状态缺失、未知或冲突 | 按原单和子单主动查易宝，长时间未确认进入资金异常队列 |
| `UN_FROZEN` 且清算成功 | 保存 `csUnFrozenCompleteDate` 及清算真实金额，继续原商家子单延迟分账。通知使用易宝确认的清算状态字段，交易查询使用 `clearStatus` |
| 明确为非管控的订单 | 沿用现有清算放行规则。字段缺失是否代表非管控，按该产品和接入版本的易宝口径判断 |
| 受控订单全额退款成功 | 关闭该子单后续分账及解冻等待。按附件说明，这类交易可能没有后续清算成功通知 |
| 受控订单部分退款成功 | 按原商家子单累计退款金额，解冻清算后以易宝实际剩余可分账金额推进。退款处理中维持现有并发控制 |

- **通知和补偿。** 复用易宝事件处理，在校验渠道、原商编、子单、金额后更新状态。先保存解冻及清算事实，再交给既有分账流程。用已有请求号防重，迟到的冻结通知不得覆盖已确认解冻。冻结等待和清算失败走不同的查询节奏，避免正常冻结消耗分账故障重试次数。对账回补和人工分账重试复用同一放行判定。
- **退款。** 联调时验证当前 `ptssfk` 延迟分账合单的冻结期间退款报文与资金来源。附件描述冻结退款从渠道在途资金出资，无法指定退款账户。退款通知中的 `orgFundControlCsStatus` 和 `orgCsUnFrozenCompleteDate` 可作为原单状态线索，待核实合单退款是否在子单层返回这些字段。
- **费用和入账。** 附件说明受控交易的手续费补贴可能不生效。现有易宝配置存在费用保障和补贴配置，按当前生产实际使用的模式核实扣费账户、清算后的 `unSplitAmount` 及受影响的分账方案。结算至银行卡以易宝结算结果和账单为依据。

附件第 3 节的字段以该间连资料为依据。现有 `ptssfk` 合单、交易查询、`csUrl` 与退款字段的完整实测报文待确认。 [现有分账、退款与对账设计](yeepay-mini-program-combined-payment.md)

## 6. 持久化与开发拆分

| 阶段 | 工作项 | 验收 |
| --- | --- | --- |
| 1. 支付标识与资金判定 | 在成功支付尝试或资金主单及必要的子单明细中保存微信订单键、AppID、付款 OpenID。扩展资金管控状态及解冻时间。复用既有事件与补偿任务，用模拟易宝报文验证状态流转 | 支付成功后订单即可履约，冻结、字段缺失、重复或乱序通知、全退均不误分账。解冻并清算成功后按原子单分账一次 |
| 2. 发货与小程序收货 | 在 trade 新增持久化同步记录，保存商城订单、微信订单键、事件版本、物流摘要、状态、次数、下次处理时间及微信错误码。system 复用小程序凭证和 SDK。接通小程序组件回查及 Vben 订单处理入口，以模拟微信响应验证发货和收货流程 | 店家普通或批量发货、顺丰及自提均可追踪。超时后查单防重复，收货结果经后端核实后推进订单 |
| 3. 联调开通与真实报文采样 | 小程序后台「支付与交易 → 微信支付」完成实际关联商户号的交易结算管理确认。核验 `is_trade_managed` 和 `is_trade_management_confirmation_completed`。核实易宝主商编与收款子商编的白名单范围，采集单商家和跨店订单的脱敏支付、查询、清算和退款报文 | 微信同 AppID 能查到支付单，有完整主子单映射，可识别冻结和解冻通知及查询结果 |
| 4. 实际交易联调与灰度 | 用具备真实支付和发货权限的配置完成单商家和跨店实测。按租户、AppID 和对应易宝商编配置开通范围。暂停自动上传时留存待处理记录，微信后台可人工录入，同步恢复后先查再补 | 覆盖双商家错峰发货、主动/自动确认、实时通知和主动查单补偿、冻结时全额/部分退款、资金结算账单核对 |

发货记录、微信 API 调用日志与异常页面只保留定位所需标识和脱敏物流信息。对账以易宝交易、资金、结算账单核对相应子单。监控发货积压、微信订单标识缺失、异常长时间冻结、解冻后分账失败。 [微信功能开通说明](https://developers.weixin.qq.com/miniprogram/product/jiaoyilei/fahuoguanligongneng.html)

## 7. 部署配置

1. 在已初始化易宝资金表且尚未执行本次升级的 MySQL 8 业务库执行 [本次数据库升级脚本](../sql/mysql/yeepay_order_shipping_upgrade.sql)。脚本包含易宝资金管控字段和微信发货同步任务表。支付与交易分库时，在各自业务库执行脚本中对应的部分。新建易宝资金表使用更新后的 [初始化脚本](../sql/mysql/yeepay_fund.sql)。
2. 在 XXL-JOB 注册交易服务处理器 `tradeWechatShippingJob`。保留支付服务的 `payFundDivideRetryJob` 和现有退款查询任务。
3. 联调租户在交易服务配置 `yudao.trade.order.yeepay-wechat-shipping-app-ids.<tenantId>=<wxAppId>`。会员小程序、易宝预支付和发货使用同一个 AppID。需要暂停自动上报时，将 `yudao.trade.order.yeepay-wechat-shipping-paused` 设为 `true`，发货任务仍会登记。
4. 在易宝支付渠道配置中为确认受控的商编开启 `orderShippingManaged`。易宝确认微信单号字段后，可以设置 `wechatTransactionIdField`，并核对查询报文与微信查单结果。合单的真实报文转换在联调时按主子单映射补齐。开关和租户名单默认关闭。

已发货的历史订单沿用上线前的本地收货流程。新纳入管控的履约通过持久化任务关联微信收货校验。独立微信支付单的跨店订单由用户从各支付单的微信服务通知完成确认，商城收货时核实每个有效子单。单个普通微信支付单覆盖多个店铺时，首轮真实联调确认分拆粒度后再接入该形态。

## 8. 联调时验证项

开发阶段按微信公开 API 实现发货与收货，使用模拟易宝报文覆盖订单标识、清算和退款流程。易宝实际字段解析和微信侧主子单对应关系在真实联调时确认，再补齐适配。

1. 当前平台商 `ptssfk` 的间连小程序支付是否已开通订单发货资金管控。白名单需要平台主商编、每个收款子商编，还是按 AppID 和商编组合申请。
2. 提供单商户和至少两个商家的脱敏生产等价报文，标出微信 `transaction_id` 或微信侧商户号与单号的确切字段，说明它们在哪个接口、哪个订单层级可取。说明微信收到的是普通单、多个独立支付单还是微信合单，以及对应的发货办法。
3. 提供两次清算或对应通知的实际样例，标出 `fundControlCsStatus`、`csUnFrozenCompleteDate`、`clearStatus`、字段缺失的含义，并给出实时解冻通知和查单兜底口径。确认冻结态合单退款、子单全退终态和手续费承担规则。
