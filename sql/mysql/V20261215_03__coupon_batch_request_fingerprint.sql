-- Bind each idempotency key to the exact audience request and prevent cross-operator batch disclosure.
ALTER TABLE `promotion_coupon_send_batch`
    ADD COLUMN `request_fingerprint` char(64) NULL COMMENT '指定发放请求名单 SHA-256 指纹' AFTER `idempotency_key`;
