-- 在启用新版退款回调前执行，跨库部署时请为 pay_refund、trade_order 加实际库名前缀。
-- 回填有对应支付流水的成功退款，按退款成功时间计入消费；保留会员原有经验余额及历史快照。
DROP TEMPORARY TABLE IF EXISTS tmp_member_level_partial_refunds;
CREATE TEMPORARY TABLE tmp_member_level_partial_refunds AS
SELECT o.tenant_id, o.user_id, CONCAT('', r.id) AS biz_id, r.refund_price, r.success_time,
       COALESCE((SELECT h.total_experience FROM member_experience_record h
                 WHERE h.tenant_id = o.tenant_id AND h.user_id = o.user_id AND h.deleted = 0
                   AND h.create_time <= r.success_time
                 ORDER BY h.create_time DESC, h.id DESC LIMIT 1), 0) AS total_experience
FROM pay_refund r
JOIN trade_order o ON o.tenant_id = r.tenant_id AND o.pay_order_id = r.order_id
    AND r.merchant_order_id = CONCAT('', o.id)
WHERE r.deleted = 0 AND r.status = 10 AND r.success_time IS NOT NULL AND r.refund_price > 0
  AND r.merchant_refund_id LIKE CONCAT('order-', o.id, '-partial-%')
  AND EXISTS (SELECT 1 FROM member_experience_record p
              WHERE p.tenant_id = o.tenant_id AND p.user_id = o.user_id AND p.deleted = 0
                AND p.biz_type = 11 AND p.biz_id = CONCAT('', o.id))
  AND NOT EXISTS (SELECT 1 FROM member_experience_record e
                  WHERE e.tenant_id = o.tenant_id AND e.user_id = o.user_id AND e.deleted = 0
                    AND e.biz_type = 14 AND e.biz_id = CONCAT('', r.id));

INSERT INTO member_experience_record
    (tenant_id, user_id, biz_type, biz_id, title, description, experience, total_experience, create_time)
SELECT tenant_id, user_id, 14, biz_id, '下单奖励（订单部分退款）',
       '历史订单部分退款，补记消费扣减', -refund_price, total_experience, success_time
FROM tmp_member_level_partial_refunds;
DROP TEMPORARY TABLE tmp_member_level_partial_refunds;
