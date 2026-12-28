package cn.iocoder.yudao.module.trade.controller.app.order;

import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderSubRespVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderPageReqVO;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import cn.iocoder.yudao.module.trade.service.order.TradeWechatShippingService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AppTradeOrderControllerTest {

    @Test
    void pageAndDetailShareDeadlineAndItemEligibility() {
        var service = mock(TradeOrderQueryService.class);
        var controller = new AppTradeOrderController();
        ReflectionTestUtils.setField(controller, "tradeOrderQueryService", service);
        ReflectionTestUtils.setField(controller, "tradeOrderUpdateService", mock(TradeOrderUpdateService.class));
        ReflectionTestUtils.setField(controller, "tradeWechatShippingService", mock(TradeWechatShippingService.class));
        ReflectionTestUtils.setField(controller, "tradeOrderProperties", new TradeOrderProperties().setPayExpireTime(Duration.ofHours(1)));
        var request = new AppTradeOrderPageReqVO();
        var now = LocalDateTime.now();
        var order = new TradeOrderDO().setId(1L).setStatus(30).setReceiveTime(now.minusDays(16));
        order.setCreateTime(now.minusDays(20));
        var items = List.of(new TradeOrderItemDO().setOrderId(1L).setAfterSaleStatus(0),
                new TradeOrderItemDO().setOrderId(1L).setAfterSaleStatus(10),
                new TradeOrderItemDO().setOrderId(1L).setAfterSaleStatus(20));
        when(service.getOrderPage(isNull(), same(request))).thenReturn(new PageResult<>(List.of(order), 1L));
        when(service.getOrder(null, 1L)).thenReturn(order);
        when(service.getOrderItemListByOrderId(anyCollection())).thenReturn(items);
        when(service.getOrderItemListByOrderId(1L)).thenReturn(items);

        var page = controller.getOrderPage(request).getCheckedData().getList().get(0);
        assertThat(page.getAfterSaleExpireTime()).isEqualTo(now.minusDays(1));
        assertThat(page.getItems()).allMatch(item -> !item.getCanApplyAfterSale());
        order.setAfterSaleReopenUntil(now.plusDays(7));
        var detail = controller.getOrderDetail(1L, false).getCheckedData();
        assertThat(detail.getAfterSaleExpireTime()).isEqualTo(now.plusDays(7));
        assertThat(detail.getItems()).extracting(item -> item.getCanApplyAfterSale()).containsExactly(true, false, false);
        assertThat(controller.getOrderPage(request).getCheckedData().getList().get(0).getItems())
                .extracting(item -> item.getCanApplyAfterSale()).containsExactly(true, false, false);

        order.setType(3);
        when(service.getCombinationStatuses(anyCollection())).thenReturn(Map.of(1L, 0));
        assertThat(controller.getOrderDetail(1L, false).getCheckedData().getItems()).allMatch(item -> !item.getCanApplyAfterSale());
    }

    @Test
    void testGetOrderPage_parcelNumbersBelongToWholeOrderBeforeFiltering() {
        var service = mock(TradeOrderQueryService.class);
        var controller = new AppTradeOrderController();
        ReflectionTestUtils.setField(controller, "tradeOrderQueryService", service);
        ReflectionTestUtils.setField(controller, "tradeWechatShippingService", mock(TradeWechatShippingService.class));
        var request = new AppTradeOrderPageReqVO();
        when(service.getOrderPage(isNull(), same(request))).thenReturn(new PageResult<>(List.of(
                new TradeOrderDO().setId(1L).setStatus(10),
                new TradeOrderDO().setId(2L).setStatus(10)), 2L));
        when(service.getOrderItemListByOrderId(anyCollection())).thenReturn(List.of(
                new TradeOrderItemDO().setId(101L).setOrderId(1L).setSubOrderId(11L).setSubOrderStatus(20),
                new TradeOrderItemDO().setId(102L).setOrderId(1L).setSubOrderId(12L).setSubOrderStatus(20),
                new TradeOrderItemDO().setId(103L).setOrderId(1L).setSubOrderId(13L).setSubOrderStatus(10),
                new TradeOrderItemDO().setId(104L).setOrderId(1L).setSubOrderId(14L).setSubOrderStatus(20),
                new TradeOrderItemDO().setId(105L).setOrderId(2L).setSubOrderId(21L).setSubOrderStatus(10)));
        when(service.getOrderSubListByOrderIds(anyCollection())).thenReturn(List.of(
                new TradeOrderSubDO().setId(13L).setOrderId(1L).setMerchantId(200L),
                new TradeOrderSubDO().setId(11L).setOrderId(1L).setMerchantId(100L)
                        .setBuyerRemark("请轻放").setMerchantRemark("内部打包要求"),
                new TradeOrderSubDO().setId(21L).setOrderId(2L).setMerchantId(100L),
                new TradeOrderSubDO().setId(14L).setOrderId(1L).setMerchantId(200L),
                new TradeOrderSubDO().setId(12L).setOrderId(1L).setMerchantId(100L)));

        var all = controller.getOrderPage(request).getData().getList();
        assertThat(all.get(0).getParcelCount()).isEqualTo(4);
        assertThat(cn.iocoder.yudao.framework.common.util.json.JsonUtils.toJsonString(all.get(0)))
                .contains("请轻放").doesNotContain("merchantRemark", "内部打包要求");
        assertThat(all.get(0).getSubOrders()).extracting(AppTradeOrderSubRespVO::getId)
                .containsExactly(11L, 12L, 13L, 14L);
        assertThat(all.get(0).getSubOrders()).extracting(AppTradeOrderSubRespVO::getParcelIndex)
                .containsExactly(1, 2, 3, 4);
        assertThat(all.get(1).getParcelCount()).isEqualTo(1);
        assertThat(all.get(1).getSubOrders()).extracting(AppTradeOrderSubRespVO::getParcelIndex)
                .containsExactly(1);

        request.setStatus(10);
        var pending = controller.getOrderPage(request).getData().getList();
        assertThat(pending.get(0).getParcelCount()).isEqualTo(4);
        assertThat(pending.get(0).getSubOrders()).extracting(AppTradeOrderSubRespVO::getId)
                .containsExactly(13L);
        assertThat(pending.get(0).getSubOrders()).extracting(AppTradeOrderSubRespVO::getParcelIndex)
                .containsExactly(3);
    }

    @Test
    void testFillParcelCarriers_mixedAndUnknownCarriers() {
        var service = mock(DeliveryExpressService.class);
        var controller = new AppTradeOrderController();
        ReflectionTestUtils.setField(controller, "deliveryExpressService", service);
        when(service.getDeliveryExpress(2L)).thenReturn(new DeliveryExpressDO().setId(2L).setName("中通"));
        var parcels = List.of(new AppTradeOrderSubRespVO().setLogisticsId(1L),
                new AppTradeOrderSubRespVO().setLogisticsId(2L), new AppTradeOrderSubRespVO().setLogisticsId(2L),
                new AppTradeOrderSubRespVO().setLogisticsId(3L), new AppTradeOrderSubRespVO());

        controller.fillParcelCarriers(parcels, new DeliveryExpressDO().setId(1L).setName("顺丰"));

        assertThat(parcels).extracting(AppTradeOrderSubRespVO::getLogisticsName)
                .containsExactly("顺丰", "中通", "中通", null, null);
        verify(service).getDeliveryExpress(2L);
        verify(service).getDeliveryExpress(3L);
        verifyNoMoreInteractions(service);
    }
}
