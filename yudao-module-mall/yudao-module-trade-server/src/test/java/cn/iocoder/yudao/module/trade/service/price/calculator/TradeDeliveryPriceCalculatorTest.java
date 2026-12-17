package cn.iocoder.yudao.module.trade.service.price.calculator;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.member.api.address.MemberAddressApi;
import cn.iocoder.yudao.module.member.api.address.dto.MemberAddressRespDTO;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import cn.iocoder.yudao.module.trade.service.logistics.MerchantShippingCardService;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.service.config.TradeConfigService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressTemplateService;
import cn.iocoder.yudao.module.trade.service.delivery.bo.DeliveryExpressTemplateRespBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateReqBO;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.PRICE_CALCULATE_DELIVERY_AREA_UNSUPPORTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TradeDeliveryPriceCalculatorTest {

    @Test
    void calculate_regionalChargeBoAppliesFee() {
        TradeDeliveryPriceCalculator calculator = newCalculator(650102,
                Map.of(10L, templateBO(new DeliveryExpressTemplateRespBO.Charge()
                        .setStartCount(1D).setStartPrice(1200).setExtraCount(1D).setExtraPrice(0), null)));
        TradePriceCalculateReqBO param = new TradePriceCalculateReqBO()
                .setUserId(2L).setAddressId(1L).setDeliveryType(DeliveryTypeEnum.EXPRESS.getType());
        TradePriceCalculateRespBO result = priceResult(10L);

        calculator.calculate(param, result);

        assertThat(result.getPrice().getDeliveryPrice()).isEqualTo(1200);
        assertThat(result.getItems().get(0).getDeliveryPrice()).isEqualTo(1200);
    }

    @Test
    void calculate_countryFreeBoLeavesDeliveryPriceZero() {
        TradeDeliveryPriceCalculator calculator = newCalculator(110105,
                Map.of(10L, templateBO(null, new DeliveryExpressTemplateRespBO.Free()
                        .setFreePrice(0).setFreeCount(0))));
        TradePriceCalculateReqBO param = new TradePriceCalculateReqBO()
                .setUserId(2L).setAddressId(1L).setDeliveryType(DeliveryTypeEnum.EXPRESS.getType());
        TradePriceCalculateRespBO result = priceResult(10L);

        calculator.calculate(param, result);

        assertThat(result.getPrice().getDeliveryPrice()).isZero();
        assertThat(result.getItems().get(0).getDeliveryPrice()).isZero();
    }

    @Test
    void calculate_mixedMatchedTemplatesThrowsInsteadOfSkippingUnmatchedItem() {
        MemberAddressApi addressApi = mock(MemberAddressApi.class);
        DeliveryExpressTemplateService templateService = mock(DeliveryExpressTemplateService.class);
        TradeConfigService configService = mock(TradeConfigService.class);
        when(addressApi.getAddress(1L, 2L)).thenReturn(CommonResult.success(
                new MemberAddressRespDTO().setAreaId(650102)));
        when(configService.getTradeConfig()).thenReturn(null);
        when(templateService.getExpressTemplateMapByIdsAndArea(anyCollection(), eq(650102)))
                .thenReturn(Map.of(10L, new DeliveryExpressTemplateRespBO()
                        .setChargeMode(1)
                        .setCharge(new DeliveryExpressTemplateRespBO.Charge()
                                .setStartCount(1D).setStartPrice(100).setExtraCount(1D).setExtraPrice(0))));

        TradeDeliveryPriceCalculator calculator = new TradeDeliveryPriceCalculator();
        attachOrigins(calculator, templateService);
        ReflectionTestUtils.setField(calculator, "addressApi", addressApi);
        ReflectionTestUtils.setField(calculator, "deliveryExpressTemplateService", templateService);
        ReflectionTestUtils.setField(calculator, "tradeConfigService", configService);

        TradePriceCalculateReqBO param = new TradePriceCalculateReqBO()
                .setUserId(2L).setAddressId(1L).setDeliveryType(DeliveryTypeEnum.EXPRESS.getType());
        TradePriceCalculateRespBO result = new TradePriceCalculateRespBO()
                .setFreeDelivery(false)
                .setPrice(new TradePriceCalculateRespBO.Price())
                .setItems(List.of(orderItem(10L), orderItem(20L)));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> calculator.calculate(param, result));

        assertThat(exception.getCode()).isEqualTo(PRICE_CALCULATE_DELIVERY_AREA_UNSUPPORTED.getCode());
    }

    @Test
    void calculate_rejectsAnotherMerchantsTemplate() {
        TradeDeliveryPriceCalculator calculator = newCalculator(650102,
                Map.of(10L, templateBO(new DeliveryExpressTemplateRespBO.Charge()
                        .setStartCount(1D).setStartPrice(1200).setExtraCount(1D).setExtraPrice(0), null)));
        TradePriceCalculateReqBO param = new TradePriceCalculateReqBO()
                .setUserId(2L).setAddressId(1L).setDeliveryType(DeliveryTypeEnum.EXPRESS.getType());
        TradePriceCalculateRespBO result = priceResult(10L);
        result.getItems().get(0).setMerchantId(1L);
        result.setItems(new java.util.ArrayList<>(result.getItems()));
        result.getItems().add(orderItem(10L).setMerchantId(2L));

        assertThat(assertThrows(ServiceException.class, () -> calculator.calculate(param, result)))
                .hasMessageContaining("商品运费模板与商家不匹配");
    }

    @Test
    void freeThresholdUsesEachOriginAndFreeParcelsStillReportTheirCity() {
        var rule = templateBO(new DeliveryExpressTemplateRespBO.Charge()
                .setStartCount(1D).setStartPrice(500).setExtraCount(1D).setExtraPrice(0), null);
        var calculator = newCalculator(650102, Map.of(10L, rule, 11L, rule));
        TradeConfigService config = mock(TradeConfigService.class);
        when(config.getTradeConfig()).thenReturn(new TradeConfigDO().setDeliveryExpressFreeEnabled(true)
                .setDeliveryExpressFreePrice(1500));
        ReflectionTestUtils.setField(calculator, "tradeConfigService", config);
        var result = priceResult(10L).setItems(List.of(orderItem(10L), orderItem(10L), orderItem(11L)));
        var request = new TradePriceCalculateReqBO().setUserId(2L).setAddressId(1L)
                .setDeliveryType(DeliveryTypeEnum.EXPRESS.getType());
        calculator.calculate(request, result);
        assertThat(result.getItems()).extracting(TradePriceCalculateRespBO.OrderItem::getDeliveryPrice)
                .containsExactly(0, 0, 500);
        assertThat(result.getItems()).extracting(TradePriceCalculateRespBO.OrderItem::getSenderCity)
                .containsExactly("成都", "成都", "上海");
        assertThat(result.getPrice().getDeliveryPrice()).isEqualTo(500);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void uncoveredDestinationRejectsBothPromotionAndThresholdFreeOrders(boolean promotionFree) {
        var calculator = newCalculator(650102, Map.of());
        TradeConfigService config = mock(TradeConfigService.class);
        when(config.getTradeConfig()).thenReturn(new TradeConfigDO().setDeliveryExpressFreeEnabled(true)
                .setDeliveryExpressFreePrice(1));
        ReflectionTestUtils.setField(calculator, "tradeConfigService", config);
        var request = new TradePriceCalculateReqBO().setUserId(2L).setAddressId(1L)
                .setDeliveryType(DeliveryTypeEnum.EXPRESS.getType());
        var error = assertThrows(ServiceException.class, () -> calculator.calculate(request,
                priceResult(10L).setFreeDelivery(promotionFree)));
        assertThat(error.getCode()).isEqualTo(PRICE_CALCULATE_DELIVERY_AREA_UNSUPPORTED.getCode());
    }

    @Test
    void calculate_uncoveredAddressReturnsActionableMessage() {
        var calculator = newCalculator(810000, Map.of());
        var request = new TradePriceCalculateReqBO().setUserId(2L).setAddressId(1L)
                .setDeliveryType(DeliveryTypeEnum.EXPRESS.getType());

        var error = assertThrows(ServiceException.class, () -> calculator.calculate(request, priceResult(10L)));

        assertThat(error.getCode()).isEqualTo(1011003007);
        assertThat(error.getMessage()).isEqualTo("当前订单暂不支持配送至该地区，请更换收货地址");
    }

    @Test
    void calculate_unmetFreeThresholdWithoutChargeIsNotAnUnsupportedArea() {
        var calculator = newCalculator(110105, Map.of(10L, templateBO(null,
                new DeliveryExpressTemplateRespBO.Free().setFreePrice(10000).setFreeCount(10))));
        var request = new TradePriceCalculateReqBO().setUserId(2L).setAddressId(1L)
                .setDeliveryType(DeliveryTypeEnum.EXPRESS.getType());

        var error = assertThrows(ServiceException.class, () -> calculator.calculate(request, priceResult(10L)));

        assertThat(error.getCode()).isEqualTo(1011003008);
    }

    @Test
    void legacySharedTemplateUsesTheMerchantsOnlyShippingCard() {
        var calculator = new TradeDeliveryPriceCalculator();
        var templates = mock(DeliveryExpressTemplateService.class);
        when(templates.getDeliveryExpressTemplateList(anyCollection()))
                .thenReturn(List.of(new DeliveryExpressTemplateDO().setId(10L)));
        ReflectionTestUtils.setField(calculator, "deliveryExpressTemplateService", templates);
        var cards = mock(MerchantShippingCardService.class);
        var card = new MerchantShippingCardDO().setId(3L).setMerchantId(1L).setStatus("PENDING");
        when(cards.requireForUse(1L, null)).thenReturn(card);
        ReflectionTestUtils.setField(calculator, "shippingCardService", cards);
        var result = priceResult(10L);
        calculator.calculate(new TradePriceCalculateReqBO().setDeliveryType(DeliveryTypeEnum.EXPRESS.getType()), result);
        assertThat(result.getItems().get(0).getShippingCard()).isSameAs(card);
    }

    @Test
    void newAndExistingMerchantTemplatesKeepTheirOwnRatesWhenUsingTheSameCard() {
        var existingRule = templateBO(new DeliveryExpressTemplateRespBO.Charge()
                .setStartCount(1D).setStartPrice(500).setExtraCount(1D).setExtraPrice(100), null);
        var newRule = templateBO(new DeliveryExpressTemplateRespBO.Charge()
                .setStartCount(1D).setStartPrice(800).setExtraCount(1D).setExtraPrice(200), null);
        var calculator = newCalculator(650102, Map.of(17L, existingRule, 20L, newRule));
        var templates = (DeliveryExpressTemplateService) ReflectionTestUtils.getField(calculator, "deliveryExpressTemplateService");
        var cards = (MerchantShippingCardService) ReflectionTestUtils.getField(calculator, "shippingCardService");
        when(templates.getDeliveryExpressTemplateList(anyCollection())).thenReturn(List.of(
                new DeliveryExpressTemplateDO().setId(17L).setMerchantId(6L).setBillingCardId(4L),
                new DeliveryExpressTemplateDO().setId(20L).setMerchantId(6L).setBillingCardId(4L)));
        when(cards.requireForUse(6L, 4L)).thenReturn(new MerchantShippingCardDO().setId(4L).setSenderCity("乐山"));
        var result = priceResult(17L).setItems(List.of(
                orderItem(17L).setMerchantId(6L), orderItem(20L).setMerchantId(6L).setCount(2)));

        calculator.calculate(new TradePriceCalculateReqBO().setUserId(2L).setAddressId(1L)
                .setDeliveryType(DeliveryTypeEnum.EXPRESS.getType()), result);

        assertThat(result.getItems()).extracting(TradePriceCalculateRespBO.OrderItem::getDeliveryPrice)
                .containsExactly(500, 1000);
        assertThat(result.getItems()).extracting(TradePriceCalculateRespBO.OrderItem::getShippingOriginId)
                .containsExactly(4L, 4L);
        assertThat(result.getPrice().getDeliveryPrice()).isEqualTo(1500);
    }

    @Test
    void sharedLegacyTemplateChargesEachMerchantAndKeepsItsOrigin() {
        var rule = templateBO(new DeliveryExpressTemplateRespBO.Charge()
                .setStartCount(1D).setStartPrice(500).setExtraCount(1D).setExtraPrice(100),
                new DeliveryExpressTemplateRespBO.Free().setFreeCount(2).setFreePrice(0));
        var calculator = newCalculator(650102, Map.of(10L, rule));
        var templates = (DeliveryExpressTemplateService) ReflectionTestUtils.getField(calculator, "deliveryExpressTemplateService");
        var cards = (MerchantShippingCardService) ReflectionTestUtils.getField(calculator, "shippingCardService");
        when(templates.getDeliveryExpressTemplateList(anyCollection()))
                .thenReturn(List.of(new DeliveryExpressTemplateDO().setId(10L)));
        when(cards.requireForUse(1L, null)).thenReturn(new MerchantShippingCardDO().setId(3L));
        when(cards.requireForUse(2L, null)).thenReturn(new MerchantShippingCardDO().setId(4L));
        var result = priceResult(10L).setItems(List.of(orderItem(10L), orderItem(10L).setMerchantId(2L)));
        calculator.calculate(new TradePriceCalculateReqBO().setUserId(2L).setAddressId(1L)
                .setDeliveryType(DeliveryTypeEnum.EXPRESS.getType()), result);

        assertThat(result.getItems()).extracting(TradePriceCalculateRespBO.OrderItem::getShippingOriginId)
                .containsExactly(3L, 4L);
        assertThat(result.getItems()).extracting(TradePriceCalculateRespBO.OrderItem::getDeliveryPrice)
                .containsExactly(500, 500);
        assertThat(result.getPrice().getDeliveryPrice()).isEqualTo(1000);
    }

    @Test
    void missingTemplateReportsHowToRestoreCheckout() {
        var calculator = new TradeDeliveryPriceCalculator();
        ReflectionTestUtils.setField(calculator, "deliveryExpressTemplateService", mock(DeliveryExpressTemplateService.class));
        var error = assertThrows(ServiceException.class, () -> calculator.calculate(new TradePriceCalculateReqBO()
                .setDeliveryType(DeliveryTypeEnum.EXPRESS.getType()), priceResult(10L)));
        assertThat(error).hasMessageContaining("在商品中选择运费模板");
    }

    @ParameterizedTest
    @CsvSource({
            "2,1.10,3,3.30,1.00,500", // 恰好等于首重
            "3,0.10,3,0.10,0.10,700", // 整两个续费单位
            "2,1.11,3,3.30,1.00,600", // 略超首重，计一次续费
            "1,0,3,1,1,700"          // 按件计费不受重量影响
    })
    void calculate_decimalShippingBoundaries(int mode, double unit, int count, double first,
                                             double extra, int expected) {
        var charge = new DeliveryExpressTemplateRespBO.Charge().setStartCount(first).setStartPrice(500)
                .setExtraCount(extra).setExtraPrice(100);
        var calculator = newCalculator(650102, Map.of(10L, templateBO(charge, null).setChargeMode(mode)));
        var result = priceResult(10L);
        result.getItems().get(0).setWeight(unit).setVolume(unit).setCount(count);
        calculator.calculate(new TradePriceCalculateReqBO().setUserId(2L).setAddressId(1L)
                .setDeliveryType(DeliveryTypeEnum.EXPRESS.getType()), result);
        assertThat(result.getPrice().getDeliveryPrice()).isEqualTo(expected);
    }

    private static TradeDeliveryPriceCalculator newCalculator(Integer areaId,
                                                               Map<Long, DeliveryExpressTemplateRespBO> templates) {
        MemberAddressApi addressApi = mock(MemberAddressApi.class);
        DeliveryExpressTemplateService templateService = mock(DeliveryExpressTemplateService.class);
        TradeConfigService configService = mock(TradeConfigService.class);
        when(addressApi.getAddress(1L, 2L)).thenReturn(CommonResult.success(
                new MemberAddressRespDTO().setAreaId(areaId)));
        when(configService.getTradeConfig()).thenReturn(null);
        when(templateService.getExpressTemplateMapByIdsAndArea(anyCollection(), eq(areaId)))
                .thenReturn(templates);

        TradeDeliveryPriceCalculator calculator = new TradeDeliveryPriceCalculator();
        attachOrigins(calculator, templateService);
        ReflectionTestUtils.setField(calculator, "addressApi", addressApi);
        ReflectionTestUtils.setField(calculator, "deliveryExpressTemplateService", templateService);
        ReflectionTestUtils.setField(calculator, "tradeConfigService", configService);
        return calculator;
    }

    private static void attachOrigins(TradeDeliveryPriceCalculator calculator, DeliveryExpressTemplateService templates) {
        when(templates.getDeliveryExpressTemplateList(anyCollection())).thenAnswer(invocation -> {
            Collection<Long> ids = invocation.getArgument(0);
            return ids.stream().map(id -> new DeliveryExpressTemplateDO().setId(id).setMerchantId(1L).setBillingCardId(id)).toList();
        });
        var cards = mock(MerchantShippingCardService.class);
        when(cards.requireForUse(org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyLong()))
                .thenAnswer(invocation -> {
                    Long id = invocation.getArgument(1);
                    return new MerchantShippingCardDO().setId(id).setSenderCity(id == 10L ? "成都" : "上海");
                });
        ReflectionTestUtils.setField(calculator, "shippingCardService", cards);
    }

    private static DeliveryExpressTemplateRespBO templateBO(DeliveryExpressTemplateRespBO.Charge charge,
                                                             DeliveryExpressTemplateRespBO.Free free) {
        return new DeliveryExpressTemplateRespBO().setChargeMode(1).setCharge(charge).setFree(free);
    }

    private static TradePriceCalculateRespBO priceResult(Long templateId) {
        return new TradePriceCalculateRespBO()
                .setFreeDelivery(false)
                .setPrice(new TradePriceCalculateRespBO.Price())
                .setItems(List.of(orderItem(templateId)));
    }

    private static TradePriceCalculateRespBO.OrderItem orderItem(Long templateId) {
        return new TradePriceCalculateRespBO.OrderItem()
                .setMerchantId(1L)
                .setSelected(true)
                .setCount(1)
                .setPrice(1000)
                .setDiscountPrice(0)
                .setDeliveryPrice(0)
                .setCouponPrice(0)
                .setPointPrice(0)
                .setVipPrice(0)
                .setPayPrice(1000)
                .setDeliveryTemplateId(templateId)
                .setDeliveryTypes(List.of(DeliveryTypeEnum.EXPRESS.getType()));
    }

}
