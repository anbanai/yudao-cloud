# 茶引力易宝商编、账户与资金流

易宝商编和账户名称依据你提供的《易宝收单-接入指引文档》第五部分。结算和出款状态依据易宝商户后台手册。 [易宝收单接入指引](https://yeepay.feishu.cn/wiki/BzPJwAMWXiUMByksDT1cvvFAnDf) · [易宝商户管理后台操作手册 V2.13，§2.7–2.8、§4.3–4.5](https://img.yeepay.com/official/file/2024/11/28/1732763873596_%E5%95%86%E6%88%B7%E5%90%8E%E5%8F%B0%E6%93%8D%E4%BD%9C%E6%89%8B%E5%86%8CV2.13.pdf)

**一笔商家直收订单的归属由 `merchantNo` 决定。** 茶引力以平台商编 `parentMerchantNo` 发起下单，入驻商家以自己的易宝商编 `merchantNo` 收单。带分账标识的订单清算到该商家的**待分账账户**。茶引力按约定接收技术服务费，商家余款可通过完结分账释放到商家**待结算账户**，再按易宝结算设置出款。支付成功、清算成功、分账成功和银行卡到账分别核对。 [聚合支付统一下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__aggpay__pre-pay) · [易宝分账接入指引](https://open.yeepay.com/docs/products/ptssfk/quick-start/60e5136ad133ab001b90b14c) · [完结分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__complete)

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
        R[茶引力获准接收分账的商编 ledgerNo<br/>是否与平台商编相同由易宝确认]
        A[商家名下的待分账账户与待结算账户]
    end
    subgraph BK[银行]
        B[商家绑定的结算银行卡或对公账户]
        C[茶引力获准接收分账的商编绑定的结算银行卡或对公账户]
    end
    T -->|平台签约入网| P
    S -->|商家资料完成易宝入网| M
    P -.->|平台商与入驻商户关系| M
    T -.->|按易宝开通结果确认| R
    M -->|账户归属| A
    M -->|结算卡绑定| B
    R -->|结算卡绑定| C
```

| 听到的名称 | 对应的易宝定义或实际含义 | 茶引力场景怎么认 |
| --- | --- | --- |
| 主商边、主商编、平台商编 | 「商编」是商户编号。当前讨论的平台商收付款场景中，`parentMerchantNo` 是交易发起方的平台商编号。易宝指引中的主商编用于申请平台应用密钥，`app_key` 格式为 `app_主商编号` | 看茶引力签约资料和下单请求的 `parentMerchantNo` |
| 子商边、子商编、入驻商家商户号 | 入驻商家在易宝入网后取得的商户编号。作为本单收单主体时填 `merchantNo`，业务上也称收款商编 | 用该订单所属商家的易宝商编。商家 A 的订单用 A 的商编，商家 B 的订单用 B 的商编 |
| 商户号、账户号、银行卡号 | 单独说「商户号」时，应注明具体系统与用途。易宝商户编号用于定位商户，易宝资金流水还可按账户号查询。银行账号用于定位银行侧实际收款账户 | 找易宝收款订单查 `merchantNo`，找易宝分账明细查 `ledgerNo`，找银行出款查结算卡及出款详情。遇到「微信商户号」时按微信侧认证资料核对 |
| 分账方、分账接收方 | 易宝分账指引定义分账方为将交易资金分出的一方，即收款商户。接收资金的一方是分账接收方，商户类型的接收方用 `ledgerNo` 标识。飞书指引还列出仅开通结算产品的「分账接收方」入网角色 | 商家是本单收款商户和分账方。茶引力是服务费接收方。由易宝确认茶引力可直接使用平台商编还是使用其认可的其他接收商编 |
| 平台账户 | 单独使用时含义不明。可能是茶引力的后台登录账号、茶引力主体名下的易宝账户，或茶引力绑定的银行结算账户 | 每次写明系统、主体及账户类型，例如「茶引力获准接收分账的商编名下的易宝入账记录」 |
| 入驻商家的平台账户 | 指入驻商家在茶引力的后台账号及关联商家档案。店铺和业务账务按商家身份查看 | 以茶引力内部 `merchantId` 关联易宝 `merchantNo`。平台页面若显示余额或收入，以易宝流水和结算结果核对资金状态 |
| 商家的银行账户、结算卡 | 商家入网或在易宝后台绑定的银行收款账户。易宝结算方向选银行卡时，由易宝发起出款 | 以商家绑定的结算信息、易宝出款详情和银行回单核对。平台技术服务费也按平台接收商编已开通的结算设置核对 |

字段和角色依据见[统一下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__aggpay__pre-pay)、[申请分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply)、[易宝收单接入指引](https://yeepay.feishu.cn/wiki/BzPJwAMWXiUMByksDT1cvvFAnDf)和[茶引力商户支付入网说明](yeepay-merchant-onboarding.md)。

### 易宝账户名称

| 易宝名称 | 什么资金会在这里 | 茶引力场景怎么看 |
| --- | --- | --- |
| **待分账账户** | 带分账标识的收款订单在清算后将可分配资金记到这里。易宝指引说明，仅作为分账接收方入网的商户除外 | 订单清算后查原收款商家的待分账账户。口头说「分账账户」时，若指待处理的订单资金，应使用全称「待分账账户」。若指茶引力收到的服务费，应查 `ledgerNo` 对应的分账入账流水 |
| **待结算账户** | 易宝指引说明商编入网成功后默认开通。普通收单资金可以进入该账户。带分账标识的订单完结时，剩余可分账金额转入原收款商户的待结算账户 | 看商家有多少资金待结算，以及是否已生成结算订单和完成出款 |
| **资金账户（支付账户）** | 开通相应产品后可使用。资金可从充值或指向该账户的结算进入，可用于已开通的业务，例如提现、转账、代付、退款 | 结算设置如果选择「资金账户」，先到易宝资金账户。之后如需通过提现进银行，按已开通的提现能力查提现结果 |
| **手续费账户** | 可单独承担交易手续费的账户，指引要求单独扣费场景保证预充值余额 | 茶引力承担易宝交易手续费，实际扣款商编与账户需易宝确认。茶引力的 0.60% 技术服务费属于订单分账收入 |
| **营销账户** | 用于易宝营销补贴等已开通场景的资金账户类别，指引说明要保障预充值余额 | 有签约补贴时单独核对补贴资金与订单。易宝后台也可按权限把营销账户、手续费账户等设为结算方向 |

对按「分账接收方」角色入网、仅开通结算产品的商户，飞书指引描述的是接收分账后次日自动结算到卡。茶引力适用的入账账户和出款周期以实际接收商编开通的产品、结算设置和易宝出款记录为准。 [易宝收单接入指引，第五部分「易宝账户名词解释」「开户接口」](https://yeepay.feishu.cn/wiki/BzPJwAMWXiUMByksDT1cvvFAnDf) · [易宝商户管理后台操作手册 V2.13，§4.3、§4.5](https://img.yeepay.com/official/file/2024/11/28/1732763873596_%E5%95%86%E6%88%B7%E5%90%8E%E5%8F%B0%E6%93%8D%E4%BD%9C%E6%89%8B%E5%86%8CV2.13.pdf)

## 2. 从买家付款到商家和平台到账

买家跨店一次付款，易宝按子单分别记入各收款商户账户。茶引力按整笔实付的 0.60% 四舍五入到分，再按子单实付占比分摊；余分按余数从大到小分配，同余数按原子单号升序。清算后立即按金额申请，剩余资金完结归商家。 [易宝合单接入指引](https://open.yeepay.com/legacy/docs/products/ptssfk/quick-start/60e51331f66026001b9c85aa) · [申请分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply) · [完结分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__complete) · [既有接入评审稿](yeepay-merchant-collection-and-profit-sharing.md)

```mermaid
flowchart TD
    U[买家完成付款] --> Y[易宝处理原商家收款订单]
    Y -->|DELAY_SETTLE 订单清算| S[原收款商家的待分账账户]
    Y -.->|交易手续费按易宝签约规则扣收| F[订单资金扣收或指定手续费账户扣收]
    S -->|申请分账成功| P[茶引力获准接收分账的商编入账<br/>技术服务费]
    S -->|确认无后续分账并完结| M[原收款商家的待结算账户<br/>释放剩余款项]
    M -->|结算方向为银行卡并出款成功| B[商家的银行账户]
    M -.->|如结算方向为资金账户| W[商家的易宝资金账户]
    W -.->|已开通提现并成功出款| B
    P -->|按该商编结算规则出款到卡| C[茶引力的银行账户]
```

假设易宝实际可分账余额为 **1,000.00 元**，买家实际支付 1,000.00 元，且分账环节无额外扣费。平台分得 **6.00 元**，完结后商家待结算账户收到余款 **994.00 元**。若交易手续费已从订单里扣，须用真实清算金额及剩余可分账金额校验，最终银行卡到账以各自的结算出款和银行流水为准。 [分账接入指引](https://open.yeepay.com/docs/products/ptssfk/quick-start/60e5136ad133ab001b90b14c) · [易宝商户管理后台操作手册 V2.13，§4.3.1](https://img.yeepay.com/official/file/2024/11/28/1732763873596_%E5%95%86%E6%88%B7%E5%90%8E%E5%8F%B0%E6%93%8D%E4%BD%9C%E6%89%8B%E5%86%8CV2.13.pdf)

```mermaid
sequenceDiagram
    autonumber
    participant U as 买家
    participant T as 茶引力
    participant Y as 易宝
    participant M as 商家易宝账户
    participant B as 商家银行账户
    U->>T: 提交商家订单
    T->>Y: 平台发起合单，各子单填各商家商编
    Y-->>T: 返回合单 token
    T->>Y: 使用 token 发起一次预支付
    U->>Y: 通过微信支付付款
    Y-->>T: 通知支付结果
    Y->>M: 清算至该商家待分账账户
    Y-->>T: 通知清算结果
    T->>Y: 按原商编查询清算与剩余可分账金额
    T->>Y: 向获准的茶引力接收商编申请服务费分账
    Y-->>T: 返回分账结果与接收方入账明细
    Note over T,Y: 服务费按获准的茶引力接收商编入账<br/>结算出款按该商编的设置执行
    T->>Y: 确认服务费分账成功且无需继续分账后申请完结
    Y->>M: 将剩余款项转入商家待结算账户
    Y->>B: 按商家选定的银行结算方向出款
    Note over Y,B: 按出款详情核对是否已到账
```

## 3. 退款时从哪里扣款

已分技术服务费由茶引力退回，商家不垫付。部分退款按原子单已分服务费乘以累计退款占实付比例，四舍五入到分，再扣此前已退；子单全退清余额。整笔实付 1,000 元且已分 6 元时，全退由平台归还 6 元、商家承担 994 元。

```mermaid
flowchart TD
    A[已清算的原商家订单申请退款] --> Q{原单资金已分账或释放？}
    Q -->|仍在待分账账户| D[按退款接口指定原商家的待分账账户扣款]
    Q -->|已经分账或释放| C{本次应退的已分服务费大于零？}
    C -->|无需归还| M[从原收款商家按易宝规则出资退款]
    C -->|需要归还| R[按原分账明细从茶引力接收方归还给原收款商家]
    R -->|归还成功后| M
    D --> U[易宝向买家退款]
    M --> U
```

待分账账户扣款的接口字段为 `divBackAccountType=DIVIDE_ACCOUNT`。已分账后，按独立归还的流程示意，使用原易宝分账明细号 `divideDetailNo` 调用 `divide/back`，确认归还成功后再申请退款。易宝退款接口也提供按分账明细归集退款的参数，具体按签约能力和原单资金状态选定。收单商户默认退款出资账户和余额按易宝退款契约核实。 [申请退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__refund) · [申请分账资金归还](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__back)

```mermaid
sequenceDiagram
    participant T as 茶引力支付服务
    participant Y as 易宝
    participant M as 原收款商家
    participant U as 买家
    T->>Y: 查询原订单与分账状态
    alt 款项在商家待分账账户
        T->>Y: 申请退款，指定待分账账户扣款
        Y->>M: 从商家待分账账户扣款
    else 已分账或余款已释放
        opt 本次应退已分服务费大于零
            T->>Y: 按原分账明细申请资金归还
            Y->>M: 将应退服务费从原接收方归还给原收款商家
            Y-->>T: 确认归还成功后继续
        end
        T->>Y: 以原收款商编申请退款
        Y->>M: 按原收款商户的适用账户扣款
    end
    Y->>U: 原路退款
    Y-->>T: 返回退款结果
```

## 4. 审核一笔订单时看哪些记录

| 环节 | 对照字段和凭证 | 确认的问题 |
| --- | --- | --- |
| 下单与支付 | 业务订单、`parentMerchantNo`、`merchantNo`、`orderId` / `uniqueOrderNo`，以及易宝交易单状态和金额 | 谁发起、哪家商户收单、买家是否已付 |
| 清算 | `clearStatus`、`ypSettleAmount`、`unSplitAmount`、手续费出资记录 | 原商家订单是否已清算、清算入账与当前剩余可分账金额分别是多少 |
| 服务费分账与余款 | `divideRequestId`、`ledgerNo`、`divideDetailNo`、`amount`、`fee`、`accountAmount`，以及完结记录 | 哪个商编收到服务费、分账金额与实际入账金额、商家余款是否释放 |
| 结算出款 | 原商编的结算订单、结算方向、出款详情、银行回单 | 款项去了易宝账户还是银行、银行是否实际到账 |
| 退款与归还 | 原订单、退款单、归还记录和出资明细 | 从哪个账户扣款、茶引力服务费是否退回、买家是否收到退款 |

茶引力还需在易宝开通资料中核实三项实际关系：平台商编与每个子商编的收单授权、获准接收服务费的 `ledgerNo` 及其入账账户、商家和平台各自的结算方向与周期。本稿用于审核账户归属和资金链路。 [订单查询](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__order__query) · [申请分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply) · [易宝收单接入指引](https://yeepay.feishu.cn/wiki/BzPJwAMWXiUMByksDT1cvvFAnDf)
