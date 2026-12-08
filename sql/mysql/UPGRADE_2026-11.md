# 2026-11 MySQL upgrade scripts

Scope: forward SQL files added or changed on `teaworthshare` from 2026-11-01 through 2026-11-26. Run only against a MySQL 8 database whose base schema is already installed. Back up the database first and pause writes to the affected modules while applying schema changes.

## Execution order

1. `../../db/mall-2026-11-05-category-display-count.sql` adds `product_category.display_product_count` and normalizes existing values.
2. `multi_merchant.sql` installs or upgrades merchant ownership and fulfillment structures. Run before the logistics scripts.
3. `V20261113_02__coupon_marketing.sql` upgrades coupon marketing fields and creates coupon promotion, batch, exchange, and take tables.
4. `V20261116_01__product_rules_contract.sql` adds product purchase/presale fields and product group structures, plus trade order snapshots and menu permissions. This is the migration that adds `product_spu.is_pre_sale`.
5. `trade_logistics.sql` creates the SF logistics account, merchant logistics configuration, waybill, device, print-task, and trace structures and permissions.
6. `trade_after_sale_return_shipment.sql` creates or upgrades reverse logistics structures, including `merchant_id` for existing installations.

Run each file separately with the MySQL command-line client so `DELIMITER` blocks are handled correctly where present. Example:

```bash
mysql --default-character-set=utf8mb4 -u <user> -p <database> < sql/mysql/V20261116_01__product_rules_contract.sql
```

## Rollback files

- `R20261113_02__coupon_marketing.sql` rolls back coupon marketing changes. It refuses rollback while an exchange is awaiting fulfillment.
- `R20261116_01__product_rules_contract.sql` rolls back product rules changes. It refuses rollback when presale snapshots exist.

The other scripts in this set do not have matching rollback files. Do not use the full initialization dumps (`db/yudao.sql` or `sql/mysql/ruoyi-vue-pro.sql`) as live upgrade scripts.

## Merchant SF monthly-card data

The November 25 logistics change moves the monthly card from the global logistics account to `trade_merchant_logistics_config`. Existing `trade_logistics_account.monthly_card` data is not automatically assigned to merchants because the old value has no merchant key. Review and migrate that value to the intended merchant configuration before relying on merchant waybill creation.
