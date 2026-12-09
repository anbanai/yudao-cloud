package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.api.order.PayOrderApi;
import cn.iocoder.yudao.module.pay.api.order.dto.PayWechatShippingOrderRespDTO;
import cn.iocoder.yudao.module.system.api.social.SocialClientApi;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.OrderKey;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.Parcel;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.Result;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.ShippingParcel;
import cn.iocoder.yudao.module.system.api.social.dto.SocialWxaShippingOrderDTO.Upload;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeWechatShippingTaskDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeWechatShippingTaskMapper;
import cn.iocoder.yudao.module.trade.enums.delivery.DeliveryTypeEnum;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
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

        assertThat(service.sync(task, "payer", orderKey, null, 0, LocalDateTime.now())).isNull();

        verify(social).queryWxaShippingOrder(any());
        verify(social, never()).uploadWxaShippingOrder(any());
    }

    @Test
    void sync_existingDifferentParcelRequiresManualReview() {
        when(social.queryWxaShippingOrder(any())).thenReturn(CommonResult.success(
                response("payer", 2, true, "other-tracking")));

        assertThat(service.sync(task, "payer", orderKey, null, 0, LocalDateTime.now()))
                .isEqualTo("SHIPPING_MISMATCH");

        verify(social, never()).uploadWxaShippingOrder(any());
    }

    @Test
    void sync_rejectsDifferentPayerBeforeUpload() {
        when(social.queryWxaShippingOrder(any())).thenReturn(CommonResult.success(
                response("other", 1, false, null)));

        assertThat(service.sync(task, "payer", orderKey, null, 0, LocalDateTime.now()))
                .isEqualTo("PAYMENT_IDENTITY_MISMATCH");

        verify(social, never()).uploadWxaShippingOrder(any());
    }

    @Test
    void sync_looksUpBeforeUploadingPendingOrder() {
        when(social.queryWxaShippingOrder(any())).thenReturn(CommonResult.success(
                response("payer", 1, false, null)));
        when(social.uploadWxaShippingOrder(any())).thenReturn(CommonResult.success(Result.uploaded()));

        assertThat(service.sync(task, "payer", orderKey, null, 0, LocalDateTime.now())).isNull();

        var calls = inOrder(social);
        calls.verify(social).queryWxaShippingOrder(any());
        calls.verify(social).uploadWxaShippingOrder(any());
    }

    @Test
    void splitShipping_reportsAvailableParcelsAndRecoversAfterFinalUpload() {
        var subOrders = mock(TradeOrderSubMapper.class);
        var tasks = mock(TradeWechatShippingTaskMapper.class);
        ReflectionTestUtils.setField(service, "subMapper", subOrders);
        ReflectionTestUtils.setField(service, "taskMapper", tasks);
        task.setOrderId(8L).setPayOrderId(9L).setSubOrderId(1L);
        var second = new TradeWechatShippingTaskDO().setOrderId(8L).setPayOrderId(9L).setSubOrderId(2L)
                .setAppId("app").setLogisticsType(1).setExpressCompany("SF").setTrackingNo("second")
                .setItemDesc("茶具").setReceiverContact("189****1234");
        when(subOrders.selectListByOrderId(8L)).thenReturn(List.of(TradeOrderSubDO.builder().id(1L).build(),
                TradeOrderSubDO.builder().id(2L).build()));
        when(tasks.selectByOrderIds(List.of(8L))).thenReturn(List.of(task), List.of(second, task));
        var firstParcel = new Parcel("SF", "tracking");
        var secondParcel = new Parcel("SF", "second");
        var complete = new Result(null, "wx-trade", null, null, null, "payer", 2, 1, true,
                List.of(secondParcel, firstParcel), 2);
        when(social.queryWxaShippingOrder(any())).thenReturn(CommonResult.success(response("payer", 1, false, null)),
                CommonResult.success(new Result(null, "wx-trade", null, null, null, "payer", 1, 1, false,
                        List.of(firstParcel), 2)), CommonResult.success(complete));
        when(social.uploadWxaShippingOrder(any())).thenReturn(CommonResult.success(Result.uploaded()));

        assertThat(service.sync(task, "payer", orderKey, null, 2, LocalDateTime.now())).isNull();
        assertThat(service.sync(second, "payer", orderKey, null, 2, LocalDateTime.now())).isNull();
        assertThat(service.sync(task, "payer", orderKey, null, 2, LocalDateTime.now())).isNull();

        var uploads = ArgumentCaptor.forClass(Upload.class);
        verify(social, times(2)).uploadWxaShippingOrder(uploads.capture());
        var firstUpload = uploads.getAllValues().get(0);
        assertThat(firstUpload.allDelivered()).isFalse();
        assertThat(firstUpload.splitParcels()).extracting(ShippingParcel::trackingNo).containsExactly("tracking");
        var finalUpload = uploads.getValue();
        assertThat(finalUpload.allDelivered()).isTrue();
        assertThat(finalUpload.splitParcels()).extracting(ShippingParcel::trackingNo).containsExactly("tracking", "second");
        assertThat(second.getReceiptTransactionId()).isEqualTo("wx-trade");

        when(social.queryWxaShippingOrder(any())).thenReturn(CommonResult.success(new Result(null, "wx-trade",
                null, null, null, "payer", 2, 1, true, List.of(firstParcel), 2)));
        assertThat(service.sync(second, "payer", orderKey, null, 2, LocalDateTime.now())).isEqualTo("SHIPPING_MISMATCH");
        verify(social, times(2)).uploadWxaShippingOrder(any());
    }

    @Test
    void processPending_twoPreviouslyShippedParcelsUploadOnceOnTheSamePayment() {
        TenantContextHolder.setTenantId(7L);
        var properties = new TradeOrderProperties();
        properties.setYeepayWechatShippingAppIds(Map.of(7L, "app"));
        var pay = mock(PayOrderApi.class);
        var tasks = mock(TradeWechatShippingTaskMapper.class);
        var subs = mock(TradeOrderSubMapper.class);
        var redis = mock(RedissonClient.class);
        var lock = mock(RLock.class);
        ReflectionTestUtils.setField(service, "properties", properties);
        ReflectionTestUtils.setField(service, "payOrderApi", pay);
        ReflectionTestUtils.setField(service, "taskMapper", tasks);
        ReflectionTestUtils.setField(service, "subMapper", subs);
        ReflectionTestUtils.setField(service, "redissonClient", redis);
        var identity = new PayWechatShippingOrderRespDTO().setAppId("app").setPayerOpenId("payer")
                .setTransactionId("wx-trade").setSharedPaymentDetailCount(2);
        var due = LocalDateTime.now().minusMinutes(1);
        var first = task.setId(11L).setOrderId(8L).setPayOrderId(9L).setSubOrderId(1L)
                .setStatus("RETRY").setAttempts(3).setNextRetryTime(due);
        var second = new TradeWechatShippingTaskDO().setId(12L).setOrderId(8L).setPayOrderId(9L).setSubOrderId(2L)
                .setAppId("app").setLogisticsType(1).setExpressCompany("SF").setTrackingNo("second")
                .setItemDesc("茶具").setReceiverContact("189****1234")
                .setStatus("RETRY").setAttempts(1).setNextRetryTime(due);
        when(redis.getLock("trade:wechat-shipping:7:9")).thenReturn(lock);
        when(lock.tryLock()).thenReturn(true);
        when(tasks.selectDue(any())).thenReturn(List.of(first, second));
        when(tasks.selectById(11L)).thenReturn(first);
        when(tasks.selectById(12L)).thenReturn(second);
        when(tasks.selectByOrderIds(List.of(8L))).thenReturn(List.of(second, first));
        when(subs.selectListByOrderId(8L)).thenReturn(List.of(TradeOrderSubDO.builder().id(1L).status(20).build(),
                TradeOrderSubDO.builder().id(2L).status(20).build()));
        when(pay.getWechatShippingOrder(eq(9L), eq(8L), anyLong())).thenReturn(CommonResult.success(identity));
        var shipped = new Result(null, "wx-trade", null, null, null, "payer", 2, 1, true,
                List.of(new Parcel("SF", "second"), new Parcel("SF", "tracking")), 2);
        when(social.queryWxaShippingOrder(any())).thenReturn(CommonResult.success(response("payer", 1, false, null)),
                CommonResult.success(shipped));
        when(social.uploadWxaShippingOrder(any())).thenReturn(CommonResult.success(Result.uploaded()));

        assertThat(service.processPending()).isEqualTo(2);

        var upload = ArgumentCaptor.forClass(Upload.class);
        verify(social).uploadWxaShippingOrder(upload.capture());
        assertThat(upload.getValue().allDelivered()).isTrue();
        assertThat(upload.getValue().orderKey()).isEqualTo(orderKey);
        assertThat(upload.getValue().splitParcels()).extracting(ShippingParcel::trackingNo)
                .containsExactly("tracking", "second");
        for (var completed : List.of(first, second)) {
            verify(tasks).updateOutcome(completed);
            assertThat(completed.getStatus()).isEqualTo("SYNCED");
            assertThat(completed.getReceiptTransactionId()).isEqualTo("wx-trade");
        }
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
                shipped ? List.of(new Parcel("SF", trackingNo)) : List.of(), null);
    }
}
