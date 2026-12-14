package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleReturnShipmentManualReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnShipmentMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.aftersale.AfterSaleReturnTraceMapper;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.dto.ExpressTrackRespDTO;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderQueryService;
import cn.iocoder.yudao.module.trade.framework.logistics.returnshipment.ReturnShipmentProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AfterSaleReturnShipmentMaintenanceTest {

    @InjectMocks private AfterSaleReturnShipmentServiceImpl service;
    @Mock private AfterSaleMapper claims;
    @Mock private AfterSaleReturnShipmentMapper shipments;
    @Mock private AfterSaleReturnTraceMapper traces;
    @Mock private PlatformTransactionManager transactionManager;
    @Mock private AfterSaleLogService logs;
    @Mock private DeliveryExpressService carriers;
    @Mock private TradeOrderQueryService orders;
    @Mock private ReturnShipmentProvider returnShipmentProvider;

    private final AfterSaleDO claim = new AfterSaleDO().setId(7L).setOrderId(1L).setStatus(30).setWay(20)
            .setLogisticsId(1L).setLogisticsNo("OLD");
    private final AfterSaleReturnShipmentManualReqVO correction = new AfterSaleReturnShipmentManualReqVO()
            .setPreviousLogisticsId(1L).setPreviousLogisticsNo("OLD")
            .setLogisticsId(2L).setLogisticsNo(" NEW ").setCorrectionReason("录入错误");

    @Test
    void correctionPreservesDeliveryTimeAndAuditsBothWaybills() {
        when(claims.selectByIdForUpdate(7L)).thenReturn(claim);
        when(carriers.validateDeliveryExpress(2L)).thenReturn(new DeliveryExpressDO().setCode("YD"));
        service.manualDelivery(9L, 7L, correction);
        verify(claims).updateByIdAndStatus(eq(7L), eq(30), argThat(update ->
                update.getStatus() == 30 && update.getDeliveryTime() == null
                        && update.getLogisticsId() == 2L && "NEW".equals(update.getLogisticsNo())));
        verify(logs).createAfterSaleLog(argThat(log -> log.getUserId() == 9L && log.getAfterSaleId() == 7L
                && log.getContent().contains("OLD") && log.getContent().contains("NEW")
                && log.getContent().contains("录入错误")));
    }

    @Test
    void rejectsStaleWaybillCompletedClaimAndMissingReason() {
        when(claims.selectByIdForUpdate(7L)).thenReturn(claim);
        claim.setLogisticsNo("UPDATED");
        assertThatThrownBy(() -> service.manualDelivery(9L, 7L, correction)).isInstanceOf(ServiceException.class);
        claim.setLogisticsNo("OLD").setStatus(40);
        assertThatThrownBy(() -> service.manualDelivery(9L, 7L, correction)).isInstanceOf(ServiceException.class);
        claim.setStatus(30);
        correction.setCorrectionReason(" ");
        assertThatThrownBy(() -> service.manualDelivery(9L, 7L, correction)).isInstanceOf(ServiceException.class);
        verify(claims, never()).updateByIdAndStatus(any(), any(), any());
        verifyNoInteractions(logs);
    }

    @Test
    void activePickupCannotBeOverwrittenWithManualWaybill() {
        when(claims.selectByIdForUpdate(7L)).thenReturn(claim);
        var shipment = new AfterSaleReturnShipmentDO().setId(3L).setStatus("PICKED_UP");
        when(shipments.selectByAfterSaleId(7L)).thenReturn(shipment);
        when(shipments.selectByIdForUpdate(3L)).thenReturn(shipment);
        assertThatThrownBy(() -> service.manualDelivery(9L, 7L, correction)).isInstanceOf(ServiceException.class);
        verifyNoInteractions(carriers, logs);
    }


    @Test
    void persistsEveryUniqueRouteWhileShipmentRemainsInTransit() {
        var shipment = new AfterSaleReturnShipmentDO().setId(3L).setAfterSaleId(7L).setStatus("IN_TRANSIT");
        when(shipments.selectByIdForUpdate(3L)).thenReturn(shipment);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        service.syncStatus(3L, "IN_TRANSIT", "event-1", "到达分拨中心", "上海",
                java.time.LocalDateTime.of(2026, 12, 14, 18, 0));
        service.syncStatus(3L, "IN_TRANSIT", "event-2", "离开分拨中心", "上海",
                java.time.LocalDateTime.of(2026, 12, 14, 19, 0));

        verify(traces, times(2)).insert(org.mockito.ArgumentMatchers.any(
                cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnTraceDO.class));
        assertThat(shipment.getStatus()).isEqualTo("IN_TRANSIT");
        verify(shipments, times(2)).updateById(shipment);
    }

    @Test
    void adminRefreshBypassesRecentSyncThrottleAndQueriesProvider() {
        var shipment = new AfterSaleReturnShipmentDO().setId(3L).setAfterSaleId(7L).setWaybillNo("SF1234567890")
                .setStatus("IN_TRANSIT").setLastSyncTime(java.time.LocalDateTime.now());
        var existingTrace = new cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnTraceDO()
                .setId(8L).setReturnShipmentId(3L).setEventId("event-1");
        when(claims.selectById(7L)).thenReturn(new AfterSaleDO().setId(7L));
        when(shipments.selectByAfterSaleId(7L)).thenReturn(shipment);
        when(traces.selectListByShipmentId(3L)).thenReturn(List.of(existingTrace));
        when(returnShipmentProvider.isAvailable()).thenReturn(true);
        when(returnShipmentProvider.queryTraces(shipment)).thenReturn(List.of());

        service.refreshAdminTraces(7L);

        verify(returnShipmentProvider).queryTraces(shipment);
    }

    @Test
    void buyerCanQueryManualReturnWaybillTraces() {
        when(claims.selectByIdAndUserId(7L, 9L)).thenReturn(claim);
        when(shipments.selectByAfterSaleId(7L)).thenReturn(null);
        when(carriers.validateDeliveryExpress(1L)).thenReturn(new DeliveryExpressDO().setCode("YD"));
        when(orders.getOrder(1L)).thenReturn(new TradeOrderDO().setReceiverMobile("13800000000"));
        when(orders.getExpressTrackList("YD", "OLD", "13800000000"))
                .thenReturn(List.of(new ExpressTrackRespDTO().setTime(java.time.LocalDateTime.of(2026, 12, 14, 9, 0))
                        .setContent("已揽收")));

        assertThat(service.getTraces(9L, 7L)).singleElement()
                .satisfies(trace -> {
                    assertThat(trace.getStatus()).isEqualTo("PICKED_UP");
                    assertThat(trace.getDescription()).isEqualTo("已揽收");
                });
    }

    @Test
    void queriesManualCarrierAfterCancelledPickup() {
        when(claims.selectById(7L)).thenReturn(claim);
        when(shipments.selectByAfterSaleId(7L)).thenReturn(new AfterSaleReturnShipmentDO().setStatus("CANCELLED"));
        when(carriers.validateDeliveryExpress(1L)).thenReturn(new DeliveryExpressDO().setCode("YD"));
        when(orders.getOrder(1L)).thenReturn(new TradeOrderDO().setReceiverMobile("13800000000"));
        when(orders.getExpressTrackList("YD", "OLD", "13800000000"))
                .thenReturn(List.of(new ExpressTrackRespDTO().setContent("已揽收")));
        assertThat(service.refreshAdminTraces(7L)).singleElement().extracting("description").isEqualTo("已揽收");
    }
}
