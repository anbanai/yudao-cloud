# 茶引力小程序多商家合单支付方案

> **状态：接入约定与实现映射；尚未完成真实资金联调。小程序 AppID 只需配置在平台商，下级商家直接绑定茶引力小程序 AppID 拉起支付。**
> **产品：**易宝平台商收付款方案 ptssfk · **场景：**微信小程序
> **原则：**茶引力不收商品货款；各商家子单由对应商家收款。接口能力以 ptssfk 文档为依据，不从 fwssfk 文档推断。

## 一页看懂

- 用户跨店下单，合成一笔平台订单，在小程序只支付一次。
- 易宝按签约规则处理收单手续费，实际金额以易宝清算结果和账单为准。
- 商家子单采用延迟分账。清算成功后按易宝比例规则分账，平台比例默认 **1.00%（可配置）**，商家比例为剩余比例；茶引力不在本地计算平台服务费金额。
- 茶引力只接收技术服务费，不归集商品货款，也不垫付消费者退款；分账成功后取得的服务费在退款时不退回。
- **已确认：**平台分账权限已开通；服务费接收方 `ledgerNo=parentMerchantNo`、`ledgerNoFrom=原 merchantNo`，商家接收方 `ledgerNo=原 merchantNo`。采用比例分账，由易宝计算金额；本流程不调用完结分账。

标记：✅ 业务已确认　📘 ptssfk 文档明确。未完成的外部验证集中列于文末。

## 业务规则

| 项目 | 约定 |
| --- | --- |
| 订单 | 一个平台主单，按商家拆成履约子单；跨店只支付一次。 |
| 子单颗粒度 | 一个商家对应一条交易子单；该商家的多个商品仍放在同一条子单中，不按商品拆成多条易宝子单。易宝 `goodsName` 取首个商品 `spuName`，多商品时追加“等商品”；`memo` 保存按订单明细顺序排列的全部商品名称 JSON 数组字符串。 |
| 子单上限 | 茶引力最多 30 个；易宝文档列出的合单上限为 60 个。 |
| 商家收款 | 每个合单子单使用实际销售商家的易宝 merchantNo。 |
| 收单手续费 | 易宝按合同处理；平台不按费率推算商家净额，也不以平台补贴安排作为新支付前提。 |
| 平台服务费 | 按单比例分账，默认 1.00%，服务端配置；支付单冻结比例与平台商编，商家比例为剩余比例。 |
| 服务费基数 | 清算后易宝返回的实际剩余可分账金额 `unSplitAmount`；不按签约手续费率估算。 |
| 分账时点 | 子单设 DELAY_SETTLE；清算成功结果提交后立即发起 `divide/apply`，异常由补偿任务接续。比例分账需传分账总金额，并确保接收方比例合计 100%。 |
| 退款 | 必须指定原商家子单及金额；对应子单清算、分账均成功后，直接调用合单退款。若分账未完成，退款先落库等待，不能阻塞原分账。已分给平台的服务费不退，消费者退款由原收款商家侧资金承担。子单 `refundType=REFUNDRETURN`，省略 `refundAccountType`，不传 `divideBackDetail`，不调用分账资金归还接口。 |
| 商家入网 | 茶引力自行在易宝后台办理；支付前把商家易宝商编维护在茶引力商家档案。 |

## 资金流

~~~mermaid
flowchart LR
    U[用户<br/>茶引力微信小程序] -->|选商品、跨店下单| T[商城交易服务<br/>平台主单 + 商家子单]
    T -->|一笔支付请求| P[支付服务]
    P -->|parentMerchantNo 发起<br/>merchantNo 标识子单商家<br/>DELAY_SETTLE| Y[易宝 ptssfk]
    U -->|小程序支付一次| Y
    Y -->|易宝按签约规则扣费| F[各商家子单待分账资金]
    Y -.支付/清算通知.-> P
    P -->|通知缺失时按子单查询<br/>merchantFee / ypSettleAmount / unSplitAmount| Y
    P -->|divide/apply<br/>PROPORTION：平台 1.00% / 商家 99.00%（比例可配置）| Y
    Y -->|平台服务费比例份额| L[茶引力易宝商户入账<br/>ledgerNo]
    Y -->|商品款余额| M[原商家易宝商户入账<br/>merchantNo = ledgerNo]
    M -->|refund/combine 退款资金<br/>商家侧账户出资| U
~~~

**读图：**易宝通知是状态信息，不是资金转账。`parentMerchantNo` 是平台交易发起商编，也是本方案茶引力的分账接收商编 `ledgerNo`；`merchantNo` 是子单收款商编，也是退款子单中的收款商户编号。它们均不是银行卡号。退款由该商家侧出资，平台已取得的服务费不参与退款。图中仅画到易宝商户入账。

## 与当前商城订单流程衔接

~~~text
小程序提交
→ 交易服务计算价格，保存 trade_order / trade_order_sub / trade_order_item
→ 校验子单数 ≤ 30，创建一笔 pay_order 并保存子单实付快照
→ 提交支付时校验子单实付合计 = 主单实付、merchantId → merchantNo，冻结商编和分账比例
→ 易宝合单交易下单 → 聚合支付统一下单
→ 小程序支付一次
→ 支付结果更新订单；清算结果另行推进资金流程
~~~

| 现有位置 | 接入职责 |
| --- | --- |
| TradeOrderUpdateServiceImpl.createOrder | 保留主单、子单和商品项；支付前校验子单数和金额合计。 |
| TradeOrderSubOrderAssembler.assemble | 以已落库商家子单实付作为易宝子单金额。 |
| TradeOrderUpdateServiceImpl.createPayOrder | 传递各商家子单实付；不要把商品款误作平台服务费。 |
| PayOrderServiceImpl / PayFundServiceImpl | 支付域唯一调用易宝并维护清算、比例分账、退款状态。按原商家子单独立推进资金处理。 |
| 售后服务 | 指定原商家子单和退款金额后调用支付域。 |

## 交易下单与统一下单字段

| 请求 | 字段 |
| --- | --- |
| `POST /rest/v1.0/trade/order` | 主单稳定 `orderId`、`parentMerchantNo`、总 `orderAmount`、`notifyUrl`、`csUrl`、`subOrderDetail`（JSON 数组字符串）。 |
| 每条 `subOrderDetail` | 冻结的 `merchantNo`、稳定子单 `orderId=pay_fund_detail.no`、`orderAmount`、`goodsName`、`memo`、`fundProcessType=DELAY_SETTLE`。 |
| `POST /rest/v1.0/aggpay/pre-pay` | **仅**合单 `token`、`fundProcessType=DELAY_SETTLE`、`channel=WECHAT`、`payWay=MINI_PROGRAM`、`appId`、`userId=openId`、`userIp`、`scene=ONLINE`。不重复订单字段、回调或 `divideDetail`。 |

例如同一商家购买“红茶”和“茶杯”，`goodsName` 为 `红茶等商品`，`memo` 的字符串内容为 `["红茶","茶杯"]`；单商品时 `goodsName` 为该商品 `spuName`，`memo` 仍为 JSON 数组字符串。商品名顺序沿用订单明细顺序，不按商品拆分商家子单。

## 延迟分账调用时序

~~~mermaid
sequenceDiagram
    participant U as 微信小程序
    participant T as 交易服务
    participant P as 支付服务
    participant Y as 易宝 ptssfk
    participant L as 茶引力易宝商户
    participant M as 原商家易宝商户

    U->>T: 提交跨店订单
    T->>T: 保存主单、商家子单、商品项
    T->>P: 创建一笔支付单和子单快照
    P->>Y: 合单交易下单（子单 DELAY_SETTLE）
    Y-->>P: token
    P->>Y: 聚合支付统一下单（WECHAT / MINI_PROGRAM）
    Y-->>P: prePayTn 等
    P-->>U: 解析 prePayTn 返回小程序支付参数
    U->>Y: 买家支付一次
    Y-->>P: 支付结果通知
    P-->>T: 幂等更新已支付
    Y-->>P: 清算通知；或支付服务主动查询
    Note over P,Y: 从通知取得清算结果；通知缺失时按 merchantNo + 子单 orderId 查询
    P->>Y: divide/apply：PROPORTION，平台/商家按比例分配 unSplitAmount
    Y-->>P: 分账结果
    Y-->>L: 平台按比例入账
    Y-->>M: 商家按比例入账
~~~

> 📘 [ptssfk 申请分账说明](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply?hideHeader=true&hideLeft=true)：建议在收到支付成功结果 5 秒后，或收到订单清算成功结果后调用。此方案采用 `DELAY_SETTLE`，正常触发点定为易宝清算成功结果；按 `merchantNo + 子单 orderId` 关联清算结果，必要时查询该子单状态。若接口返回“订单状态不支持分账”（`OPR21016`），文档要求等待清算通知或稍后查询订单状态后再重试。若返回 `PROCESSING`，调用分账查询接口获取最终结果；长期未闭环时联系易宝人工处理。同一订单的分账申请间隔建议 2–3 秒。
>
> ✅ 按你确认的 `DELAY_SETTLE` 规则，统一下单不传 `divideDetail`；清算成功后调用 `divide/apply`。📘 比例分账要求传 `divideAmount`，且明细比例之和必须为 100%。易宝示例先将商户份额分到商户 `ledgerNo`，再以该商户 `ledgerNoFrom` 向平台分出平台份额；因此可按整笔 `unSplitAmount` 一次提交商家与平台比例，不再调用 `divide/complete`。

### 清算结果通知（csUrl）

- 易宝在收款订单清算成功后，向交易下单设置的 `csUrl` 发通知；文档说明清算成功后才可发起有效退款。依据为[ptssfk 清算结果通知](https://open.yeepay.com/docs/products/ptssfk/20261126145630/spis/5fc9ae6896818f001b300bce.html)。
- 通知使用 `POST` 表单；HTTP `Content-Type` 为 `application/x-www-form-urlencoded`，包含密文 `response` 和 `customerIdentification`。服务端按易宝通知机制解密 `response` 后处理。
- 明文包含 `parentMerchantNo`、收款商编 `merchantNo`、商户收款请求号 `orderId`、易宝收款单号 `uniqueOrderNo`、清算状态 `status`，以及 `merchantFee`、`ypSettleAmount`、`unSplitAmount` 等字段；`status=SUCCESS` 表示订单清算成功。
- 收到通知并验签/解密处理后，按文档回写大写 `SUCCESS`。未收到该 ACK 时，易宝最多重试 9 次，延迟依次为 5、5、20、270、600、900、1800、3600、14400 秒。多次通知须幂等处理，不重复入账。
- 通知字段是一组单值的 `merchantNo`、`orderId`、`uniqueOrderNo`、金额和状态，没有子单列表。结合字段结构，方案按“一次回调对应一条商家子单”处理，使用 `merchantNo + orderId` 关联；这是基于文档结构的推断，联调时核验通知条数。

## 比例分账规则

- 每个子单清算成功后，以易宝返回的 `unSplitAmount` 作为 `divideAmount`；平台只传比例，不在本地计算服务费金额。
- 分账规则使用 `divideRule=PROPORTION`。平台比例默认 1.00%，商家比例为剩余比例，接收方比例合计 100%。
- 按易宝示例的明细链：商家留存明细使用 `ledgerNo=merchantNo`、比例为商家份额；平台分账明细使用 `ledgerNo=parentMerchantNo`、`ledgerNoFrom=merchantNo`、比例为平台份额。省略 `ledgerNoFrom` 时，资金来源默认为收款商编。
- 保存易宝返回的分账响应、实际平台/商家金额及 `divideDetailNo`，用于入账核对和对账；退款保留已得平台服务费，不据此发起归还。
- 清算状态在行锁内以最新记录判断；成功结果不被迟到通知回退。提交后只立即推进本子单分账，其他子单由各自清算结果或补偿任务推进。
- `divideAmount` 不可为 0。若很小的订单使按比例分配出的平台金额为 0 分，易宝文档未说明取整细则，需在联调前确认易宝响应和处理规则。
- 按整笔 `unSplitAmount` 比例分配会一次分完资金，正常链路不再调用 `divide/complete`。商家留存明细将其比例分到商家 `ledgerNo`；平台服务费明细以商家 `ledgerNo` 作为 `ledgerNoFrom`，将配置比例分到平台 `ledgerNo`。

## 易宝接口清单

| 顺序 | 接口 | 方法 / 路径 | 用途 |
| --- | --- | --- | --- |
| 1 | [交易下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__order?hideHeader=true&hideLeft=true) | POST /rest/v1.0/trade/order | 创建平台商合单；子单传商家商编、子单号、金额、商品说明，并设 DELAY_SETTLE。 |
| 2 | [聚合支付统一下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__aggpay__pre-pay?hideHeader=true&hideLeft=true) | POST /rest/v1.0/aggpay/pre-pay | 仅传合单 `token`、`fundProcessType=DELAY_SETTLE`、`channel=WECHAT`、`payWay=MINI_PROGRAM`、配置 `appId`、该 AppID 下的 `userId=openId`、`userIp`、`scene=ONLINE`。 |
| 3 | [查询合并订单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__order__combine-query?hideHeader=true&hideLeft=true) | GET /rest/v1.0/trade/order/combine-query | 合单交易下单结果未知时查询原单。 |
| 4 | [查询子单交易/清算](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__order__query?hideHeader=true&hideLeft=true) | GET /rest/v1.0/trade/order/query | 逐子单读取清算状态、merchantFee、ypSettleAmount、unSplitAmount；按原商家商编和子单号查询。 |
| 5 | [申请分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply?hideHeader=true&hideLeft=true) | POST /rest/v1.0/divide/apply | 清算成功后按比例分账：`divideRule=PROPORTION`、`divideAmount=unSplitAmount`，并提交比例合计 100% 的平台/商家明细；金额由易宝按比例计算。`PROCESSING` 时调用分账查询；未清算时等通知或查询状态后再试。 |
| 6 | [查询分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__divide__query?hideHeader=true&hideLeft=true) | GET /rest/v1.0/divide/query | 分账结果处理中/未知时，按原请求号查询。 |
| 7 | [申请合单退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__refund__combine?hideHeader=true&hideLeft=true) · [查询退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__refund__combine-query?hideHeader=true&hideLeft=true) · [合单退款子单 JSON](https://open.yeepay.com/docs/products/ptssfk/api/66dea7cf51cd1a00012651cc) | POST /rest/v1.0/trade/refund/combine<br>GET /rest/v1.0/trade/refund/combine-query | 指定原商家子单直接退款；`refundType=REFUNDRETURN`。省略 `refundAccountType`，不传 `divideBackDetail`，不调用分账资金归还接口；平台已得服务费不退，退款从原收款商家侧出资。 |

**通用要求：**按 ptssfk 契约使用 OAuth2、易宝官方 SDK、签名和验签。密钥、证书、AppKey 仅保存在服务端。

## 接入配置与入口

| 配置 | 来源/说明 |
| --- | --- |
| 平台商 parentMerchantNo | ptssfk 签约/开通后由易宝提供。 |
| 服务端 AppKey、OAuth2 授权凭证 | 易宝开放平台应用；权限与环境按实际开通设置。 |
| 茶引力私钥、易宝公钥/证书 | 官方 SDK 签名、验签使用；测试与生产分开管理。 |
| 商家 merchantNo | 商家易宝后台入网后维护到茶引力商家档案；下单前校验并冻结。 |
| 平台接收 ledgerNo | 已确认平台分账权限开通，取茶引力平台 `parentMerchantNo`；支付单和分账计划冻结该值。 |
| 服务费比例 | 渠道配置 `platformDivideProportion` 默认 `1.00` 表示 1.00%；资金主单冻结比例和平台商编。 |
| 小程序 appId / 用户 openId | AppID 只配置在平台商；下级商家直接绑定茶引力小程序 AppID 拉起支付。统一下单的 `userId` 使用该 AppID 下取得的 openId。 |
| scene、userIp、notifyUrl、csUrl | `scene=ONLINE`，`userIp` 由服务端取得；支付/清算通知地址只在交易下单配置，token 统一下单不重复传。 |

**回调地址：**交易下单设置 `notifyUrl`（支付结果通知）及 `csUrl`（清算结果通知）；token 统一下单不重复传。客户端为通知地址追加可信渠道 `channelId`，网关须保留该查询参数。支付成功通知和合单查询均逐条核对冻结子单的商编、订单号、金额，拒绝缺失、重复或错配子单；重复通知不重复推进状态。

操作入口：

- [易宝开放平台控制台](https://open.yeepay.com/developer-center)
- [易宝密钥工具](https://open.yeepay.com/docs/open/developer/tools/key-tools)
- [易宝 SM Java SDK 指引](https://open.yeepay.com/docs/open/platform-doc/sdk_guide-sm/java-sdk-guide-sm)
- [易宝商户平台（商家入网由茶引力办理）](https://mp.yeepay.com/)
- [ptssfk 微信 AppID 配置说明/API](https://open.yeepay.com/docs/apis/ptssfk/juhezhifu/options__rest__v2.0__aggpay__wechat-config__add)

## 核心数据模型 ER 图

下图使用当前代码和 MySQL 脚本中的真实表名，仅列核心字段。金额在本地以人民币分保存，调用易宝时转换为元；未取得的清算/实际分账金额不按比例或费率预估。易宝完整分账接收明细保存在请求/响应 JSON 中，没有另建 `YEEPAY_DIVIDE_DETAIL` 表。

~~~mermaid
erDiagram
    trade_order ||--|{ trade_order_sub : contains
    trade_order_sub ||--|{ trade_order_item : contains
    trade_order ||--|| pay_order : paid_by
    pay_order ||--o| pay_fund_order : maps_to
    pay_fund_order ||--|{ pay_fund_detail : contains
    trade_order_sub ||--o| pay_fund_detail : maps_to
    pay_fund_detail ||--o| pay_divide_request : divided_by
    pay_order ||--o{ pay_refund : refunded_by
    pay_refund ||--|{ pay_refund_fund_detail : contains
    pay_fund_detail ||--o{ pay_refund_fund_detail : refund_of

    trade_order {
        bigint id PK
        string no
        bigint pay_order_id FK
        int pay_price
    }
    trade_order_sub {
        bigint id PK
        bigint order_id FK
        bigint merchant_id
        string no
        int pay_price
    }
    trade_order_item {
        bigint id PK
        bigint order_id FK
        bigint sub_order_id FK
        bigint spu_id
        bigint sku_id
        string spu_name
        int count
        int pay_price
    }
    pay_order {
        bigint id PK
        string no
        int price
        int status
    }
    pay_refund {
        bigint id PK
        bigint order_id FK
        string no
        int refund_price
        int status
    }
    pay_fund_order {
        bigint id PK
        bigint pay_order_id FK
        string no
        string parent_merchant_no
        decimal platform_divide_proportion
        string divide_plan_data
        string combine_sub_order_detail
        string combine_order_token
        string combine_unique_order_no
        int clearing_status
        int divide_status
    }
    pay_fund_detail {
        bigint id PK
        bigint fund_order_id FK
        bigint trade_order_sub_id FK
        bigint merchant_id
        string no
        string merchant_no
        int amount
        int clearing_status
        int settle_amount
        int un_split_amount
        int divide_amount
        int refunded_amount
        int status
    }
    pay_divide_request {
        bigint id PK
        bigint fund_detail_id FK
        string request_no
        int amount
        int platform_amount
        int merchant_amount
        string request_data
        string response_data
        int status
    }
    pay_refund_fund_detail {
        bigint id PK
        bigint refund_id FK
        bigint fund_detail_id FK
        bigint merchant_id
        string no
        int amount
        int refund_status
        string channel_refund_no
    }
~~~

| 业务对象 | 实际存储与关联 |
| --- | --- |
| 合单主单 | `pay_fund_order` 关联 `pay_order`，保存合单子单请求快照、`token`、易宝主单号、平台商编和比例快照。 |
| 商家收款子单 | 一条 `pay_fund_detail` 对应原 `trade_order_sub`；其 `no` 是稳定易宝子单 `orderId`，`merchant_no` 是原收款商家快照；清算及可分账金额逐子单保存。 |
| 比例分账 | 每条商家资金明细对应一条 `pay_divide_request`；`request_data` 保存两条接收方比例明细，`response_data` 保存易宝实际结果，平台/商家实际金额另存便于核对。 |
| 合单退款子单 | `pay_refund_fund_detail` 同时关联 `pay_refund` 和原 `pay_fund_detail`，保存商家退款金额与状态。本方案不创建平台退款分配，也不执行历史归还字段对应的流程。 |

商城主单、商家子单、商品项及 `pay_order` / `pay_refund` 继续复用。此前方案中 `YEEPAY_COMBINE_ORDER`、`YEEPAY_COMBINE_SUB_ORDER`、`YEEPAY_DIVIDE` 等为概念名称，不是新增表。已有 MySQL 资金表的专项升级见 `sql/mysql/yeepay_ptssfk_combined_payment_upgrade.sql`。

## 退款规则

~~~text
确认退款对应的商家子单和金额
→ 保存退款申请及原子单关联
→ 等待本次涉及的全部子单清算成功、原比例分账成功
→ 按原子单商编及订单号构造退款子单（refundType=REFUNDRETURN）
→ 直接调用 /trade/refund/combine
→ 按退款通知或查询结果更新退款状态
~~~

- 分账成功后平台取得服务费；消费者退款不退这笔服务费，退款流程不调用分账资金归还接口，也不传平台分账明细作为退款归集金额。
- ✅ 已确认“先分账成功，再退款”。等待期间不向易宝提交退款；原分账继续正常推进，分账异常未闭环时退款继续等待。既有 `payRefundSyncJob` 在条件满足后提交原退款号，不创建新退款申请。
- ptssfk 合单退款子单 JSON 将 `merchantNo` 定义为“收款商户编号”。本方案不传 `refundAccountType`，按文档默认先使用该商户未结算资金；不足时使用该商户资金账户余额。
- 本方案不传 `divideBackDetail`，不指定待分账账户归集；按上述默认账户规则由原收款商家侧承担退款，不执行 `/divide/back`。
- `refundType` 固定为 `REFUNDRETURN`。退款必须对应原合单中的商家子单，退款金额及累计金额不超过该子单原订单金额。

| 退款请求层级 | 字段与核对 |
| --- | --- |
| 合单主请求 | 原合单 `orderId`、原 `parentMerchantNo`、稳定 `refundRequestId`、总 `refundAmount`、`subRefundOrders`（JSON 数组字符串），以及原因、退款通知地址。 |
| 每条退款子单 | 原 `merchantNo`、原子单 `orderId`、独立稳定 `refundRequestId`、`refundAmount`、`refundType=REFUNDRETURN`；子单合计必须等于主请求退款总额。 |
| 结果 | 根据退款通知或 `/trade/refund/combine-query` 的主/子单结果核对原商编、订单号、退款号和金额；未知或处理中使用原请求查询，不创建新退款号。 |

## 幂等处理

| 场景 | 处理 |
| --- | --- |
| 合单/统一下单超时 | 保留原请求号并按易宝查询能力恢复；未知时不建新单。 |
| 重复通知 | 验签、保存通知；按商编、原订单号、请求号幂等推进状态。 |
| 分账超时/处理中 | 保留处理中，使用原 divideRequestId 查询；不盲目新申请。 |
| 退款早于分账成功 | 保存并等待；不阻塞原分账，不向易宝提交退款。对应子单分账全部成功后，由退款同步任务继续提交。 |
| 订单未清算 | 按 `OPR21016` 说明等待清算通知或查询订单状态；同一订单再次申请遵循文档建议的 2–3 秒间隔。 |
| 明确失败重试 | 遵循易宝确认的重试和新请求号规则，保留每次请求记录。 |
| 金额/商编不匹配 | 暂停该子单资金处理并对账。 |
| 分账请求金额为 0 | 不提交；比例分账的 `divideAmount` 必须非零，接收方金额以易宝分账响应/账单为准。 |

## 尚待外部验证

已确认的比例分账权限、同商编接收、`DELAY_SETTLE`、token 统一下单字段、回调配置位置及“先分账成功，再退款”规则已并入正文。以下保留实际未完成的验证，不阻止按已确认契约实施本地开发：

| 事项 | 仍需取得的证据 |
| --- | --- |
| **真实 prePayTn** | 取得 ptssfk 微信小程序完整返回和唤起样例，核验现有解析与 `uni.requestPayment` 适配；当前无真实返回样例，不拼造 `paySign` 或补造支付参数。 |
| **清算、费用与账单** | 核验各商家子单清算通知条数、`merchantFee` / `ypSettleAmount` / `unSplitAmount`、比例取整和实际入账结果，并核对商家退款扣款及结算出款。 |

渠道配置中的 AppKey、商户私钥和平台公钥可填写原文，也可使用 `env://` 或 `sys://` 引用；密钥不得写入代码仓库。本文描述接入契约与表映射，**未声称已完成真实小程序支付、清算、分账、退款或银行卡到账联调**。

## 文档与操作入口

### 业务背景

- [易宝收单接入指引（用户提供）](https://yeepay.feishu.cn/docx/TUqedQoZsoElKqxCXIXcfYfyn3e)
- [易宝合单支付资料（用户提供）](https://yeepay.feishu.cn/docx/FoPjdhE36o6w6cxmThocZp4MnJc)（属于 fwssfk，仅作业务背景，不作为 ptssfk 报文依据）

### ptssfk 接口和 SDK

- [交易下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__order?hideHeader=true&hideLeft=true)
- [聚合支付统一下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__aggpay__pre-pay?hideHeader=true&hideLeft=true)
- [查询合并订单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__order__combine-query?hideHeader=true&hideLeft=true)
- [查询子单交易](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__order__query?hideHeader=true&hideLeft=true)
- [申请分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply?hideHeader=true&hideLeft=true) · [查询分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__divide__query?hideHeader=true&hideLeft=true)
- [申请合单退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__refund__combine?hideHeader=true&hideLeft=true) · [查询退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__refund__combine-query?hideHeader=true&hideLeft=true)
- [微信小程序唤起说明](https://open.yeepay.com/docs/v2/products/ptssfk/others/5feb010d6d313b001b79abf8/index.html) · [微信 AppID 配置](https://open.yeepay.com/docs/apis/ptssfk/juhezhifu/options__rest__v2.0__aggpay__wechat-config__add)
- [易宝开发者控制台](https://open.yeepay.com/developer-center) · [密钥工具](https://open.yeepay.com/docs/open/developer/tools/key-tools) · [SM Java SDK](https://open.yeepay.com/docs/open/platform-doc/sdk_guide-sm/java-sdk-guide-sm) · [商户平台](https://mp.yeepay.com/)
