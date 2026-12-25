package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.infra.api.file.dto.FileCreateRespDTO;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsTraceRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderDeliveryReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.*;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.*;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderItemMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.enums.logistics.LogisticsPrintTaskStatusEnum;
import cn.iocoder.yudao.module.trade.enums.logistics.LogisticsWaybillStatusEnum;
import cn.iocoder.yudao.module.trade.enums.logistics.WechatLogisticsPrintStatusEnum;
import cn.iocoder.yudao.module.trade.enums.logistics.WechatLogisticsWaybillStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderRefundStatusEnum;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfApiException;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfLogisticsClient;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LogisticsWaybillServiceImplTest {

    @Test
    void printDeviceOptions_useConsistentFallbackName() {
        when(deviceMapper.selectOnlineSharedList(any())).thenReturn(List.of(
                new TradeLogisticsPrintDeviceDO().setId(42L).setDeviceCode("device-code").setDeviceName(" "),
                new TradeLogisticsPrintDeviceDO().setId(43L).setDeviceName("仓库A")));

        assertThat(service.getPrintDeviceOptions()).extracting("name")
                .containsExactly("PrintStation-42", "仓库A");
    }

    @Test
    void createWaybill_doesNotKeepSfSideEffectInsideLocalTransaction() throws Exception {
        Transactional transactional = LogisticsWaybillServiceImpl.class
                .getMethod("createWaybill", LogisticsWaybillCreateReqVO.class)
                .getAnnotation(Transactional.class);

        assertThat(transactional).isNull();
    }

    @Mock private TradeOrderMapper orderMapper;
    @Mock private TradeOrderSubMapper orderSubMapper;
    @Mock private TradeOrderItemMapper itemMapper;
    @Mock private TradeLogisticsAccountMapper accountMapper;
    @Mock private TradeLogisticsWaybillMapper waybillMapper;
    @Mock private TradeWechatLogisticsWaybillMapper wechatWaybillMapper;
    @Mock private TradeLogisticsPrintDeviceMapper deviceMapper;
    @Mock private MerchantShippingCardMapper shippingCardMapper;
    @Mock private TradeLogisticsPrintTaskMapper taskMapper;
    @Mock private TradeLogisticsTraceMapper traceMapper;
    @Mock private SfLogisticsClient sfClient;
    @Mock private LogisticsLabelNormalizer labelNormalizer;
    @Mock private FileApi fileApi;
    @Mock private ProductSkuApi productSkuApi;
    @Mock private SfLabelTemplateResolver templateResolver;
    @Mock private TradeMerchantLogisticsConfigService merchantLogisticsConfigService;
    private LogisticsWaybillServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new LogisticsWaybillServiceImpl();
        ReflectionTestUtils.setField(service, "orderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "orderSubMapper", orderSubMapper);
        ReflectionTestUtils.setField(service, "merchantLogisticsConfigService", merchantLogisticsConfigService);
        ReflectionTestUtils.setField(service, "orderItemMapper", itemMapper);
        ReflectionTestUtils.setField(service, "accountMapper", accountMapper);
        ReflectionTestUtils.setField(service, "waybillMapper", waybillMapper);
        ReflectionTestUtils.setField(service, "wechatWaybillMapper", wechatWaybillMapper);
        ReflectionTestUtils.setField(service, "deviceMapper", deviceMapper);
        ReflectionTestUtils.setField(service, "shippingCardMapper", shippingCardMapper);
        ReflectionTestUtils.setField(service, "taskMapper", taskMapper);
        ReflectionTestUtils.setField(service, "traceMapper", traceMapper);
        ReflectionTestUtils.setField(service, "sfClient", sfClient);
        ReflectionTestUtils.setField(service, "labelNormalizer", labelNormalizer);
        ReflectionTestUtils.setField(service, "fileApi", fileApi);
        ReflectionTestUtils.setField(service, "productSkuApi", productSkuApi);
        TradeOrderSubDO subOrder = new TradeOrderSubDO();
        subOrder.setId(20L);
        subOrder.setOrderId(10L);
        subOrder.setMerchantId(30L);
        subOrder.setMerchantName("商家 A");
        subOrder.setStatus(10);
        subOrder.setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        lenient().when(orderSubMapper.selectById(20L)).thenReturn(subOrder);
        lenient().when(deviceMapper.selectOnlineEnabled(isNull(), any(LocalDateTime.class))).thenReturn(null);
        ReflectionTestUtils.setField(service, "templateResolver", templateResolver);
        lenient().when(merchantLogisticsConfigService.getRequiredShippingConfig(30L)).thenReturn(
                new TradeMerchantLogisticsConfigDO().setMonthlyCard("CARD-30").setServiceCode("2")
                        .setSenderName("A 仓").setDefaultWeightKg(java.math.BigDecimal.ONE)
                        .setPaperWidthMm(76).setPaperHeightMm(130).setDpi(203));
        lenient().when(templateResolver.requireTemplate(any(), eq(76), eq(130), eq(203))).thenReturn("template-a");
    }

    @Test
    void getWaybills_usesLatestTaskDeviceNameAndAllowsMissingTask() {
        when(waybillMapper.selectListByOrderId(10L)).thenReturn(List.of(
                new TradeLogisticsWaybillDO().setId(40L), new TradeLogisticsWaybillDO().setId(41L)));
        when(taskMapper.selectListByWaybillIds(List.of(40L, 41L))).thenReturn(List.of(
                new TradeLogisticsPrintTaskDO().setWaybillId(40L).setDeviceId(7L),
                new TradeLogisticsPrintTaskDO().setWaybillId(40L).setDeviceId(6L)));
        when(deviceMapper.selectNamesByIds(Set.of(7L))).thenReturn(List.of(
                new TradeLogisticsPrintDeviceDO().setId(7L).setDeviceName("发货台")));

        assertThat(service.getWaybills(10L)).extracting("deviceName").containsExactly("发货台", null);
    }

    @Test
    void getPrintTasks_loadsCurrentNamesOnceAndAllowsMissingDevice() {
        when(taskMapper.selectListAll()).thenReturn(List.of(
                new TradeLogisticsPrintTaskDO().setDeviceId(7L), new TradeLogisticsPrintTaskDO().setDeviceId(8L),
                new TradeLogisticsPrintTaskDO().setDeviceId(7L)));
        when(deviceMapper.selectNamesByIds(Set.of(7L, 8L))).thenReturn(List.of(
                new TradeLogisticsPrintDeviceDO().setId(7L).setDeviceName("发货台")));

        assertThat(service.getPrintTasks()).extracting("deviceName").containsExactly("发货台", null, "发货台");
        verify(deviceMapper).selectNamesByIds(Set.of(7L, 8L));
    }

    @Test
    void getWaybill_onlyDisplaysCardRecordedAtCreation() {
        var legacy = new TradeLogisticsWaybillDO().setId(40L).setMerchantId(30L);
        var recorded = new TradeLogisticsWaybillDO().setId(41L).setMerchantId(30L)
                .setCreateRequestSnapshot("{\"monthlyCard\":\"OLD-1948\"}");
        when(waybillMapper.selectById(40L)).thenReturn(legacy);
        when(waybillMapper.selectById(41L)).thenReturn(recorded);

        assertThat(service.getWaybill(40L).getMerchantMonthlyCardMasked()).isNull();
        assertThat(service.getWaybill(41L).getMerchantMonthlyCardMasked()).isEqualTo("****1948");
        verifyNoInteractions(merchantLogisticsConfigService);
    }

    @Test
    void getOrderIdsWithSfWaybills_onlyReturnsCreatedWaybillsWithStoredLabels() {
        when(waybillMapper.selectListWithLabelByOrderIdsAndStatuses(anyCollection(), eq(List.of("CREATED"))))
                .thenReturn(List.of(new TradeLogisticsWaybillDO().setActiveOrderId(10L),
                        new TradeLogisticsWaybillDO().setActiveOrderId(null)));

        assertThat(service.getOrderIdsWithSfWaybills(List.of(10L, 20L))).containsExactly(10L);
        assertThat(service.getOrderIdsWithSfWaybills(List.of())).isEqualTo(Set.of());
    }

    @Test
    void createWaybill_doesNotCreateWaybillWhenNoOnlineDeviceExists() {
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(accountMapper.selectDefaultEnabled()).thenReturn(account());
        when(deviceMapper.selectOnlineEnabled(eq(30L), any())).thenReturn(null);

        assertThatThrownBy(() -> service.createWaybill(new LogisticsWaybillCreateReqVO()
                .setOrderId(10L).setSubOrderId(20L)))
                .hasMessageContaining("没有在线的顺丰打印工作站");

        verify(deviceMapper).selectOnlineEnabled(eq(30L), any());
        verify(waybillMapper, never()).insert(any(TradeLogisticsWaybillDO.class));
        verifyNoInteractions(sfClient);
    }

    @Test
    void createWaybill_timeoutPersistsUnknownAndDoesNotCreatePrintTask() {
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        TradeLogisticsAccountDO account = account();
        TradeLogisticsPrintDeviceDO device = readyDevice();
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(accountMapper.selectDefaultEnabled()).thenReturn(account);
        when(deviceMapper.selectOnlineEnabled(eq(30L), any())).thenReturn(device);
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(null);
        doAnswer(invocation -> {
            ((TradeLogisticsWaybillDO) invocation.getArgument(0)).setId(3L);
            return 1;
        }).when(waybillMapper).insert(any(TradeLogisticsWaybillDO.class));
        when(sfClient.createWaybill(eq(account), any()))
                .thenThrow(new SfApiException("TIMEOUT", "timeout", true, null));

        var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L));

        assertThat(result.getStatus()).isEqualTo(LogisticsWaybillStatusEnum.UNKNOWN.name());
        assertThat(result.getErrorCode()).isEqualTo("TIMEOUT");
        verify(sfClient).createWaybill(eq(account), argThat(payload -> payload.path("monthlyCard").asText().equals("CARD-30")
                && payload.path("contactInfoList").get(0).path("contact").asText().equals("A 仓")));
        verify(waybillMapper).insert(argThat((TradeLogisticsWaybillDO waybill) -> waybill.getMerchantId().equals(30L)));
        verify(taskMapper, never()).insert(any(TradeLogisticsPrintTaskDO.class));
        verify(sfClient, never()).getLabel(any(), anyString(), any());
    }

    @Test
    void originPackagesUseSelectedPrinterInsteadOfCardOrOrderDefaults() {
        var order = undeliveredOrder();
        var account = account();
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(accountMapper.selectDefaultEnabled()).thenReturn(account);
        var first = originSubOrder(20L, 40L, "成都");
        var second = originSubOrder(21L, 41L, "上海");
        when(orderSubMapper.selectById(20L)).thenReturn(first);
        when(orderSubMapper.selectById(21L)).thenReturn(second);
        when(merchantLogisticsConfigService.getRequiredOriginShippingConfig(any(), eq(account)))
                .thenAnswer(call -> {
                    TradeOrderSubDO sub = call.getArgument(0);
                    return new TradeMerchantLogisticsConfigDO().setMonthlyCard(sub.getMonthlyCard())
                            .setServiceCode("2").setSenderName(sub.getSenderCity()).setDefaultWeightKg(BigDecimal.ONE)
                            .setPaperWidthMm(76).setPaperHeightMm(130).setDpi(203);
                });
        when(deviceMapper.selectByIdAndMerchantScope(2L, 30L)).thenReturn(readyDevice().setId(2L));
        when(deviceMapper.selectByIdAndMerchantScope(9L, 30L)).thenReturn(readyDevice().setId(9L));
        when(sfClient.createWaybill(eq(account), any())).thenThrow(new SfApiException("TIMEOUT", "timeout", true, null));
        var requestA = new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L);
        requestA.setDeviceId(2L);
        var b = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(21L).setDeviceId(9L));
        var a = service.createWaybill(requestA);

        verify(sfClient, times(2)).createWaybill(eq(account), any());
        assertThat(b.getSenderCity()).isEqualTo("上海");
        assertThat(a.getSenderCity()).isEqualTo("成都");
        var waybills = ArgumentCaptor.forClass(TradeLogisticsWaybillDO.class);
        verify(waybillMapper, times(2)).insert(waybills.capture());
        assertThat(waybills.getAllValues()).extracting("subOrderId", "requestedDeviceId").containsExactly(
                org.assertj.core.groups.Tuple.tuple(21L, 9L), org.assertj.core.groups.Tuple.tuple(20L, 2L));
        assertThat(waybills.getAllValues()).extracting(w -> JsonUtils.parseTree(w.getCreateRequestSnapshot())
                .path("monthlyCard").asText()).containsExactly("CARD-41", "CARD-40");
        verify(deviceMapper, never()).selectOnlineEnabled(any(), any());
    }

    @Test
    void missingChannelCodeDoesNotBlockWaybillSubmission() {
        ReflectionTestUtils.setField(service, "channelCode", "");
        var account = account();
        var parcel = originSubOrder(20L, 40L, "成都");
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        when(orderSubMapper.selectById(20L)).thenReturn(parcel);
        when(accountMapper.selectDefaultEnabled()).thenReturn(account);
        when(deviceMapper.selectByIdAndMerchantScope(2L, 30L)).thenReturn(readyDevice());
        when(merchantLogisticsConfigService.getRequiredOriginShippingConfig(parcel, account)).thenReturn(
                new TradeMerchantLogisticsConfigDO().setMonthlyCard("CARD-40").setServiceCode("2")
                        .setDefaultWeightKg(BigDecimal.ONE).setPaperWidthMm(76).setPaperHeightMm(130).setDpi(203));
        when(sfClient.createWaybill(eq(account), any()))
                .thenThrow(new SfApiException("TIMEOUT", "timeout", true, null));
        var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L).setDeviceId(2L));

        assertThat(result.getStatus()).isEqualTo("UNKNOWN");
        assertThat(result.getShippingCardId()).isEqualTo(40L);
        verify(sfClient).createWaybill(eq(account), argThat(payload ->
                "CARD-40".equals(payload.path("monthlyCard").asText()) && !payload.has("extraInfoList")));
        verifyNoInteractions(taskMapper);
    }

    private static TradeOrderSubDO originSubOrder(Long id, Long cardId, String city) {
        return TradeOrderSubDO.builder().id(id).orderId(10L).merchantId(30L).status(10).refundStatus(0)
                .shippingCardId(cardId).monthlyCard("CARD-" + cardId).senderCity(city).build();
    }

    @Test
    void authorizedDelegateSuppliesCardAndDeviceForOriginalSubOrder() {
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        when(orderSubMapper.selectById(20L)).thenReturn(TradeOrderSubDO.builder().id(20L).orderId(10L)
                .merchantId(31L).status(10).refundStatus(0).build());
        when(merchantLogisticsConfigService.getRequiredDelegateShippingConfig(30L)).thenReturn(
                new TradeMerchantLogisticsConfigDO().setMonthlyCard("CARD-30").setServiceCode("2")
                        .setSenderName("A 仓").setDefaultWeightKg(BigDecimal.ONE)
                        .setPaperWidthMm(76).setPaperHeightMm(130).setDpi(203));
        when(accountMapper.selectDefaultEnabled()).thenReturn(account());
        when(deviceMapper.selectOnlineEnabled(eq(30L), any())).thenReturn(readyDevice());
        when(sfClient.createWaybill(any(), any())).thenThrow(new SfApiException("TIMEOUT", "timeout", true, null));

        var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L)
                .setSubOrderId(20L).setSfDelegateMerchantId(30L));

        assertThat(result.getMerchantId()).isEqualTo(31L);
        assertThat(result.getSfDelegateMerchantId()).isEqualTo(30L);
        assertThat(result.getSubOrderId()).isEqualTo(20L);
        verify(waybillMapper).insert(argThat((TradeLogisticsWaybillDO w) -> w.getRequestedDeviceId().equals(2L)
                && JsonUtils.parseTree(w.getCreateRequestSnapshot()).path("monthlyCard").asText().equals("CARD-30")));
    }

    @Test
    void createRefusesClosedDelegateBeforeCallingCarrier() {
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        when(merchantLogisticsConfigService.getRequiredDelegateShippingConfig(99L))
                .thenThrow(new IllegalStateException("已关闭平台代发"));
        assertThatThrownBy(() -> service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L)
                .setSubOrderId(20L).setSfDelegateMerchantId(99L))).hasMessageContaining("已关闭平台代发");
        verifyNoInteractions(deviceMapper, sfClient);
    }

    @Test
    void selfShippingCannotReuseAnotherStoresCardForUncertainWaybill() {
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(
                pendingWaybill("UNKNOWN").setSfDelegateMerchantId(31L));
        assertThatThrownBy(() -> service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L)
                .setSubOrderId(20L))).hasMessageContaining("原运单");
        verifyNoInteractions(sfClient);
    }

    @Test
    void failedDelegatedTaskRetriesOnDelegatePrinterAfterAssignmentIsCleared() {
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(
                pendingWaybill("CREATED").setSfDelegateMerchantId(31L));
        when(taskMapper.selectLatestByWaybillIdForUpdate(3L)).thenReturn(
                new TradeLogisticsPrintTaskDO().setStatus("FAILED"));
        when(deviceMapper.selectOnlineEnabled(eq(31L), any())).thenReturn(readyDevice().setMerchantId(31L));
        service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L)
                .setSfDelegateMerchantId(31L));
        verify(taskMapper).insert(argThat((TradeLogisticsPrintTaskDO t) -> t.getMerchantId().equals(31L)
                && t.getWaybillId().equals(3L)));
        verifyNoInteractions(sfClient);
    }

    @Test
    void siblingSubOrdersUseTheirOwnMerchantSettingsAndDevices() {
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(orderSubMapper.selectById(21L)).thenReturn(TradeOrderSubDO.builder().id(21L).orderId(10L)
                .merchantId(31L).status(10).refundStatus(TradeOrderRefundStatusEnum.NONE.getStatus()).build());
        when(accountMapper.selectDefaultEnabled()).thenReturn(account());
        when(merchantLogisticsConfigService.getRequiredShippingConfig(31L)).thenReturn(new TradeMerchantLogisticsConfigDO()
                .setMonthlyCard("CARD-31").setServiceCode("247").setReturnServiceCode("2")
                .setSenderName("B 仓").setDefaultWeightKg(BigDecimal.TEN)
                .setPaperWidthMm(100).setPaperHeightMm(150).setDpi(203));
        when(deviceMapper.selectOnlineEnabled(eq(30L), any())).thenReturn(readyDevice());
        when(deviceMapper.selectOnlineEnabled(eq(31L), any())).thenReturn(readyDevice().setId(6L).setMerchantId(31L));
        when(templateResolver.requireTemplate(any(), eq(100), eq(150), eq(203))).thenReturn("template-b");
        when(sfClient.createWaybill(any(), any())).thenThrow(new SfApiException("TIMEOUT", "timeout", true, null));

        service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L));
        service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(21L));

        var captor = ArgumentCaptor.forClass(TradeLogisticsWaybillDO.class);
        verify(waybillMapper, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).extracting("merchantId", "requestedDeviceId", "paperWidthMm", "templateCode")
                .containsExactly(org.assertj.core.groups.Tuple.tuple(30L, 2L, 76, "template-a"),
                        org.assertj.core.groups.Tuple.tuple(31L, 6L, 100, "template-b"));
        var requests = captor.getAllValues().stream().map(w -> JsonUtils.parseTree(w.getCreateRequestSnapshot())).toList();
        assertThat(requests).extracting(r -> r.path("monthlyCard").asText()).containsExactly("CARD-30", "CARD-31");
        assertThat(requests).extracting(r -> r.path("contactInfoList").get(0).path("contact").asText())
                .containsExactly("A 仓", "B 仓");
        assertThat(requests).extracting(r -> r.path("totalWeight").intValue()).containsExactly(1, 10);
        assertThat(requests).extracting(r -> r.path("expressTypeId").intValue()).containsExactly(2, 247);
    }

    @Test
    void createWaybill_retriesRejectedRequestWithUpdatedMerchantSettings() {
        var waybill = pendingWaybill("FAILED").setCreationRejected(true).setSfDelegateMerchantId(31L);
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        when(deviceMapper.selectOnlineEnabled(eq(30L), any())).thenReturn(readyDevice());
        var account = account();
        when(accountMapper.selectById(1L)).thenReturn(account);
        when(sfClient.createWaybill(eq(account), any())).thenAnswer(invocation -> {
            assertThat(waybill.getStatus()).isEqualTo("CREATING");
            assertThat(waybill.getSfDelegateMerchantId()).isNull();
            verify(waybillMapper).updateDelegateMerchant(3L, null);
            return new SfLogisticsClient.WaybillResult("original", "SF-1", JsonUtils.parseTree("{}"));
        });
        when(fileApi.isPrivateMasterSupported()).thenReturn(cn.iocoder.yudao.framework.common.pojo.CommonResult.success(true));
        when(sfClient.getLabel(account, "SF-1", "template-a")).thenReturn(new byte[]{1});
        when(labelNormalizer.preparePdf(any(), eq(76), eq(130), anyString(), anyList(), nullable(String.class), nullable(String.class))).thenReturn(new byte[]{2});
        when(fileApi.createPrivateFile(any(), eq("SF-1.pdf"), eq("trade/logistics/9/labels"), eq("application/pdf")))
                .thenReturn(new FileCreateRespDTO().setId(99L).setUrl("test-label"));
        TenantContextHolder.setTenantId(9L);
        try {
            var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L));
            assertThat(result.getServiceCode()).isEqualTo("2");
            assertThat(result.getJobId()).startsWith("JOB-");
            verify(sfClient).createWaybill(eq(account), argThat(payload -> payload.path("orderId").asText().equals("original")
                    && payload.path("expressTypeId").intValue() == 2
                    && payload.path("monthlyCard").asText().equals("CARD-30")
                    && payload.path("contactInfoList").get(0).path("contact").asText().equals("A 仓")));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Test
    void failedWaybillResubmitsStoredPayloadWithoutAuthorizationCheck() {
        var account = account();
        var waybill = pendingWaybill("FAILED").setCreationRejected(false);
        var originalRequest = JsonUtils.parseTree(waybill.getCreateRequestSnapshot());
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        when(orderSubMapper.selectById(20L)).thenReturn(originSubOrder(20L, 40L, "成都"));
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(accountMapper.selectById(1L)).thenReturn(account);
        when(deviceMapper.selectByIdAndMerchantScope(2L, 30L)).thenReturn(readyDevice());
        when(sfClient.createWaybill(account, originalRequest)).thenThrow(new SfApiException("TIMEOUT", "timeout", true, null));

        var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L)
                .setSubOrderId(20L).setDeviceId(2L).setAccountId(99L));

        assertThat(result.getStatus()).isEqualTo("UNKNOWN");
        verify(sfClient).createWaybill(account, originalRequest);
        verifyNoInteractions(merchantLogisticsConfigService);
    }

    @Test
    void failedWaybillWithStoredPayloadSubmitsWithoutAuthorizationCheck() {
        var account = account();
        var waybill = pendingWaybill("FAILED").setCreationRejected(false);
        var originalSnapshot = waybill.getCreateRequestSnapshot();
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        when(orderSubMapper.selectById(20L)).thenReturn(originSubOrder(20L, 40L, "成都"));
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(accountMapper.selectById(1L)).thenReturn(account);
        when(deviceMapper.selectByIdAndMerchantScope(2L, 30L)).thenReturn(readyDevice());
        when(sfClient.createWaybill(eq(account), any()))
                .thenThrow(new SfApiException("TIMEOUT", "timeout", true, null));

        var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L).setDeviceId(2L));

        assertThat(result.getStatus()).isEqualTo("UNKNOWN");
        assertThat(waybill.getCreateRequestSnapshot()).isEqualTo(originalSnapshot);
        verify(sfClient).createWaybill(eq(account), any());
        verifyNoInteractions(merchantLogisticsConfigService);
        verify(taskMapper, never()).insert(any(TradeLogisticsPrintTaskDO.class));
    }

    @Test
    void createWaybill_lookupFailureWithoutPrinterKeepsOriginalRequestAndNeverCreatesAgain() {
        when(orderSubMapper.selectById(20L)).thenReturn(originSubOrder(20L, 40L, "成都"));
        var waybill = pendingWaybill("UNKNOWN");
        var originalSnapshot = waybill.getCreateRequestSnapshot();
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        var account = account();
        when(accountMapper.selectById(1L)).thenReturn(account);
        when(sfClient.queryByProviderOrderNo(account, "original"))
                .thenThrow(new SfApiException("QUERY_REJECTED", "lookup failed"));

        for (int attempt = 0; attempt < 2; attempt++) {
            var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L));
            assertThat(result.getStatus()).isEqualTo("UNKNOWN");
        }

        assertThat(waybill.getCreateRequestSnapshot()).isEqualTo(originalSnapshot);
        verify(sfClient, times(2)).queryByProviderOrderNo(account, "original");
        verify(sfClient, never()).createWaybill(any(), any());
        verifyNoInteractions(merchantLogisticsConfigService, deviceMapper);
    }

    @Test
    void createWaybill_unknownWaybillWithoutDefaultDeviceStillReconcilesCarrierResult() {
        var waybill = pendingWaybill("UNKNOWN");
        when(orderSubMapper.selectById(20L)).thenReturn(originSubOrder(20L, 40L, "成都"));
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        var account = account();
        when(accountMapper.selectById(1L)).thenReturn(account);
        when(sfClient.queryByProviderOrderNo(account, "original"))
                .thenThrow(new SfApiException("QUERY_REJECTED", "lookup failed"));

        var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L));

        assertThat(result.getStatus()).isEqualTo("UNKNOWN");
        assertThat(result.getServiceCode()).isEqualTo("1");
        verify(sfClient).queryByProviderOrderNo(account, "original");
        verifyNoInteractions(deviceMapper);
        verify(taskMapper, never()).insert(any(TradeLogisticsPrintTaskDO.class));
    }

    @Test
    void createWaybill_duplicateProviderOrderIsReconciledByLookup() {
        var waybill = pendingWaybill("FAILED");
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());
        var account = account();
        when(accountMapper.selectById(1L)).thenReturn(account);
        when(deviceMapper.selectOnlineEnabled(eq(30L), any())).thenReturn(readyDevice());
        var originalRequest = JsonUtils.parseTree(waybill.getCreateRequestSnapshot());
        when(sfClient.createWaybill(account, originalRequest)).thenThrow(new SfApiException("8016", "重复下单"));
        when(sfClient.queryByProviderOrderNo(account, "original"))
                .thenThrow(new SfApiException("LOOKUP_FAILED", "查询失败"));

        var request = new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L);
        assertThat(service.createWaybill(request).getStatus()).isEqualTo("UNKNOWN");
        assertThat(service.createWaybill(request).getStatus()).isEqualTo("UNKNOWN");
        verify(sfClient, times(1)).createWaybill(eq(account), any());
        verify(sfClient, times(1)).queryByProviderOrderNo(account, "original");
        verifyNoInteractions(merchantLogisticsConfigService);
    }

    @Test
    void reconcileWaybill_doesNotCreateWhenStateChangedAfterJobRead() {
        var waybill = pendingWaybill("FAILED").setCreationRejected(true);
        when(waybillMapper.selectById(3L)).thenReturn(waybill);
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(undeliveredOrder());

        service.reconcileWaybill(3L);

        verifyNoInteractions(sfClient, deviceMapper, merchantLogisticsConfigService);
    }

    private TradeLogisticsWaybillDO pendingWaybill(String status) {
        return new TradeLogisticsWaybillDO().setId(3L).setOrderId(10L).setSubOrderId(20L).setMerchantId(30L)
                .setStatus(status).setAccountId(1L).setProviderOrderNo("original")
                .setPaperWidthMm(76).setPaperHeightMm(130).setDpi(203)
                .setTemplateCode("original-template").setCreateRequestSnapshot("""
                        {"monthlyCard":"OLD-CARD","orderId":"original","totalWeight":3.5,"expressTypeId":1}
                        """);
    }

    private TradeOrderDO undeliveredOrder() {
        return new TradeOrderDO().setId(10L).setStatus(10).setDeliveryType(1)
                .setReceiverName("测试").setReceiverMobile("13800000000").setReceiverAreaId(110105).setReceiverDetailAddress("测试路1号")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
    }

    @Test
    void legacyReprintCanTargetOnlyItsOriginalUnassignedDevice() {
        var waybill = new TradeLogisticsWaybillDO().setId(3L).setMerchantId(30L).setStatus("CREATED")
                .setRequestedDeviceId(2L).setLabelFileId(99L);
        when(waybillMapper.selectByIdForUpdate(3L)).thenReturn(waybill);
        when(deviceMapper.selectById(2L)).thenReturn(readyDevice().setMerchantId(null));
        assertThat(service.reprint(3L, 2L).getDeviceId()).isEqualTo(2L);
        assertThatThrownBy(() -> service.reprint(3L, 7L))
                .isInstanceOf(cn.iocoder.yudao.framework.common.exception.ServiceException.class);
        verify(taskMapper, times(1)).insert(any(TradeLogisticsPrintTaskDO.class));
    }

    @Test
    void waybillViewOffersReprintOnlyForAnAvailableLabelWithoutAnActiveTask() {
        var waybill = pendingWaybill("CREATED").setLabelFileId(99L);
        var task = new TradeLogisticsPrintTaskDO().setStatus("SUCCESS");
        when(waybillMapper.selectById(3L)).thenReturn(waybill);
        when(taskMapper.selectLatestByWaybillId(3L)).thenReturn(task);
        assertThat(service.getWaybill(3L).isReprintable()).isTrue();

        task.setStatus("PENDING");
        assertThat(service.getWaybill(3L).isReprintable()).isFalse();
        task.setStatus("SUCCESS");
        waybill.setLabelFileId(null);
        assertThat(service.getWaybill(3L).isReprintable()).isFalse();
    }

    @Test
    void reprintRequiresStoredLabel() {
        when(waybillMapper.selectByIdForUpdate(3L)).thenReturn(pendingWaybill("CREATED"));
        assertThatThrownBy(() -> service.reprint(3L, 2L))
                .isInstanceOf(cn.iocoder.yudao.framework.common.exception.ServiceException.class);
        verify(taskMapper, never()).insert(any(TradeLogisticsPrintTaskDO.class));
    }

    @Test
    void pendingReprintCannotCancelPreviouslyPrintedWaybill() {
        when(waybillMapper.selectByIdForUpdate(3L)).thenReturn(pendingWaybill("CREATED").setDeliveryStatus("PENDING"));
        when(taskMapper.selectLatestByWaybillIdForUpdate(3L)).thenReturn(new TradeLogisticsPrintTaskDO().setStatus("PENDING"));
        when(taskMapper.hasSuccessfulPrint(3L)).thenReturn(true);
        assertThatThrownBy(() -> service.cancelWaybill(3L))
                .isInstanceOf(cn.iocoder.yudao.framework.common.exception.ServiceException.class);
        verifyNoInteractions(sfClient);
    }

    @Test
    void successfulLabelCanBeReprintedOnceWhileNewTaskIsPending() {
        var waybill = pendingWaybill("CREATED").setRequestedDeviceId(2L).setLabelFileId(99L)
                .setWaybillNo("SF-1").setDeliveryStatus("DELIVERED");
        when(waybillMapper.selectByIdForUpdate(3L)).thenReturn(waybill);
        when(deviceMapper.selectById(2L)).thenReturn(readyDevice().setMerchantId(null));
        when(taskMapper.selectLatestByWaybillIdForUpdate(3L))
                .thenReturn(new TradeLogisticsPrintTaskDO().setStatus("SUCCESS"),
                        new TradeLogisticsPrintTaskDO().setStatus("PENDING"));

        assertThat(service.reprint(3L, 2L).getWaybillNo()).isEqualTo("SF-1");
        assertThatThrownBy(() -> service.reprint(3L, 2L))
                .isInstanceOf(cn.iocoder.yudao.framework.common.exception.ServiceException.class);
        verify(taskMapper).insert(org.mockito.ArgumentMatchers.<TradeLogisticsPrintTaskDO>argThat(
                task -> task.getWaybillId().equals(3L) && task.getLabelFileId().equals(99L)));
        verifyNoInteractions(sfClient);
    }

    @Test
    void createWaybill_refundingOrderIsRejectedBeforeCallingSf() {
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.PART.getStatus());
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);

        assertThatThrownBy(() -> service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L)))
                .isInstanceOf(cn.iocoder.yudao.framework.common.exception.ServiceException.class)
                .extracting("code")
                .isEqualTo(cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants
                        .ORDER_DELIVERY_FAIL_REFUND_STATUS_NOT_NONE.getCode());
        verifyNoInteractions(sfClient);
    }

    @Test
    void createWaybill_existingTaskReturnsSameJobWithoutCallingSfAgain() {
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        TradeLogisticsWaybillDO waybill = new TradeLogisticsWaybillDO().setId(3L).setOrderId(10L)
                .setOrderNo("T10").setStatus(LogisticsWaybillStatusEnum.CREATED.name());
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setJobId("JOB-1")
                .setStatus(LogisticsPrintTaskStatusEnum.PENDING.name());
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(orderSubMapper.selectById(20L)).thenReturn(originSubOrder(20L, 40L, "成都"));
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(taskMapper.selectLatestByWaybillIdForUpdate(3L)).thenReturn(task);

        var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L));

        assertThat(result.getJobId()).isEqualTo("JOB-1");
        assertThat(result).extracting("reused").isEqualTo(true);
        assertThat(result.getPrintStatus()).isEqualTo(LogisticsPrintTaskStatusEnum.PENDING.name());
        verifyNoInteractions(sfClient);
    }

    @Test
    void createWaybill_failedTaskCreatesFreshPrintTaskWithoutCallingSfAgain() {
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        TradeLogisticsWaybillDO waybill = new TradeLogisticsWaybillDO().setId(3L).setOrderId(10L)
                .setOrderNo("T10").setWaybillNo("SF1164867434966")
                .setStatus(LogisticsWaybillStatusEnum.CREATED.name()).setLabelFileId(99L)
                .setRequestedDeviceId(8L).setLabelUrl("https://files.example/label.png").setLabelChecksum("checksum")
                .setPaperWidthMm(100).setPaperHeightMm(150).setDpi(203);
        TradeLogisticsPrintTaskDO failedTask = new TradeLogisticsPrintTaskDO().setId(4L).setJobId("JOB-FAILED")
                .setWaybillId(3L).setStatus(LogisticsPrintTaskStatusEnum.FAILED.name());
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(deviceMapper.selectOnlineEnabled(eq(30L), any())).thenReturn(readyDevice());
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(taskMapper.selectLatestByWaybillIdForUpdate(3L)).thenReturn(failedTask);

        lenient().when(deviceMapper.selectById(8L)).thenReturn(readyDevice().setId(8L).setMerchantId(null));

        var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L));

        assertThat(result.getDeviceId()).isEqualTo(2L);
        assertThat(result.getPrintStatus()).isEqualTo(LogisticsPrintTaskStatusEnum.PENDING.name());
        assertThat(result.getJobId()).isNotEqualTo("JOB-FAILED");
        assertThat(result).extracting("reused").isEqualTo(false);
        verify(taskMapper).insert(argThat((TradeLogisticsPrintTaskDO task) -> task.getWaybillId().equals(3L)
                && task.getLabelFileId().equals(99L)
                && task.getStatus().equals(LogisticsPrintTaskStatusEnum.PENDING.name())));
        verifyNoInteractions(sfClient);
    }

    @Test
    void createWaybill_createdWithoutTaskUsesPrivateStorageWithoutCreatingSfOrderAgain() {
        when(orderSubMapper.selectById(20L)).thenReturn(new TradeOrderSubDO().setId(20L).setOrderId(10L)
                .setMerchantId(30L).setStatus(10).setRefundStatus(0).setBuyerRemark("周五收货").setMerchantRemark("单独打包"));
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        TradeLogisticsAccountDO account = account();
        TradeLogisticsWaybillDO waybill = new TradeLogisticsWaybillDO().setId(3L).setOrderId(10L)
                .setSubOrderId(20L).setOrderNo("T10").setMerchantId(30L).setAccountId(account.getId()).setWaybillNo("SF1164862794041")
                .setStatus(LogisticsWaybillStatusEnum.CREATED.name()).setDeliveryStatus("PENDING");
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(accountMapper.selectById(account.getId())).thenReturn(account);
        TradeLogisticsPrintDeviceDO sharedDevice = readyDevice().setMerchantId(null);
        when(deviceMapper.selectOnlineEnabled(isNull(), any())).thenReturn(sharedDevice);
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(waybillMapper.selectByIdForUpdate(3L)).thenReturn(waybill);
        when(fileApi.isPrivateMasterSupported()).thenReturn(cn.iocoder.yudao.framework.common.pojo.CommonResult.success(true));
        when(sfClient.getLabel(account, "SF1164862794041", "fm_existing")).thenReturn(new byte[]{1});
        when(labelNormalizer.preparePdf(any(), eq(100), eq(150), anyString(), anyList(), eq("周五收货"), eq("单独打包"))).thenReturn(new byte[]{2, 3});
        when(fileApi.createPrivateFile(any(), eq("SF1164862794041.pdf"),
                eq("trade/logistics/9/labels"), eq("application/pdf")))
                .thenReturn(new FileCreateRespDTO().setId(99L).setUrl("https://files.example/label.png"));

        TenantContextHolder.setTenantId(9L);
        try {
            var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L));

            assertThat(result.getJobId()).startsWith("JOB-");
            assertThat(waybill.getLabelFileId()).isEqualTo(99L);
            ArgumentCaptor<TradeLogisticsPrintTaskDO> taskCaptor =
                    ArgumentCaptor.forClass(TradeLogisticsPrintTaskDO.class);
            verify(taskMapper).insert(taskCaptor.capture());
            assertThat(taskCaptor.getValue().getFormat()).isEqualTo("pdf");
            assertThat(taskCaptor.getValue().getLabelFileId()).isEqualTo(99L);
            assertThat(taskCaptor.getValue().getMerchantId()).isEqualTo(30L);
            assertThat(taskCaptor.getValue().getDeviceId()).isEqualTo(sharedDevice.getId());
            verify(sfClient, never()).createWaybill(any(), any());
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Test
    void createWaybill_delegatedTaskKeepsDelegateMerchantForMerchantScopedDevice() {
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        TradeLogisticsAccountDO account = account();
        TradeLogisticsWaybillDO waybill = new TradeLogisticsWaybillDO().setId(3L).setOrderId(10L)
                .setOrderNo("T10").setMerchantId(31L).setSfDelegateMerchantId(30L).setAccountId(account.getId())
                .setWaybillNo("SF1164862794041").setStatus(LogisticsWaybillStatusEnum.CREATED.name())
                .setDeliveryStatus("PENDING");
        TradeLogisticsPrintDeviceDO delegateDevice = readyDevice().setMerchantId(30L);
        when(orderSubMapper.selectById(20L)).thenReturn(TradeOrderSubDO.builder().id(20L).orderId(10L)
                .merchantId(31L).status(10).refundStatus(0).build());
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(accountMapper.selectById(account.getId())).thenReturn(account);
        when(deviceMapper.selectOnlineEnabled(eq(30L), any())).thenReturn(delegateDevice);
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(waybill);
        when(waybillMapper.selectByIdForUpdate(3L)).thenReturn(waybill);
        when(fileApi.isPrivateMasterSupported()).thenReturn(cn.iocoder.yudao.framework.common.pojo.CommonResult.success(true));
        when(sfClient.getLabel(account, "SF1164862794041", "fm_existing")).thenReturn(new byte[]{1});
        when(labelNormalizer.preparePdf(any(), eq(100), eq(150), anyString(), anyList(), nullable(String.class), nullable(String.class))).thenReturn(new byte[]{2, 3});
        when(fileApi.createPrivateFile(any(), eq("SF1164862794041.pdf"),
                eq("trade/logistics/9/labels"), eq("application/pdf")))
                .thenReturn(new FileCreateRespDTO().setId(99L).setUrl("https://files.example/label.png"));

        TenantContextHolder.setTenantId(9L);
        try {
            service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L)
                    .setSfDelegateMerchantId(30L));

            verify(taskMapper).insert(argThat((TradeLogisticsPrintTaskDO task) ->
                    task.getMerchantId().equals(30L) && task.getDeviceId().equals(delegateDevice.getId())));
        } finally {
            TenantContextHolder.clear();
        }
    }

    @Test
    void createWaybill_activeWechatWaybillIsRejected() {
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(wechatWaybillMapper.selectByOrderIdForUpdate(10L)).thenReturn(new TradeWechatLogisticsWaybillDO()
                .setOrderId(10L).setStatus(WechatLogisticsWaybillStatusEnum.CREATED.name())
                .setPrintStatus(WechatLogisticsPrintStatusEnum.PENDING.name()));

        assertThatThrownBy(() -> service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L)))
                .isInstanceOf(cn.iocoder.yudao.framework.common.exception.ServiceException.class)
                .extracting("code")
                .isEqualTo(cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants
                        .WECHAT_LOGISTICS_WAYBILL_ALREADY_EXISTS.getCode());
        verifyNoInteractions(sfClient);
        verifyNoInteractions(accountMapper, deviceMapper);
    }

    @Test
    void createWaybill_cancelledWaybillCreatesNewAttemptWithUniqueProviderOrderNo() {
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        TradeLogisticsWaybillDO cancelled = new TradeLogisticsWaybillDO().setId(3L).setOrderId(10L)
                .setProviderOrderNo("YD-null-10").setStatus(LogisticsWaybillStatusEnum.CANCELLED.name());
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(accountMapper.selectDefaultEnabled()).thenReturn(account());
        when(deviceMapper.selectOnlineEnabled(eq(30L), any())).thenReturn(readyDevice());
        when(waybillMapper.selectByOrderIdForUpdate(10L, 20L)).thenReturn(cancelled);
        doAnswer(invocation -> {
            ((TradeLogisticsWaybillDO) invocation.getArgument(0)).setId(4L);
            return 1;
        }).when(waybillMapper).insert(any(TradeLogisticsWaybillDO.class));
        when(sfClient.createWaybill(any(), any()))
                .thenThrow(new SfApiException("REJECTED", "rejected", false, null));

        var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L));

        ArgumentCaptor<TradeLogisticsWaybillDO> captor = ArgumentCaptor.forClass(TradeLogisticsWaybillDO.class);
        verify(waybillMapper).insert(captor.capture());
        assertThat(captor.getValue().getId()).isEqualTo(4L);
        assertThat(captor.getValue().getProviderOrderNo()).startsWith("YD-null-10-")
                .isNotEqualTo(cancelled.getProviderOrderNo());
        assertThat(result.getStatus()).isEqualTo(LogisticsWaybillStatusEnum.FAILED.name());
        assertThat(captor.getValue().getCreationRejected()).isTrue();
    }

    @Test
    void createWaybill_deviceWithoutSavedPrinterUsesWorkstationDefault() {
        TradeOrderDO order = undeliveredOrder().setNo("T10")
                .setRefundStatus(TradeOrderRefundStatusEnum.NONE.getStatus());
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(order);
        when(accountMapper.selectDefaultEnabled()).thenReturn(account());
        when(deviceMapper.selectOnlineEnabled(eq(30L), any())).thenReturn(readyDevice());
        when(sfClient.createWaybill(any(), any()))
                .thenThrow(new SfApiException("REJECTED", "rejected", false, null));

        var result = service.createWaybill(new LogisticsWaybillCreateReqVO().setOrderId(10L).setSubOrderId(20L));

        assertThat(result.getStatus()).isEqualTo(LogisticsWaybillStatusEnum.FAILED.name());
        verify(sfClient).createWaybill(any(), any());
    }

    @Test
    void validateManualDelivery_failedWaybillDoesNotBlockFallback() {
        when(waybillMapper.selectActiveByOrderId(10L)).thenReturn(new TradeLogisticsWaybillDO()
                .setStatus(LogisticsWaybillStatusEnum.FAILED.name()));

        assertThatCode(() -> service.validateManualDelivery(10L, 8L, "SF-MANUAL"))
                .doesNotThrowAnyException();
    }

    @Test
    void validateManualDelivery_unknownWaybillStillBlocksFallback() {
        when(waybillMapper.selectActiveByOrderId(10L)).thenReturn(new TradeLogisticsWaybillDO()
                .setStatus(LogisticsWaybillStatusEnum.UNKNOWN.name()));

        assertThatThrownBy(() -> service.validateManualDelivery(10L, 8L, "SF-MANUAL"))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void validateManualDelivery_locksOrderBeforeCheckingActiveWaybill() {
        when(orderMapper.selectByIdForUpdate(10L)).thenReturn(new TradeOrderDO().setId(10L));
        when(waybillMapper.selectActiveByOrderId(10L)).thenReturn(null);

        service.validateManualDelivery(10L, 8L, "SF-MANUAL");

        var inOrder = inOrder(orderMapper, waybillMapper);
        inOrder.verify(orderMapper).selectByIdForUpdate(10L);
        inOrder.verify(waybillMapper).selectActiveByOrderId(10L);
    }

    @Test
    void validateManualDelivery_allowsSfExpressWithoutActiveWaybill() {
        when(waybillMapper.selectActiveByOrderId(10L)).thenReturn(null);

        assertThatCode(() -> service.validateManualDelivery(10L, null, 8L, "SF-MANUAL"))
                .doesNotThrowAnyException();
        verify(waybillMapper).selectActiveByOrderId(10L);
    }

    @Test
    void deliverManually_rejectsInvalidTrackingNumberBeforeChangingOrder() {
        TradeOrderDeliveryReqVO request = new TradeOrderDeliveryReqVO().setId(10L).setLogisticsId(8L)
                .setLogisticsNo("SF/123");

        assertThatThrownBy(() -> service.deliverManually(request))
                .hasMessageContaining("物流单号");

        verifyNoInteractions(orderMapper, waybillMapper);
    }

    @Test
    void deliverManually_allowsNoShipmentWithoutTrackingNumber() {
        TradeOrderUpdateService orderUpdateService = mock(TradeOrderUpdateService.class);
        ReflectionTestUtils.setField(service, "orderUpdateService", orderUpdateService);
        when(waybillMapper.selectActiveByOrderId(10L)).thenReturn(null);
        TradeOrderDeliveryReqVO request = new TradeOrderDeliveryReqVO().setId(10L)
                .setLogisticsId(TradeOrderDO.LOGISTICS_ID_NULL).setLogisticsNo("");

        assertThatCode(() -> service.deliverManually(request)).doesNotThrowAnyException();

        verify(orderUpdateService).deliveryOrder(request);
    }

    @Test
    void cancelWaybill_knownFailureKeepsTaskCancelledForManualReconciliation() {
        TradeLogisticsWaybillDO waybill = new TradeLogisticsWaybillDO().setId(3L).setAccountId(1L)
                .setProviderOrderNo("YD-9-10").setStatus(LogisticsWaybillStatusEnum.CREATED.name())
                .setDeliveryStatus("PENDING");
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(4L)
                .setStatus(LogisticsPrintTaskStatusEnum.PENDING.name());
        when(waybillMapper.selectByIdForUpdate(3L)).thenReturn(waybill);
        when(taskMapper.selectLatestByWaybillIdForUpdate(3L)).thenReturn(task);
        when(accountMapper.selectById(1L)).thenReturn(account());
        doThrow(new SfApiException("CANCEL_REJECTED", "cancel rejected"))
                .when(sfClient).cancelWaybill(any(), eq("YD-9-10"));

        assertThatThrownBy(() -> service.cancelWaybill(3L)).isInstanceOf(SfApiException.class);

        assertThat(waybill.getStatus()).isEqualTo(LogisticsWaybillStatusEnum.CANCEL_UNKNOWN.name());
        assertThat(task.getStatus()).isEqualTo(LogisticsPrintTaskStatusEnum.CANCELLED.name());
        verify(taskMapper).selectLatestByWaybillIdForUpdate(3L);
    }

    @Test
    void syncTrace_flattensRoutesInsideRouteResponses() {
        TradeLogisticsWaybillDO waybill = new TradeLogisticsWaybillDO().setId(3L).setAccountId(1L)
                .setWaybillNo("SF001").setStatus(LogisticsWaybillStatusEnum.CREATED.name());
        when(waybillMapper.selectById(3L)).thenReturn(waybill);
        when(accountMapper.selectById(1L)).thenReturn(account());
        when(sfClient.queryTrace(any(), eq("SF001"))).thenReturn(JsonUtils.parseTree("""
                {"routeResps":[{"mailNo":"SF001","routes":[
                  {"acceptTime":"2026-09-01 10:00:00","remark":"已揽收","opCode":"50"},
                  {"acceptTime":"2026-09-01 12:00:00","remark":"运输中","opCode":"30"},
                  {"acceptTime":"","remark":"缺少时间","opCode":"30"},
                  {"acceptTime":"2026-09-01 13:00:00","remark":"","opCode":"30"}
                ]}]}
                """));
        when(traceMapper.selectListByWaybillId(3L)).thenReturn(java.util.List.of());

        service.syncTrace(3L);

        ArgumentCaptor<TradeLogisticsTraceDO> captor = ArgumentCaptor.forClass(TradeLogisticsTraceDO.class);
        verify(traceMapper, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).extracting(TradeLogisticsTraceDO::getContent)
                .containsExactly("已揽收", "运输中");
        assertThat(captor.getAllValues()).extracting(TradeLogisticsTraceDO::getOperateTime)
                .containsExactly(LocalDateTime.of(2026, 9, 1, 10, 0),
                        LocalDateTime.of(2026, 9, 1, 12, 0));
    }

    @Test
    void syncTrace_supportsLegacyTopLevelRoutes() {
        TradeLogisticsWaybillDO waybill = new TradeLogisticsWaybillDO().setId(3L).setAccountId(1L)
                .setWaybillNo("SF001").setStatus(LogisticsWaybillStatusEnum.CREATED.name());
        when(waybillMapper.selectById(3L)).thenReturn(waybill);
        when(accountMapper.selectById(1L)).thenReturn(account());
        when(sfClient.queryTrace(any(), eq("SF001"))).thenReturn(JsonUtils.parseTree("""
                {"routes":[
                  {"acceptTime":"2026-09-01 10:00:00","remark":"已揽收","opCode":"50"}
                ]}
                """));
        when(traceMapper.selectListByWaybillId(3L)).thenReturn(java.util.List.of());

        service.syncTrace(3L);

        ArgumentCaptor<TradeLogisticsTraceDO> captor = ArgumentCaptor.forClass(TradeLogisticsTraceDO.class);
        verify(traceMapper).insert(captor.capture());
        assertThat(captor.getValue().getContent()).isEqualTo("已揽收");
    }

    @Test
    void syncTrace_existingProviderEventIsNotDeletedOrInsertedAgain() {
        TradeLogisticsWaybillDO waybill = new TradeLogisticsWaybillDO().setId(3L).setAccountId(1L)
                .setWaybillNo("SF001").setStatus(LogisticsWaybillStatusEnum.CREATED.name());
        when(waybillMapper.selectById(3L)).thenReturn(waybill);
        when(accountMapper.selectById(1L)).thenReturn(account());
        when(sfClient.queryTrace(any(), eq("SF001"))).thenReturn(JsonUtils.parseTree("""
                {"routes":[
                  {"id":"ROUTE-1","acceptTime":"2026-09-01 10:00:00","remark":"已揽收","opCode":"50"}
                ]}
                """));
        when(traceMapper.selectByWaybillIdAndProviderEventId(3L, "ROUTE-1"))
                .thenReturn(new TradeLogisticsTraceDO().setId(9L));
        when(traceMapper.selectListByWaybillId(3L)).thenReturn(List.of());

        service.syncTrace(3L);

        verify(traceMapper, never()).delete(TradeLogisticsTraceDO::getWaybillId, 3L);
        verify(traceMapper, never()).insert(any(TradeLogisticsTraceDO.class));
    }

    @Test
    void queryTrace_usesDefaultEnabledAccountWithoutLocalWaybill() {
        TradeLogisticsAccountDO account = account();
        when(accountMapper.selectDefaultEnabled()).thenReturn(account);
        when(sfClient.queryTrace(account, "SF001")).thenReturn(JsonUtils.parseTree("""
                {"routes":[
                  {"acceptTime":"2026-09-01 10:00:00","remark":"已揽收","opCode":"50", "acceptAddress":"上海"},
                  {"acceptTime":"","remark":"缺少时间","opCode":"30"}
                ]}
                """));

        List<LogisticsTraceRespVO> tracks = ((LogisticsWaybillService) service).queryTrace("SF001");

        assertThat(tracks).singleElement().satisfies(track -> {
            assertThat(track.getContent()).isEqualTo("已揽收");
            assertThat(track.getOperateTime()).isEqualTo(LocalDateTime.of(2026, 9, 1, 10, 0));
            assertThat(track.getLocation()).isEqualTo("上海");
        });
        verify(sfClient).queryTrace(account, "SF001");
        verifyNoInteractions(traceMapper);
    }

    private TradeLogisticsAccountDO account() {
        return new TradeLogisticsAccountDO().setId(1L).setLogisticsId(8L).setStatus(0)
                .setTemplateCode("fm_existing").setPaperWidthMm(100).setPaperHeightMm(150).setDpi(203);
    }

    private TradeLogisticsPrintDeviceDO readyDevice() {
        return new TradeLogisticsPrintDeviceDO().setMerchantId(30L).setId(2L).setDeviceCode("device-1")
                .setDeviceName("仓库电脑").setStatus(0).setLastPollTime(LocalDateTime.now());
    }
}
