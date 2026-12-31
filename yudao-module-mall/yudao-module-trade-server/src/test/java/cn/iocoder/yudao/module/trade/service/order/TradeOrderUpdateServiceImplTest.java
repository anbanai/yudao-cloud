package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.member.api.level.MemberLevelApi;
import cn.iocoder.yudao.module.member.enums.MemberExperienceBizTypeEnum;
import cn.iocoder.yudao.module.pay.api.order.PayOrderApi;
import cn.iocoder.yudao.module.pay.api.order.dto.PayOrderUpdatePriceReqDTO;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundRespDTO;
import cn.iocoder.yudao.module.pay.enums.refund.PayRefundStatusEnum;
import cn.iocoder.yudao.module.product.api.comment.ProductCommentApi;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderRefundReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderUpdateAddressReqVO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeWechatLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsWaybillDO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderUpdatePriceReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.item.AppTradeOrderItemCommentCreateReqVO;
import cn.iocoder.yudao.module.trade.convert.order.TradeOrderConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderItemAfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.stream.IntStream;

import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_COMMENT_FAIL_ITEM_AFTER_SALE;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_WECHAT_RECEIPT_UNCONFIRMED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TradeOrderUpdateServiceImplTest {

    private final TradeOrderUpdateServiceImpl service = new TradeOrderUpdateServiceImpl();

    @Test
    void createOrderItemCommentByMember_rejectsApplyingAndRefundedItemsInCompletedOrder() {
        TradeOrderMapper orders = mock(TradeOrderMapper.class);
        TradeOrderItemMapper items = mock(TradeOrderItemMapper.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orders);
        ReflectionTestUtils.setField(service, "tradeOrderItemMapper", items);
        TradeOrderItemDO item = new TradeOrderItemDO().setId(10L).setOrderId(1L).setCommentStatus(false);
        var order = new TradeOrderDO().setId(1L).setUserId(2L).setStatus(TradeOrderStatusEnum.COMPLETED.getStatus())
                .setCommentStatus(false);
        when(items.selectByIdAndUserId(10L, 2L)).thenReturn(new TradeOrderItemDO().setId(10L).setOrderId(1L)
                .setAfterSaleStatus(TradeOrderItemAfterSaleStatusEnum.NONE.getStatus()));
        when(orders.selectByIdForUpdate(1L)).thenReturn(order);
        when(items.selectListByOrderIdForUpdate(1L)).thenReturn(List.of(item));
        var request = new AppTradeOrderItemCommentCreateReqVO().setOrderItemId(10L);

        for (var status : List.of(TradeOrderItemAfterSaleStatusEnum.APPLY, TradeOrderItemAfterSaleStatusEnum.SUCCESS)) {
            item.setAfterSaleStatus(status.getStatus());
            ServiceException error = assertThrows(ServiceException.class,
                    () -> service.createOrderItemCommentByMember(2L, request));
            assertThat(error.getCode()).isEqualTo(ORDER_COMMENT_FAIL_ITEM_AFTER_SALE.getCode());
        }
        verify(items, never()).updateById(any(TradeOrderItemDO.class));
        verify(orders, never()).updateById(any(TradeOrderDO.class));
    }

    @Test
    void createOrderItemCommentByMember_reviewsOtherItemsAndIgnoresRefundedItemWhenFinishing() {
        TradeOrderMapper orders = mock(TradeOrderMapper.class);
        TradeOrderItemMapper items = mock(TradeOrderItemMapper.class);
        ProductCommentApi comments = mock(ProductCommentApi.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orders);
        ReflectionTestUtils.setField(service, "tradeOrderItemMapper", items);
        ReflectionTestUtils.setField(service, "productCommentApi", comments);
        var order = new TradeOrderDO().setId(1L).setUserId(2L).setStatus(TradeOrderStatusEnum.COMPLETED.getStatus())
                .setCommentStatus(false);
        var eligible = new TradeOrderItemDO().setId(10L).setOrderId(1L).setCommentStatus(false)
                .setAfterSaleStatus(TradeOrderItemAfterSaleStatusEnum.NONE.getStatus());
        var applying = new TradeOrderItemDO().setId(11L).setOrderId(1L).setCommentStatus(false)
                .setAfterSaleStatus(TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus());
        var refunded = new TradeOrderItemDO().setId(12L).setOrderId(1L).setCommentStatus(false)
                .setAfterSaleStatus(TradeOrderItemAfterSaleStatusEnum.SUCCESS.getStatus());
        when(items.selectByIdAndUserId(10L, 2L)).thenReturn(eligible);
        when(items.selectByIdAndUserId(11L, 2L)).thenReturn(applying);
        when(orders.selectByIdForUpdate(1L)).thenReturn(order);
        when(items.selectListByOrderIdForUpdate(1L)).thenReturn(List.of(eligible, applying, refunded));
        when(comments.createComment(any())).thenReturn(CommonResult.success(100L), CommonResult.success(101L));

        assertThat(service.createOrderItemCommentByMember(2L,
                new AppTradeOrderItemCommentCreateReqVO().setOrderItemId(10L))).isEqualTo(100L);
        verify(orders, never()).updateById(any(TradeOrderDO.class));
        applying.setAfterSaleStatus(TradeOrderItemAfterSaleStatusEnum.NONE.getStatus());
        assertThat(service.createOrderItemCommentByMember(2L,
                new AppTradeOrderItemCommentCreateReqVO().setOrderItemId(11L))).isEqualTo(101L);
        verify(orders).updateById(argThat((TradeOrderDO update) -> Boolean.TRUE.equals(update.getCommentStatus())));
        verify(comments, times(2)).createComment(any());
    }

    @Test
    void updateOrderAddress_rejectsActiveLabelAndPartlyShippedOrders() {
        TradeOrderMapper orders = mock(TradeOrderMapper.class);
        TradeOrderSubMapper subs = mock(TradeOrderSubMapper.class);
        TradeLogisticsWaybillMapper waybills = mock(TradeLogisticsWaybillMapper.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orders);
        ReflectionTestUtils.setField(service, "tradeOrderSubMapper", subs);
        ReflectionTestUtils.setField(service, "wechatWaybillMapper", mock(TradeWechatLogisticsWaybillMapper.class));
        ReflectionTestUtils.setField(service, "waybillMapper", waybills);
        when(orders.selectByIdForUpdate(1L)).thenReturn(new TradeOrderDO().setId(1L).setStatus(10));
        var request = new TradeOrderUpdateAddressReqVO().setId(1L).setReceiverName("测试");
        when(waybills.selectActiveByOrderId(1L)).thenReturn(new TradeLogisticsWaybillDO()).thenReturn(null);
        assertThrows(ServiceException.class, () -> service.updateOrderAddress(request));
        when(subs.selectListByOrderId(1L)).thenReturn(List.of(new TradeOrderSubDO().setStatus(20)));
        assertThrows(ServiceException.class, () -> service.updateOrderAddress(request));
        verify(orders, never()).updateById(any(TradeOrderDO.class));
        when(subs.selectListByOrderId(1L)).thenReturn(List.of(new TradeOrderSubDO().setStatus(10)));
        service.updateOrderAddress(request);
        verify(orders).updateById(any(TradeOrderDO.class));
    }

    @Test
    void updateOrderPrice_rejectsCancelledUnpaidOrderAndSecondDiscount() {
        TradeOrderMapper orders = mock(TradeOrderMapper.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orders);
        var order = new TradeOrderDO().setId(1L).setStatus(40).setPayStatus(false).setAdjustPrice(0);
        when(orders.selectByIdForUpdate(1L)).thenReturn(order);
        var request = new TradeOrderUpdatePriceReqVO().setId(1L).setAdjustPrice(10);
        assertThrows(ServiceException.class, () -> service.updateOrderPrice(request));
        order.setStatus(0).setAdjustPrice(-50);
        assertThrows(ServiceException.class, () -> service.updateOrderPrice(request));
        verify(orders, never()).updateById(any(TradeOrderDO.class));
    }

    @Test
    void exchangeCompletionMarksOnlyTheOrderItemWithoutRefundOrOrderMutation() {
        TradeOrderMapper orders = mock(TradeOrderMapper.class);
        TradeOrderItemMapper items = mock(TradeOrderItemMapper.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orders);
        ReflectionTestUtils.setField(service, "tradeOrderItemMapper", items);
        when(orders.selectByIdForUpdate(1L)).thenReturn(new TradeOrderDO().setId(1L).setStatus(30)
                .setRefundPrice(15).setRefundPoint(2));
        when(items.updateAfterSaleStatus(10L, TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus(),
                TradeOrderItemAfterSaleStatusEnum.EXCHANGED.getStatus(), null)).thenReturn(1);
        when(items.selectById(10L)).thenReturn(new TradeOrderItemDO().setId(10L).setOrderId(1L));

        service.updateOrderItemWhenAfterSaleExchangeSuccess(1L, 10L);

        verify(items).updateAfterSaleStatus(10L, TradeOrderItemAfterSaleStatusEnum.APPLY.getStatus(),
                TradeOrderItemAfterSaleStatusEnum.EXCHANGED.getStatus(), null);
        verify(orders, never()).updateById(any(TradeOrderDO.class));
    }

    @Test
    void receiveOrder_doesNotCompleteManagedOrderBeforeWeChatConfirms() {
        TradeOrderDO order = new TradeOrderDO().setId(1L).setPayChannelCode("yeepay_wx_lite")
                .setStatus(TradeOrderStatusEnum.DELIVERED.getStatus());
        TradeOrderMapper orderMapper = mock(TradeOrderMapper.class);
        TradeWechatShippingService shipping = mock(TradeWechatShippingService.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "tradeWechatShippingService", shipping);
        when(orderMapper.selectByIdAndUserId(1L, 2L)).thenReturn(order);
        when(shipping.requiresReceiptVerification(order)).thenReturn(true);

        ServiceException error = assertThrows(ServiceException.class, () -> service.receiveOrderByMember(2L, 1L));

        assertThat(error.getCode()).isEqualTo(ORDER_WECHAT_RECEIPT_UNCONFIRMED.getCode());
        assertThat(service.receiveOrderBySystem(order)).isFalse();
        verify(orderMapper, never()).updateByIdAndStatus(anyLong(), anyInt(), any());
    }

    @Test
    void receiveOrder_managedRepeatAfterConcurrentCompletionIsIdempotent() {
        TradeOrderDO delivered = new TradeOrderDO().setId(1L).setPayChannelCode("yeepay_wx_lite")
                .setStatus(TradeOrderStatusEnum.DELIVERED.getStatus());
        TradeOrderDO completed = new TradeOrderDO().setId(1L)
                .setStatus(TradeOrderStatusEnum.COMPLETED.getStatus());
        TradeOrderMapper orderMapper = mock(TradeOrderMapper.class);
        TradeWechatShippingService shipping = mock(TradeWechatShippingService.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "tradeWechatShippingService", shipping);
        when(orderMapper.selectByIdAndUserId(1L, 2L)).thenReturn(delivered);
        when(orderMapper.selectByIdForUpdate(1L)).thenReturn(completed);
        when(shipping.requiresReceiptVerification(delivered)).thenReturn(true);
        when(shipping.verifyReceipt(delivered)).thenReturn(true);

        assertDoesNotThrow(() -> service.receiveOrderByMember(2L, 1L));
        verify(orderMapper, never()).updateByIdAndStatus(anyLong(), anyInt(), any());
    }

    @Test
    void syncWechatReceiptAfterClearing_requiresWechatConfirmationAndMatchingPayment() {
        TradeOrderDO order = new TradeOrderDO().setId(1L).setPayOrderId(10L)
                .setPayChannelCode("yeepay_wx_lite").setStatus(TradeOrderStatusEnum.DELIVERED.getStatus());
        TradeOrderMapper mapper = mock(TradeOrderMapper.class);
        TradeWechatShippingService shipping = mock(TradeWechatShippingService.class);
        TradeOrderSubMapper subMapper = mock(TradeOrderSubMapper.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", mapper);
        ReflectionTestUtils.setField(service, "tradeWechatShippingService", shipping);
        ReflectionTestUtils.setField(service, "tradeOrderSubMapper", subMapper);
        ReflectionTestUtils.setField(service, "tradeOrderItemMapper", mock(TradeOrderItemMapper.class));
        ReflectionTestUtils.setField(service, "tradeOrderHandlers", List.of());
        when(mapper.selectById(1L)).thenReturn(order);
        when(mapper.selectByIdForUpdate(1L)).thenReturn(order);
        when(shipping.requiresReceiptVerification(order)).thenReturn(true);
        when(shipping.verifyReceipt(order)).thenReturn(false, true);
        when(mapper.updateByIdAndStatus(eq(1L), eq(20), any())).thenReturn(1);

        service.syncWechatReceiptAfterClearing(1L, 99L);
        verify(shipping, never()).verifyReceipt(any());
        service.syncWechatReceiptAfterClearing(1L, 10L);
        assertThat(order.getStatus()).isEqualTo(20);
        service.syncWechatReceiptAfterClearing(1L, 10L);
        assertThat(order.getStatus()).isEqualTo(30);
        service.syncWechatReceiptAfterClearing(1L, 10L);
        verify(shipping, times(2)).verifyReceipt(order);
        verify(mapper).updateByIdAndStatus(eq(1L), eq(20), any());
        verify(subMapper).updateByOrderIdAndStatus(eq(1L), eq(20), any());
    }

    @Test
    void convertDividePlan_rejectsMoreThanThirtyMerchantSubOrdersBeforePaymentCreation() {
        TradeOrderDO order = new TradeOrderDO().setId(1L).setPayPrice(31);
        List<TradeOrderSubDO> subOrders = IntStream.rangeClosed(1, 31)
                .mapToObj(i -> new TradeOrderSubDO().setId((long) i).setOrderId(1L)
                        .setMerchantId((long) i).setPayPrice(1)).toList();

        assertThat(TradeOrderConvert.INSTANCE.convertDividePlan(order, subOrders.subList(0, 30), List.of()))
                .hasSize(30);
        assertThrows(IllegalArgumentException.class,
                () -> TradeOrderConvert.INSTANCE.convertDividePlan(order, subOrders, List.of()));
    }

    @Test
    void convertDividePlan_onlyAllocatesMoneyToPayableSubOrders() {
        var order = new TradeOrderDO().setId(12L).setPayPrice(700);
        var free = new TradeOrderSubDO().setId(31L).setMerchantId(1L).setPayPrice(0);
        var payable = new TradeOrderSubDO().setId(32L).setMerchantId(2L).setPayPrice(700);
        assertThat(TradeOrderConvert.INSTANCE.convertDividePlan(order, List.of(free, payable), List.of()))
                .singleElement().satisfies(plan -> {
                    assertThat(plan.getTradeOrderSubId()).isEqualTo(32L);
                    assertThat(plan.getAmount()).isEqualTo(700);
                });
    }

    @Test
    void validateExpectedPrice_acceptsMatchingSnapshotAndLegacyClient() {
        TradePriceCalculateRespBO actual = actualPrice(8801, 3889);

        assertDoesNotThrow(() -> service.validateExpectedPrice(2L, new AppTradeOrderCreateReqVO(), actual));
        assertDoesNotThrow(() -> service.validateExpectedPrice(2L,
                new AppTradeOrderCreateReqVO().setExpectedPayPrice(8801).setExpectedUsePoint(3889), actual));
    }

    @Test
    void validateExpectedPrice_rejectsChangedPayPriceOrPoints() {
        TradePriceCalculateRespBO actual = actualPrice(8801, 3889);

        ServiceException priceException = assertThrows(ServiceException.class, () -> service.validateExpectedPrice(2L,
                new AppTradeOrderCreateReqVO().setExpectedPayPrice(8800).setExpectedUsePoint(3889), actual));
        assertThat(priceException.getCode()).isEqualTo(1_011_000_040);

        ServiceException pointException = assertThrows(ServiceException.class, () -> service.validateExpectedPrice(2L,
                new AppTradeOrderCreateReqVO().setExpectedPayPrice(8801).setExpectedUsePoint(3888), actual));
        assertThat(pointException.getCode()).isEqualTo(1_011_000_040);
    }

    @Test
    void updateOrderPrice_updatesPaymentAllocationWithMerchantSubOrderAmounts() {
        TradeOrderMapper orderMapper = mock(TradeOrderMapper.class);
        TradeOrderItemMapper itemMapper = mock(TradeOrderItemMapper.class);
        TradeOrderSubMapper subMapper = mock(TradeOrderSubMapper.class);
        PayOrderApi payOrderApi = mock(PayOrderApi.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "tradeOrderItemMapper", itemMapper);
        ReflectionTestUtils.setField(service, "tradeOrderSubMapper", subMapper);
        ReflectionTestUtils.setField(service, "payOrderApi", payOrderApi);
        TradeOrderDO order = new TradeOrderDO().setId(1L).setPayOrderId(20L).setPayStatus(false)
                .setAdjustPrice(0).setPayPrice(100).setStatus(TradeOrderStatusEnum.UNPAID.getStatus());
        when(orderMapper.selectByIdForUpdate(1L)).thenReturn(order);
        when(itemMapper.selectListByOrderId(1L)).thenReturn(List.of(
                new TradeOrderItemDO().setId(101L).setOrderId(1L).setSubOrderId(10L).setMerchantId(2L)
                        .setSpuName("西湖龙井").setPrice(60).setCount(1).setAdjustPrice(0).setPayPrice(60),
                new TradeOrderItemDO().setId(102L).setOrderId(1L).setSubOrderId(10L).setMerchantId(2L)
                        .setSpuName("碧螺春").setPrice(40).setCount(1).setAdjustPrice(0).setPayPrice(40)));
        when(subMapper.selectListByOrderId(1L)).thenReturn(List.of(new TradeOrderSubDO().setId(10L)
                .setOrderId(1L).setMerchantId(2L).setPayPrice(100)));
        when(payOrderApi.updatePayOrderPrice(anyLong(), anyInt())).thenReturn(CommonResult.success(true));
        when(payOrderApi.updatePayOrderPriceWithDividePlan(any())).thenReturn(CommonResult.success(true));

        service.updateOrderPrice(new TradeOrderUpdatePriceReqVO().setId(1L).setAdjustPrice(50));

        ArgumentCaptor<PayOrderUpdatePriceReqDTO> request = ArgumentCaptor.forClass(PayOrderUpdatePriceReqDTO.class);
        verify(payOrderApi).updatePayOrderPriceWithDividePlan(request.capture());
        assertThat(request.getValue().getPayPrice()).isEqualTo(150);
        assertThat(request.getValue().getDividePlan()).singleElement().satisfies(plan -> {
            assertThat(plan.getTradeOrderId()).isEqualTo(1L);
            assertThat(plan.getTradeOrderSubId()).isEqualTo(10L);
            assertThat(plan.getMerchantId()).isEqualTo(2L);
            assertThat(plan.getAmount()).isEqualTo(150);
            assertThat(plan.getGoodsName()).isEqualTo("西湖龙井等商品");
            assertThat(plan.getMemo()).isEqualTo("[\"西湖龙井\",\"碧螺春\"]");
        });
    }

    @Test
    void updatePaidOrderRefunded_usesCumulativeTargetAndIgnoresDuplicateCallback() {
        TradeOrderMapper orderMapper = mock(TradeOrderMapper.class);
        PayRefundApi refundApi = mock(PayRefundApi.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "payRefundApi", refundApi);
        MemberLevelApi memberLevels = mock(MemberLevelApi.class);
        ReflectionTestUtils.setField(service, "memberLevelApi", memberLevels);
        int partialRefund = MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL_PARTIAL.getType();
        when(memberLevels.reduceExperience(eq(2L), anyInt(), eq(partialRefund), anyString()))
                .thenReturn(CommonResult.success(true));
        TradeOrderDO order = new TradeOrderDO().setId(1L).setUserId(2L).setPayPrice(100).setRefundPrice(0);
        when(orderMapper.selectByIdForUpdate(1L)).thenReturn(order);
        PayRefundRespDTO refund = new PayRefundRespDTO().setStatus(PayRefundStatusEnum.SUCCESS.getStatus())
                .setRefundPrice(35).setMerchantOrderId("1").setMerchantRefundId("order-1-partial-40");
        when(refundApi.getRefund(7L)).thenReturn(CommonResult.success(refund));

        service.updatePaidOrderRefunded(1L, 7L);

        ArgumentCaptor<TradeOrderDO> update = ArgumentCaptor.forClass(TradeOrderDO.class);
        verify(orderMapper).updateById(update.capture());
        assertThat(update.getValue().getRefundPrice()).isEqualTo(40);

        order.setRefundPrice(40);
        service.updatePaidOrderRefunded(1L, 7L);
        verify(memberLevels, times(2)).reduceExperience(2L, 35, partialRefund, "7");

        PayRefundRespDTO earlier = new PayRefundRespDTO().setStatus(PayRefundStatusEnum.SUCCESS.getStatus())
                .setRefundPrice(5).setMerchantOrderId("1").setMerchantRefundId("order-1-partial-5");
        when(refundApi.getRefund(6L)).thenReturn(CommonResult.success(earlier));
        service.updatePaidOrderRefunded(1L, 6L);
        verify(memberLevels).reduceExperience(2L, 5, partialRefund, "6");
        verify(orderMapper, times(1)).updateById(any(TradeOrderDO.class));

        refund.setMerchantRefundId("order-1");
        service.updatePaidOrderRefunded(1L, 7L);
        verifyNoMoreInteractions(memberLevels);
    }

    @Test
    void updatePaidOrderRefunded_rejectsTargetAboveOrderPayPrice() {
        TradeOrderMapper orderMapper = mock(TradeOrderMapper.class);
        PayRefundApi refundApi = mock(PayRefundApi.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "payRefundApi", refundApi);
        when(orderMapper.selectByIdForUpdate(1L)).thenReturn(new TradeOrderDO().setId(1L)
                .setPayPrice(100).setRefundPrice(0));
        PayRefundRespDTO refund = new PayRefundRespDTO().setStatus(PayRefundStatusEnum.SUCCESS.getStatus())
                .setRefundPrice(120).setMerchantOrderId("1").setMerchantRefundId("order-1-partial-120");
        when(refundApi.getRefund(7L)).thenReturn(CommonResult.success(refund));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.updatePaidOrderRefunded(1L, 7L));
        assertThat(exception.getCode()).isEqualTo(1_011_000_045);
    }

    @Test
    void refundOrderPartially_rejectsAmountAboveRemainingBalance() {
        TradeOrderMapper orderMapper = mock(TradeOrderMapper.class);
        PayRefundApi refundApi = mock(PayRefundApi.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "payRefundApi", refundApi);
        when(orderMapper.selectByIdForUpdate(1L)).thenReturn(new TradeOrderDO().setId(1L)
                .setPayStatus(true).setStatus(TradeOrderStatusEnum.UNDELIVERED.getStatus())
                .setPayPrice(100).setRefundPrice(90));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.refundOrderPartially(new TradeOrderRefundReqVO().setId(1L).setRefundPrice(11), "127.0.0.1"));
        assertThat(exception.getCode()).isEqualTo(1_011_000_045);
        verifyNoInteractions(refundApi);
    }

    @Test
    void cancelOrderByAdmin_rejectsDeliveredOrder() {
        TradeOrderMapper orderMapper = mock(TradeOrderMapper.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orderMapper);
        when(orderMapper.selectByIdForUpdate(1L)).thenReturn(new TradeOrderDO().setId(1L)
                .setPayStatus(true).setStatus(TradeOrderStatusEnum.DELIVERED.getStatus())
                .setRefundStatus(0));

        ServiceException exception = assertThrows(ServiceException.class,
                () -> service.cancelOrderByAdmin(1L, "运营取消"));
        assertThat(exception.getCode()).isEqualTo(1_011_000_043);
    }

    private static TradePriceCalculateRespBO actualPrice(int payPrice, int usePoint) {
        return new TradePriceCalculateRespBO()
                .setPrice(new TradePriceCalculateRespBO.Price().setPayPrice(payPrice))
                .setUsePoint(usePoint);
    }

}
