package cn.iocoder.yudao.module.trade.service.price.calculator;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.promotion.api.coupon.CouponApi;
import cn.iocoder.yudao.module.promotion.api.coupon.dto.CouponRespDTO;
import cn.iocoder.yudao.module.trade.service.price.bo.*;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderCreateReqVO;
import cn.iocoder.yudao.module.trade.convert.order.TradeOrderConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.*;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import static org.junit.jupiter.api.Assertions.*;
class TradeCouponPriceCalculatorTest {
 TradeCouponPriceCalculator calculator; CouponApi api;
 @BeforeEach void init(){calculator=new TradeCouponPriceCalculator();api=mock(CouponApi.class);ReflectionTestUtils.setField(calculator,"couponApi",api);}
 CouponRespDTO coupon(long id){return new CouponRespDTO().setId(id).setName("券").setCouponType(1).setCanStack(true).setStackLimit(2).setStackWithPromotion(true).setUsePrice(0).setProductScope(1).setDiscountType(1).setDiscountPrice(100).setValidStartTime(LocalDateTime.now().minusDays(1)).setValidEndTime(LocalDateTime.now().plusDays(1));}
 TradePriceCalculateRespBO result(){return new TradePriceCalculateRespBO().setType(0).setPrice(new TradePriceCalculateRespBO.Price()).setItems(new ArrayList<>(Collections.singletonList(new TradePriceCalculateRespBO.OrderItem().setSpuId(10L).setSkuId(20L).setCategoryId(1L).setSelected(true).setCount(1).setPrice(1000).setPayPrice(1000).setCouponPrice(0).setPointPrice(0).setDiscountPrice(0).setDeliveryPrice(0).setVipPrice(0)))).setPromotions(new ArrayList<>());}
 @Test void stacksAndDeduplicatesLegacyId(){when(api.getCouponListByUserId(anyLong(),anyInt())).thenReturn(CommonResult.success(Arrays.asList(coupon(1),coupon(2))));TradePriceCalculateRespBO r=result();calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L).setCouponId(1L).setCouponIds(Arrays.asList(1L,2L)),r);assertEquals(Arrays.asList(1L,2L),r.getEffectiveCouponIds());assertEquals(200,r.getPrice().getCouponPrice());assertEquals(800,r.getPrice().getPayPrice());}
 @Test void vetoReturnsExplicitReason(){CouponRespDTO c=coupon(2).setCanStack(false);when(api.getCouponListByUserId(anyLong(),anyInt())).thenReturn(CommonResult.success(Arrays.asList(coupon(1),c)));TradePriceCalculateRespBO r=result();assertThrows(RuntimeException.class,()->calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L).setCouponIds(Arrays.asList(1L,2L)),r));assertNotNull(r.getCouponExclusionReasons().get(2L));}
 @Test void settlementExplainsExclusionsAndConverterRetainsSelectedIds(){CouponRespDTO c=coupon(2).setCanStack(false);when(api.getCouponListByUserId(anyLong(),anyInt())).thenReturn(CommonResult.success(Arrays.asList(coupon(1),c)));TradePriceCalculateRespBO r=result();calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L).setCouponIds(Arrays.asList(1L,2L)).setStrictCouponSelection(false),r);assertEquals(Collections.singletonList(1L),r.getEffectiveCouponIds());assertNotNull(r.getCouponExclusionReasons().get(2L));
 cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderSettlementReqVO request=new cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderSettlementReqVO().setItems(Collections.emptyList()).setCouponIds(Arrays.asList(1L,2L));
 assertEquals(request.getCouponIds(),cn.iocoder.yudao.module.trade.convert.order.TradeOrderConvert.INSTANCE.convert(1L,request,Collections.emptyList()).getCouponIds());
 assertEquals(r.getEffectiveCouponIds(),cn.iocoder.yudao.module.trade.convert.order.TradeOrderConvert.INSTANCE.convert(r,null).getEffectiveCouponIds());
 }
 @Test void exchangeRequiresOneBoundSkuAndFullyDiscountsIt(){CouponRespDTO c=coupon(1).setCouponType(2).setExchangeSpuId(10L).setExchangeSkuId(20L);when(api.getCouponListByUserId(anyLong(),anyInt())).thenReturn(CommonResult.success(Collections.singletonList(c)));TradePriceCalculateRespBO r=result();calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L).setCouponId(1L),r);assertEquals(0,r.getPrice().getPayPrice());TradePriceCalculateRespBO wrong=result();wrong.getItems().get(0).setSkuId(21L);assertThrows(RuntimeException.class,()->calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L).setCouponId(1L),wrong));}

    @Test
    void generalCoupon_includeAndExcludeApplyOnlyToEligibleSpus() {
        for (int mode : List.of(2, 3)) {
            var coupon = generalCoupon(mode, mode == 2 ? 10L : 11L).setUsePrice(1000).setDiscountPrice(1300);
            when(api.getCouponListByUserId(1L, 1)).thenReturn(CommonResult.success(List.of(coupon)));
            var order = result();
            order.getItems().add(result().getItems().get(0).setSpuId(11L).setSkuId(21L));
            calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L).setCouponId(1L), order);
            assertEquals(List.of(1L), order.getEffectiveCouponIds());
            assertEquals(List.of(1000, 0), order.getItems().stream().map(i -> i.getCouponPrice()).toList());
            assertEquals(1000, order.getPrice().getPayPrice());
        }
    }

    @Test
    void generalCoupon_excludedSpuDoesNotMeetThresholdOrReceivePercentageDiscount() {
        var discount = generalCoupon(3, 11L).setDiscountType(2).setDiscountPercent(80);
        var tooExpensive = generalCoupon(2, 10L).setId(2L).setUsePrice(1500);
        when(api.getCouponListByUserId(1L, 1)).thenReturn(CommonResult.success(List.of(discount, tooExpensive)));
        var order = result();
        order.getItems().add(result().getItems().get(0).setSpuId(11L).setSkuId(21L));
        calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L).setCouponIds(List.of(1L, 2L))
                .setStrictCouponSelection(false), order);
        assertEquals(List.of(1L), order.getEffectiveCouponIds());
        assertFalse(order.getCoupons().get(1).getMatch());
        assertTrue(order.getCouponExclusionReasons().get(2L).contains("5.00"));
        assertEquals(List.of(200, 0), order.getItems().stream().map(i -> i.getCouponPrice()).toList());
    }

    @Test
    void generalCoupon_cannotBeForcedOntoIneligibleOrder() {
        for (var coupon : List.of(generalCoupon(2, 11L), generalCoupon(3, 10L),
                generalCoupon(3, 11L).setProductScopeValues(List.of()), generalCoupon(99, 11L))) {
            when(api.getCouponListByUserId(1L, 1)).thenReturn(CommonResult.success(List.of(coupon)));
            var request = new TradePriceCalculateReqBO().setUserId(1L).setCouponId(1L).setStrictCouponSelection(false);
            var quote = result();
            calculator.calculate(request, quote);
            assertFalse(quote.getCoupons().get(0).getMatch());
            assertTrue(quote.getEffectiveCouponIds().isEmpty());
            assertThrows(ServiceException.class,
                    () -> calculator.calculate(request.setStrictCouponSelection(true), result()));
        }
    }

    private CouponRespDTO generalCoupon(int mode, long spuId) {
        return coupon(1).setGeneralProductScope(mode).setProductScopeValues(List.of(spuId));
    }

    @Test
    void testCalculate_couponAvailabilityWithMemberDiscount() {
        CouponRespDTO exclusive = coupon(1).setDiscountPrice(1000).setStackWithPromotion(false);
        CouponRespDTO compatible = coupon(2).setDiscountPrice(1000);
        when(api.getCouponListByUserId(anyLong(), anyInt()))
                .thenReturn(CommonResult.success(List.of(exclusive, compatible)));
        TradePriceCalculateReqBO request = new TradePriceCalculateReqBO().setUserId(1L);
        TradePriceCalculateRespBO preview = memberDiscountOrder();
        calculator.calculate(request, preview);

        var coupons = preview.getCoupons();
        assertFalse(coupons.get(0).getMatch());
        assertTrue(coupons.get(1).getMatch());
        assertEquals(17424, preview.getPrice().getPayPrice());

        TradePriceCalculateRespBO selected = memberDiscountOrder();
        calculator.calculate(request.setCouponIds(List.of(1L, 2L)).setStrictCouponSelection(false), selected);
        assertNotNull(coupons.get(0).getMismatchReason());
        assertEquals(coupons.get(0).getMismatchReason(), selected.getCouponExclusionReasons().get(1L));
        assertEquals(List.of(2L), selected.getEffectiveCouponIds());
        assertEquals(1000, selected.getPrice().getCouponPrice());
        assertEquals(16424, selected.getPrice().getPayPrice());
    }

    private TradePriceCalculateRespBO memberDiscountOrder() {
        TradePriceCalculateRespBO order = result();
        var item = order.getItems().get(0).setPrice(19800).setVipPrice(2376);
        TradePriceCalculatorHelper.recountPayPrice(item);
        TradePriceCalculatorHelper.recountAllPrice(order);
        return order;
    }

    @Test
    void testSettlementAndCreate_useOnlyEffectiveScopedCoupon() {
        CouponRespDTO scoped = coupon(1).setProductScope(2).setProductScopeValues(List.of(10L));
        CouponRespDTO belowThreshold = coupon(2).setUsePrice(1500);
        CouponRespDTO wrongProduct = coupon(3).setProductScope(2).setProductScopeValues(List.of(99L));
        when(api.getCouponListByUserId(anyLong(), anyInt())).thenReturn(
                CommonResult.success(List.of(scoped, belowThreshold, wrongProduct)));
        TradePriceCalculateRespBO quote = result();
        calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L)
                .setCouponIds(List.of(1L, 2L, 3L)).setStrictCouponSelection(false), quote);
        var settlement = TradeOrderConvert.INSTANCE.convert(quote, null);
        assertEquals(List.of(1L), settlement.getEffectiveCouponIds());
        assertEquals(Set.of(2L, 3L), settlement.getCouponExclusionReasons().keySet());
        assertTrue(settlement.getCouponExclusionReasons().get(2L).contains("5.00"));
        assertTrue(settlement.getCouponExclusionReasons().get(3L).contains("匹配的商品"));
        assertEquals(100, settlement.getPrice().getCouponPrice());
        assertEquals(900, settlement.getPrice().getPayPrice());

        AppTradeOrderCreateReqVO request = new AppTradeOrderCreateReqVO();
        request.setItems(Collections.emptyList()).setCouponIds(settlement.getEffectiveCouponIds())
                .setCouponId(settlement.getEffectiveCouponIds().get(0));
        TradePriceCalculateRespBO created = result();
        calculator.calculate(TradeOrderConvert.INSTANCE.convert(1L, request, Collections.emptyList())
                .setStrictCouponSelection(true), created);
        TradeOrderDO order = TradeOrderConvert.INSTANCE.convert(1L, request, created);
        assertEquals(settlement.getEffectiveCouponIds(), order.getCouponIds());
        assertEquals(1L, order.getCouponId());
        assertEquals(settlement.getPrice().getCouponPrice(), order.getCouponPrice());
        assertEquals(settlement.getPrice().getPayPrice(), order.getPayPrice());
    }

    @Test
    void threeFullReductionCouponsUseIndependentThresholds() {
        List<CouponRespDTO> coupons = List.of(coupon(1), coupon(2), coupon(3));
        coupons.forEach(coupon -> coupon.setUsePrice(20000).setDiscountPrice(8000).setStackWithPromotion(false));
        when(api.getCouponListByUserId(anyLong(), anyInt())).thenReturn(CommonResult.success(coupons));
        for (boolean strict : List.of(false, true)) {
            var order = result();
            order.getItems().get(0).setPrice(26900).setPayPrice(26900);
            calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L).setCouponIds(List.of(1L, 2L, 3L))
                    .setStrictCouponSelection(strict), order);
            assertEquals(List.of(1L, 2L, 3L), order.getEffectiveCouponIds());
            assertEquals(24000, order.getPrice().getCouponPrice());
            assertEquals(2900, order.getPrice().getPayPrice());
        }
    }

    @Test
    void rejectsFourthCouponIncludingLegacyId() {
        var request = new TradePriceCalculateReqBO().setCouponId(1L).setCouponIds(List.of(2L, 3L, 4L));
        assertTrue(assertThrows(RuntimeException.class, () -> calculator.calculate(request, result()))
                .getMessage().contains("最多选择3张"));
    }

    @Test
    void originalPriceCouponUsesOnlyEligibleLinesForThresholdAndDiscount() {
        var original = coupon(1).setStackWithPromotion(false).setUsePrice(2000).setDiscountPrice(2300);
        var tooExpensive = coupon(2).setStackWithPromotion(false).setUsePrice(2100);
        when(api.getCouponListByUserId(anyLong(), anyInt())).thenReturn(CommonResult.success(List.of(original, tooExpensive)));
        var order = memberDiscountOrder();
        order.getItems().add(result().getItems().get(0).setSkuId(21L));
        var rewardOnly = result().getItems().get(0).setSkuId(22L);
        order.getItems().add(rewardOnly);
        TradePriceCalculatorHelper.addPromotion(order, rewardOnly, 10L, "满赠",
                cn.iocoder.yudao.module.promotion.enums.common.PromotionTypeEnum.REWARD_ACTIVITY.getType(), "赠积分", 0);
        calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L).setCouponIds(List.of(1L, 2L))
                .setStrictCouponSelection(false), order);
        assertEquals(List.of(1L), order.getEffectiveCouponIds());
        assertTrue(order.getCouponExclusionReasons().get(2L).contains("1.00"));
        assertEquals(List.of(0, 1000, 1000), order.getItems().stream().map(i -> i.getCouponPrice()).toList());
        assertTrue(order.getAllowPointStack());
    }

    @Test
    void fullDiscountDistributesRoundingWithoutNegativeLinePrices() {
        var order = result();
        var items = order.getItems();
        for (int i = 0; i < 3; i++) {
            items.add(result().getItems().get(0));
        }
        items.forEach(item -> item.setPrice(1).setPayPrice(1));
        when(api.getCouponListByUserId(anyLong(), anyInt())).thenReturn(CommonResult.success(
                List.of(coupon(1).setDiscountPrice(3), coupon(2).setDiscountPrice(100))));
        calculator.calculate(new TradePriceCalculateReqBO().setUserId(1L).setCouponIds(List.of(1L, 2L)), order);
        assertEquals(List.of(0, 0, 0, 0), items.stream().map(i -> i.getPayPrice()).toList());
        assertEquals(4, order.getPrice().getCouponPrice());
        assertEquals(0, order.getPrice().getPayPrice());
    }

    @Test
    void exchangeCouponsRedeemOneUnitEachBeforeFullReduction() {
        var early = coupon(2).setCouponType(2).setExchangeSpuId(10L).setExchangeSkuId(20L);
        var late = coupon(3).setCouponType(2).setExchangeSpuId(10L).setExchangeSkuId(20L)
                .setValidEndTime(LocalDateTime.now().plusDays(2));
        var reduction = coupon(1).setDiscountPrice(1200);
        when(api.getCouponListByUserId(anyLong(), anyInt())).thenReturn(CommonResult.success(List.of(reduction, late, early)));
        var order = result();
        order.getItems().get(0).setCount(2).setPayPrice(2000);
        order.getItems().add(result().getItems().get(0).setSkuId(99L));
        var request = new TradePriceCalculateReqBO().setUserId(1L).setCouponIds(List.of(1L, 3L, 2L));
        calculator.calculate(request, order);
        assertEquals(List.of(2L, 3L, 1L), order.getEffectiveCouponIds());
        assertEquals(List.of(2000, 1000), order.getItems().stream().map(i -> i.getCouponPrice()).toList());
        assertEquals(0, order.getPrice().getPayPrice());

        var oneUnit = result();
        calculator.calculate(request.setStrictCouponSelection(false), oneUnit);
        assertEquals(List.of(2L), oneUnit.getEffectiveCouponIds());
        assertTrue(oneUnit.getCouponExclusionReasons().get(3L).contains("件数不足"));
    }

    @Test
    void exchangeThresholdCountsOnlyOtherPurchasedProducts() {
        var exchange = coupon(1).setCouponType(2).setExchangeSpuId(10L).setExchangeSkuId(20L).setUsePrice(500);
        when(api.getCouponListByUserId(anyLong(), anyInt())).thenReturn(CommonResult.success(List.of(exchange)));
        var request = new TradePriceCalculateReqBO().setUserId(1L).setCouponId(1L).setStrictCouponSelection(false);
        var bare = result();
        calculator.calculate(request, bare);
        assertTrue(bare.getCouponExclusionReasons().get(1L).contains("5.00"));
        var mixed = result();
        mixed.getItems().add(result().getItems().get(0).setSpuId(11L).setSkuId(21L).setPrice(500).setPayPrice(500));
        calculator.calculate(request.setStrictCouponSelection(true), mixed);
        assertEquals(List.of(1L), mixed.getEffectiveCouponIds());
        assertEquals(500, mixed.getPrice().getPayPrice());
    }
}
