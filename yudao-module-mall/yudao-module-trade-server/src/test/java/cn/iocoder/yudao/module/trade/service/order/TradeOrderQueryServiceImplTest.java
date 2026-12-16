package cn.iocoder.yudao.module.trade.service.order;

import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsTraceRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsWaybillDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.dto.ExpressTrackRespDTO;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsWaybillService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TradeOrderQueryServiceImplTest {

    private TradeOrderQueryServiceImpl service;
    private TradeOrderMapper orderMapper;
    private cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper parcels;
    private TradeLogisticsWaybillMapper waybillMapper;
    private LogisticsWaybillService waybillService;
    private DeliveryExpressService deliveryExpressService;

    @BeforeEach
    void setUp() {
        service = new TradeOrderQueryServiceImpl();
        parcels = mock(cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper.class);
        ReflectionTestUtils.setField(service, "tradeOrderSubMapper", parcels);
        orderMapper = mock(TradeOrderMapper.class);
        waybillMapper = mock(TradeLogisticsWaybillMapper.class);
        waybillService = mock(LogisticsWaybillService.class);
        deliveryExpressService = mock(DeliveryExpressService.class);
        ReflectionTestUtils.setField(service, "tradeOrderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "tradeLogisticsWaybillMapper", waybillMapper);
        ReflectionTestUtils.setField(service, "logisticsWaybillService", waybillService);
        ReflectionTestUtils.setField(service, "deliveryExpressService", deliveryExpressService);
    }

    @Test
    void filterOptionsDeduplicateLatestSnapshotsAndKeepHistoricalLabels() {
        var latest = new cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO()
                .setMerchantId(3L).setMerchantName("历史商家").setShippingCardId(12L).setShippingCardName("历史卡");
        var older = new cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO()
                .setMerchantId(3L).setMerchantName("旧名称").setShippingCardId(12L).setShippingCardName("旧卡名");
        var blank = new cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO()
                .setMerchantId(4L).setMerchantName(" ").setShippingCardId(13L);
        when(parcels.selectFilterOptions()).thenReturn(List.of(latest, older, blank));

        var all = service.getOrderFilterOptions(null);
        assertThat(all.getMerchants()).hasSize(2);
        assertThat(all.getMerchants().get(0).getName()).isEqualTo("历史商家");
        assertThat(all.getMerchants().get(1).getName()).isEqualTo("商家 #4");
        assertThat(all.getShippingCards()).hasSize(2);
        assertThat(all.getShippingCards().get(0).getName()).isEqualTo("历史卡");
        assertThat(all.getShippingCards().get(1).getName()).isEqualTo("发货卡 #13");
        var restricted = service.getOrderFilterOptions(3L);
        assertThat(restricted.getMerchants()).hasSize(2);
        assertThat(restricted.getShippingCards()).singleElement().satisfies(card -> {
            assertThat(card.getId()).isEqualTo(12L);
            assertThat(card.getMerchantId()).isEqualTo(3L);
        });
        assertThat(service.getOrderFilterOptions(99L).getShippingCards()).isEmpty();
    }

    @Test
    void queryCombinationStatusesOnlyForVisibleCombinationOrders() {
        var api = mock(cn.iocoder.yudao.module.promotion.api.combination.CombinationRecordApi.class);
        ReflectionTestUtils.setField(service, "combinationRecordApi", api);
        var ordinary = new TradeOrderDO().setId(1L).setType(0);
        var group = new TradeOrderDO().setId(2L).setType(3);
        when(api.getStatusesByOrderIds(List.of(2L))).thenReturn(
                cn.iocoder.yudao.framework.common.pojo.CommonResult.success(Map.of(2L, 0)));
        assertThat(service.getCombinationStatuses(List.of(ordinary))).isEmpty();
        assertThat(service.getCombinationStatuses(List.of(ordinary, group))).isEqualTo(Map.of(2L, 0));
    }

    @Test
    void getExpressTrackList_usesSfForOrderLinkedToCreatedSfWaybill() {
        String trackingNo = "SF123456789";
        LocalDateTime eventTime = LocalDateTime.of(2026, 12, 8, 14, 0);
        TradeOrderDO order = order(11L, trackingNo);
        when(orderMapper.selectById(11L)).thenReturn(order);
        when(deliveryExpressService.getDeliveryExpress(2L)).thenReturn(new DeliveryExpressDO().setCode("SF"));
        when(waybillMapper.selectCreatedByOrderIdAndWaybillNo(11L, trackingNo)).thenReturn(new TradeLogisticsWaybillDO()
                .setId(22L).setWaybillNo(trackingNo).setStatus("CREATED"));
        when(waybillService.syncTrace(22L)).thenReturn(List.of(new LogisticsTraceRespVO()
                .setContent("已揽收").setOperateTime(eventTime)));

        List<ExpressTrackRespDTO> tracks = service.getExpressTrackList(11L);

        assertThat(tracks).singleElement().satisfies(track -> {
            assertThat(track.getContent()).isEqualTo("已揽收");
            assertThat(track.getTime()).isEqualTo(eventTime);
        });
    }

    @Test
    void getExpressTrackList_queriesSfDirectlyWhenOrderHasNoLocalWaybill() {
        String trackingNo = "SF987654321";
        LocalDateTime eventTime = LocalDateTime.of(2026, 12, 8, 14, 0);
        when(orderMapper.selectById(11L)).thenReturn(order(11L, trackingNo));
        when(deliveryExpressService.getDeliveryExpress(2L)).thenReturn(new DeliveryExpressDO().setCode("SF"));
        when(waybillMapper.selectCreatedByOrderIdAndWaybillNo(11L, trackingNo)).thenReturn(null);
        when(waybillService.queryTrace(trackingNo)).thenReturn(List.of(new LogisticsTraceRespVO()
                .setContent("已揽收").setOperateTime(eventTime)));

        List<ExpressTrackRespDTO> tracks = service.getExpressTrackList(11L);

        assertThat(tracks).singleElement().satisfies(track -> {
            assertThat(track.getContent()).isEqualTo("已揽收");
            assertThat(track.getTime()).isEqualTo(eventTime);
        });
        verify(waybillService).queryTrace(trackingNo);
    }

    @Test
    void getExpressTrackList_returnsEmptyForSfOrderWithoutWaybillNumber() {
        when(orderMapper.selectById(11L)).thenReturn(order(11L, null));
        when(deliveryExpressService.getDeliveryExpress(2L)).thenReturn(new DeliveryExpressDO().setCode("SF"));

        assertThat(service.getExpressTrackList(11L)).isEmpty();

        org.mockito.Mockito.verifyNoInteractions(waybillMapper, waybillService);
    }

    @Test
    void packageTrackRequiresBothBuyerAndOrderOwnership() {
        org.junit.jupiter.api.Assertions.assertThrows(cn.iocoder.yudao.framework.common.exception.ServiceException.class,
                () -> service.getPackageTrackList(11L, 8L, 33L));
        org.mockito.Mockito.verifyNoInteractions(parcels);
        when(orderMapper.selectByIdAndUserId(11L, 8L)).thenReturn(order(11L, "main"));
        when(parcels.selectById(33L)).thenReturn(new cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO().setOrderId(12L));
        org.junit.jupiter.api.Assertions.assertThrows(cn.iocoder.yudao.framework.common.exception.ServiceException.class,
                () -> service.getPackageTrackList(11L, 8L, 33L));
        org.mockito.Mockito.verifyNoInteractions(waybillService);
    }

    @Test
    void packageTrackUsesOnlySelectedPackageWaybill() {
        when(orderMapper.selectByIdAndUserId(11L, 8L)).thenReturn(order(11L, "main"));
        var parcel = new cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO().setOrderId(11L).setLogisticsId(2L);
        when(parcels.selectById(33L)).thenReturn(parcel);
        assertThat(service.getPackageTrackList(11L, 8L, 33L)).isEmpty();
        parcel.setLogisticsNo("SF888");
        when(deliveryExpressService.getDeliveryExpress(2L)).thenReturn(new DeliveryExpressDO().setCode("SF"));
        service.getPackageTrackList(11L, 8L, 33L);
        verify(waybillService).queryTrace("SF888");
    }

    private static TradeOrderDO order(Long id, String trackingNo) {
        return new TradeOrderDO().setId(id).setLogisticsId(2L).setLogisticsNo(trackingNo)
                .setReceiverMobile("13800138000");
    }

    @Test
    void getOrderSummary_includesProductCountForUnrefundedOrders() {
        when(orderMapper.selectOrderSummaryGroupByRefundStatus(new TradeOrderPageReqVO(),
                java.util.Collections.emptySet())).thenReturn(List.of(
                Map.of("refundStatus", 0, "count", 2L, "price", 1500L, "productCount", 3),
                Map.of("refundStatus", 10, "count", 1L, "price", 500L, "productCount", 1)));

        var summary = service.getOrderSummary(new TradeOrderPageReqVO());

        assertThat(summary.getOrderCount()).isEqualTo(2L);
        assertThat(summary.getOrderPayPrice()).isEqualTo(1500L);
        assertThat(summary.getProductCount()).isEqualTo(3L);
        assertThat(summary.getAfterSaleCount()).isEqualTo(1L);
    }
}
