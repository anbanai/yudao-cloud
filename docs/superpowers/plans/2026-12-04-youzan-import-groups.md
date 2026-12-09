# 有赞商品导入分组映射实施计划

> 历史方案。二期 Bug reczz28gcllDXUVe 已明确：有赞商品导入忽略“商品分组”列。下述分组映射方案已停用。

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox syntax for tracking.

**Goal:** 将有赞导出表的商品分组按分号解析、映射到当前租户已有分组，并在商品建档时同时保存分类和分组关联。

**Architecture:** 保留导入行中的“商品分组”提示，在迁移预览 API 中返回批次的去重来源分组和当前租户可用分组。唯一同名的启用分组默认匹配，其他来源分组必须由前端手动选定。迁移开始时校验映射完整且目标分组启用，工作线程准备商品表单时写入 groupIds。

**Tech Stack:** Java 17, Spring Boot, JUnit 5, Vue 3, TypeScript, Vitest.

**Spec:** `docs/superpowers/specs/2026-12-04-youzan-import-groups-design.md`

## Global Constraints

- 商品分组来源于有赞“商品分组”列，并按分号拆分。
- 只允许映射到当前租户已有分组，不自动创建分组或分类。
- 唯一同名的启用分组默认选中，未匹配或多重匹配必须手动选择。
- 分类继续读取“一级类目”至“五级类目”，并沿用现有目标分类映射。

## Review Focus

- 空分组、首尾分号及重复名称应被清理且不会要求重复映射。验证解析测试覆盖空段、重复和空值。
- 重复名称对应多个商城分组时不得随意选择。验证预览将其标记为手动选择并要求映射。
- 已停用或跨租户分组不能用于建档。验证迁移启动校验仅接受当前租户启用分组。
- 一个商品的多条 SKU 行分组不一致时应合并去重。验证建档前聚合测试。
- 已保存迁移配置和重试应继续使用原分组映射。验证序列化回读和工作线程选项测试。

---

### Task 1: 后端解析、分组映射与建档关联

**Files:**
- Modify: `yudao-module-mall/yudao-module-product-server/src/main/java/cn/iocoder/yudao/module/product/service/youzan/ImportPlan.java`
- Modify: `yudao-module-mall/yudao-module-product-server/src/main/resources/youzan/product-columns.tsv`
- Modify: `yudao-module-mall/yudao-module-product-server/src/main/java/cn/iocoder/yudao/module/product/service/youzan/YouzanMigrationService.java`
- Modify: `yudao-module-mall/yudao-module-product-server/src/main/java/cn/iocoder/yudao/module/product/service/youzan/YouzanCatalogService.java`
- Modify: `yudao-module-mall/yudao-module-product-server/src/main/java/cn/iocoder/yudao/module/product/service/youzan/YouzanMigrationWorker.java`
- Test: `yudao-module-mall/yudao-module-product-server/src/test/java/cn/iocoder/yudao/module/product/service/youzan/YouzanCatalogServiceTest.java`
- Test: `yudao-module-mall/yudao-module-product-server/src/test/java/cn/iocoder/yudao/module/product/service/youzan/YouzanBatchTest.java`

**Interfaces:**
- Produce preview group choices with source name, match action, candidates, plus current-tenant enabled group options.
- Add `groupOverrides: Map<String, Long>` to migration options.
- Resolve all group names found across a product's SKU rows to selected group IDs and set those IDs on `ProductSpuSaveReqVO`.

- [x] Add failing JUnit coverage for group-name parsing and product group resolution, including multiple SKU rows, whitespace, empty values, repeated names, and ambiguous existing group names.
- [x] Run the targeted tests and confirm the new assertions fail before implementation.
- [x] Keep `商品分组` in import hints and parse its semicolon-separated names into distinct normalized values.
- [x] Extend migration preview/options with per-source-group choices and enabled current-tenant group options.
- [x] Validate that every batch source group has exactly one enabled target mapping, and reject unknown source keys, disabled groups, or IDs outside the tenant's group list.
- [x] Set `groupIds` during product preparation while keeping category resolution unchanged.
- [x] Run `mvn -pl yudao-module-mall/yudao-module-product-server -am -Dtest=YouzanCatalogServiceTest,YouzanBatchTest -Dsurefire.failIfNoSpecifiedTests=false test` and confirm success.

### Task 2: 管理后台分组映射界面

**Files:**
- Modify: `../yudao-ui-admin-vben/apps/web-antd/src/api/mall/product/youzan-import/index.ts`
- Modify: `../yudao-ui-admin-vben/apps/web-antd/src/views/mall/product/youzan-import/migration-options.vue`
- Test: `../yudao-ui-admin-vben/apps/web-antd/src/views/mall/product/youzan-import/migration-panel.test.ts`

**Interfaces:**
- Consume preview group choices/options from Task 1.
- Submit `groupOverrides` with the existing category and product options.

- [x] Add a failing Vitest case proving the form submits exact-match defaults and manual group selections, and blocks start while a group mapping is missing.
- [x] Run the targeted frontend test and confirm it fails before implementation.
- [x] Add group preview/options and `groupOverrides` to TypeScript API interfaces.
- [x] Add a source-group to target-group mapping table using the enabled group options; preserve defaults for unique exact matches.
- [x] Include group mapping completion in the ready state and emitted migration options.
- [x] Run the targeted test with the repository's established Vitest command and confirm success.

### Task 3: Integration verification and review

**Files:**
- Review all implementation files above.

- [x] Run `mvn -pl yudao-module-mall/yudao-module-product-server -am test`.
- [x] Run the youzan-import Vitest file in `../yudao-ui-admin-vben/apps/web-antd`.
- [x] Review preview display, exact/ambiguous matching, start-time validation, worker serialization, and final SPU group linkage against the design spec.
