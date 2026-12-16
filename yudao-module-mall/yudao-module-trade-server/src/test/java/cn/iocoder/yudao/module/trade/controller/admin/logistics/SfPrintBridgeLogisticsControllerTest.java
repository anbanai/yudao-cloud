package cn.iocoder.yudao.module.trade.controller.admin.logistics;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillBatchCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillOrderCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsPrintDeviceRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsPrintDeviceEnrollReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderRefundStatusEnum;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsManagementService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsWaybillService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.LOGISTICS_ACCOUNT_NOT_EXISTS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SfPrintBridgeLogisticsControllerTest {

    @Test
    void createOrderWaybillsProcessesOnlySelectedMerchantSubOrders() {
        LogisticsWaybillService waybillService = mock(LogisticsWaybillService.class);
        SfPrintBridgeLogisticsController controller = new SfPrintBridgeLogisticsController();
        ReflectionTestUtils.setField(controller, "managementService", mock(LogisticsManagementService.class));
        ReflectionTestUtils.setField(controller, "waybillService", waybillService);
        TradeOrderSubMapper orderSubMapper = mock(TradeOrderSubMapper.class);
        ReflectionTestUtils.setField(controller, "orderSubMapper", orderSubMapper);
        when(orderSubMapper.selectListByOrderId(1L)).thenReturn(List.of(
                subOrder(11L, 1L, 101L).setShippingCardId(7L), subOrder(12L, 1L, 202L).setShippingCardId(8L),
                subOrder(13L, 1L, 303L).setShippingCardId(9L).setStatus(TradeOrderStatusEnum.DELIVERED.getStatus())));
        LogisticsWaybillCreateReqVO first = new LogisticsWaybillCreateReqVO()
                .setOrderId(1L).setSubOrderId(11L).setDeviceId(7L);
        LogisticsWaybillCreateReqVO second = new LogisticsWaybillCreateReqVO()
                .setOrderId(1L).setSubOrderId(12L).setDeviceId(7L);
        when(waybillService.createWaybill(first)).thenReturn(new LogisticsWaybillRespVO()
                .setOrderId(1L).setSubOrderId(11L).setMerchantId(101L).setPrintStatus("PENDING"));
        when(waybillService.createWaybill(second)).thenReturn(new LogisticsWaybillRespVO()
                .setOrderId(1L).setSubOrderId(12L).setMerchantId(202L).setPrintStatus("PENDING"));

        List<LogisticsWaybillRespVO> results = controller.createOrderWaybills(
                new LogisticsWaybillOrderCreateReqVO().setOrderId(1L).setDeviceId(7L).setMerchantId(101L).setShippingCardId(7L)).getData();

        assertThat(results).extracting(LogisticsWaybillRespVO::getSubOrderId).containsExactly(11L);
        verify(waybillService).createWaybill(first);
        verify(waybillService, times(0)).createWaybill(second);
        verify(waybillService, times(0)).createWaybill(new LogisticsWaybillCreateReqVO()
                .setOrderId(1L).setSubOrderId(13L));
    }

    @Test
    void enrollDeviceDelegatesToTenantWideRegistrationAndPreventsCredentialCaching() {
        LogisticsManagementService managementService = mock(LogisticsManagementService.class);
        SfPrintBridgeLogisticsController controller = new SfPrintBridgeLogisticsController();
        ReflectionTestUtils.setField(controller, "managementService", managementService);
        ReflectionTestUtils.setField(controller, "waybillService", mock(LogisticsWaybillService.class));
        ReflectionTestUtils.setField(controller, "orderSubMapper", mock(TradeOrderSubMapper.class));
        when(managementService.enrollDevice()).thenReturn(new LogisticsPrintDeviceRespVO()
                .setConfigFile("encrypted-config"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        var result = controller.enrollDevice(response);

        assertThat(result.getData().getConfigFile()).isEqualTo("encrypted-config");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(managementService).enrollDevice();
    }

    @Test
    void enrollDevicePassesSelectedMerchantAndPreventsCredentialCaching() {
        LogisticsManagementService managementService = mock(LogisticsManagementService.class);
        SfPrintBridgeLogisticsController controller = new SfPrintBridgeLogisticsController();
        ReflectionTestUtils.setField(controller, "managementService", managementService);
        when(managementService.enrollDevice(41L)).thenReturn(new LogisticsPrintDeviceRespVO()
                .setDeviceName("甲的店铺-123abc").setConfigFile("encrypted-config"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        var result = controller.enrollDevice(response, new LogisticsPrintDeviceEnrollReqVO().setMerchantId(41L));

        assertThat(result.getData().getDeviceName()).isEqualTo("甲的店铺-123abc");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(managementService).enrollDevice(41L);
    }

    @Test
    void batchCreateWaybillContinuesAfterSingleBusinessFailure() {
        LogisticsWaybillService waybillService = mock(LogisticsWaybillService.class);
        SfPrintBridgeLogisticsController controller = new SfPrintBridgeLogisticsController();
        ReflectionTestUtils.setField(controller, "managementService", mock(LogisticsManagementService.class));
        ReflectionTestUtils.setField(controller, "waybillService", waybillService);
        TradeOrderSubMapper orderSubMapper = mock(TradeOrderSubMapper.class);
        ReflectionTestUtils.setField(controller, "orderSubMapper", orderSubMapper);
        when(orderSubMapper.selectListByOrderId(1L)).thenReturn(List.of(subOrder(11L, 1L, 101L).setShippingCardId(7L)));
        when(orderSubMapper.selectListByOrderId(2L)).thenReturn(List.of(subOrder(22L, 2L, 101L).setShippingCardId(7L)));
        when(waybillService.createWaybill(new LogisticsWaybillCreateReqVO()
                .setOrderId(1L).setSubOrderId(11L).setAccountId(10L)))
                .thenThrow(new ServiceException(LOGISTICS_ACCOUNT_NOT_EXISTS));
        when(waybillService.createWaybill(new LogisticsWaybillCreateReqVO()
                .setOrderId(2L).setSubOrderId(22L).setAccountId(10L)))
                .thenReturn(new LogisticsWaybillRespVO().setOrderId(2L).setSubOrderId(22L).setPrintStatus("PENDING"));

        List<LogisticsWaybillRespVO> results = controller.batchCreateWaybill(
                new LogisticsWaybillBatchCreateReqVO().setOrderIds(List.of(1L, 2L))
                        .setAccountId(10L).setMerchantId(101L).setShippingCardId(7L)).getData();

        assertThat(results).hasSize(2);
        assertThat(results.get(0).getOrderId()).isEqualTo(1L);
        assertThat(results.get(0).getErrorMessage()).contains("顺丰物流账号不存在");
        assertThat(results.get(0).getSubOrderId()).isEqualTo(11L);
        assertThat(results.get(1).getSubOrderId()).isEqualTo(22L);
        assertThat(results.get(1).getPrintStatus()).isEqualTo("PENDING");
    }

    @Test
    void batchCreateWaybillProcessesDuplicateOrderIdOnce() {
        LogisticsWaybillService waybillService = mock(LogisticsWaybillService.class);
        SfPrintBridgeLogisticsController controller = new SfPrintBridgeLogisticsController();
        ReflectionTestUtils.setField(controller, "managementService", mock(LogisticsManagementService.class));
        ReflectionTestUtils.setField(controller, "waybillService", waybillService);
        TradeOrderSubMapper orderSubMapper = mock(TradeOrderSubMapper.class);
        ReflectionTestUtils.setField(controller, "orderSubMapper", orderSubMapper);
        when(orderSubMapper.selectListByOrderId(1L)).thenReturn(List.of(subOrder(11L, 1L, 101L).setShippingCardId(7L)));
        when(orderSubMapper.selectListByOrderId(2L)).thenReturn(List.of(subOrder(22L, 2L, 101L).setShippingCardId(7L)));
        LogisticsWaybillCreateReqVO first = new LogisticsWaybillCreateReqVO().setOrderId(1L).setSubOrderId(11L);
        LogisticsWaybillCreateReqVO second = new LogisticsWaybillCreateReqVO().setOrderId(2L).setSubOrderId(22L);
        when(waybillService.createWaybill(first))
                .thenReturn(new LogisticsWaybillRespVO().setOrderId(1L).setSubOrderId(11L).setPrintStatus("PENDING"));
        when(waybillService.createWaybill(second))
                .thenReturn(new LogisticsWaybillRespVO().setOrderId(2L).setSubOrderId(22L).setPrintStatus("PENDING"));

        List<LogisticsWaybillRespVO> results = controller.batchCreateWaybill(
                new LogisticsWaybillBatchCreateReqVO().setOrderIds(List.of(1L, 1L, 2L)).setMerchantId(101L).setShippingCardId(7L)).getData();

        assertThat(results).extracting(LogisticsWaybillRespVO::getSubOrderId).containsExactly(11L, 22L);
        verify(waybillService, times(1)).createWaybill(first);
        verify(waybillService, times(1)).createWaybill(second);
    }

    @Test
    void orderAndBatchPrintingStayWithinMerchantAndCardFilters() {
        LogisticsWaybillService waybillService = mock(LogisticsWaybillService.class);
        TradeOrderSubMapper orderSubMapper = mock(TradeOrderSubMapper.class);
        SfPrintBridgeLogisticsController controller = new SfPrintBridgeLogisticsController();
        ReflectionTestUtils.setField(controller, "waybillService", waybillService);
        ReflectionTestUtils.setField(controller, "orderSubMapper", orderSubMapper);
        var matching = subOrder(11L, 1L, 101L).setShippingCardId(7L);
        var otherCard = subOrder(12L, 1L, 101L).setShippingCardId(8L);
        var otherMerchant = subOrder(13L, 1L, 102L).setShippingCardId(7L);
        var shipped = subOrder(14L, 1L, 101L).setShippingCardId(7L).setStatus(20);
        when(orderSubMapper.selectListByOrderId(1L)).thenReturn(List.of(matching, otherCard, otherMerchant, shipped));
        var expected = new LogisticsWaybillCreateReqVO().setOrderId(1L).setSubOrderId(11L).setDeviceId(21L);
        when(waybillService.createWaybill(expected)).thenReturn(new LogisticsWaybillRespVO().setSubOrderId(11L));

        var single = controller.createOrderWaybills(new LogisticsWaybillOrderCreateReqVO().setOrderId(1L)
                .setDeviceId(21L).setMerchantId(101L).setShippingCardId(7L)).getData();
        assertThat(single).extracting(LogisticsWaybillRespVO::getSubOrderId).containsExactly(11L);
        var batch = controller.batchCreateWaybill(new LogisticsWaybillBatchCreateReqVO().setOrderIds(List.of(1L))
                .setDeviceId(21L).setMerchantId(101L).setShippingCardId(7L)).getData();
        assertThat(batch).extracting(LogisticsWaybillRespVO::getSubOrderId).containsExactly(11L);
        verify(waybillService, times(2)).createWaybill(expected);
        org.mockito.Mockito.verifyNoMoreInteractions(waybillService);
    }

    @Test
    void noMatchingFulfillmentReturnsFailureWithoutCreatingAWaybill() {
        LogisticsWaybillService waybillService = mock(LogisticsWaybillService.class);
        TradeOrderSubMapper orderSubMapper = mock(TradeOrderSubMapper.class);
        SfPrintBridgeLogisticsController controller = new SfPrintBridgeLogisticsController();
        ReflectionTestUtils.setField(controller, "waybillService", waybillService);
        ReflectionTestUtils.setField(controller, "orderSubMapper", orderSubMapper);
        when(orderSubMapper.selectListByOrderId(1L)).thenReturn(List.of(subOrder(11L, 1L, 101L).setShippingCardId(7L)));

        var results = controller.createOrderWaybills(new LogisticsWaybillOrderCreateReqVO().setOrderId(1L)
                .setMerchantId(101L).setShippingCardId(8L)).getData();
        assertThat(results).singleElement().satisfies(result -> {
            assertThat(result.getStatus()).isEqualTo("FAILED");
            assertThat(result.getErrorCode()).isEqualTo("NO_UNDELIVERED_SUB_ORDER");
        });
        org.mockito.Mockito.verifyNoInteractions(waybillService);
    }

    private static TradeOrderSubDO subOrder(Long id, Long orderId, Long merchantId) {
        return new TradeOrderSubDO().setId(id).setOrderId(orderId).setMerchantId(merchantId)
                .setMerchantName("商家" + merchantId).setStatus(TradeOrderStatusEnum.UNDELIVERED.getStatus())
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
    }
}
