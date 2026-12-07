package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.system.api.social.SocialClientApi;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.OrderKey;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.Parcel;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.Result;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeWechatShippingTaskDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeWechatShippingTaskMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class TradeWechatShippingServiceTest {

    private final TradeWechatShippingService service = new TradeWechatShippingService();
    private final SocialClientApi social = mock(SocialClientApi.class);
    private final OrderKey orderKey = new OrderKey("wx-trade", null, null);
    private final TradeWechatShippingTaskDO task = new TradeWechatShippingTaskDO()
            .setAppId("app").setLogisticsType(1).setExpressCompany("SF").setTrackingNo("tracking")
            .setItemDesc("茶叶").setReceiverContact("189****1234");

    TradeWechatShippingServiceTest() {
        ReflectionTestUtils.setField(service, "socialClientApi", social);
    }

    @AfterEach
    void clearTenantContext() {
        TenantContextHolder.clear();
    }

    @Test
    void enqueue_defaultOffAndDoesNotGuardAlreadyDeliveredHistoricalData() {
        TenantContextHolder.setTenantId(7L);
        TradeOrderProperties properties = new TradeOrderProperties();
        TradeWechatShippingTaskMapper tasks = mock(TradeWechatShippingTaskMapper.class);
        ReflectionTestUtils.setField(service, "properties", properties);
        ReflectionTestUtils.setField(service, "taskMapper", tasks);
        TradeOrderDO order = new TradeOrderDO().setId(1L).setPayChannelCode("yeepay_wx_lite");

        service.enqueue(order, 5L, "SF", "tracking");
        verifyNoInteractions(tasks);

        properties.setYeepayWechatShippingAppIds(Map.of(7L, "app"));
        when(tasks.selectByOrderIds(List.of(1L))).thenReturn(List.of());
        assertThat(service.requiresReceiptVerification(order)).isFalse();
    }

    @Test
    void enqueue_freezesActualMerchantParcelsEvenWhileUploadsArePaused() {
        TenantContextHolder.setTenantId(7L);
        TradeOrderProperties properties = new TradeOrderProperties();
        properties.setYeepayWechatShippingAppIds(Map.of(7L, "app"));
        properties.setYeepayWechatShippingPaused(true);
        TradeWechatShippingTaskMapper tasks = mock(TradeWechatShippingTaskMapper.class);
        TradeOrderItemMapper items = mock(TradeOrderItemMapper.class);
        ReflectionTestUtils.setField(service, "properties", properties);
        ReflectionTestUtils.setField(service, "taskMapper", tasks);
        ReflectionTestUtils.setField(service, "itemMapper", items);
        TradeOrderDO order = new TradeOrderDO().setId(1L).setPayOrderId(10L).setPayChannelCode("yeepay_wx_lite")
                .setDeliveryType(DeliveryTypeEnum.EXPRESS.getType()).setReceiverMobile("18900001234");
        when(tasks.selectByOrderIds(List.of(1L))).thenReturn(List.of());
        when(items.selectListByOrderId(1L)).thenReturn(List.of(new TradeOrderItemDO().setSubOrderId(5L).setSpuName("茶叶"),
                new TradeOrderItemDO().setSubOrderId(6L).setSpuName("茶具")));

        service.enqueue(order, 5L, "SF", "tracking");

        verify(tasks).insert(argThat((TradeWechatShippingTaskDO row) ->
                row.getOrderId().equals(1L) && row.getSubOrderId().equals(5L) && row.getPayOrderId().equals(10L)
                        && row.getAppId().equals("app") && row.getStatus().equals("PENDING")
                        && row.getItemDesc().equals("茶叶") && row.getReceiverContact().equals("189****1234")
                        && row.getTrackingNo().equals("tracking")));
        assertThat(service.processPending()).isZero();
    }

    @Test
    void sync_recoversAcceptedRequestWithoutConsumingCorrectionOpportunity() {
        when(social.queryWxaShippingOrder(any())).thenReturn(CommonResult.success(
                response("payer", 2, true, "tracking")));

        assertThat(service.sync(task, "payer", orderKey, null, LocalDateTime.now())).isNull();

        verify(social).queryWxaShippingOrder(any());
        verify(social, never()).uploadWxaShippingOrder(any());
    }

    @Test
    void sync_existingDifferentParcelRequiresManualReview() {
        when(social.queryWxaShippingOrder(any())).thenReturn(CommonResult.success(
                response("payer", 2, true, "other-tracking")));

        assertThat(service.sync(task, "payer", orderKey, null, LocalDateTime.now()))
                .isEqualTo("SHIPPING_MISMATCH");

        verify(social, never()).uploadWxaShippingOrder(any());
    }

    @Test
    void sync_rejectsDifferentPayerBeforeUpload() {
        when(social.queryWxaShippingOrder(any())).thenReturn(CommonResult.success(
                response("other", 1, false, null)));

        assertThat(service.sync(task, "payer", orderKey, null, LocalDateTime.now()))
                .isEqualTo("PAYMENT_IDENTITY_MISMATCH");

        verify(social, never()).uploadWxaShippingOrder(any());
    }

    @Test
    void sync_looksUpBeforeUploadingPendingOrder() {
        when(social.queryWxaShippingOrder(any())).thenReturn(CommonResult.success(
                response("payer", 1, false, null)));
        when(social.uploadWxaShippingOrder(any())).thenReturn(CommonResult.success(Result.uploaded()));

        assertThat(service.sync(task, "payer", orderKey, null, LocalDateTime.now())).isNull();

        var calls = inOrder(social);
        calls.verify(social).queryWxaShippingOrder(any());
        calls.verify(social).uploadWxaShippingOrder(any());
    }

    @Test
    void receipt_acceptsOnlyWeChatConfirmedStates() {
        when(social.queryWxaShippingOrder(any())).thenReturn(
                CommonResult.success(response("payer", 2, true, "tracking")),
                CommonResult.success(response("payer", 6, true, "tracking")),
                CommonResult.success(response("other", 3, true, "tracking")));

        assertThat(service.isConfirmed("app", "payer", orderKey)).isFalse();
        assertThat(service.isConfirmed("app", "payer", orderKey)).isTrue();
        assertThat(service.isConfirmed("app", "payer", orderKey)).isFalse();
    }

    private Result response(String payer, int state, boolean shipped, String trackingNo) {
        return new Result(null, "wx-trade", null, null, null, payer, state, shipped ? 1 : null, shipped,
                shipped ? List.of(new Parcel("SF", trackingNo)) : List.of());
    }
}
