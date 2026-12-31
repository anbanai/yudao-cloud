package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleOrderShipmentRespVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleCreateReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnShipmentMapper;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.enums.aftersale.AfterSaleWayEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.service.aftersale.AfterSaleLogService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import cn.iocoder.yudao.module.trade.framework.order.config.TradeOrderProperties;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AfterSaleExchangeFlowTest {

    @Test
    void exchangeRequiresZeroRefundAndAnActuallyReceivedOriginalItem() {
        var service = new AfterSaleServiceImpl();
        var orders = mock(TradeOrderQueryService.class);
        ReflectionTestUtils.setField(service, "tradeOrderQueryService", orders);
        var item = new TradeOrderItemDO().setId(11L).setOrderId(1L).setUserId(2L)
                .setPayPrice(100).setAfterSaleStatus(0);
        var order = new TradeOrderDO().setId(1L).setUserId(2L).setStatus(TradeOrderStatusEnum.COMPLETED.getStatus())
                .setReceiveTime(LocalDateTime.now());
        when(orders.getOrderItem(2L, 11L)).thenReturn(item);
        when(orders.getOrder(2L, 1L)).thenReturn(order);

        var nonZeroRefund = exchangeRequest(11L, 1);
        ServiceException amountError = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateOrderItemApplicable", 2L, nonZeroRefund));
        assertThat(amountError.getCode()).isEqualTo(AFTER_SALE_CREATE_FAIL_REFUND_PRICE_ERROR.getCode());

        when(orders.getAfterSaleOrderShipment(eq(order), eq(item), eq(true)))
                .thenReturn(new AfterSaleOrderShipmentRespVO().setTrackStatus("运输中"));
        ServiceException notReceived = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateOrderItemApplicable", 2L,
                        exchangeRequest(11L, 0)));
        assertThat(notReceived.getCode()).isEqualTo(AFTER_SALE_CREATE_FAIL_ORDER_ITEM_NOT_RECEIVED.getCode());

        order.setReceiveTime(LocalDateTime.now().minusDays(16));
        ServiceException expired = assertThrows(ServiceException.class,
                () -> ReflectionTestUtils.invokeMethod(service, "validateOrderItemApplicable", 2L,
                        exchangeRequest(11L, 0)));
        assertThat(expired.getCode()).isEqualTo(AFTER_SALE_CREATE_FAIL_EXPIRED.getCode());
    }

    @Test
    void exchangeUsesThePurchasedSkuAndMovesThroughMerchantShipmentToBuyerReceipt() {
        var service = new AfterSaleServiceImpl();
        var afterSales = mock(AfterSaleMapper.class);
        var returnShipments = mock(AfterSaleReturnShipmentMapper.class);
        var orderUpdates = mock(TradeOrderUpdateService.class);
        var expressService = mock(DeliveryExpressService.class);
        var afterSaleLogs = mock(AfterSaleLogService.class);
        var refunds = mock(cn.iocoder.yudao.module.pay.api.refund.PayRefundApi.class);
        ReflectionTestUtils.setField(service, "tradeAfterSaleMapper", afterSales);
        ReflectionTestUtils.setField(service, "returnShipmentMapper", returnShipments);
        ReflectionTestUtils.setField(service, "tradeOrderUpdateService", orderUpdates);
        ReflectionTestUtils.setField(service, "deliveryExpressService", expressService);
        ReflectionTestUtils.setField(service, "afterSaleLogService", afterSaleLogs);
        ReflectionTestUtils.setField(service, "payRefundApi", refunds);

        var exchange = new AfterSaleDO().setId(9L).setUserId(2L).setOrderId(1L).setOrderItemId(11L)
                .setWay(AfterSaleWayEnum.EXCHANGE.getWay()).setStatus(AfterSaleStatusEnum.BUYER_DELIVERY.getStatus());
        when(afterSales.selectById(9L)).thenReturn(exchange);
        when(afterSales.selectByIdAndMerchantId(9L, 3L)).thenReturn(exchange);
        when(returnShipments.selectByAfterSaleId(9L)).thenReturn(new AfterSaleReturnShipmentDO()
                .setStatus("DELIVERED"));
        when(afterSales.updateByIdAndStatusAndMerchantId(eq(9L), eq(30), eq(3L), any(AfterSaleDO.class)))
                .thenReturn(1);

        service.receiveAfterSale(4L, 9L, 3L);
        verify(afterSales).updateByIdAndStatusAndMerchantId(eq(9L), eq(30), eq(3L),
                argThat(update -> update.getStatus().equals(AfterSaleStatusEnum.WAIT_EXCHANGE_SHIPMENT.getStatus())));

        var waitingShipment = new AfterSaleDO().setId(9L).setUserId(2L).setOrderId(1L).setOrderItemId(11L)
                .setWay(30).setStatus(AfterSaleStatusEnum.WAIT_EXCHANGE_SHIPMENT.getStatus());
        when(afterSales.selectByIdForUpdate(9L)).thenReturn(waitingShipment);
        when(expressService.validateDeliveryExpress(88L)).thenReturn(new DeliveryExpressDO().setName("顺丰速运"));
        when(afterSales.updateByIdAndStatusAndMerchantId(eq(9L), eq(41), eq(3L), any(AfterSaleDO.class)))
                .thenReturn(1);
        service.registerExchangeShipment(4L, 9L, 88L, "SF123456", 3L);
        verify(afterSales).updateByIdAndStatusAndMerchantId(eq(9L), eq(41), eq(3L), argThat(update ->
                update.getStatus().equals(AfterSaleStatusEnum.WAIT_EXCHANGE_RECEIVE.getStatus())
                        && update.getExchangeLogisticsId().equals(88L)
                        && update.getExchangeLogisticsNo().equals("SF123456")
                        && update.getExchangeDeliveryTime() != null));

        var waitingReceipt = new AfterSaleDO().setId(9L).setUserId(2L).setOrderId(1L).setOrderItemId(11L)
                .setWay(30).setStatus(AfterSaleStatusEnum.WAIT_EXCHANGE_RECEIVE.getStatus())
                .setExchangeLogisticsNo("SF123456");
        when(afterSales.selectByIdForUpdate(9L)).thenReturn(waitingReceipt);
        when(afterSales.updateByIdAndStatus(eq(9L), eq(42), any(AfterSaleDO.class))).thenReturn(1);
        service.receiveExchangeAfterSale(2L, 9L);
        verify(orderUpdates).updateOrderItemWhenAfterSaleExchangeSuccess(1L, 11L);
        verify(afterSales).updateByIdAndStatus(eq(9L), eq(42), argThat(update ->
                update.getStatus().equals(AfterSaleStatusEnum.COMPLETE.getStatus())
                        && update.getExchangeReceiveTime() != null && update.getRefundTime() == null));
        verifyNoInteractions(refunds);
    }

    @Test
    void exchangeShipmentRegistrationIsScopedToTheMerchant() {
        var service = new AfterSaleServiceImpl();
        var afterSales = mock(AfterSaleMapper.class);
        var expressService = mock(DeliveryExpressService.class);
        ReflectionTestUtils.setField(service, "tradeAfterSaleMapper", afterSales);
        ReflectionTestUtils.setField(service, "deliveryExpressService", expressService);
        when(afterSales.selectByIdForUpdate(9L)).thenReturn(new AfterSaleDO().setId(9L)
                .setWay(AfterSaleWayEnum.EXCHANGE.getWay())
                .setStatus(AfterSaleStatusEnum.WAIT_EXCHANGE_SHIPMENT.getStatus()));
        when(afterSales.selectByIdAndMerchantId(9L, 3L)).thenReturn(null);

        ServiceException error = assertThrows(ServiceException.class,
                () -> service.registerExchangeShipment(4L, 9L, 88L, "SF123456", 3L));

        assertThat(error.getCode()).isEqualTo(AFTER_SALE_NOT_FOUND.getCode());
        verifyNoInteractions(expressService);
        verify(afterSales, never()).updateByIdAndStatusAndMerchantId(anyLong(), anyInt(), anyLong(), any());
    }

    @Test
    void expiredExchangeIsAutomaticallyCompletedWithoutRefund() {
        var service = new AfterSaleServiceImpl();
        var afterSales = mock(AfterSaleMapper.class);
        var orderUpdates = mock(TradeOrderUpdateService.class);
        var afterSaleLogs = mock(AfterSaleLogService.class);
        var refunds = mock(cn.iocoder.yudao.module.pay.api.refund.PayRefundApi.class);
        var transactionManager = mock(PlatformTransactionManager.class);
        var orderProperties = new TradeOrderProperties();
        orderProperties.setReceiveExpireTime(Duration.ofDays(7));
        ReflectionTestUtils.setField(service, "tradeAfterSaleMapper", afterSales);
        ReflectionTestUtils.setField(service, "tradeOrderUpdateService", orderUpdates);
        ReflectionTestUtils.setField(service, "afterSaleLogService", afterSaleLogs);
        ReflectionTestUtils.setField(service, "payRefundApi", refunds);
        ReflectionTestUtils.setField(service, "tradeOrderProperties", orderProperties);
        ReflectionTestUtils.setField(service, "transactionManager", transactionManager);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        var waitingReceipt = new AfterSaleDO().setId(9L).setUserId(2L).setOrderId(1L).setOrderItemId(11L)
                .setWay(AfterSaleWayEnum.EXCHANGE.getWay())
                .setStatus(AfterSaleStatusEnum.WAIT_EXCHANGE_RECEIVE.getStatus())
                .setExchangeLogisticsNo("SF123456").setExchangeDeliveryTime(LocalDateTime.now().minusDays(8));
        when(afterSales.selectExchangeWaitingReceiptBefore(eq(30), eq(42), any(LocalDateTime.class)))
                .thenReturn(List.of(waitingReceipt));
        when(afterSales.selectByIdForUpdate(9L)).thenReturn(waitingReceipt);
        when(afterSales.updateByIdAndStatus(eq(9L), eq(42), any(AfterSaleDO.class))).thenReturn(1);

        int count = service.autoReceiveExchangeAfterSale();

        assertThat(count).isEqualTo(1);
        verify(afterSales).updateByIdAndStatus(eq(9L), eq(42), argThat(update ->
                update.getStatus().equals(AfterSaleStatusEnum.COMPLETE.getStatus())
                        && update.getExchangeReceiveTime() != null));
        verify(orderUpdates).updateOrderItemWhenAfterSaleExchangeSuccess(1L, 11L);
        verify(afterSaleLogs).createAfterSaleLog(argThat(log ->
                log.getAfterStatus().equals(AfterSaleStatusEnum.COMPLETE.getStatus())));
        verifyNoInteractions(refunds);
    }

    private AppAfterSaleCreateReqVO exchangeRequest(Long orderItemId, int refundPrice) {
        return new AppAfterSaleCreateReqVO().setOrderItemId(orderItemId)
                .setWay(AfterSaleWayEnum.EXCHANGE.getWay()).setRefundPrice(refundPrice).setApplyReason("质量问题");
    }

}
