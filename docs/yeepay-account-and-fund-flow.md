# 茶引力易宝商编、账户与资金流

易宝商编和账户名称依据你提供的《易宝收单-接入指引文档》第五部分。结算和出款状态依据易宝商户后台手册。 [易宝收单接入指引](https://yeepay.feishu.cn/wiki/BzPJwAMWXiUMByksDT1cvvFAnDf) · [易宝商户管理后台操作手册 V2.13，§2.7–2.8、§4.3–4.5](https://img.yeepay.com/official/file/2024/11/28/1732763873596_%E5%95%86%E6%88%B7%E5%90%8E%E5%8F%B0%E6%93%8D%E4%BD%9C%E6%89%8B%E5%86%8CV2.13.pdf)

**一笔商家直收订单的归属由 `merchantNo` 决定。** 当前接入仅为 ptssfk 微信小程序合单：茶引力以平台商编 `parentMerchantNo` 发起下单，各商家以自己的 `merchantNo` 收单。`DELAY_SETTLE` 子单清算到该商家的**待分账账户**；清算成功后按实际可分账金额一次比例分账，平台默认 1.00%、原商家 99.00%。平台分账权限已确认，服务费接收方为 `ledgerNo=parentMerchantNo`。本流程不调用完结分账。支付成功、清算成功、分账成功和银行卡到账分别核对。 [交易下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__order) · [申请分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply) · [完整小程序方案](yeepay-mini-program-combined-payment.md)

## 1. 商编和账户分别指什么

这张图表示**身份和绑定关系**。资金方向见第 2 节。平台签约主体和入驻商家各自对应易宝商户身份。一个商编下可有多个易宝账户，结算卡是绑定的银行账户。 [易宝收单接入指引，第五部分「平台商的账户层级结构」「易宝账户名词解释」](https://yeepay.feishu.cn/wiki/BzPJwAMWXiUMByksDT1cvvFAnDf)

```mermaid
flowchart TB
    subgraph TP[茶引力系统]
        T[茶引力平台签约主体]
        S[入驻商家在茶引力的后台账号与商家档案]
    end
    subgraph YP[易宝商户身份与账户]
        P[平台商编 parentMerchantNo]
        M[入驻商家的子商编 merchantNo]
        R[茶引力服务费接收商编<br/>ledgerNo = parentMerchantNo]
        A[商家名下的待分账账户与待结算账户]
    end
    subgraph BK[银行]
        B[商家绑定的结算银行卡或对公账户]
        C[茶引力获准接收分账的商编绑定的结算银行卡或对公账户]
    end
    T -->|平台签约入网| P
    S -->|商家资料完成易宝入网| M
    P -.->|平台商与入驻商户关系| M
    P -->|同一平台商编，分账权限已开通| R
    M -->|账户归属| A
    M -->|结算卡绑定| B
    R -->|结算卡绑定| C
```

| 听到的名称 | 对应的易宝定义或实际含义 | 茶引力场景怎么认 |
| --- | --- | --- |
| 主商边、主商编、平台商编 | 「商编」是商户编号。当前讨论的平台商收付款场景中，`parentMerchantNo` 是交易发起方的平台商编号。易宝指引中的主商编用于申请平台应用密钥，`app_key` 格式为 `app_主商编号` | 看茶引力签约资料和下单请求的 `parentMerchantNo` |
| 子商边、子商编、入驻商家商户号 | 入驻商家在易宝入网后取得的商户编号。作为本单收单主体时填 `merchantNo`，业务上也称收款商编 | 用该订单所属商家的易宝商编。商家 A 的订单用 A 的商编，商家 B 的订单用 B 的商编 |
| 商户号、账户号、银行卡号 | 单独说「商户号」时，应注明具体系统与用途。易宝商户编号用于定位商户，易宝资金流水还可按账户号查询。银行账号用于定位银行侧实际收款账户 | 找易宝收款订单查 `merchantNo`，找易宝分账明细查 `ledgerNo`，找银行出款查结算卡及出款详情。遇到「微信商户号」时按微信侧认证资料核对 |
| 分账方、分账接收方 | 易宝分账指引定义分账方为将交易资金分出的一方，即收款商户。接收资金的一方是分账接收方，商户类型的接收方用 `ledgerNo` 标识。飞书指引还列出仅开通结算产品的「分账接收方」入网角色 | 商家是本单收款商户和分账方。茶引力是服务费接收方。已确认茶引力使用平台 `parentMerchantNo` 接收服务费；原商家也以自己的商编接收商家比例份额 |
| 平台账户 | 单独使用时含义不明。可能是茶引力的后台登录账号、茶引力主体名下的易宝账户，或茶引力绑定的银行结算账户 | 每次写明系统、主体及账户类型，例如「茶引力获准接收分账的商编名下的易宝入账记录」 |
| 入驻商家的平台账户 | 指入驻商家在茶引力的后台账号及关联商家档案。店铺和业务账务按商家身份查看 | 以茶引力内部 `merchantId` 关联易宝 `merchantNo`。平台页面若显示余额或收入，以易宝流水和结算结果核对资金状态 |
| 商家的银行账户、结算卡 | 商家入网或在易宝后台绑定的银行收款账户。易宝结算方向选银行卡时，由易宝发起出款 | 以商家绑定的结算信息、易宝出款详情和银行回单核对。平台技术服务费也按平台接收商编已开通的结算设置核对 |

字段和角色依据见[统一下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__aggpay__pre-pay)、[申请分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply)、[易宝收单接入指引](https://yeepay.feishu.cn/wiki/BzPJwAMWXiUMByksDT1cvvFAnDf)和[茶引力商户支付入网说明](yeepay-merchant-onboarding.md)。

### 易宝账户名称

| 易宝名称 | 什么资金会在这里 | 茶引力场景怎么看 |
| --- | --- | --- |
| **待分账账户** | 带分账标识的收款订单在清算后将可分配资金记到这里。易宝指引说明，仅作为分账接收方入网的商户除外 | 订单清算后查原收款商家的待分账账户。口头说「分账账户」时，若指待处理的订单资金，应使用全称「待分账账户」。若指茶引力收到的服务费，应查 `ledgerNo` 对应的分账入账流水 |
| **待结算账户** | 易宝指引说明商编入网成功后默认开通。普通收单资金可以进入该账户。待分账资金按本方案比例分配后，商家份额按该商编开通的入账、结算规则处理 | 看商家有多少资金待结算，以及是否已生成结算订单和完成出款 |
| **资金账户（支付账户）** | 开通相应产品后可使用。资金可从充值或指向该账户的结算进入，可用于已开通的业务，例如提现、转账、代付、退款 | 结算设置如果选择「资金账户」，先到易宝资金账户。之后如需通过提现进银行，按已开通的提现能力查提现结果 |
| **手续费账户** | 可单独承担交易手续费的账户，指引要求单独扣费场景保证预充值余额 | 手续费由易宝按合同处理，按实际手续费出资记录核对；平台技术服务费属于比例分账收入，两者分别记账 |
| **营销账户** | 用于易宝营销补贴等已开通场景的资金账户类别，指引说明要保障预充值余额 | 有签约补贴时单独核对补贴资金与订单。易宝后台也可按权限把营销账户、手续费账户等设为结算方向 |

对按「分账接收方」角色入网、仅开通结算产品的商户，飞书指引描述的是接收分账后次日自动结算到卡。茶引力适用的入账账户和出款周期以实际接收商编开通的产品、结算设置和易宝出款记录为准。 [易宝收单接入指引，第五部分「易宝账户名词解释」「开户接口」](https://yeepay.feishu.cn/wiki/BzPJwAMWXiUMByksDT1cvvFAnDf) · [易宝商户管理后台操作手册 V2.13，§4.3、§4.5](https://img.yeepay.com/official/file/2024/11/28/1732763873596_%E5%95%86%E6%88%B7%E5%90%8E%E5%8F%B0%E6%93%8D%E4%BD%9C%E6%89%8B%E5%86%8CV2.13.pdf)

## 2. 从买家付款到商家和平台到账

一笔平台主单最多 30 个商家子单，一个商家一条子单，商家的多个商品保留在该子单下。买家在微信小程序支付一次；易宝按各子单 `merchantNo` 收款并按签约规则处理手续费。每条子单清算成功后，茶引力读取真实 `unSplitAmount`，以该金额作为 `divideAmount`，按 `PROPORTION` 提交平台和商家比例，不在本地计算服务费金额。 [合单交易下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__order) · [订单查询](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__order__query) · [申请分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply)

```mermaid
flowchart TD
    U[买家小程序支付一次] --> Y[易宝按商家子单收款]
    Y -->|DELAY_SETTLE 子单清算成功| S[原商家的待分账账户]
    Y -.->|按签约规则处理手续费| F[易宝实际手续费记录]
    S -->|实际 unSplitAmount 全额比例分账| D[divide/apply PROPORTION]
    D -->|平台默认 1.00%| P[茶引力商编入账<br/>ledgerNo = parentMerchantNo<br/>ledgerNoFrom = merchantNo]
    D -->|商家默认 99.00%| M[原商家商编入账<br/>ledgerNo = merchantNo]
    P -->|按平台商编结算设置出款| C[茶引力绑定的银行账户]
    M -->|按商家商编结算设置出款| B[商家绑定的银行账户]
```

平台比例由服务端配置，商家比例为剩余比例，两条明细合计 100%。商家明细使用原收款商编；平台明细以同一商编为资金来源，接收商编使用平台 `parentMerchantNo`。本流程一次分配全部实际可分账金额，**不调用 `/divide/complete`**。分账响应中的实际金额及 `divideDetailNo` 留档，银行卡到账仍以易宝结算出款和银行回单为准。

```mermaid
sequenceDiagram
    participant U as 微信小程序买家
    participant T as 茶引力支付服务
    participant Y as 易宝 ptssfk
    U->>T: 提交平台主单与商家子单
    T->>Y: trade/order：各子单原 merchantNo + 稳定 orderId + DELAY_SETTLE
    Y-->>T: 合单 token
    T->>Y: aggpay/pre-pay：token + DELAY_SETTLE + 小程序字段
    Y-->>T: prePayTn
    U->>Y: 支付一次
    Y-->>T: 支付结果通知
    Y-->>T: 商家子单清算成功通知
    Note over T,Y: 从通知取得实际清算与 unSplitAmount；通知缺失时按原商编及子单号查询
    T->>Y: divide/apply：PROPORTION，divideAmount = unSplitAmount
    Y-->>T: 平台与商家分账结果、实际入账明细
    Note over T,Y: 处理中或结果未知时查询原 divideRequestId；重复通知不重复分账
```

支付与清算回调地址只在交易下单配置，token 统一下单不重复传。各子单的清算和分账独立推进，不能用平台主单支付成功代替全部商家资金处理成功。

## 3. 退款时从哪里扣款

退款必须指定原商家子单及金额，直接调用 **`/rest/v1.0/trade/refund/combine`**。平台已经取得的服务费不退，消费者退款由原收款商家侧资金承担；茶引力不垫付退款，也不调用分账资金归还接口。 [申请合单退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__refund__combine) · [合单退款子单说明](https://open.yeepay.com/docs/products/ptssfk/api/66dea7cf51cd1a00012651cc)

**顺序已确认：先分账成功，再退款。** 提前收到的退款申请先保存，原分账继续推进；本次退款涉及的子单全部清算、分账成功后，再由退款同步任务提交易宝。分账尚未成功时，不向易宝提交退款。

| 层级 | 提交字段 |
| --- | --- |
| 合单退款 | 原合单 `orderId`、原 `parentMerchantNo`、稳定 `refundRequestId`、本次 `refundAmount`、`subRefundOrders`，以及退款通知地址、原因。 |
| 每条退款子单 | 原 `merchantNo`、原子单 `orderId`、独立稳定 `refundRequestId`、本次 `refundAmount`、`refundType=REFUNDRETURN`。 |
| 资金来源 | 省略 `refundAccountType`，不传 `divideBackDetail`。官方子单说明为默认先用原商家未结算资金，不足时用该商家资金账户余额；余额和产品开通情况须由易宝侧核对。 |

```mermaid
sequenceDiagram
    participant T as 茶引力支付服务
    participant Y as 易宝 ptssfk
    participant M as 原收款商家侧资金
    participant U as 买家
    T->>T: 确认原商家子单、商编、稳定退款号与可退金额
    T->>T: 保存申请；等待对应子单清算、分账均成功
    T->>Y: trade/refund/combine：子单 REFUNDRETURN
    Y->>M: 按原收款商家的适用账户扣款
    Y->>U: 原路退款
    Y-->>T: 退款通知或 combine-query 结果
    Note over T,Y: 不归还平台已得服务费；未知结果使用原请求号查询
```

每条子单累计退款不能超过原金额，退款子单合计须等于本次合单退款总额。清算成功是有效退款的前提；平台保存退款资金关联和结果，不能因渠道配置变化而替换原商编。

## 4. 审核一笔订单时看哪些记录

| 环节 | 对照字段和凭证 | 确认的问题 |
| --- | --- | --- |
| 下单与支付 | 主单、商家子单、`parentMerchantNo`、各子单 `merchantNo + orderId`、合单 `token`、易宝交易状态及金额 | 谁发起、谁收款、买家是否支付成功；一个商家的多个商品是否仍在同一子单。 |
| 子单清算 | `clearStatus`、`merchantFee`、`ypSettleAmount`、`unSplitAmount`、手续费出资记录 | 该子单是否清算成功、实际入账和当前可分账金额是多少。 |
| 比例分账 | 子单 `divideRequestId`、比例快照、`ledgerNo`、`ledgerNoFrom`、`divideDetailNo`、易宝实际金额与响应 | 平台/商家接收方是否正确、比例是否合计 100%、实际入账是否闭环。 |
| 结算出款 | 各商编的结算订单、结算方向、出款详情、银行回单 | 款项位于易宝账户还是银行、银行是否实际到账。 |
| 合单退款 | 原子单与商编、主/子退款号、退款金额、`parentUniqueRefundNo`、逐子单结果和商家扣款记录 | 商家侧是否出资、买家是否退款成功、平台已得服务费记录是否保留。 |

对应本地核心表为 `pay_fund_order`（主单与合单凭证）、`pay_fund_detail`（商家子单和清算）、`pay_divide_request`（逐子单比例分账）、`pay_refund_fund_detail`（退款与原子单关联）；详见[实际表 ER 图](yeepay-mini-program-combined-payment.md#核心数据模型-er-图)。

**未完成真实资金联调。** 小程序 AppID 只配置在平台商，下级商家直接绑定茶引力小程序 AppID 拉起支付。完整 `prePayTn` 样例、真实清算/手续费/退款账单和各商编结算到账仍需在易宝环境核验。商编身份、分账权限及本方案的接收方关系已确认。
