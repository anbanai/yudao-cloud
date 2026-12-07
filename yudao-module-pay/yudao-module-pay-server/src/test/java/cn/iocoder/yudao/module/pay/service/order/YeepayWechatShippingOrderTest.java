package cn.iocoder.yudao.module.pay.service.order;

import cn.iocoder.yudao.module.pay.dal.dataobject.payfund.PayFundDetailDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.payfund.PayFundOrderDO;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.dto.order.PayOrderRespDTO;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class YeepayWechatShippingOrderTest {

    private final PayFundOrderDO order = new PayFundOrderDO().setWxAppId("wx-app");
    private final PayFundDetailDO child = new PayFundDetailDO().setNo("sub-1");

    @Test
    void resolvesOnlyExplicitWechatIdentity() {
        assertNull(YeepayWechatShippingOrder.resolve(order, 1, child, "buyer",
                paid(Map.of("uniqueOrderNo", "yeepay-number")), "uniqueOrderNo"));
        var resolved = YeepayWechatShippingOrder.resolve(order, 1, child, "buyer",
                paid(Map.of("wxTransactionId", "wechat-number", "uniqueOrderNo", "yeepay-number")), null);
        assertEquals("wechat-number", resolved.getTransactionId());
        assertEquals("buyer", resolved.getPayerOpenId());
        assertFalse(resolved.isCombined());
    }

    @Test
    void rejectsAmbiguousCrossStoreShape() {
        assertNull(YeepayWechatShippingOrder.resolve(order, 2, child, "buyer",
                paid(Map.of("wxTransactionId", "possibly-parent")), null));
    }

    @Test
    void resolvesCombinedIdentityUsingValidatedMerchantSnapshot() {
        order.setPayOrderNo("main").setParentMerchantNo("platform").setAmount(300)
                .setCombineSubOrderDetail("""
                        [{"orderId":"sub-1","merchantNo":"merchant-1","orderAmount":"1"},
                         {"orderId":"sub-2","merchantNo":"merchant-2","orderAmount":"2"}]
                        """);
        var response = paid(Map.of("wxOrderCombined", true, "orderId", "main",
                "parentMerchantNo", "platform", "orderAmount", "3", "wxTransactionId", "wx-main",
                "subOrderInfoList", List.of(
                        Map.of("orderId", "sub-2", "merchantNo", "merchant-2", "orderAmount", "2",
                                "wxTransactionId", "wx-sub-2"),
                        Map.of("orderId", "sub-1", "merchantNo", "merchant-1", "orderAmount", "1",
                                "wxTransactionId", "wx-sub-1"))));
        var resolved = YeepayWechatShippingOrder.resolve(order, 2, child, "buyer", response, null);
        assertTrue(resolved.isCombined());
        assertEquals("wx-main", resolved.getTransactionId());
        assertEquals("wx-sub-1", resolved.getChildTransactionId());
    }

    private static PayOrderRespDTO paid(Map<String, Object> payload) {
        return PayOrderRespDTO.successOf("yeepay-number", "buyer", LocalDateTime.now(), "local", payload);
    }

}
