# 快速退款开关 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add a configurable fast-refund feature for unshipped refund-only after-sales while keeping shipped orders under manual review.

**Architecture:** Persist `afterSaleFastRefundEnabled` in the existing singleton trade config, expose it in admin/app config contracts, and add a Switch to the existing admin trade settings. On eligible app submission, reuse the existing after-sale approval/refund transition instead of creating a parallel flow.

**Tech Stack:** Java 17, Spring Boot, MyBatis-Plus, JUnit 5/Mockito, Vue 3/Vben Ant Design Vue/TypeScript.

**Spec:** `docs/superpowers/specs/2026-12-17-fast-refund-design.md`

## Global Constraints
- Default and legacy-null behavior is disabled.
- Auto-approval only applies when fast refund is enabled, the way is REFUND, and the relevant fulfillment status is not delivered.
- Delivered/completed orders and return-and-refund requests remain manual.
- Preserve existing status transitions, logs, and payment-refund handling.

## Review Focus
- Legacy config null must not accidentally enable refund — test null default/guard.
- Shipped order cannot bypass review even when enabled — test status remains APPLY.
- Return-and-refund must not auto-approve — test eligibility guard.
- Auto-approval must use standard refund transition — verify WAIT_REFUND and standard PayRefund path.
- Save/get API must round-trip the switch — update mapper/convert/config contract tests.

---

### Task 1: Backend persistence and API configuration

**Files:**
- Modify: `TradeConfigDO`, admin config base VO, app config response VO, config conversion and config tests.
- Modify SQL schema/init/migration scripts for `trade_config` if the table has explicit columns.

**Steps:**
- [x] Add `afterSaleFastRefundEnabled` as nullable-safe Boolean in DO and expose as admin setting with default false behavior.
- [x] Include field in app config and conversion paths; normalize legacy null values to false.
- [x] Add focused conversion/default tests.
- [ ] Run focused backend tests (blocked by repository Lombok/JDK annotation-processor error; see verification notes).

### Task 2: Automatic eligibility and approval reuse

**Files:**
- Modify: `AfterSaleServiceImpl`.
- Test: trade server after-sale service tests.

**Steps:**
- [x] Add tests for enabled + unshipped refund-only auto refund; enabled + shipped/completed remains APPLY; enabled + return-and-refund remains manual; disabled/missing config remains APPLY.
- [ ] Run tests to confirm RED (blocked before test compilation by the same annotation-processor error).
- [x] Implement eligibility check after application creation, reusing standard approval and refund transitions without changing manual endpoint semantics; add system audit events without replacing the member-create log.
- [ ] Run focused after-sale tests and verify GREEN (blocked by build environment).

### Task 3: Admin settings UI and verification

**Files:**
- Modify: `../yudao-ui-admin-vben/apps/web-antd/src/api/mall/trade/config/index.ts`.
- Modify: `../yudao-ui-admin-vben/apps/web-antd/src/views/mall/trade/config/data.ts` (and view copy/help text if required).

**Steps:**
- [x] Add the config field to the TypeScript interface and add an after-sale Switch with explicit explanation of scope and legacy false fallback.
- [x] Run targeted `oxfmt --check` and `oxlint --type-aware` on the changed frontend files.
- [ ] Frontend full typecheck (reports existing unrelated errors elsewhere); backend module tests (blocked by Lombok/JDK annotation processing).
- [x] Inspect final diff; preserve unrelated edits already present in shared repositories.


## Verification notes
- `mvn -pl yudao-module-mall/yudao-module-trade-server -am -Dtest=AfterSaleOrderStatusTest,TradeConfigServiceImplTest,TradeConfigConvertTest -Dsurefire.failIfNoSpecifiedTests=false test` could not reach tests: Lombok 1.18.46 annotation processing fails on the available JDK 17 with `ClassNotFoundException: com.sun.tools.javac.tree.EndPosTable`. A focused server compile without `-am` also used stale dependent artifacts and failed for unrelated missing symbols.
- `pnpm --filter @vben/web-antd typecheck` reports pre-existing errors in HRM, promotion, PMS and system files; no reported error points to the changed trade config files.
- Targeted frontend `oxfmt --check`, `oxlint --type-aware`, and `git diff --check` passed.
