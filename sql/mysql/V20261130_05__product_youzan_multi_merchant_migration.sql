-- Allow a batch migration to assign each product to its own merchant and brand.
ALTER TABLE product_yz_migration_job MODIFY merchant_id BIGINT NULL;
ALTER TABLE product_yz_migration_task
  ADD COLUMN merchant_id BIGINT NULL AFTER issues,
  ADD COLUMN brand_id BIGINT NULL AFTER merchant_id;
