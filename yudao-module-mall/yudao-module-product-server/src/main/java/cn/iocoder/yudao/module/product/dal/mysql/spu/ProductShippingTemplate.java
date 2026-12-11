package cn.iocoder.yudao.module.product.dal.mysql.spu;

import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuDeliveryTemplateRespVO;
import org.springframework.jdbc.core.JdbcTemplate;

public final class ProductShippingTemplate {

    private ProductShippingTemplate() {
    }

    /** 读取当前商品已绑定的模板，保留失效模板的名称以便运营人员更换。 */
    public static ProductSpuDeliveryTemplateRespVO getSummary(JdbcTemplate db, Long tenantId, Long templateId) {
        return db.query("""
                SELECT id, name, sender_city, charge_mode FROM trade_delivery_express_template
                WHERE tenant_id = ? AND id = ?
                """, (rs, row) -> new ProductSpuDeliveryTemplateRespVO(rs.getLong("id"), rs.getString("name"),
                        rs.getString("sender_city"), rs.getObject("charge_mode", Integer.class)), tenantId, templateId)
                .stream().findFirst().orElse(null);
    }

    // Keep the template and its shipping card locked until the product write commits.
    public static boolean canAssign(JdbcTemplate db, Long tenantId, Long merchantId, Long templateId) {
        return !db.queryForList("""
                SELECT t.id FROM trade_delivery_express_template t
                JOIN trade_merchant_shipping_card c
                  ON c.id=t.billing_card_id AND c.tenant_id=t.tenant_id AND c.merchant_id=t.merchant_id
                WHERE t.id=? AND t.tenant_id=? AND t.merchant_id=? AND t.deleted=0
                  AND t.charge_mode IN (1,2,3) AND c.deleted=0
                  AND c.default_device_id IS NOT NULL AND TRIM(c.monthly_card) <> ''
                  AND TRIM(c.sender_name) <> '' AND TRIM(c.sender_phone) <> ''
                  AND TRIM(c.sender_province) <> '' AND TRIM(c.sender_city) <> ''
                  AND TRIM(c.sender_district) <> '' AND TRIM(c.sender_address) <> ''
                FOR UPDATE
                """, Long.class, templateId, tenantId, merchantId).isEmpty();
    }
}
