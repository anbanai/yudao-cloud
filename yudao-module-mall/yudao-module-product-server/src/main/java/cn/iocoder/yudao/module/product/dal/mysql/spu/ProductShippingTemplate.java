package cn.iocoder.yudao.module.product.dal.mysql.spu;

import org.springframework.jdbc.core.JdbcTemplate;

public final class ProductShippingTemplate {

    private ProductShippingTemplate() {
    }

    // Keep the template and its authorized card locked until the product write commits.
    public static boolean canAssign(JdbcTemplate db, Long tenantId, Long merchantId, Long templateId) {
        return !db.queryForList("""
                SELECT t.id FROM trade_delivery_express_template t
                JOIN trade_merchant_shipping_card c
                  ON c.id=t.billing_card_id AND c.tenant_id=t.tenant_id AND c.merchant_id=t.merchant_id
                WHERE t.id=? AND t.tenant_id=? AND t.merchant_id=? AND t.deleted=0
                  AND t.charge_mode IN (1,2,3) AND c.deleted=0 AND c.status='VERIFIED'
                FOR UPDATE
                """, Long.class, templateId, tenantId, merchantId).isEmpty();
    }
}
