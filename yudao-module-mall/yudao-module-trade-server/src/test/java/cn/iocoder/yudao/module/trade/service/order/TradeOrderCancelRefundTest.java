package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.pay.api.refund.PayRefundApi;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundCreateReqDTO;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundFundAllocationDTO;
import cn.iocoder.yudao.module.pay.enums.PayChannelEnum;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderCancelTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderRefundStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import cn.iocoder.yudao.module.trade.framework.order.core.aop.TradeOrderLogAspect;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static cn.iocoder.yudao.module.pay.enums.ErrorCodeConstants.REFUND_HAS_REFUNDING;
import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.ORDER_REFUND_FAIL_INVALID_ALLOCATION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class TradeOrderCancelRefundTest {

    private final TradeOrderUpdateServiceImpl service = new TradeOrderUpdateServiceImpl();
    private final TradeOrderMapper orders = mock(TradeOrderMapper.class);
    private final TradeOrderSubMapper subs = mock(TradeOrderSubMapper.class);
    private final PayRefundApi refunds = mock(PayRefundApi.class);
    private final TradeOrderDO order = new TradeOrderDO().setId(1L).setUserId(2L)
            .setPayStatus(true).setPayPrice(900).setPayChannelCode(PayChannelEnum.YEEPAY_WX_LITE.getCode())
            .setStatus(TradeOrderStatusEnum.UNDELIVERED.getStatus())
            .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orders);
        ReflectionTestUtils.setField(service, "tradeOrderSubMapper", subs);
        ReflectionTestUtils.setField(service, "tradeOrderItemMapper", mock(TradeOrderItemMapper.class));
        ReflectionTestUtils.setField(service, "tradeOrderHandlers", List.of());
        ReflectionTestUtils.setField(service, "tradeOrderProperties", new TradeOrderProperties());
        ReflectionTestUtils.setField(service, "payRefundApi", refunds);
        when(orders.selectByIdForUpdate(1L)).thenReturn(order);
        when(orders.updateByIdAndStatus(eq(1L), anyInt(), any())).thenReturn(1);
        when(refunds.createRefund(any())).thenReturn(CommonResult.success(50L));
    }

    @AfterEach
    void clearLogContext() {
        ReflectionTestUtils.invokeMethod(TradeOrderLogAspect.class, "clear");
    }

    @Test
    void cancelOrderByAdmin_refundsOnlyPaidMerchantSubOrders() {
        when(subs.selectListByOrderId(1L)).thenReturn(List.of(
                new TradeOrderSubDO().setId(11L).setMerchantId(21L).setPayPrice(300),
                new TradeOrderSubDO().setId(12L).setMerchantId(22L).setPayPrice(0),
                new TradeOrderSubDO().setId(13L).setMerchantId(23L).setPayPrice(400),
                new TradeOrderSubDO().setId(14L).setMerchantId(21L).setPayPrice(200)));

        service.cancelOrderByAdmin(1L, "暂时无法发货");

        PayRefundCreateReqDTO request = captureRefund();
        assertThat(request.getMerchantOrderId()).isEqualTo("1");
        assertThat(request.getMerchantRefundId()).isEqualTo("order-1");
        assertThat(request.getReason()).isEqualTo("暂时无法发货");
        assertThat(request.getPrice()).isEqualTo(900);
        assertThat(request.getFundAllocation()).extracting(PayRefundFundAllocationDTO::getTradeOrderSubId,
                PayRefundFundAllocationDTO::getMerchantId, PayRefundFundAllocationDTO::getAmount)
                .containsExactlyInAnyOrder(tuple(11L, 21L, 300), tuple(13L, 23L, 400), tuple(14L, 21L, 200));
    }

    @Test
    void cancelPaidOrder_combinationCloseAllocatesFullRefund() {
        when(orders.selectOrderByIdAndUserId(1L, 2L)).thenReturn(order);
        when(subs.selectListByOrderId(1L)).thenReturn(List.of(
                new TradeOrderSubDO().setId(11L).setMerchantId(21L).setPayPrice(900)));

        service.cancelPaidOrder(2L, 1L, TradeOrderCancelTypeEnum.COMBINATION_CLOSE.getType());

        PayRefundCreateReqDTO request = captureRefund();
        assertThat(request.getMerchantRefundId()).isEqualTo("order-1");
        assertThat(request.getReason()).isEqualTo(TradeOrderCancelTypeEnum.COMBINATION_CLOSE.getName());
        assertThat(request.getFundAllocation()).singleElement().satisfies(allocation -> {
            assertThat(allocation.getTradeOrderSubId()).isEqualTo(11L);
            assertThat(allocation.getAmount()).isEqualTo(900);
        });
    }

    @Test
    void cancelOrderByAdmin_rejectsInconsistentAmountBeforeCancellation() {
        when(subs.selectListByOrderId(1L)).thenReturn(List.of(
                new TradeOrderSubDO().setId(11L).setMerchantId(21L).setPayPrice(899)));

        ServiceException error = assertThrows(ServiceException.class, () -> service.cancelOrderByAdmin(1L, null));

        assertThat(error.getCode()).isEqualTo(ORDER_REFUND_FAIL_INVALID_ALLOCATION.getCode());
        verify(orders, never()).updateByIdAndStatus(anyLong(), anyInt(), any());
        verifyNoInteractions(refunds);
    }

    @Test
    void cancelOrderByAdmin_rejectsMissingMerchantEvenWhenAmountMatches() {
        when(subs.selectListByOrderId(1L)).thenReturn(List.of(new TradeOrderSubDO().setId(11L).setPayPrice(900)));
        assertThrows(ServiceException.class, () -> service.cancelOrderByAdmin(1L, null));
        verify(orders, never()).updateByIdAndStatus(anyLong(), anyInt(), any());
        verifyNoInteractions(refunds);
    }

    @Test
    void cancelOrderByAdmin_missingSubOrdersCannotFallBackToUnallocatedRefund() {
        when(subs.selectListByOrderId(1L)).thenReturn(List.of());
        ServiceException error = assertThrows(ServiceException.class, () -> service.cancelOrderByAdmin(1L, null));
        assertThat(error.getCode()).isEqualTo(ORDER_REFUND_FAIL_INVALID_ALLOCATION.getCode());
        verify(orders, never()).updateByIdAndStatus(anyLong(), anyInt(), any());
        verifyNoInteractions(refunds);
    }

    @Test
    void cancelOrderByAdmin_concurrentStatusChangeDoesNotSubmitRefund() {
        when(subs.selectListByOrderId(1L)).thenReturn(List.of(
                new TradeOrderSubDO().setId(11L).setMerchantId(21L).setPayPrice(900)));
        when(orders.updateByIdAndStatus(eq(1L), anyInt(), any())).thenReturn(0);
        assertThrows(ServiceException.class, () -> service.cancelOrderByAdmin(1L, null));
        verifyNoInteractions(refunds);
    }

    @Test
    void cancelOrderByAdmin_propagatesRefundFailureToTransaction() {
        when(subs.selectListByOrderId(1L)).thenReturn(List.of(
                new TradeOrderSubDO().setId(11L).setMerchantId(21L).setPayPrice(900)));
        when(refunds.createRefund(any())).thenReturn(CommonResult.error(REFUND_HAS_REFUNDING));
        ServiceException error = assertThrows(ServiceException.class, () -> service.cancelOrderByAdmin(1L, null));
        assertThat(error.getCode()).isEqualTo(REFUND_HAS_REFUNDING.getCode());
        verify(refunds).createRefund(any());
    }

    @Test
    void cancelOrderByAdmin_otherChannelsDoNotRequireSubOrders() {
        order.setPayChannelCode(PayChannelEnum.WX_LITE.getCode());
        service.cancelOrderByAdmin(1L, null);
        assertThat(captureRefund().getFundAllocation()).isNullOrEmpty();
    }

    @Test
    void cancelOrderByAdmin_unpaidOrderDoesNotRefund() {
        order.setPayStatus(false).setStatus(TradeOrderStatusEnum.UNPAID.getStatus());
        service.cancelOrderByAdmin(1L, null);
        verifyNoInteractions(refunds);
        verify(subs, never()).selectListByOrderId(anyLong());
    }

    @Test
    void cancelOrderByAdmin_zeroPriceOrderDoesNotRefund() {
        order.setPayPrice(0);
        service.cancelOrderByAdmin(1L, null);
        verify(orders).updateByIdAndStatus(eq(1L), anyInt(), any());
        verifyNoInteractions(refunds);
        verify(subs, never()).selectListByOrderId(anyLong());
    }

    private PayRefundCreateReqDTO captureRefund() {
        ArgumentCaptor<PayRefundCreateReqDTO> captor = ArgumentCaptor.forClass(PayRefundCreateReqDTO.class);
        verify(refunds).createRefund(captor.capture());
        return captor.getValue();
    }
}
