package cn.iocoder.yudao.module.trade.framework.logistics.returnshipment;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.api.merchant.ProductMerchantApi;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfLogisticsClient;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfOpenApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SfReturnShipmentProviderTest {

    @ParameterizedTest
    @ValueSource(ints = {2, 247})
    void createRequestsCourierPickupAtTheSelectedTime(int product) {
        var provider = new SfReturnShipmentProvider();
        var accounts = mock(TradeLogisticsAccountMapper.class);
        var api = mock(SfOpenApiClient.class);
        var merchants = mock(ProductMerchantApi.class);
        ReflectionTestUtils.setField(provider, "accountMapper", accounts);
        ReflectionTestUtils.setField(provider, "openApiClient", api);
        ReflectionTestUtils.setField(provider, "productMerchantApi", merchants);
        ReflectionTestUtils.setField(provider, "apiServiceCode", SfLogisticsClient.CREATE_ORDER);
        var account = new TradeLogisticsAccountDO().setStatus(0);
        when(accounts.selectById(1L)).thenReturn(account);
        when(merchants.getAvailableNames(List.of(77L)))
                .thenReturn(CommonResult.success(Map.of(77L, "测试商家")));
        var request = ArgumentCaptor.forClass(JsonNode.class);
        when(api.invoke(eq(account), eq(SfLogisticsClient.CREATE_ORDER), request.capture()))
                .thenReturn(JsonNodeFactory.instance.objectNode().put("waybillNo", "SF001"));

        var result = provider.create(new AfterSaleReturnShipmentDO().setAccountId(1L).setMerchantId(77L)
                .setProviderOrderNo("RET-1").setMonthlyCard("CARD-1")
                .setFeePayer("MERCHANT").setServiceCode(String.valueOf(product))
                .setPickupMobile("13800000123")
                .setPackageWeight(BigDecimal.ONE).setAppointmentTime(LocalDateTime.of(2027, 1, 3, 16, 25)));

        assertThat(request.getValue().path("sendStartTm").asText()).isEqualTo("2027-01-03 16:25:00");
        assertThat(request.getValue().path("isDocall").intValue()).isOne();
        assertThat(request.getValue().path("extraInfoList")).hasSize(1);
        assertThat(request.getValue().path("extraInfoList").get(0).path("attrName").asText())
                .isEqualTo("pickupAppointEndTime");
        assertThat(request.getValue().path("extraInfoList").get(0).path("attrVal").asText())
                .isEqualTo("2027-01-03 18:25:00");
        assertThat(request.getValue().has("monthlyCard")).isFalse();
        assertThat(request.getValue().path("expressTypeId").intValue()).isEqualTo(product);
        assertThat(request.getValue().path("payMethod").intValue()).isEqualTo(2);
        assertThat(request.getValue().path("remark").asText()).isEqualTo("【测试商家】退换货");
        assertThat(result.status()).isEqualTo("PICKUP_PENDING");
        var routeRegistration = ArgumentCaptor.forClass(JsonNode.class);
        verify(api).invoke(eq(account), eq(SfLogisticsClient.REGISTER_ROUTE), routeRegistration.capture());
        assertThat(routeRegistration.getValue().path("type").asText()).isEqualTo("2");
        assertThat(routeRegistration.getValue().path("attributeNo").asText()).isEqualTo("SF001");
        assertThat(routeRegistration.getValue().path("checkPhoneNo").asText()).isEqualTo("0123");
        assertThat(routeRegistration.getValue().has("trackingNumber")).isFalse();
    }

    @Test
    void exchangePickupKeepsTheMonthlyCardOnlyInTheLocalSnapshot() {
        var provider = new SfReturnShipmentProvider();
        var account = new TradeLogisticsAccountDO();
        var shipment = new AfterSaleReturnShipmentDO().setProviderOrderNo("RET-EXCHANGE-1")
                .setServiceCode("2").setFeePayer("MERCHANT").setMonthlyCard("CARD-1")
                .setPackageWeight(BigDecimal.ONE);

        JsonNode request = ReflectionTestUtils.invokeMethod(provider, "buildRequest", account, shipment);

        assertThat(request.path("expressTypeId").intValue()).isEqualTo(2);
        assertThat(request.path("payMethod").intValue()).isEqualTo(2);
        assertThat(request.has("monthlyCard")).isFalse();
        assertThat(shipment.getMonthlyCard()).isEqualTo("CARD-1");
    }

    @Test
    void orderResultQueryDoesNotPretendToBeALogisticsRoute() {
        var provider = new SfReturnShipmentProvider();
        var accounts = mock(TradeLogisticsAccountMapper.class);
        var api = mock(SfOpenApiClient.class);
        ReflectionTestUtils.setField(provider, "accountMapper", accounts);
        ReflectionTestUtils.setField(provider, "openApiClient", api);
        var account = new TradeLogisticsAccountDO().setStatus(0);
        when(accounts.selectById(1L)).thenReturn(account);
        when(api.invoke(eq(account), eq(SfLogisticsClient.SEARCH_ORDER), org.mockito.ArgumentMatchers.any()))
                .thenReturn(JsonNodeFactory.instance.objectNode().put("filterResult", "2")
                        .put("waybillNo", "SF001"));

        var result = provider.query(new AfterSaleReturnShipmentDO().setAccountId(1L)
                .setProviderOrderNo("RET-1"));

        assertThat(result.waybillNo()).isEqualTo("SF001");
        assertThat(result.status()).isNull();
    }

    @Test
    void routeQueryMapsOfficialPickupRouteWithoutAnEventId() {
        var provider = new SfReturnShipmentProvider();
        var accounts = mock(TradeLogisticsAccountMapper.class);
        var api = mock(SfOpenApiClient.class);
        ReflectionTestUtils.setField(provider, "accountMapper", accounts);
        ReflectionTestUtils.setField(provider, "openApiClient", api);
        var account = new TradeLogisticsAccountDO().setStatus(0);
        when(accounts.selectById(1L)).thenReturn(account);
        var response = JsonNodeFactory.instance.objectNode();
        response.putArray("routeResps").addObject().put("mailNo", "SF001").putArray("routes").addObject()
                .put("opCode", "54").put("firstStatusName", "已揽收").put("remark", "顺丰速运 已收取快件，您的期待，我们定竭诚守护，不负所托。")
                .put("acceptAddress", "成都市").put("acceptTime", "2026-12-14 20:39:00");
        when(api.invoke(eq(account), eq(SfLogisticsClient.SEARCH_ROUTES), org.mockito.ArgumentMatchers.any()))
                .thenReturn(response);

        var traces = provider.queryTraces(new AfterSaleReturnShipmentDO().setAccountId(1L)
                .setProviderOrderNo("YD-RET-1-209-test").setWaybillNo("SF001")).traces();
        var query = ArgumentCaptor.forClass(JsonNode.class);
        verify(api).invoke(eq(account), eq(SfLogisticsClient.SEARCH_ROUTES), query.capture());
        assertThat(query.getValue().path("trackingType").asInt()).isEqualTo(2);
        assertThat(query.getValue().path("trackingNumber").path(0).asText()).isEqualTo("YD-RET-1-209-test");
        assertThat(query.getValue().has("checkPhoneNo")).isFalse();

        assertThat(traces).hasSize(1);
        assertThat(traces.get(0).status()).isEqualTo("PICKED_UP");
        assertThat(traces.get(0).description()).contains("已收取快件");
        assertThat(traces.get(0).location()).isEqualTo("成都市");
        assertThat(traces.get(0).occurredTime()).isEqualTo(LocalDateTime.of(2026, 12, 14, 20, 39));
        assertThat(traces.get(0).eventId()).isNotBlank();
    }

    @Test
    void retriesEmptyOrderQueryWithWaybillAndPhoneSuffixOnly() {
        var provider = new SfReturnShipmentProvider();
        var accounts = mock(TradeLogisticsAccountMapper.class);
        var api = mock(SfOpenApiClient.class);
        ReflectionTestUtils.setField(provider, "accountMapper", accounts);
        ReflectionTestUtils.setField(provider, "openApiClient", api);
        var account = new TradeLogisticsAccountDO().setStatus(0);
        when(accounts.selectById(1L)).thenReturn(account);
        var shipment = new AfterSaleReturnShipmentDO().setAccountId(1L).setProviderOrderNo("YD-RET-1-209-test")
                .setWaybillNo("SF001").setPickupMobile("13800000123").setWarehousePhone("13900001234");
        var empty = JsonNodeFactory.instance.objectNode();
        empty.putArray("routeResps").addObject().put("mailNo", "SF001").putNull("routes")
                .putArray("reasonCode").add("TEST_EMPTY");
        var response = JsonNodeFactory.instance.objectNode();
        var events = response.putArray("routeResps").addObject().put("mailNo", "SF001").putArray("routes");
        events.addObject().put("firstStatusName", "待揽收").put("opCode", "655").put("remark", "等待揽收");
        events.addObject().put("opCode", "54").put("remark", "已收件");
        var requests = ArgumentCaptor.forClass(JsonNode.class);
        when(api.invoke(eq(account), eq(SfLogisticsClient.SEARCH_ROUTES), requests.capture()))
                .thenReturn(empty, response);

        assertThat(provider.queryTraces(shipment).traces()).extracting(ReturnShipmentProvider.Trace::status)
                .containsExactly("PICKUP_PENDING", "PICKED_UP");
        assertThat(requests.getAllValues()).hasSize(2);
        var fallback = requests.getValue();
        assertThat(fallback.path("trackingType").asInt()).isOne();
        assertThat(fallback.path("trackingNumber").path(0).asText()).isEqualTo("SF001");
        assertThat(fallback.path("checkPhoneNo").asText()).isEqualTo("0123");
        assertThat(fallback.toString()).doesNotContain("13800000123", "13900001234");
        shipment.setProviderOrderNo(null).setPickupMobile(null);
        provider.queryTraces(shipment);
        assertThat(requests.getValue().path("checkPhoneNo").asText()).isEqualTo("1234");
        verify(api, times(3)).invoke(eq(account), eq(SfLogisticsClient.SEARCH_ROUTES), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void pendingCodeDoesNotImplyPickupWhenStatusNameIsMissing() {
        assertThat(SfReturnRouteStatus.resolve(null, "655")).isEqualTo("PICKUP_PENDING");
        assertThat(SfReturnRouteStatus.resolve("待揽收", "54")).isEqualTo("PICKUP_PENDING");
    }

    @Test
    void bothEmptyQueriesReportOnlyModesAndReasonCodes() {
        var provider = new SfReturnShipmentProvider();
        var accounts = mock(TradeLogisticsAccountMapper.class);
        var api = mock(SfOpenApiClient.class);
        ReflectionTestUtils.setField(provider, "accountMapper", accounts);
        ReflectionTestUtils.setField(provider, "openApiClient", api);
        var account = new TradeLogisticsAccountDO().setStatus(0);
        when(accounts.selectById(1L)).thenReturn(account);
        var empty = JsonNodeFactory.instance.objectNode();
        var group = empty.putArray("routeResps").addObject().put("mailNo", "SF001").put("reasonRemark", "PRIVATE");
        group.putArray("reasonCode").add("TEST_EMPTY");
        when(api.invoke(eq(account), eq(SfLogisticsClient.SEARCH_ROUTES), org.mockito.ArgumentMatchers.any()))
                .thenReturn(empty, JsonNodeFactory.instance.textNode(empty.toString()));
        var result = provider.queryTraces(new AfterSaleReturnShipmentDO().setAccountId(1L).setWaybillNo("SF001")
                .setProviderOrderNo("YD-RET-1-209-test").setPickupMobile("13800000123"));
        assertThat(result.traces()).isEmpty();
        assertThat(result.emptyReason()).contains("客户订单号", "运单号+电话校验", "TEST_EMPTY")
                .doesNotContain("PRIVATE", "0123", "SF001");
    }

    @Test
    void distinguishesEmptyRoutesFromUnknownPayloadAndMismatchedWaybill() {
        var provider = new SfReturnShipmentProvider();
        var accounts = mock(TradeLogisticsAccountMapper.class);
        var api = mock(SfOpenApiClient.class);
        ReflectionTestUtils.setField(provider, "accountMapper", accounts);
        ReflectionTestUtils.setField(provider, "openApiClient", api);
        var account = new TradeLogisticsAccountDO().setStatus(0);
        when(accounts.selectById(1L)).thenReturn(account);
        var shipment = new AfterSaleReturnShipmentDO().setAccountId(1L).setWaybillNo("SF001");
        var empty = JsonNodeFactory.instance.objectNode();
        empty.putArray("routeResps").addObject().put("mailNo", "SF001").putArray("routes");
        var wrong = JsonNodeFactory.instance.objectNode();
        wrong.putArray("routeResps").addObject().put("mailNo", "SF002").putArray("routes").addObject()
                .put("remark", "已揽收");
        when(api.invoke(eq(account), eq(SfLogisticsClient.SEARCH_ROUTES), org.mockito.ArgumentMatchers.any()))
                .thenReturn(empty, JsonNodeFactory.instance.objectNode().put("unexpected", true), wrong);

        assertThat(provider.queryTraces(shipment).traces()).isEmpty();
        assertThatThrownBy(() -> provider.queryTraces(shipment)).hasMessageContaining("无法识别");
        assertThatThrownBy(() -> provider.queryTraces(shipment)).hasMessageContaining("运单不一致");
    }

}
