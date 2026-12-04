# 易宝 ptssfk 小程序多商户合单支付开发计划

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [x]`) syntax for tracking.

**Goal:** 在茶引力小程序商城实现最多 30 个商家子单的一次支付；易宝按商家子单收款并扣除其规则内手续费，清算成功后按比例把 1% 分给平台，其余分给原商家；退款走易宝合单退款，不申请分账资金归还，已分给平台的服务费不退。

**Architecture:** 复用交易域现有主单、商家子单和支付计划快照。支付域为每个商家子单固定易宝收款商编及稳定子单号，调用 ptssfk 交易下单，再用返回的 token 调用小程序统一下单；清算及分账按商家子单独立推进和幂等记录。退款域保留退款子单与原商家子单的关联，直接请求合单退款。

**Tech Stack:** Java 17、Spring Boot 3.5、Maven、多模块、易宝官方 YOP Java SDK、JUnit 5、Mockito、H2。

**Spec:** `docs/yeepay-mini-program-combined-payment.md`，按用户最后确认的退款约定更新其中过期内容。

**本地实现状态（2026-12-03）：**五项任务已完成，集成审查发现的问题已修复并复核。真实易宝小程序支付与资金联调尚未执行；所需外部验证见技术方案末尾。

## Global Constraints

- 只实现易宝 ptssfk 平台商收付款方案和微信小程序支付；不把 fwssfk 的能力当作实现依据。
- 一个支付主单最多 30 个商家子单；每个子单的 `merchantNo` 是该商品销售商家在易宝的商编。
- 子单沿用茶引力按商家拆分的履约模型：一个商家一条子单，该商家的多件商品不拆成多条子单；`goodsName` 取首商品名并在多商品时追加“等商品”，`memo` 是商品名 JSON 数组字符串。
- 合单交易下单使用 `DELAY_SETTLE`；统一下单使用 `channel=WECHAT`、`payWay=MINI_PROGRAM`，由易宝返回 `prePayTn`。
- 每个商家子单清算成功后调用 `POST /rest/v1.0/divide/apply`，按比例分账：平台比例默认 1%，商家比例为剩余比例；服务端不计算平台服务费金额。
- 多商户合单不配置单一平台 `collectionMerchantNo` 作为收款方；实际收款商编仅来自各子单冻结的商家 `merchantNo`。
- 平台分账接收方 `ledgerNo` 使用平台 `parentMerchantNo`；商家自己也可作为 `ledgerNo` 接收商家剩余比例。平台不收商品货款。
- 退款调用 `POST /rest/v1.0/trade/refund/combine`，`refundType=REFUNDRETURN`，不传 `refundAccountType`，不调用 `/divide/back`；平台已经取得的服务费不退。
- 提前收到退款申请时先保存，等待本次涉及的子单清算、原比例分账全部成功后再提交易宝；待退款不阻塞原分账，既有退款同步任务接续处理。
- 小程序 AppID 只需配置在平台商，下级商家直接绑定茶引力小程序 AppID 拉起支付。实现沿用现有渠道 `appId` 配置；入网由用户在易宝后台办理，本次不开发入网流程。
- 所有外部请求使用稳定请求号、已保存的请求/响应快照及查询接口处理结果未知；重复通知不得重复推进资金状态。

## Repository Map

- `yudao-module-pay/yudao-module-pay-server/.../framework/pay/core/client/impl/yeepay/YeepayPayClient.java`：YOP 请求、ptssfk 交易/支付/退款/分账端点、回调及协议映射。
- `yudao-module-pay/yudao-module-pay-server/.../framework/pay/core/client/impl/yeepay/YeepayPayClientConfig.java`：平台商编、小程序 AppID、服务费比例等渠道配置。
- `yudao-module-pay/yudao-module-pay-server/.../service/order/PayOrderServiceImpl.java`：统一支付入口、支付拓展单与渠道调用。
- `yudao-module-pay/yudao-module-pay-server/.../service/payfund/PayFundServiceImpl.java`：商家快照、清算状态、分账状态及退款资金快照。
- `yudao-module-pay/yudao-module-pay-server/.../dal/dataobject/payfund/` 和 `.../dal/mysql/payfund/`：资金主单、商家子单、分账请求持久化。
- `yudao-module-pay/yudao-module-pay-server/.../service/refund/PayRefundServiceImpl.java`：退款请求、通知和查询。
- `yudao-module-mall/yudao-module-trade-server/.../service/order/TradeOrderUpdateServiceImpl.java`：交易主单、商家子单与支付计划。
- `yudao-module-pay/yudao-module-pay-server/src/test/java/...`：支付协议、资金状态及退款测试；`src/test/resources/sql/create_tables.sql` 为 H2 测试结构。
- `sql/mysql/yeepay_fund.sql`：资金表初始建表；新增独立升级 SQL，不覆盖当前工作区中已有的 SQL 改动。

## Tasks

### Task 1: 交易下单、统一下单和合单查询的 ptssfk 协议

**Files:**
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/framework/pay/core/client/impl/yeepay/YeepayPayClient.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/framework/pay/core/client/dto/order/PayOrderUnifiedReqDTO.java` only if a typed field is needed; prefer existing `channelExtras` for ptssfk-specific data.
- Test: `yudao-module-pay/yudao-module-pay-server/src/test/java/cn/iocoder/yudao/module/pay/framework/pay/core/client/impl/yeepay/YeepayPayClientTest.java`

- [x] Add failing protocol tests proving that trade-order creation posts `/rest/v1.0/trade/order` with a stable main `orderId`, `parentMerchantNo`, and the supplied `subOrderDetail`; an ambiguous create is resolved through `GET /rest/v1.0/trade/order/combine-query`.
- [x] Add failing unified-order tests proving it posts `/rest/v1.0/aggpay/pre-pay` with only `token`, `fundProcessType=DELAY_SETTLE`, mini-program fields (`channel=WECHAT`, `payWay=MINI_PROGRAM`, configured `appId`, openId as `userId`, `userIp`, `scene=ONLINE`); omit repeated order fields, callback URLs and `divideDetail`, and do not require a single `collectionMerchantNo` or fee-subsidy gate.
- [x] Run the focused test and confirm the expected failure is caused by missing endpoints/fields.
- [x] Implement only the request/response mapping documented by ptssfk. Reuse `prePayTn` validation and the existing mini-program invocation payload parser.
- [x] Add tests for missing token, missing `prePayTn`, invalid child count, and successful `prePayTn` mapping; rerun `YeepayPayClientTest`.

**Documented endpoints:** `POST /rest/v1.0/trade/order`, `GET /rest/v1.0/trade/order/combine-query`, `POST /rest/v1.0/aggpay/pre-pay`.

**Request contract:** `YeepayPayClient.createCombineOrder(String orderId, String parentMerchantNo, Integer price, String notifyUrl, String csUrl, String subOrderDetail)` returns the documented response map. `YeepayPayClient.unifiedOrder(...)` consumes the saved transaction-order token and keeps the existing `prePayTn` parser. The combined order's child JSON is supplied from the frozen fund snapshot; its fields are the child merchant number, child order ID, child amount, goods name, and `DELAY_SETTLE` marker.

### Task 2: 冻结多商家子单快照并形成一次小程序支付

**Files:**
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/service/order/PayOrderServiceImpl.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/service/payfund/PayFundService.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/service/payfund/PayFundServiceImpl.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/framework/pay/core/client/impl/yeepay/YeepayPayClientConfig.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/dal/dataobject/payfund/PayFundOrderDO.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/test/java/cn/iocoder/yudao/module/pay/service/order/PayOrderYeepaySubmissionTest.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/test/java/cn/iocoder/yudao/module/pay/service/payfund/PayFundStatusAndAmountTest.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/test/resources/sql/create_tables.sql`
- Create: `sql/mysql/yeepay_ptssfk_combined_payment_upgrade.sql`

- [x] Add failing tests that reject more than 30 merchant suborders and reject a child snapshot whose amounts do not sum to the platform pay amount.
- [x] Add a failing persistence test proving each child has a stable merchant `orderId`, frozen `merchantNo`, and amount, and that the transaction-order token is persisted for repeat submissions.
- [x] Implement `PayFundService.buildTradeSubOrderDetail(Long payOrderId)` using each `PayFundDetailDO.no` as the stable child `orderId`; serialize the documented child fields and `fundProcessType=DELAY_SETTLE` into the transaction-order `subOrderDetail`.
- [x] Implement `PayFundService.ensureCombineOrder(Long payOrderId)` to create/reuse the transaction order using the stable platform order number; save its token and unique order number before requesting prepay. For an uncertain create result, query the same combine order before retrying creation.
- [x] Remove the active dependency on a fixed `collectionMerchantNo`; keep `parentMerchantNo` as the platform initiator and source every collection merchant from the child snapshot.
- [x] Remove the old full-amount fee-bearer/subsidy gate from payment preparation; it is not part of the confirmed flow where Yeepay handles its own fee.
- [x] Update the Yeepay channel test fixtures and add an upgrade SQL for any new persistence fields/unique indexes; do not edit existing user changes outside this feature.
- [x] Run `PayOrderYeepaySubmissionTest` and `PayFundStatusAndAmountTest`.

### Task 3: 逐商家子单清算后按比例申请分账

**Files:**
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/framework/pay/core/client/impl/yeepay/YeepayPayClient.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/framework/pay/core/client/impl/yeepay/YeepayPayClientConfig.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/service/payfund/PayFundServiceImpl.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/dal/dataobject/payfund/PayFundDetailDO.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/dal/mysql/payfund/PayFundDetailMapper.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/dal/mysql/payfund/PayDivideRequestMapper.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/test/java/cn/iocoder/yudao/module/pay/service/payfund/PayFundStatusAndAmountTest.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/test/java/cn/iocoder/yudao/module/pay/framework/pay/core/client/impl/yeepay/YeepayPayClientTest.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/test/resources/sql/create_tables.sql`
- Modify: `sql/mysql/yeepay_ptssfk_combined_payment_upgrade.sql`

- [x] Add failing tests showing one clearing callback identifies one merchant child by `merchantNo + orderId`, repeated callbacks do not repeat a successful split, and another child remains independently pending.
- [x] Add failing client tests for `divideRule=PROPORTION`, `divideAmount=unSplitAmount`, `proportion=1.00` to platform and `99.00` to the original merchant, with platform detail `ledgerNoFrom=merchantNo`; reject amount-based details.
- [x] Make divide request uniqueness per fund detail, not per master fund order, and snapshot each child's clearing result, `unSplitAmount`, request number, request JSON, response JSON, and status.
- [x] Trigger `divide/apply` only after that child has confirmed successful clearing; when the result is unknown/processing, query `GET /rest/v1.0/divide/query` with the same request number before retrying.
- [x] Read the platform proportion from server-side channel configuration with default `1.00`; never compute a platform currency amount locally. Record actual amounts returned by Yeepay.
- [x] Run `PayFundStatusAndAmountTest`, the callback archive/transaction tests, and `YeepayPayClientTest`.

**Documented endpoints:** `POST /rest/v1.0/divide/apply`, `GET /rest/v1.0/divide/query`, `GET /rest/v1.0/trade/order/query`.

### Task 4: 退款走合单退款，不执行分账资金归还

**Files:**
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/framework/pay/core/client/impl/yeepay/YeepayPayClient.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/framework/pay/core/client/dto/refund/PayRefundUnifiedReqDTO.java`
- Modify: `yudao-module-pay/yudao-module-pay-api/src/main/java/cn/iocoder/yudao/module/pay/api/refund/dto/PayRefundFundAllocationDTO.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/service/payfund/PayFundServiceImpl.java`
- Modify: `yudao-module-pay/yudao-module-pay-server/src/main/java/cn/iocoder/yudao/module/pay/service/refund/PayRefundServiceImpl.java`
- Test: `yudao-module-pay/yudao-module-pay-server/src/test/java/cn/iocoder/yudao/module/pay/service/refund/PayRefundYeepaySubmissionTest.java`
- Test: `yudao-module-pay/yudao-module-pay-server/src/test/java/cn/iocoder/yudao/module/pay/service/payfund/PayFundStatusAndAmountTest.java`

- [x] Add failing request tests requiring top-level original order, parent merchant, total refund amount and `subRefundOrders`; each item includes frozen `merchantNo`, original child `orderId`, unique child `refundRequestId`, amount, and `refundType=REFUNDRETURN`.
- [x] Assert the request omits `refundAccountType`, `divideBackDetail`, and all calls to `/rest/v1.0/divide/back`.
- [x] Replace the Yeepay refund submission with `POST /rest/v1.0/trade/refund/combine`; use `GET /rest/v1.0/trade/refund/combine-query` for uncertain/processing outcomes.
- [x] Preserve suborder refund allocation validation and idempotent result handling; do not create a platform refund allocation and do not reduce the already-earned platform service-fee record.
- [x] Persist early refund requests and wait until all referenced merchant children have cleared and divided successfully; pending refunds must not block the original division. Verify retained service fees after a successful refund.
- [x] Update the response parser and refund tests for per-child result fields without changing unrelated payment channels.
- [x] Run `PayRefundYeepaySubmissionTest`, `PayFundStatusAndAmountTest`, and `PayRefundServiceTest`.

**Documented endpoints:** `POST /rest/v1.0/trade/refund/combine`, `GET /rest/v1.0/trade/refund/combine-query`.

### Task 5: 对齐接入说明并完成模块验证

**Files:**
- Modify: `docs/yeepay-mini-program-combined-payment.md`
- Modify: `docs/yeepay-account-and-fund-flow.md` only where it conflicts with the confirmed refund rule or implemented flow.
- Test: pay module and trade module Maven tests.

- [x] Correct stale statements that say refund is a direct single-order request or that `divide/back` is used; document the tested combined request fields and callback/query flow.
- [x] Keep the unresolved AppID-to-merchant binding visibly marked; do not document a guessed approval rule.
- [x] Run `mvn -pl yudao-module-pay/yudao-module-pay-server -am test`.
- [x] Run `mvn -pl yudao-module-mall/yudao-module-trade-server -am test`.
- [x] Review the final diff to confirm it contains only plan-related implementation, tests, migration, and necessary design-document corrections; retain all pre-existing user changes.

## 验证记录

使用 Java 17 执行，结果如下。未运行真实资金接口，也未对外部数据库执行升级。

| 验证 | 结果 |
| --- | --- |
| `mvn -pl yudao-module-pay/yudao-module-pay-server -am test` | 438 项，0 失败、0 错误，35 项按既有配置跳过。 |
| `mvn -pl yudao-module-mall/yudao-module-trade-server -am test` | 240 项，0 失败、0 错误、0 跳过。 |
| 清算提交后触发、退款等待分账、重复/错配通知、查询结果核对及多子单人工重试 | 对应回归测试通过；清算旧读测试在 H2 模拟旧快照，MySQL `FOR UPDATE` 当前读语义经代码复核。 |
| `git diff --check` | 通过。 |

## Documentation anchors

- [ptssfk 交易下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__order?hideHeader=true&hideLeft=true)
- [ptssfk 聚合支付统一下单](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__aggpay__pre-pay?hideHeader=true&hideLeft=true)
- [ptssfk 合单查询](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__order__combine-query?hideHeader=true&hideLeft=true)
- [ptssfk 子单交易查询](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__order__query?hideHeader=true&hideLeft=true)
- [ptssfk 申请分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__divide__apply?hideHeader=true&hideLeft=true)
- [ptssfk 查询分账](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__divide__query?hideHeader=true&hideLeft=true)
- [ptssfk 合单退款](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/post__rest__v1.0__trade__refund__combine?hideHeader=true&hideLeft=true)
- [ptssfk 合单退款查询](https://open.yeepay.com/legacy/docs/products/ptssfk/apis/get__rest__v1.0__trade__refund__combine-query?hideHeader=true&hideLeft=true)
