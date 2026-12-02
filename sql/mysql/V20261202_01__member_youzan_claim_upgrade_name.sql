-- Apply before deploying the member service. Older receipts retain NULL.
ALTER TABLE member_youzan_point_snapshot
    ADD COLUMN claimed_upgrade_name VARCHAR(64) NULL COMMENT '本次领取实际提升到的等级名称';
