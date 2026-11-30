-- Apply to the product database after V20261128_05, before deploying the product service.
CREATE TABLE product_yz_migration_job (
  batch_id CHAR(36) CHARACTER SET ascii NOT NULL PRIMARY KEY,
  tenant_id BIGINT NOT NULL, operator_id BIGINT NOT NULL, merchant_id BIGINT NOT NULL,
  options_json TEXT NOT NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE product_yz_migration_task (
  batch_id CHAR(36) CHARACTER SET ascii NOT NULL,
  product_key VARCHAR(80) NOT NULL, name VARCHAR(255) NOT NULL,
  ordinal_no INT NOT NULL, state VARCHAR(12) NOT NULL, image_count INT NOT NULL DEFAULT 0,
  issues TEXT NOT NULL, manually_edited BOOLEAN NOT NULL DEFAULT FALSE,
  attempt CHAR(36) CHARACTER SET ascii NULL, lease_until DATETIME(6) NULL,
  PRIMARY KEY (batch_id, product_key), KEY ready (state, lease_until, batch_id, ordinal_no)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin;

-- Serialize catalog name creation across merchant batches in the same tenant.
CREATE TABLE product_yz_migration_catalog_lock (
  tenant_id BIGINT NOT NULL PRIMARY KEY
) ENGINE=InnoDB;
