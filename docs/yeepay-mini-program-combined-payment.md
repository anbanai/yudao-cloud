# 茶引力小程序多商家合单支付方案

> **状态：比例分账方案已按易宝明细示例整理；退款由商家侧出资且不退平台服务费；小程序配置仍需确认**
> **产品：**易宝平台商收付款方案 ptssfk · **场景：**微信小程序
> **原则：**茶引力不收商品货款；各商家子单由对应商家收款。接口能力以 ptssfk 文档为依据，不从 fwssfk 文档推断。

## 一页看懂

- 用户跨店下单，合成一笔平台订单，在小程序只支付一次。
- 易宝按签约规则处理收单手续费（业务约定 0.38%，实际值以易宝返回/账单为准）。
- 商家子单采用延迟分账。清算成功后按易宝比例规则分账，平台比例 **1%（可配置）**，商家比例为剩余比例；茶引力不在本地计算平台服务费金额。
- 茶引力只接收技术服务费，不归集商品货款，也不垫付消费者退款；分账成功后取得的服务费在退款时不退回。
- **已确认：**平台分账权限已开通，茶引力服务费接收方 `ledgerNo` = 平台 `parentMerchantNo`；采用比例分账，不由平台计算服务费金额。📘 易宝示例中同一商编先作为 `ledgerNo` 接收商户比例，再作为后续明细的 `ledgerNoFrom` 向平台分出服务费比例。

标记：✅ 业务已确认　📘 ptssfk 文档明确　❓ 需易宝确认　⛔ 确认前不可自行假设

## 业务规则

| 项目 | 约定 |
| --- | --- |
| 订单 | 一个平台主单，按商家拆成履约子单；跨店只支付一次。 |
| 子单上限 | 茶引力最多 30 个；易宝文档列出的合单上限为 60 个。 |
| 商家收款 | 每个合单子单使用实际销售商家的易宝 merchantNo。 |
| 收单手续费 | 业务费率约定 0.38%，由易宝按合同处理；平台不据此计算商家净额。 |
| 平台服务费 | 取消年费；按单分账。示例 1%，服务端配置，支付单冻结费率版本和接收商编。 |
| 服务费基数 | 子单扣除易宝实收手续费后的实际可分账金额；清算后读取易宝 unSplitAmount，不用 0.38% 估算。 |
| 分账时点 | 子单设 DELAY_SETTLE；收到清算成功结果后调用 `divide/apply`。比例分账需传分账总金额，并确保接收方比例合计 100%。 |
| 退款 | 必须指定原商家子单及金额；直接调用合单退款，不调用分账资金归还接口。已分给平台的服务费不退，消费者退款由原收款商家侧资金承担。子单 `refundType=REFUNDRETURN`。 |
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
    P -->|清算成功后按子单查询<br/>merchantFee / ypSettleAmount / unSplitAmount| Y
    P -->|divide/apply<br/>PROPORTION：平台 1% / 商家 99%（比例可配置）| Y
    Y -->|平台服务费比例份额| L[茶引力易宝商户入账<br/>ledgerNo]
    Y -->|商品款余额| M[原商家易宝商户入账<br/>merchantNo = ledgerNo]
    M -->|refund/combine 退款资金<br/>商家侧账户出资| U
~~~

**读图：**易宝通知是状态信息，不是资金转账。`parentMerchantNo` 是平台交易发起商编，也是本方案茶引力的分账接收商编 `ledgerNo`；`merchantNo` 是子单收款商编，也是退款子单中的收款商户编号。它们均不是银行卡号。退款由该商家侧出资，平台已取得的服务费不参与退款。图中仅画到易宝商户入账。

## 与当前商城订单流程衔接

~~~text
小程序提交
→ 交易服务计算价格，保存 trade_order / trade_order_sub / trade_order_item
→ 创建一笔 pay_order；校验子单实付合计 = 主单实付、子单数 ≤ 30
→ 支付服务校验 merchantId → merchantNo，冻结商编和费率版本
→ 易宝合单交易下单 → 聚合支付统一下单
→ 小程序支付一次
→ 支付结果更新订单；清算结果另行推进资金流程
~~~

| 现有位置 | 接入职责 |
| --- | --- |
| TradeOrderUpdateServiceImpl.createOrder | 保留主单、子单和商品项；支付前校验子单数和金额合计。 |
| TradeOrderSubOrderAssembler.assemble | 以已落库商家子单实付作为易宝子单金额。 |
| TradeOrderUpdateServiceImpl.createPayOrder | 传递各商家子单实付；不要把商品款误作平台服务费。 |
| PayOrderServiceImpl / PayFundServiceImpl | 支付域唯一调用易宝并维护清算、比例分账、退款状态。当前全额商家分账计划需按本方案调整。 |
| 售后服务 | 指定原商家子单和退款金额后调用支付域。 |

## 延迟分账调用时序

~~~mermaid
sequenceDiagram
    participant U as 微信小程序
    participant T as 交易服务
    participant P as 支付服务
    participant Y as 易宝 ptssfk
    participant L as 茶引力易宝商户
    participant M as 原商家易宝商户（接收方式待确认）

    U->>T: 提交跨店订单
    T->>T: 保存主单、商家子单、商品项
    T->>P: 创建一笔支付单和子单快照
    P->>Y: 合单交易下单（子单 DELAY_SETTLE）
    Y-->>P: token
    P->>Y: 聚合支付统一下单（WECHAT / MINI_PROGRAM）
    Y-->>P: prePayTn 等
    P-->>U: 返回易宝规定的小程序唤起参数
    U->>Y: 买家支付一次
    Y-->>P: 支付结果通知
    P-->>T: 幂等更新已支付
    Y-->>P: 清算通知；或支付服务主动查询
    P->>Y: 按 merchantNo + 子单 orderId 查询清算状态和 unSplitAmount
    P->>Y: divide/apply：PROPORTION，平台/商家按比例分配 unSplitAmount
    Y-->>P: 分账结果
    Y-->>L: 平台按比例入账
    Y-->>M: 商家按比例入账
~~~

> 📘 [ptssfk 申请分账说明](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply?hideHeader=true&hideLeft=true)：建议在收到支付成功结果 5 秒后，或收到订单清算成功结果后调用。此方案采用 `DELAY_SETTLE`，正常触发点定为易宝清算成功结果；清算通知粒度未确认时，可按子单查询清算状态。若接口返回“订单状态不支持分账”（`OPR21016`），文档要求等待清算通知或稍后查询订单状态后再重试；文档还提示该错误可能与手续费账户余额不足有关，应核查易宝侧对应手续费账户。若返回 `PROCESSING`，调用分账查询接口获取最终结果；长期未闭环时联系易宝人工处理。同一订单的分账申请间隔建议 2–3 秒。
>
> ✅ 按你确认的 `DELAY_SETTLE` 规则，统一下单不传 `divideDetail`；清算成功后调用 `divide/apply`。📘 比例分账要求传 `divideAmount`，且明细比例之和必须为 100%。易宝示例先将商户份额分到商户 `ledgerNo`，再以该商户 `ledgerNoFrom` 向平台分出平台份额；因此可按整笔 `unSplitAmount` 一次提交商家与平台比例，不再调用 `divide/complete`。

### 清算结果通知（csUrl）

- 易宝在收款订单清算成功后，向交易下单设置的 `csUrl` 发通知；文档说明收到清算成功通知后才可发起有效退款。
- 通知为 `POST +FROM`；HTTP `Content-Type` 为 `application/x-www-form-urlencoded`，包含密文 `response` 和 `customerIdentification`。服务端按易宝通知机制解密 `response` 后处理。
- 明文包含 `parentMerchantNo`、收款商编 `merchantNo`、商户收款请求号 `orderId`、易宝收款单号 `uniqueOrderNo`、清算状态 `status`，以及 `merchantFee`、`ypSettleAmount`、`unSplitAmount` 等字段；`status=SUCCESS` 表示订单清算成功。
- 收到通知并验签/解密处理后，按文档回写大写 `SUCCESS`。未收到该 ACK 时，易宝最多重试 9 次，延迟依次为 5、5、20、270、600、900、1800、3600、14400 秒。多次通知须幂等处理，不重复入账。
- 通知字段是一组单值的 `merchantNo`、`orderId`、`uniqueOrderNo`、金额和状态，没有子单列表。结合字段结构，方案按“一次回调对应一条商家子单”处理，使用 `merchantNo + orderId` 关联；这是基于文档结构的推断，联调时核验通知条数。

## 比例分账规则

- 每个子单清算成功后，以易宝返回的 `unSplitAmount` 作为 `divideAmount`；平台只传比例，不在本地计算服务费金额。
- 分账规则使用 `divideRule=PROPORTION`。平台比例当前为 1%，商家比例为剩余比例，接收方比例合计 100%。
- 按易宝示例的明细链：商家留存明细使用 `ledgerNo=merchantNo`、比例为商家份额；平台分账明细使用 `ledgerNo=parentMerchantNo`、`ledgerNoFrom=merchantNo`、比例为平台份额。省略 `ledgerNoFrom` 时，资金来源默认为收款商编。
- 保存易宝返回的每条分账明细 `proportion`、`amount` 和 `divideDetailNo`，作为实际入账与后续退款归还依据；不按 0.38% 推算金额。
- `divideAmount` 不可为 0。若很小的订单使按比例分配出的平台金额为 0 分，易宝文档未说明取整细则，需在联调前确认易宝响应和处理规则。
- 按整笔 `unSplitAmount` 比例分配会一次分完资金，正常链路不再调用 `divide/complete`。商家留存明细将其比例分到商家 `ledgerNo`；平台服务费明细以商家 `ledgerNo` 作为 `ledgerNoFrom`，将配置比例分到平台 `ledgerNo`。

## 易宝接口清单

| 顺序 | 接口 | 方法 / 路径 | 用途 |
| --- | --- | --- | --- |
| 1 | [交易下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__order?hideHeader=true&hideLeft=true) | POST /rest/v1.0/trade/order | 创建平台商合单；子单传商家商编、子单号、金额、商品说明，并设 DELAY_SETTLE。 |
| 2 | [聚合支付统一下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__aggpay__pre-pay?hideHeader=true&hideLeft=true) | POST /rest/v1.0/aggpay/pre-pay | `channel=WECHAT`、`payWay=MINI_PROGRAM`；使用交易下单返回的 token；传小程序 `appId`、该 AppID 下的 `userId=openId`，本项目按线下场景传 `scene=OFFLINE`。 |
| 3 | [查询合并订单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__order__combine-query?hideHeader=true&hideLeft=true) | GET /rest/v1.0/trade/order/combine-query | 合单交易下单结果未知时查询原单。 |
| 4 | [查询子单交易/清算](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__order__query?hideHeader=true&hideLeft=true) | GET /rest/v1.0/trade/order/query | 逐子单读取清算状态、merchantFee、ypSettleAmount、unSplitAmount；按原商家商编和子单号查询。 |
| 5 | [申请分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply?hideHeader=true&hideLeft=true) | POST /rest/v1.0/divide/apply | 清算成功后按比例分账：`divideRule=PROPORTION`、`divideAmount=unSplitAmount`，并提交比例合计 100% 的平台/商家明细；金额由易宝按比例计算。`PROCESSING` 时调用分账查询；未清算时等通知或查询状态后再试。 |
| 6 | [查询分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__divide__query?hideHeader=true&hideLeft=true) | GET /rest/v1.0/divide/query | 分账结果处理中/未知时，按原请求号查询。 |
| 7 | [完结分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__complete?hideHeader=true&hideLeft=true) | POST /rest/v1.0/divide/complete | 正常全额比例分账不调用；该接口用于把剩余可分账金额全部给收款商户。文档明确支持幂等：请求参数完全相同的重试不会重复处理；其请求号须与申请分账请求号不同。 |
| 8 | [申请合单退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__refund__combine?hideHeader=true&hideLeft=true) · [查询退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__refund__combine-query?hideHeader=true&hideLeft=true) · [合单退款子单 JSON](https://open.yeepay.com/docs/products/ptssfk/api/66dea7cf51cd1a00012651cc) | POST /rest/v1.0/trade/refund/combine<br>GET /rest/v1.0/trade/refund/combine-query | 指定原商家子单直接退款；`refundType=REFUNDRETURN`。不调用分账资金归还接口、不退已分给平台的服务费；退款资金按退款子单说明从收款商家侧扣取。 |

**通用要求：**按 ptssfk 契约使用 OAuth2、易宝官方 SDK、签名和验签。密钥、证书、AppKey 仅保存在服务端。

## 接入配置与入口

| 配置 | 来源/说明 |
| --- | --- |
| 平台商 parentMerchantNo | ptssfk 签约/开通后由易宝提供。 |
| 服务端 AppKey、OAuth2 授权凭证 | 易宝开放平台应用；权限与环境按实际开通设置。 |
| 茶引力私钥、易宝公钥/证书 | 官方 SDK 签名、验签使用；测试与生产分开管理。 |
| 商家 merchantNo | 商家易宝后台入网后维护到茶引力商家档案；下单前校验并冻结。 |
| 平台接收 ledgerNo | 已确认平台分账权限开通，取茶引力平台 `parentMerchantNo`；支付单和分账计划冻结该值。 |
| 服务费比例 | 服务端配置；示例 rate_bps=100 表示 1%。支付时冻结比例、版本、接收商编。 |
| 小程序 appId / 用户 openId | 统一下单使用；AppID 报备和商编绑定关系待确认。 |
| scene、userIp、notifyUrl、csUrl | userIp 由服务端取得；scene 取值、通知配置位置/优先级按易宝确认设置。 |

操作入口：

- [易宝开放平台控制台](https://open.yeepay.com/developer-center)
- [易宝密钥工具](https://open.yeepay.com/docs/open/developer/tools/key-tools)
- [易宝 SM Java SDK 指引](https://open.yeepay.com/docs/open/platform-doc/sdk_guide-sm/java-sdk-guide-sm)
- [易宝商户平台（商家入网由茶引力办理）](https://mp.yeepay.com/)
- [ptssfk 微信 AppID 配置说明/API](https://open.yeepay.com/docs/apis/ptssfk/juhezhifu/options__rest__v2.0__aggpay__wechat-config__add)

## 核心数据模型 ER 图

> 逻辑设计，不是建表脚本。只列核心字段；金额均为人民币分，易宝原始金额/通知需留档，未知金额为 NULL。优先复用商城订单、支付、退款、商家账户和通知表。

~~~mermaid
erDiagram
    TRADE_ORDER ||--|{ TRADE_ORDER_SUB : contains
    TRADE_ORDER_SUB ||--|{ TRADE_ORDER_ITEM : contains
    TRADE_ORDER ||--|| PAY_ORDER : paid_by
    PAY_ORDER ||--o| YEEPAY_COMBINE_ORDER : maps_to
    YEEPAY_COMBINE_ORDER ||--|{ YEEPAY_COMBINE_SUB_ORDER : contains
    TRADE_ORDER_SUB ||--o| YEEPAY_COMBINE_SUB_ORDER : maps_to
    PRODUCT_MERCHANT ||--o{ PAY_YEEPAY_MERCHANT_ACCOUNT : bound_to
    PRODUCT_MERCHANT ||--o{ TRADE_ORDER_SUB : fulfills
    YEEPAY_COMBINE_SUB_ORDER ||--o| YEEPAY_DIVIDE : split_plan
    PLATFORM_DIVIDE_CONFIG ||--o{ YEEPAY_DIVIDE : snapshots
    YEEPAY_DIVIDE ||--|{ YEEPAY_DIVIDE_DETAIL : contains
    PAY_REFUND ||--|{ YEEPAY_REFUND_SUB_ORDER : contains
    YEEPAY_COMBINE_SUB_ORDER ||--o{ YEEPAY_REFUND_SUB_ORDER : refund_of
    YEEPAY_API_REQUEST }o--|| YEEPAY_COMBINE_ORDER : belongs_to
    YEEPAY_API_REQUEST }o--o| YEEPAY_COMBINE_SUB_ORDER : targets
    YEEPAY_API_REQUEST }o--o| YEEPAY_REFUND_SUB_ORDER : targets

    TRADE_ORDER {
        bigint id PK
        string no
        int pay_price
        bigint pay_order_id FK
    }
    TRADE_ORDER_SUB {
        bigint id PK
        bigint order_id FK
        bigint merchant_id FK
        int pay_price
    }
    TRADE_ORDER_ITEM {
        bigint id PK
        bigint sub_order_id FK
        bigint merchant_id FK
        int pay_price
    }
    PAY_ORDER {
        bigint id PK
        string merchant_order_id
        int price
        int status
    }
    PRODUCT_MERCHANT {
        bigint id PK
        string name
        int status
    }
    PAY_YEEPAY_MERCHANT_ACCOUNT {
        bigint id PK
        bigint merchant_id FK
        string merchant_no
        int onboarding_status
        int status
    }
    YEEPAY_COMBINE_ORDER {
        bigint id PK
        bigint pay_order_id FK
        string parent_merchant_no
        string request_order_id
        int order_amount
        int pay_status
        int clearing_status
    }
    YEEPAY_COMBINE_SUB_ORDER {
        bigint id PK
        bigint combine_order_id FK
        bigint trade_order_sub_id FK
        bigint merchant_id FK
        string merchant_no_snapshot
        string request_order_id
        int order_amount
        int merchant_fee_actual
        int yp_settle_amount_actual
        int un_split_amount_actual
        int clearing_status
    }
    PLATFORM_DIVIDE_CONFIG {
        bigint id PK
        int rate_bps
        string platform_ledger_no
        int version
    }
    YEEPAY_DIVIDE {
        bigint id PK
        bigint combine_sub_order_id FK
        int rate_bps_snapshot
        int divide_amount
        string divide_rule
        string divide_request_id
        string divide_status
    }
    YEEPAY_DIVIDE_DETAIL {
        bigint id PK
        bigint divide_id FK
        string receiver_role
        string ledger_no_snapshot
        decimal proportion
        int amount_actual
        string divide_detail_no
    }
    PAY_REFUND {
        bigint id PK
        string no
        int refund_price
        int status
    }
    YEEPAY_REFUND_SUB_ORDER {
        bigint id PK
        bigint refund_id FK
        bigint combine_sub_order_id FK
        string refund_request_id
        int refund_amount
        string status
    }
    YEEPAY_API_REQUEST {
        bigint id PK
        string operation
        string request_id
        string request_fingerprint
        string status
        int attempt_count
    }
~~~

**关系要点**

- 平台主单包含商家子单；每个子单对应易宝合单子单并固化商编快照。
- 每个易宝子单一条比例分账申请，申请下保存平台/商家接收方比例、易宝返回的实际金额和 `divideDetailNo`。
- 退款子单指向原合单子单，不关联分账资金归还明细。
- 易宝请求表保存请求号、摘要、状态和尝试次数；支付、清算、分账、消费者退款分别记录状态。
- 建议唯一键：支付单 ID；合单内商城子单 ID；每子单比例分账计划；接口类型 + 易宝业务请求号。

## 退款规则

~~~text
确认退款对应的商家子单和金额
→ 按原子单商编及订单号构造退款子单（refundType=REFUNDRETURN）
→ 直接调用 /trade/refund/combine
→ 按退款通知或查询结果更新退款状态
~~~

- 分账成功后平台取得服务费；消费者退款不退这笔服务费，退款流程不调用分账资金归还接口，也不传平台分账明细作为退款归集金额。
- ptssfk 合单退款子单 JSON 将 `merchantNo` 定义为“收款商户编号”。本方案不传 `refundAccountType`，按文档默认先使用该商户未结算资金；不足时使用该商户资金账户余额。
- 对延迟结算订单，文档允许指定收单商户待分账账户出资：`ledgerNo` 为收单商编，`divBackAccountType=DIVIDE_ACCOUNT`；不指定时，剩余退款金额从收单商户账户扣除。本方案不传平台服务费归集明细，由商家侧承担退款金额。
- `refundType` 固定为 `REFUNDRETURN`。退款必须对应原合单中的商家子单，退款金额及累计金额不超过该子单原订单金额。

## 幂等处理

| 场景 | 处理 |
| --- | --- |
| 合单/统一下单超时 | 保留原请求号并按易宝查询能力恢复；未知时不建新单。 |
| 重复通知 | 验签、保存通知；按商编、原订单号、请求号幂等推进状态。 |
| 分账超时/处理中 | 保留处理中，使用原 divideRequestId 查询；不盲目新申请。 |
| 订单未清算 | 按 `OPR21016` 说明等待清算通知或查询订单状态；同一订单再次申请遵循文档建议的 2–3 秒间隔。 |
| 完结超时 | 若调用该接口，按文档以完全相同的所有请求参数和请求号重试；重复请求不会重复处理。持续 `PROCESSING` 时联系易宝人工处理。 |
| 明确失败重试 | 遵循易宝确认的重试和新请求号规则，保留每次请求记录。 |
| 金额/商编不匹配 | 暂停该子单资金处理并对账。 |
| 分账请求金额为 0 | 不提交；比例分账的 `divideAmount` 必须非零，接收方金额以易宝分账响应/账单为准。 |

## 易宝确认状态

> 以下仅列出仍需确认的事项；已由业务确认或 ptssfk 文档明确的内容已并入方案正文。

| ID / 优先级 | 确认事项 / 请易宝回答 | 影响 |
| --- | --- | --- |
| **Q6 / 联调前** | 平台商方案使用茶引力的单一小程序 AppID。`wechat-config/add` 同时要求 `merchantNo`、`parentMerchantNo`，但文档未说明该 AppID 应只配置在平台商，还是也要配置到各收款子商户。请易宝确认配置范围，以及该平台小程序的 `ONLINE` 场景是否已对相应收款商户开通。下单 `userId` 固定使用同一 AppID 下取得的 openId。 | 决定 AppID 配置对象和小程序支付是否能在各子单商户场景成功。 |
| **Q7 / 联调前** | 请提供 ptssfk 小程序 prePayTn 完整唤起样例；notifyUrl、csUrl 分别配在哪个请求，两处都传时优先规则是什么？另，聚合支付统一下单页关于 `fundProcessType`/`divideDetail` 的说明与交易下单页对 `DELAY_SETTLE` 的说明不完全一致，请确认本方案的实际报文。 | 决定小程序支付参数、回调配置及延迟分账请求字段。 |
| **Q9 / 对账** | 请给 0.38% 手续费账单样例：按主单还是子单扣？merchantFee、ypSettleAmount、unSplitAmount 分别如何对应？ | 平台记录易宝实际值，不按签约费率推算。 |

## 接入前置

**可作为实现目标：**最多 30 个子单；使用真实商家商编；延迟分账；清算后按比例分配；退款按指定子单直接申请，商家侧承担退款资金，不做分账资金归还且不退平台服务费，子单 `refundType=REFUNDRETURN`。

**资金链路开发前需确认 Q6–Q7。**Q9 为对账准备项。清算通知按单子单处理是基于通知字段结构的设计推断，需在联调时核验。密钥、证书、AppKey 和生产商编由后续环境配置提供，不写进代码仓库。

> 当前仅整理方案，不改代码。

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
- [完结分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__complete?hideHeader=true&hideLeft=true)
- [申请合单退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__refund__combine?hideHeader=true&hideLeft=true) · [查询退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__refund__combine-query?hideHeader=true&hideLeft=true)
- [微信小程序唤起说明](https://open.yeepay.com/docs/v2/products/ptssfk/others/5feb010d6d313b001b79abf8/index.html) · [微信 AppID 配置](https://open.yeepay.com/docs/apis/ptssfk/juhezhifu/options__rest__v2.0__aggpay__wechat-config__add)
- [易宝开发者控制台](https://open.yeepay.com/developer-center) · [密钥工具](https://open.yeepay.com/docs/open/developer/tools/key-tools) · [SM Java SDK](https://open.yeepay.com/docs/open/platform-doc/sdk_guide-sm/java-sdk-guide-sm) · [商户平台](https://mp.yeepay.com/)
