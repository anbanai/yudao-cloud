# 结算页运费提醒配置实施计划

**Goal:** 让后台配置的运费说明通过 App 交易配置接口显示在小程序快递结算页。

**Architecture:** 在现有 `trade_config` 上增加可空文案字段，沿用交易配置管理接口和公开 App 配置接口。管理端在配送表单维护话术，小程序在确认订单页地址与配送方式下显示，空文案或自提时不显示。

**Tech Stack:** Java 17、Spring Boot、MyBatis-Plus、MapStruct、Vben Vue 3、uni-app Vue 3、JUnit 5、Vitest、Node.js。

**Spec:** `docs/superpowers/specs/2026-12-11-checkout-shipping-notice-design.md`

## Global Constraints

- 运费提醒字段最多 1000 个字符，空值表示关闭。
- 不改变运费计算、包邮门槛或订单金额。
- MySQL 升级脚本必须可重复执行，并在服务升级前运行。
- 保留商城小程序工作区现有未提交内容。

## Review Focus

- 空值或仅空白字符不可在结算页留下空提醒区域。由任务 3 的 Node 测试覆盖。
- 用户切换为自提后提醒应隐藏。由任务 3 的 Node 测试覆盖。
- 编辑其他交易配置页签时不可抹掉已保存文案。由任务 2 的配置合并测试覆盖。
- App 返回值和后台保存值需共享同一字段名并正确映射。由任务 1 的转换测试覆盖。
- 文案超过 1000 字符需由后台表单和后端校验共同限制。由任务 1、任务 2 的测试覆盖。

---

### Task 1: 交易配置持久化与 App 返回值

**Files:**
- Modify: `yudao-module-mall/yudao-module-trade-server/src/main/java/cn/iocoder/yudao/module/trade/controller/admin/config/vo/TradeConfigBaseVO.java`
- Modify: `yudao-module-mall/yudao-module-trade-server/src/main/java/cn/iocoder/yudao/module/trade/controller/app/config/vo/AppTradeConfigRespVO.java`
- Modify: `yudao-module-mall/yudao-module-trade-server/src/main/java/cn/iocoder/yudao/module/trade/dal/dataobject/config/TradeConfigDO.java`
- Create: `yudao-module-mall/yudao-module-trade-server/src/test/java/cn/iocoder/yudao/module/trade/convert/config/TradeConfigConvertTest.java`
- Create: `sql/mysql/trade_delivery_shipping_notice.sql`
- Modify: `db/yudao.sql`

**Interfaces:**
- Produces: `deliveryShippingNotice` as nullable `String`, with a 1000-character save limit and automatic MapStruct conversion into admin and App responses.

- [x] Write tests proving an admin save request maps the notice into `TradeConfigDO`, an App response returns it, and Bean Validation rejects a 1001-character notice.
- [x] Run `mvn -pl yudao-module-mall/yudao-module-trade-server -am -Dtest=TradeConfigConvertTest -Dsurefire.failIfNoSpecifiedTests=false test` and confirm the new assertions fail because the field is absent.
- [x] Add the field and `@Size(max = 1000)` validation to the shared save VO, App response VO, and DO.
- [x] Add an idempotent MySQL column migration and update the `db/yudao.sql` table and sample record.
- [x] Rerun the targeted Maven test and confirm it passes.

### Task 2: 管理端配送配置表单

**Files:**
- Modify: `../yudao-ui-admin-vben/apps/web-antd/src/api/mall/trade/config/index.ts`
- Modify: `../yudao-ui-admin-vben/apps/web-antd/src/views/mall/trade/config/data.ts`
- Modify: `../yudao-ui-admin-vben/apps/web-antd/src/views/mall/trade/config/utils.test.ts`
- Create: `../yudao-ui-admin-vben/apps/web-antd/src/views/mall/trade/config/data.test.ts`

**Interfaces:**
- Consumes: Backend field `deliveryShippingNotice`.
- Produces: Delivery-tab textarea labeled `运费提醒`, with the user-provided example as placeholder, a 1000-character limit, and blank text to disable display.

- [x] Add tests asserting the textarea is scoped to the delivery tab, has the 1000-character limit, and `mergeTradeConfigFormValues` preserves a loaded notice when another tab omits it.
- [x] Run `pnpm exec vitest run src/views/mall/trade/config/data.test.ts src/views/mall/trade/config/utils.test.ts` from `../yudao-ui-admin-vben/apps/web-antd` and confirm the new field assertions fail.
- [x] Add the optional field to `MallTradeConfigApi.Config` and add the textarea beside the delivery settings. Preserve the current save/load flow.
- [x] Rerun the focused Vitest tests and `pnpm --filter @vben/web-antd typecheck` from the admin repository.

### Task 3: 小程序结算页显示

**Files:**
- Modify: `../yudao-mall-uniapp/pages/order/confirm.vue`
- Create: `../yudao-mall-uniapp/sheep/helper/orderShippingNotice.mjs`
- Create: `../yudao-mall-uniapp/scripts/test-checkout-shipping-notice.mjs`

**Interfaces:**
- Consumes: App trade configuration field `deliveryShippingNotice`.
- Produces: `getOrderShippingNotice(notice, deliveryType)` returning trimmed text only for express delivery and a non-empty notice.

- [x] Add Node tests for express delivery, pickup, absent and whitespace-only text, and multiline content. Also assert that `confirm.vue` binds the App field and places the notice below `AddressSelection`.
- [x] Run `node scripts/test-checkout-shipping-notice.mjs` from `../yudao-mall-uniapp` and confirm it fails because the helper is not implemented.
- [x] Store the returned App configuration notice in checkout state and render it below `AddressSelection` when the helper returns text.
- [x] Rerun the Node test and existing `node scripts/test-wechat-logistics.mjs` regression test.

---

## Verification note

The admin typecheck ran but reports existing TypeScript errors in unrelated HRM, promotion, Pms, and system files. It reports no errors in the changed trade config files.
