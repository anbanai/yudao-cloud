# 顺丰月结卡发货产品实施计划

**目标**　运营可按月结卡切换发货产品，已明确拒单的履约单可按新配置重试。

**实现**　月结卡保存 `serviceCode`，发货使用已有下单和运单快照流程。结果页从对应请求快照读取实际提交的产品。

- [x] 在 `sql/mysql` 新增月结卡发货产品迁移，现有卡保持 `247`。更新 `MerchantShippingCardDO`、月结卡请求和响应、`MerchantShippingCardService`，验证新增、编辑及允许的产品编码。
- [x] 更新 `TradeMerchantLogisticsConfigServiceImpl`，绑定月结卡的发货读取卡上产品。`LogisticsWaybillServiceImpl` 在响应中返回快照中的产品。回归测试覆盖明确拒单后重试、未知结果查单及原运单复用。
- [x] 在 `apps/web-antd` 的 `shipping-cards.vue` 统一编辑寄件资料、默认寄件和退货地址。测试覆盖切换产品、重新打开、保存失败后重试，以及新卡必选。打单结果显示对应请求使用的产品。
- [x] 用 Java 17 运行相关交易模块测试，运行后台前端测试、检查和构建。更新 `docs/merchant-shipping-cards.md` 的发布步骤。核对两个 `teaworthshare` 工作区后提交代码。

定向验证通过，后端 117 项、管理端 18 项。管理端生产构建和变更文件 lint 通过。全量管理端单元测试有 4 个既有失败，类型检查有 12 个既有错误，与改动前的结果一致。
