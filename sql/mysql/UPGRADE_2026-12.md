# 2026-12 MySQL upgrade scripts

Scope: coupon template type consolidation and specified-issuance request integrity on the `teaworthshare` branch. Run only against the project MySQL 8 schema after taking a backup. Stop coupon template and coupon issuance writes during the schema changes.

## Execution order

1. `V20261215_02__coupon_template_type_cleanup.sql` merges retired targeted template records into ordinary coupons and disables those templates for operator review, normalizes newcomer templates, removes the retired dictionary value, and renames the coupon instance `take_type` column to `issue_type`.
2. `V20261215_03__coupon_batch_request_fingerprint.sql` adds the request fingerprint to coupon issuance batches.

Run each file separately with the MySQL command-line client. These forward migrations have not been executed against a deployment database as part of this change. Review disabled former targeted templates and re-enable only those approved for publication.
