package cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.yeepay;

import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundFundAllocationDTO;
import cn.iocoder.yudao.module.pay.enums.refund.PayRefundStatusEnum;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.dto.refund.PayRefundUnifiedReqDTO;
import com.yeepay.yop.sdk.service.common.YopClient;
import com.yeepay.yop.sdk.service.common.request.YopRequest;
import com.yeepay.yop.sdk.service.common.response.YopResponse;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.security.KeyPairGenerator;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class YeepayCombinedRefundTest {

    private static String privateKey;

    @BeforeAll
    static void generateKey() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        privateKey = Base64.getEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded());
    }

    @Test
    void unifiedRefund_sendsFrozenChildReferencesAndOmitsFundsReturn() {
        YopClient sdk = sdk(success());
        var result = client(sdk).doUnifiedRefund(request());

        var captured = ArgumentCaptor.forClass(YopRequest.class);
        verify(sdk).request(captured.capture());
        YopRequest sent = captured.getValue();
        assertEquals("POST", sent.getHttpMethod());
        assertEquals("/rest/v1.0/trade/refund/combine", sent.getApiUri());
        assertTrue(sent.getParameters().containsEntry("orderId", "COMBINE-1"));
        assertTrue(sent.getParameters().containsEntry("parentMerchantNo", "ORIGINAL-PARENT"));
        assertTrue(sent.getParameters().containsEntry("refundRequestId", "REFUND-1"));
        assertTrue(sent.getParameters().containsEntry("refundAmount", "3.00"));
        assertFalse(sent.getParameters().containsKey("merchantNo"));
        assertFalse(sent.getParameters().containsKey("uniqueOrderNo"));
        assertFalse(sent.getParameters().containsKey("refundAccountType"));
        assertFalse(sent.getParameters().containsKey("divideBackDetail"));
        String details = String.valueOf(sent.getParameters().get("subRefundOrders").iterator().next());
        assertEquals(List.of(Map.of("merchantNo", "SELLER-1", "orderId", "SUB-1",
                        "refundRequestId", "REFUND-1-SUB-1", "refundAmount", "1.00", "refundType", "REFUNDRETURN"),
                Map.of("merchantNo", "SELLER-2", "orderId", "SUB-2",
                        "refundRequestId", "REFUND-1-SUB-2", "refundAmount", "2.00", "refundType", "REFUNDRETURN")),
                JsonUtils.parseArray(details, Map.class));
        assertEquals(PayRefundStatusEnum.SUCCESS.getStatus(), result.getStatus());
        assertEquals("PARENT-REFUND-1", result.getChannelRefundNo());
        assertEquals("REFUND-1", result.getOutRefundNo());
    }

    @ParameterizedTest
    @ValueSource(strings = {"merchantNo", "orderId", "refundRequestId", "refundAmount", "status"})
    void unifiedRefund_successWithMismatchedChildCannotComplete(String field) {
        Map<String, Object> response = success();
        Map<String, Object> child = children(response).get(0);
        child.put(field, "refundAmount".equals(field) ? "0.99" : "OTHER");

        assertThrows(IllegalArgumentException.class, () -> client(sdk(response)).doUnifiedRefund(request()));
    }

    @Test
    void unifiedRefund_parentSuccessWithoutAllChildrenCannotComplete() {
        Map<String, Object> response = success();
        response.put("subRefundOrderDTOs", List.of(children(response).get(0)));

        assertThrows(IllegalArgumentException.class, () -> client(sdk(response)).doUnifiedRefund(request()));
    }

    @Test
    void unifiedRefund_processingRetainsParentRequestNumber() {
        var result = client(sdk(Map.of("code", "OPR00000", "status", "PROCESSING",
                "parentUniqueRefundNo", "PARENT-REFUND-1"))).doUnifiedRefund(request());

        assertEquals(PayRefundStatusEnum.WAITING.getStatus(), result.getStatus());
        assertEquals("PARENT-REFUND-1", result.getChannelRefundNo());
        assertEquals("REFUND-1", result.getOutRefundNo());
    }

    @Test
    void unifiedRefund_rejectsAllocationTotalMismatchBeforeSending() {
        YopClient sdk = sdk(success());
        var request = request().setRefundPrice(301);

        assertThrows(IllegalArgumentException.class, () -> client(sdk).doUnifiedRefund(request));
        verifyNoInteractions(sdk);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void getCombineRefund_queriesFrozenParentIdWithoutCollectorAndVerifiesChildren(boolean encodedChildren) {
        Map<String, Object> response = success();
        if (encodedChildren) {
            response.put("subRefundOrderDTOs", JsonUtils.toJsonString(response.get("subRefundOrderDTOs")));
        }
        YopClient sdk = sdk(response);
        var request = request();
        var result = client(sdk).getCombineRefund("COMBINE-1", "REFUND-1", "ORIGINAL-PARENT", 300,
                request.getFundAllocation());

        var captured = ArgumentCaptor.forClass(YopRequest.class);
        verify(sdk).request(captured.capture());
        assertEquals("GET", captured.getValue().getHttpMethod());
        assertEquals("/rest/v1.0/trade/refund/combine-query", captured.getValue().getApiUri());
        assertTrue(captured.getValue().getParameters().containsEntry("orderId", "COMBINE-1"));
        assertTrue(captured.getValue().getParameters().containsEntry("refundRequestId", "REFUND-1"));
        assertTrue(captured.getValue().getParameters().containsEntry("parentMerchantNo", "ORIGINAL-PARENT"));
        assertFalse(captured.getValue().getParameters().containsKey("merchantNo"));
        assertEquals(PayRefundStatusEnum.SUCCESS.getStatus(), result.getStatus());
        assertEquals(java.time.LocalDateTime.of(2026, 12, 3, 12, 0), result.getSuccessTime());
    }

    @Test
    void getCombineRefund_stringEncodedChildrenStillRejectMismatchedAmount() {
        Map<String, Object> response = success();
        children(response).get(0).put("refundAmount", "0.99");
        response.put("subRefundOrderDTOs", JsonUtils.toJsonString(response.get("subRefundOrderDTOs")));

        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> client(sdk(response)).getCombineRefund("COMBINE-1", "REFUND-1", "ORIGINAL-PARENT",
                        300, request().getFundAllocation()));

        assertTrue(error.getMessage().contains("金额"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "{}", "null", "[]", "[1]", "[{}]"})
    void getCombineRefund_invalidStringEncodedChildrenCannotComplete(String children) {
        Map<String, Object> response = success();
        response.put("subRefundOrderDTOs", children);

        assertThrows(IllegalArgumentException.class,
                () -> client(sdk(response)).getCombineRefund("COMBINE-1", "REFUND-1", "ORIGINAL-PARENT",
                        300, request().getFundAllocation()));
    }

    private PayRefundUnifiedReqDTO request() {
        return new PayRefundUnifiedReqDTO().setCombinedOrder(true).setOutTradeNo("COMBINE-1")
                .setUniqueOrderNo("IGNORED-CHANNEL-ORDER").setParentMerchantNo("ORIGINAL-PARENT")
                .setOutRefundNo("REFUND-1").setRefundPrice(300).setPayPrice(1000).setReason("退货")
                .setNotifyUrl("https://platform.test/pay/refund")
                .setFundAllocation(List.of(allocation("SELLER-1", "SUB-1", 100), allocation("SELLER-2", "SUB-2", 200)));
    }

    @Test
    void retryLookupRequiresExplicitNotFoundOrVerifiedExistingRefund() {
        assertTrue(client(sdk(Map.of("code", "OPR15104"))).findExistingCombineRefund(request()).isEmpty());
        var error = mock(com.yeepay.yop.sdk.exception.YopServiceException.class);
        when(error.getErrorCode()).thenReturn("40044");
        when(error.getSubErrorCode()).thenReturn("OPR15104");
        var sdk = mock(YopClient.class);
        when(sdk.request(any(YopRequest.class))).thenThrow(error);
        assertTrue(client(sdk).findExistingCombineRefund(request()).isEmpty());
        assertTrue(client(sdk(success())).findExistingCombineRefund(request()).isPresent());
        assertThrows(IllegalArgumentException.class, () ->
                client(sdk(Map.of("code", "OPR99999"))).findExistingCombineRefund(request()));
        assertThrows(IllegalArgumentException.class, () ->
                client(sdk(Map.of("code", "OPR00000", "status", "PROCESSING"))).findExistingCombineRefund(request()));
    }

    private PayRefundFundAllocationDTO allocation(String merchantNo, String orderId, int amount) {
        return new PayRefundFundAllocationDTO().setMerchantNo(merchantNo).setOrderId(orderId)
                .setRefundRequestId("REFUND-1-" + orderId).setAmount(amount)
                .setDivideDetailNo("MUST-NOT-RETURN").setLedgerNo("MUST-NOT-RETURN");
    }

    private Map<String, Object> success() {
        return new LinkedHashMap<>(Map.of("code", "OPR00000", "status", "SUCCESS",
                "orderId", "COMBINE-1", "refundRequestId", "REFUND-1", "parentMerchantNo", "ORIGINAL-PARENT",
                "parentUniqueRefundNo", "PARENT-REFUND-1", "subRefundOrderDTOs", List.of(
                        child("SELLER-1", "SUB-1", "1.00"), child("SELLER-2", "SUB-2", "2.00"))));
    }

    private Map<String, Object> child(String merchantNo, String orderId, String amount) {
        return new LinkedHashMap<>(Map.of("code", "OPR00000", "status", "SUCCESS",
                "parentMerchantNo", "ORIGINAL-PARENT", "merchantNo", merchantNo, "orderId", orderId,
                "refundRequestId", "REFUND-1-" + orderId, "refundAmount", amount,
                "uniqueRefundNo", "YOP-" + orderId, "refundSuccessDate", "2026-12-03 12:00:00"));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> children(Map<String, Object> response) {
        return (List<Map<String, Object>>) response.get("subRefundOrderDTOs");
    }

    private YopClient sdk(Map<String, Object> result) {
        YopClient sdk = mock(YopClient.class);
        YopResponse response = new YopResponse();
        response.setResult(result);
        when(sdk.request(any(YopRequest.class))).thenReturn(response);
        return sdk;
    }

    private YeepayPayClient client(YopClient sdk) {
        YeepayPayClient client = new YeepayPayClient(1L, new YeepayPayClientConfig()
                .setAppKey("test-app").setPrivateKey(privateKey).setMaxRetries(0)
                .setParentMerchantNo("CHANGED-PARENT").setCollectionMerchantNo("CHANGED-COLLECTOR"));
        ReflectionTestUtils.setField(client, "yopClient", sdk);
        return client;
    }
}
