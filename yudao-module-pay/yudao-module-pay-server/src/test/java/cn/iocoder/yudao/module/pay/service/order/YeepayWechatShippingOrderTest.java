package cn.iocoder.yudao.module.pay.service.order;

import cn.iocoder.yudao.module.pay.dal.dataobject.payfund.PayFundDetailDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.payfund.PayFundOrderDO;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.dto.order.PayOrderRespDTO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDateTime;
import java.util.HashMap;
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
                paid(Map.of("wxTransactionId", "wechat-number", "uniqueOrderNo", "yeepay-number",
                        "subOrderInfoList", List.of())), null);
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

    @ParameterizedTest
    @CsvSource({"wx-shared,true", "wx-different,false"})
    void resolvesSharedPaymentOnlyWhenValidatedChildrenHaveOneTransaction(String secondId, boolean shared) {
        order.setPayOrderNo("main").setParentMerchantNo("platform").setAmount(2000)
                .setCombineSubOrderDetail("""
                        [{"orderId":"sub-1","merchantNo":"m1","orderAmount":"10"},
                         {"orderId":"sub-2","merchantNo":"m2","orderAmount":"10"}]
                        """);
        var first = Map.of("orderId", "sub-1", "merchantNo", "m1", "orderAmount", "10", "status", "SUCCESS",
                "channel", "WECHAT", "payWay", "MINI_PROGRAM", "channelOrderId", "wx-shared");
        var second = Map.of("orderId", "sub-2", "merchantNo", "m2", "orderAmount", "10", "status", "SUCCESS",
                "channel", "WECHAT", "payWay", "MINI_PROGRAM", "channelOrderId", secondId);
        var response = paid(Map.of("orderId", "main", "parentMerchantNo", "platform", "code", "OPR00000",
                "subOrderInfoList", List.of(second, first)));
        for (String childNo : List.of("sub-1", "sub-2")) {
            var identity = YeepayWechatShippingOrder.resolve(order, 2, child.setNo(childNo), "buyer", response, null);
            if (shared) {
                assertNotNull(identity);
                assertEquals("wx-shared", identity.getTransactionId());
                assertEquals(2, identity.getSharedPaymentDetailCount());
                assertFalse(identity.isCombined());
            } else {
                assertNull(identity);
            }
        }
    }

    @Test
    void resolvesSingleMerchantCombineQueryIdentity() {
        var response = singleMerchantQuery();
        var resolved = YeepayWechatShippingOrder.resolve(order, 1, child, "buyer", paid(response), null);
        assertNotNull(resolved);
        assertEquals("wx-single", resolved.getTransactionId());
        assertEquals("wx-app", resolved.getAppId());
        assertEquals("buyer", resolved.getPayerOpenId());
        assertFalse(resolved.isCombined());
        assertNull(resolved.getChildTransactionId());
    }

    @ParameterizedTest
    @CsvSource({"other-app,buyer", "wx-app,other-buyer"})
    void rejectsMismatchedNestedPaymentIdentity(String appId, String payer) {
        var response = singleMerchantQuery();
        response.put("payerInfo", Map.of("appID", appId, "userID", payer, "channelTrxId", "wx-single"));
        assertNull(YeepayWechatShippingOrder.resolve(order, 1, child, "buyer", paid(response), null));
    }

    @ParameterizedTest
    @CsvSource({"wx-other,WECHAT,MINI_PROGRAM", "wx-single,ALIPAY,MINI_PROGRAM", "wx-single,WECHAT,H5"})
    void rejectsUnconfirmedSingleMerchantChannelIdentity(String transactionId, String channel, String payWay) {
        var response = singleMerchantQuery();
        response.put("subOrderInfoList", List.of(Map.of("orderId", "sub-1", "merchantNo", "merchant-1",
                "orderAmount", "8.80", "channel", channel, "payWay", payWay, "channelOrderId", transactionId)));
        assertNull(YeepayWechatShippingOrder.resolve(order, 1, child, "buyer", paid(response), null));
    }

    @Test
    void rejectsSingleMerchantQueryWithoutWechatTransactionId() {
        var response = singleMerchantQuery();
        response.put("payerInfo", Map.of("appID", "wx-app", "userID", "buyer"));
        assertNull(YeepayWechatShippingOrder.resolve(order, 1, child, "buyer", paid(response), "uniqueOrderNo"));
    }

    @Test
    void rejectsNativeQueryWithUnknownCrossStoreShape() {
        var response = singleMerchantQuery();
        assertNull(YeepayWechatShippingOrder.resolve(order, 2, child, "buyer", paid(response), null));
    }

    @Test
    void validatesSnapshotBeforeUsingSingleMerchantChannelIdentity() {
        var response = singleMerchantQuery();
        order.setAmount(881);
        assertThrows(IllegalArgumentException.class,
                () -> YeepayWechatShippingOrder.resolve(order, 1, child, "buyer", paid(response), null));
    }

    private Map<String, Object> singleMerchantQuery() {
        order.setPayOrderNo("main").setParentMerchantNo("platform").setAmount(880)
                .setCombineSubOrderDetail("""
                        [{"orderId":"sub-1","merchantNo":"merchant-1","orderAmount":"8.80"}]
                        """);
        return new HashMap<>(Map.of("orderId", "main", "parentMerchantNo", "platform", "code", "OPR00000",
                "payerInfo", Map.of("appID", "wx-app", "userID", "buyer", "channelTrxId", "wx-single"),
                "subOrderInfoList", List.of(Map.of("orderId", "sub-1", "merchantNo", "merchant-1",
                        "orderAmount", "8.80", "status", "SUCCESS", "channel", "WECHAT", "payWay", "MINI_PROGRAM",
                        "channelOrderId", "wx-single", "uniqueOrderNo", "yeepay-number"))));
    }

    private static PayOrderRespDTO paid(Map<String, Object> payload) {
        return PayOrderRespDTO.successOf("yeepay-number", "buyer", LocalDateTime.now(), "local", payload);
    }

}
