-- Prerequisites: member_youzan_import.sql, cmp172/01-youzan-claim-receipt.sql,
-- cmp172/02-youzan-recovery-source.sql, V20261128_06__member_youzan_direct_claim.sql,
-- and V20261202_01__member_youzan_claim_upgrade_name.sql must already be applied.
-- Repeated Youzan member imports: preserve per-batch snapshots and link verified source identities.
-- Existing confirmed receipts are backfilled as bindings. Run a preflight before any DDL so a
-- conflicting historical identity stops the migration without leaving a partially upgraded schema.
DROP PROCEDURE IF EXISTS member_youzan_binding_preflight;
DELIMITER //
CREATE PROCEDURE member_youzan_binding_preflight()
BEGIN
    IF EXISTS (
        SELECT 1 FROM member_youzan_point_snapshot
        WHERE restore_status = 1 AND claimed_user_id IS NOT NULL AND deleted = b'0'
        GROUP BY tenant_id, COALESCE(merchant_id, 0), mobile_hash
        HAVING COUNT(DISTINCT claimed_user_id) > 1
    ) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Conflicting historical Youzan claimants; resolve identities before migration';
    END IF;
END//
DELIMITER ;
CALL member_youzan_binding_preflight();
DROP PROCEDURE member_youzan_binding_preflight;

ALTER TABLE member_youzan_point_snapshot
    DROP INDEX uk_youzan_snapshot_tenant_mobile,
    DROP INDEX uk_youzan_direct_mobile,
    ADD COLUMN update_points tinyint(1) NOT NULL DEFAULT 1 COMMENT '本批是否更新积分',
    ADD COLUMN update_level tinyint(1) NOT NULL DEFAULT 1 COMMENT '本批是否更新等级',
    ADD COLUMN direct_batch_mobile_key varchar(96) GENERATED ALWAYS AS
        (CASE WHEN merchant_id IS NULL THEN CONCAT(batch_id, ':', mobile_hash) ELSE NULL END) VIRTUAL,
    ADD UNIQUE KEY uk_youzan_batch_merchant_mobile (tenant_id, batch_id, merchant_id, mobile_hash),
    ADD UNIQUE KEY uk_youzan_direct_batch_mobile (tenant_id, direct_batch_mobile_key),
    ADD KEY idx_youzan_snapshot_batch_mobile (tenant_id, batch_id, mobile_hash);

ALTER TABLE member_youzan_import_batch
    ADD COLUMN update_points tinyint(1) NOT NULL DEFAULT 1 COMMENT '本批是否更新积分',
    ADD COLUMN update_level tinyint(1) NOT NULL DEFAULT 1 COMMENT '本批是否更新等级';

CREATE TABLE member_youzan_member_binding (
    id bigint NOT NULL AUTO_INCREMENT,
    tenant_id bigint NOT NULL,
    merchant_id bigint NOT NULL DEFAULT 0 COMMENT '来源商家，0表示无指定商家',
    mobile_hash char(64) NOT NULL,
    user_id bigint NOT NULL,
    creator varchar(64) DEFAULT '',
    create_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updater varchar(64) DEFAULT '',
    update_time datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    deleted bit(1) NOT NULL DEFAULT b'0',
    PRIMARY KEY (id),
    UNIQUE KEY uk_youzan_member_binding (tenant_id, merchant_id, mobile_hash),
    KEY idx_youzan_member_binding_user (tenant_id, user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='已验证的有赞来源手机号会员关联';

INSERT INTO member_youzan_member_binding (tenant_id, merchant_id, mobile_hash, user_id)
SELECT DISTINCT tenant_id, COALESCE(merchant_id, 0), mobile_hash, claimed_user_id
FROM member_youzan_point_snapshot
WHERE restore_status = 1 AND claimed_user_id IS NOT NULL AND deleted = b'0';
