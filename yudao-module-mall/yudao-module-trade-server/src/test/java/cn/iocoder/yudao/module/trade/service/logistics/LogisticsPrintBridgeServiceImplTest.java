package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.trade.controller.internal.logistics.vo.PrintBridgeStatusReqVO;
import cn.iocoder.yudao.module.trade.controller.internal.logistics.vo.PrintBridgeTaskRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintDeviceDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintEventDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintTaskDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsWaybillDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsPrintDeviceMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsPrintEventMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsPrintTaskMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsWaybillMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.order.TradeOrderSubMapper;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import cn.iocoder.yudao.module.trade.enums.logistics.LogisticsPrintTaskStatusEnum;
import cn.iocoder.yudao.module.trade.service.order.TradeOrderUpdateService;
import org.springframework.transaction.annotation.Transactional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LogisticsPrintBridgeServiceImplTest {

    @Mock
    private TradeLogisticsPrintDeviceMapper deviceMapper;
    @Mock
    private TradeLogisticsPrintTaskMapper taskMapper;
    @Mock
    private TradeLogisticsPrintEventMapper eventMapper;
    @Mock
    private TradeLogisticsWaybillMapper waybillMapper;
    @Mock
    private TradeOrderUpdateService orderUpdateService;
    @Mock
    private FileApi fileApi;
    @Mock
    private TradeOrderMapper orderMapper;
    @Mock
    private TradeOrderSubMapper subOrderMapper;

    private LogisticsPrintBridgeServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new LogisticsPrintBridgeServiceImpl();
        ReflectionTestUtils.setField(service, "deviceMapper", deviceMapper);
        ReflectionTestUtils.setField(service, "taskMapper", taskMapper);
        ReflectionTestUtils.setField(service, "eventMapper", eventMapper);
        ReflectionTestUtils.setField(service, "waybillMapper", waybillMapper);
        ReflectionTestUtils.setField(service, "orderUpdateService", orderUpdateService);
        ReflectionTestUtils.setField(service, "fileApi", fileApi);
        ReflectionTestUtils.setField(service, "orderMapper", orderMapper);
        ReflectionTestUtils.setField(service, "subOrderMapper", subOrderMapper);
    }

    @Test
    void authenticate_rejectsTokenBoundToAnotherDeviceCode() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setDeviceCode("packing-01").setStatus(0);
        when(deviceMapper.selectByTokenHashIgnoreTenant(LogisticsTokenUtils.hash("secret-token"))).thenReturn(device);

        assertThatThrownBy(() -> service.authenticate("secret-token", "packing-02", "另一台电脑"))
                .isInstanceOf(ServiceException.class);
    }

    @Test
    void authenticate_firstPollAtomicallyAdoptsPrintBridgeIdentity() {
        TradeLogisticsPrintDeviceDO pending = new TradeLogisticsPrintDeviceDO().setId(9L).setTenantId(3L)
                .setDeviceCode("generated-device-id").setDeviceName("PrintStation-9").setStatus(0)
                .setEnrollmentKey("ACTIVE")
                .setTokenCreatedTime(LocalDateTime.now());
        when(deviceMapper.selectByTokenHashIgnoreTenant(LogisticsTokenUtils.hash("secret-token")))
                .thenReturn(pending);
        when(deviceMapper.bindPendingDevice(9L, LogisticsTokenUtils.hash("secret-token"), "generated-device-id", "packing-station"))
                .thenReturn(1);

        TradeLogisticsPrintDeviceDO actual = service.authenticate(
                "secret-token", "generated-device-id", "packing-station");

        assertThat(actual.getDeviceCode()).isEqualTo("generated-device-id");
        assertThat(actual.getDeviceName()).isEqualTo("packing-station");
        verify(deviceMapper).bindPendingDevice(9L, LogisticsTokenUtils.hash("secret-token"), "generated-device-id", "packing-station");
    }

    @Test
    void authenticate_firstPollWithoutOptionalDeviceHeadersUsesGeneratedIdentity() {
        TradeLogisticsPrintDeviceDO pending = new TradeLogisticsPrintDeviceDO().setId(9L).setTenantId(3L)
                .setDeviceCode("generated-device-id").setDeviceName("打印工作站-123456").setStatus(0)
                .setEnrollmentKey("ACTIVE").setTokenCreatedTime(LocalDateTime.now());
        when(deviceMapper.selectByTokenHashIgnoreTenant(LogisticsTokenUtils.hash("secret-token")))
                .thenReturn(pending);
        when(deviceMapper.bindPendingDevice(9L, LogisticsTokenUtils.hash("secret-token"), "generated-device-id", "打印工作站-123456"))
                .thenReturn(1);

        TradeLogisticsPrintDeviceDO actual = service.authenticate("secret-token", null, null);

        assertThat(actual.getDeviceCode()).isEqualTo("generated-device-id");
        verify(deviceMapper).bindPendingDevice(9L, LogisticsTokenUtils.hash("secret-token"), "generated-device-id", "打印工作站-123456");
    }

    @Test
    void authenticate_boundTokenAllowsMissingOptionalDeviceHeader() {
        TradeLogisticsPrintDeviceDO bound = new TradeLogisticsPrintDeviceDO()
                .setDeviceCode("bound-device").setStatus(0);
        when(deviceMapper.selectByTokenHashIgnoreTenant(LogisticsTokenUtils.hash("secret-token")))
                .thenReturn(bound);

        assertThat(service.authenticate("secret-token", null, null)).isSameAs(bound);
    }

    @Test
    void authenticate_pendingTokenAdoptsExistingPrintBridgeDeviceIdentity() {
        TradeLogisticsPrintDeviceDO pending = new TradeLogisticsPrintDeviceDO().setId(9L).setTenantId(3L)
                .setDeviceCode("configured-device-id").setDeviceName("PrintStation-9").setStatus(0)
                .setEnrollmentKey("ACTIVE").setTokenCreatedTime(LocalDateTime.now());
        when(deviceMapper.selectByTokenHashIgnoreTenant(LogisticsTokenUtils.hash("secret-token")))
                .thenReturn(pending);
        when(deviceMapper.bindPendingDevice(9L, LogisticsTokenUtils.hash("secret-token"), "existing-device-id", "packing-station"))
                .thenReturn(1);

        TradeLogisticsPrintDeviceDO actual = service.authenticate(
                "secret-token", "existing-device-id", "  packing-station  ");

        assertThat(actual.getDeviceCode()).isEqualTo("existing-device-id");
        verify(deviceMapper).bindPendingDevice(9L, LogisticsTokenUtils.hash("secret-token"), "existing-device-id", "packing-station");
    }

    @Test
    void authenticate_rejectsExpiredFirstPollEnrollment() {
        TradeLogisticsPrintDeviceDO pending = new TradeLogisticsPrintDeviceDO().setId(9L).setTenantId(3L)
                .setDeviceCode("pending-123").setEnrollmentKey("ACTIVE").setStatus(0)
                .setTokenCreatedTime(LocalDateTime.now().minusMinutes(11));
        when(deviceMapper.selectByTokenHashIgnoreTenant(LogisticsTokenUtils.hash("secret-token")))
                .thenReturn(pending);

        assertThatThrownBy(() -> service.authenticate("secret-token", "generated-device-id", "仓库电脑"))
                .isInstanceOf(ServiceException.class);
        verify(deviceMapper, never()).bindPendingDevice(any(), any(), any(), any());
    }

    @Test
    void authenticate_boundTokenCannotBeReusedByAnotherDevice() {
        TradeLogisticsPrintDeviceDO bound = new TradeLogisticsPrintDeviceDO().setId(9L).setTenantId(3L)
                .setDeviceCode("bound-device").setStatus(0);
        when(deviceMapper.selectByTokenHashIgnoreTenant(LogisticsTokenUtils.hash("secret-token")))
                .thenReturn(bound);

        assertThatThrownBy(() -> service.authenticate("secret-token", "another-device", "另一台电脑"))
                .isInstanceOf(ServiceException.class);
    }

    @Test
    void authenticate_rejectsOversizedDeviceIdentityBeforeDatabaseLookup() {
        assertThatThrownBy(() -> service.authenticate("secret-token", "x".repeat(129), "仓库电脑"))
                .isInstanceOf(ServiceException.class);

        verifyNoInteractions(deviceMapper);
    }

    @Test
    void report_doesNotWrapSuccessReceiptAndDeliveryInOneTransaction() throws Exception {
        Transactional transactional = LogisticsPrintBridgeServiceImpl.class
                .getMethod("report", TradeLogisticsPrintDeviceDO.class, PrintBridgeStatusReqVO.class)
                .getAnnotation(Transactional.class);

        assertThat(transactional).isNull();
    }

    @Test
    void report_requeuesDownloadFailureAsNewTask() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setStatus(0);
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(2L).setWaybillId(3L)
                .setOrderId(4L).setMerchantId(5L).setDeviceId(1L).setJobId("JOB-1")
                .setRequestId("REQ-1").setStatus(LogisticsPrintTaskStatusEnum.DISPATCHED.name())
                .setFormat("image").setLabelFileId(99L).setLabelUrl("private://label.png")
                .setChecksum("checksum").setPaperWidthMm(76).setPaperHeightMm(130).setDpi(203)
                .setCopies(1).setTestFlag(false).setAutoRetryCount(0);
        when(taskMapper.selectByJobIdForUpdate("JOB-1")).thenReturn(task);
        when(eventMapper.selectByEventId("EVENT-1")).thenReturn(null);
        PrintBridgeStatusReqVO request = new PrintBridgeStatusReqVO().setEvent("status")
                .setEventId("EVENT-1").setJobId("JOB-1").setStatus("failed")
                .setMessage("download failed: error sending request for url (https://files.example/label.png?X-Amz-Signature=secret)");

        service.report(device, request);

        var retry = org.mockito.ArgumentCaptor.forClass(TradeLogisticsPrintTaskDO.class);
        verify(taskMapper).insert(retry.capture());
        assertThat(task.getStatus()).isEqualTo(LogisticsPrintTaskStatusEnum.FAILED.name());
        assertThat(retry.getValue().getJobId()).isNotEqualTo(task.getJobId());
        assertThat(retry.getValue().getStatus()).isEqualTo(LogisticsPrintTaskStatusEnum.PENDING.name());
        assertThat(retry.getValue().getAutoRetryCount()).isEqualTo(1);
        assertThat(retry.getValue().getRetryOfTaskId()).isEqualTo(task.getId());
        assertThat(retry.getValue().getWaybillId()).isEqualTo(task.getWaybillId());
        assertThat(retry.getValue().getDeviceId()).isEqualTo(task.getDeviceId());
        assertThat(retry.getValue().getLabelFileId()).isEqualTo(task.getLabelFileId());
        assertThat(task.getLastError()).contains("https://files.example/label.png?[query redacted]")
                .doesNotContain("X-Amz-Signature");
        var event = org.mockito.ArgumentCaptor.forClass(TradeLogisticsPrintEventDO.class);
        verify(eventMapper).insert(event.capture());
        assertThat(event.getValue().getRawPayload()).doesNotContain("X-Amz-Signature");
    }

    @Test
    void report_doesNotAutomaticallyRetryPrinterFailure() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setStatus(0);
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(2L).setWaybillId(3L)
                .setDeviceId(1L).setJobId("JOB-1").setStatus(LogisticsPrintTaskStatusEnum.ACCEPTED.name())
                .setAutoRetryCount(0);
        when(taskMapper.selectByJobIdForUpdate("JOB-1")).thenReturn(task);
        when(eventMapper.selectByEventId("EVENT-1")).thenReturn(null);
        PrintBridgeStatusReqVO request = new PrintBridgeStatusReqVO().setEvent("status")
                .setEventId("EVENT-1").setJobId("JOB-1").setStatus("failed")
                .setMessage("printer failed: paper jam");

        service.report(device, request);

        verify(taskMapper, never()).insert(any(TradeLogisticsPrintTaskDO.class));
    }

    @Test
    void report_doesNotRetryDownloadFailureAfterRetryLimit() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setStatus(0);
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(2L).setWaybillId(3L)
                .setDeviceId(1L).setJobId("JOB-1").setStatus(LogisticsPrintTaskStatusEnum.DISPATCHED.name())
                .setAutoRetryCount(3);
        when(taskMapper.selectByJobIdForUpdate("JOB-1")).thenReturn(task);
        when(eventMapper.selectByEventId("EVENT-1")).thenReturn(null);
        PrintBridgeStatusReqVO request = new PrintBridgeStatusReqVO().setEvent("status")
                .setEventId("EVENT-1").setJobId("JOB-1").setStatus("failed")
                .setMessage("download failed: connection timed out");

        service.report(device, request);

        verify(taskMapper, never()).insert(any(TradeLogisticsPrintTaskDO.class));
    }

    @Test
    void pull_rejectsPublicOrInsecureLabelUrl() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setStatus(0);
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(2L).setDeviceId(1L)
                .setJobId("JOB-1").setRequestId("REQ-1").setStatus(LogisticsPrintTaskStatusEnum.PENDING.name())
                .setFormat("image").setLabelFileId(99L).setLabelUrl("http://files.example/label.png")
                .setPaperWidthMm(100).setPaperHeightMm(150).setCopies(1);
        when(taskMapper.selectClaimable(eq(1L), any())).thenReturn(task);
        when(fileApi.presignGetUrl(99L, 900))
                .thenReturn(cn.iocoder.yudao.framework.common.pojo.CommonResult.success(task.getLabelUrl()));

        assertThatThrownBy(() -> service.pull(device, "packing-01"))
                .hasRootCauseInstanceOf(ServiceException.class);
    }

    @Test
    void pull_usesWorkstationCurrentDefaultPrinter() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setStatus(0).setPrinterName("Deli GS050DY");
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(2L).setDeviceId(1L)
                .setJobId("JOB-1").setRequestId("REQ-1").setStatus(LogisticsPrintTaskStatusEnum.PENDING.name())
                .setFormat("image").setLabelFileId(99L).setLabelUrl("private://label.png")
                .setPaperWidthMm(76).setPaperHeightMm(130).setCopies(1);
        when(taskMapper.selectClaimable(eq(1L), any())).thenReturn(task);
        when(fileApi.presignGetUrl(99L, 900))
                .thenReturn(cn.iocoder.yudao.framework.common.pojo.CommonResult.success(
                        "https://files.example/label.png?signature=x&expires=1"));

        var response = service.pull(device, "仓库电脑");

        assertThat(response.getPrinterName()).isNull();
    }

    @Test
    void pull_usesTaskFileStorageWhenPrivateMasterWasSwitched() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setStatus(0);
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(2L).setDeviceId(1L)
                .setJobId("JOB-1").setRequestId("REQ-1").setStatus(LogisticsPrintTaskStatusEnum.PENDING.name())
                .setFormat("image").setLabelFileId(99L).setLabelUrl("private://label.png")
                .setPaperWidthMm(76).setPaperHeightMm(130).setCopies(1);
        when(taskMapper.selectClaimable(eq(1L), any())).thenReturn(task);
        when(fileApi.presignGetUrl(99L, 900))
                .thenReturn(cn.iocoder.yudao.framework.common.pojo.CommonResult.success(
                        "https://files.example/label.png?signature=x&expires=1"));

        PrintBridgeTaskRespVO response = service.pull(device, "packing-01");

        assertThat(response.getJobId()).isEqualTo("JOB-1");
        verify(fileApi).presignGetUrl(99L, 900);
    }

    @Test
    void pull_syncsUtf8DeviceNameFromServletHeader() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setDeviceName("PrintStation-1");
        String name = "仓库电脑 + 1号 🖨";
        String header = new String(name.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);

        service.pull(device, header);

        verify(deviceMapper).updateById(argThat((TradeLogisticsPrintDeviceDO updated) ->
                updated.getLastPollTime() != null && name.equals(updated.getDeviceName())));
    }

    @ParameterizedTest
    @ValueSource(strings = {"PrintStation-1", "原工作站"})
    void pull_syncsChangedNameEvenWithoutPrintTask(String previousName) {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setDeviceName(previousName);

        service.pull(device, "  Warehouse-01  ");

        verify(deviceMapper).updateById(argThat((TradeLogisticsPrintDeviceDO updated) ->
                updated.getLastPollTime() != null && "Warehouse-01".equals(updated.getDeviceName())));
    }

    @Test
    void pull_limitsDecodedNameTo128CharactersWithoutSplittingSurrogatePair() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setDeviceName("PrintStation-1");
        String name = "仓".repeat(127) + "🖨";

        service.pull(device, name + "超长");

        verify(deviceMapper).updateById(argThat((TradeLogisticsPrintDeviceDO updated) ->
                name.equals(updated.getDeviceName())));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "  Warehouse-01 ", "bad\nname", "bad\u00ff", "乱码\ufffd"})
    void pull_onlyUpdatesHeartbeatForMissingInvalidOrUnchangedName(String header) {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setDeviceName("Warehouse-01");

        service.pull(device, header);

        verify(deviceMapper).updateById(argThat((TradeLogisticsPrintDeviceDO updated) ->
                updated.getLastPollTime() != null && updated.getDeviceName() == null));
    }

    @Test
    void report_acceptsTaskForAnotherMerchantOnTenantSharedDevice() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO().setId(1L)
                .setTenantId(9L);
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(2L)
                .setDeviceId(1L).setMerchantId(42L).setJobId("JOB-1");
        when(taskMapper.selectByJobIdForUpdate("JOB-1")).thenReturn(task);
        when(eventMapper.selectByEventId("EVENT-1")).thenReturn(new TradeLogisticsPrintEventDO());
        var receipt = new PrintBridgeStatusReqVO().setJobId("JOB-1").setEventId("EVENT-1").setStatus("success");

        service.report(device, receipt);

        verify(eventMapper).selectByEventId("EVENT-1");
        verify(eventMapper, never()).insert(any(TradeLogisticsPrintEventDO.class));
        verifyNoInteractions(orderUpdateService);
    }

    @Test
    void report_acceptedDoesNotDeliverOrder() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setDeviceCode("packing-01").setStatus(0);
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(2L).setWaybillId(3L).setOrderId(4L)
                .setDeviceId(1L).setJobId("JOB-1").setStatus(LogisticsPrintTaskStatusEnum.DISPATCHED.name());
        PrintBridgeStatusReqVO request = new PrintBridgeStatusReqVO().setEvent("status").setEventId("EVENT-1")
                .setJobId("JOB-1").setStatus("accepted").setMessage("queued");
        when(taskMapper.selectByJobIdForUpdate("JOB-1")).thenReturn(task);
        when(eventMapper.selectByEventId("EVENT-1")).thenReturn(null);

        service.report(device, request);

        assertThat(task.getStatus()).isEqualTo(LogisticsPrintTaskStatusEnum.ACCEPTED.name());
        assertThat(task.getAcceptedTime()).isNotNull();
        assertThat(task.getCompletedTime()).isNull();
        verify(taskMapper).updateById(task);
        verifyNoInteractions(orderUpdateService);
        verifyNoInteractions(waybillMapper);
    }

    @Test
    void report_queueSubmissionSuccessDeliversFulfillmentOrderOnce() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setDeviceCode("packing-01").setStatus(0);
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(2L).setWaybillId(3L).setOrderId(4L)
                .setDeviceId(1L).setJobId("JOB-1").setStatus(LogisticsPrintTaskStatusEnum.ACCEPTED.name());
        TradeLogisticsWaybillDO waybill = new TradeLogisticsWaybillDO().setStatus("CREATED").setId(3L).setOrderId(4L)
                .setSubOrderId(5L).setLogisticsId(8L).setWaybillNo("SF123456").setDeliveryStatus("PENDING");
        PrintBridgeStatusReqVO request = new PrintBridgeStatusReqVO().setEvent("status").setEventId("EVENT-1")
                .setJobId("JOB-1").setStatus("success").setMessage("submitted to system print queue");
        when(eventMapper.selectByEventId("EVENT-1")).thenReturn(null, new TradeLogisticsPrintEventDO());
        when(taskMapper.selectByJobIdForUpdate("JOB-1")).thenReturn(task);
        when(waybillMapper.selectByIdForUpdate(3L)).thenReturn(waybill);

        service.report(device, request);
        service.report(device, request);

        assertThat(task.getStatus()).isEqualTo(LogisticsPrintTaskStatusEnum.SUCCESS.name());
        assertThat(task.getCompletedTime()).isNotNull();
        verify(eventMapper, times(1)).insert(any(TradeLogisticsPrintEventDO.class));
        verify(taskMapper, times(1)).updateById(any(TradeLogisticsPrintTaskDO.class));
        var locks = org.mockito.Mockito.inOrder(orderMapper, waybillMapper);
        locks.verify(orderMapper).selectByIdForUpdate(4L);
        locks.verify(waybillMapper).selectByIdForUpdate(3L);
        verify(orderUpdateService, times(1)).deliveryOrder(argThat(delivery ->
                delivery.getId().equals(4L) && delivery.getSubOrderId().equals(5L)
                        && delivery.getLogisticsId().equals(8L) && delivery.getLogisticsNo().equals("SF123456")));
        verify(waybillMapper).updateById(argThat((TradeLogisticsWaybillDO updated) ->
                updated.getId().equals(3L) && "DELIVERED".equals(updated.getDeliveryStatus())));
    }

    @Test
    void report_deliveryFailureDoesNotRejectPersistedPrintSuccess() {
        TradeLogisticsPrintDeviceDO device = new TradeLogisticsPrintDeviceDO()
                .setId(1L).setTenantId(9L).setDeviceCode("packing-01").setStatus(0);
        TradeLogisticsPrintTaskDO task = new TradeLogisticsPrintTaskDO().setId(2L).setWaybillId(3L).setOrderId(4L)
                .setDeviceId(1L).setJobId("JOB-1").setStatus(LogisticsPrintTaskStatusEnum.ACCEPTED.name());
        TradeLogisticsWaybillDO waybill = new TradeLogisticsWaybillDO().setStatus("CREATED").setId(3L).setOrderId(4L)
                .setWaybillNo("SF123456").setDeliveryStatus("PENDING");
        PrintBridgeStatusReqVO request = new PrintBridgeStatusReqVO().setEvent("status").setEventId("EVENT-1")
                .setJobId("JOB-1").setStatus("success");
        when(taskMapper.selectByJobIdForUpdate("JOB-1")).thenReturn(task);
        when(waybillMapper.selectByIdForUpdate(3L)).thenReturn(waybill);
        doThrow(new RuntimeException("delivery unavailable")).when(orderUpdateService).deliveryOrder(any());

        service.report(device, request);

        verify(eventMapper).insert(any(TradeLogisticsPrintEventDO.class));
        verify(taskMapper).updateById(argThat((TradeLogisticsPrintTaskDO updated) ->
                LogisticsPrintTaskStatusEnum.SUCCESS.name().equals(updated.getStatus())));
    }

    @Test
    void compensateDeliveredOrders_usesSubOrderWaybillForMerchantShipment() {
        var task = new TradeLogisticsPrintTaskDO().setWaybillId(11L).setOrderId(21L).setMerchantId(41L);
        var waybill = new TradeLogisticsWaybillDO().setStatus("CREATED").setId(11L).setOrderId(21L).setSubOrderId(31L)
                .setMerchantId(41L).setWaybillNo("SF-MERCHANT-A").setDeliveryStatus("PENDING");
        var deliveredAt = LocalDateTime.now();
        var child = new TradeOrderSubDO().setOrderId(21L).setStatus(TradeOrderStatusEnum.DELIVERED.getStatus())
                .setLogisticsNo("SF-MERCHANT-A").setDeliveryTime(deliveredAt);
        when(taskMapper.selectListByStatus("SUCCESS")).thenReturn(java.util.List.of(task));
        when(waybillMapper.selectByIdForUpdate(11L)).thenReturn(waybill);
        when(subOrderMapper.selectByIdAndMerchantId(31L, 41L)).thenReturn(child);

        assertThat(service.compensateDeliveredOrders()).isEqualTo(1);

        verify(waybillMapper).updateById(argThat((TradeLogisticsWaybillDO updated) ->
                "DELIVERED".equals(updated.getDeliveryStatus()) && deliveredAt.equals(updated.getDeliveredTime())));
        verifyNoInteractions(orderUpdateService);
    }

    @Test
    void compensateDeliveredOrders_skipsCancelledWaybill() {
        var task = new TradeLogisticsPrintTaskDO().setWaybillId(11L).setOrderId(21L);
        when(taskMapper.selectListByStatus("SUCCESS")).thenReturn(List.of(task));
        when(waybillMapper.selectByIdForUpdate(11L)).thenReturn(new TradeLogisticsWaybillDO()
                .setId(11L).setStatus("CANCELLED").setDeliveryStatus("PENDING"));
        assertThat(service.compensateDeliveredOrders()).isZero();
        verifyNoInteractions(orderUpdateService);
    }

    @Test
    void compensateDeliveredOrders_continuesAfterOneOrderFails() {
        TradeLogisticsPrintTaskDO first = new TradeLogisticsPrintTaskDO().setId(1L).setWaybillId(11L).setOrderId(21L)
                .setStatus(LogisticsPrintTaskStatusEnum.SUCCESS.name()).setTestFlag(false);
        TradeLogisticsPrintTaskDO second = new TradeLogisticsPrintTaskDO().setId(2L).setWaybillId(12L).setOrderId(22L)
                .setStatus(LogisticsPrintTaskStatusEnum.SUCCESS.name()).setTestFlag(false);
        TradeLogisticsWaybillDO firstWaybill = new TradeLogisticsWaybillDO().setStatus("CREATED").setId(11L).setOrderId(21L)
                .setLogisticsId(8L).setWaybillNo("SF-1").setDeliveryStatus("PENDING");
        TradeLogisticsWaybillDO secondWaybill = new TradeLogisticsWaybillDO().setStatus("CREATED").setId(12L).setOrderId(22L)
                .setLogisticsId(8L).setWaybillNo("SF-2").setDeliveryStatus("PENDING");
        when(taskMapper.selectListByStatus(LogisticsPrintTaskStatusEnum.SUCCESS.name()))
                .thenReturn(java.util.List.of(first, second));
        when(waybillMapper.selectByIdForUpdate(11L)).thenReturn(firstWaybill);
        when(waybillMapper.selectByIdForUpdate(12L)).thenReturn(secondWaybill);
        doThrow(new RuntimeException("first delivery failed")).doNothing()
                .when(orderUpdateService).deliveryOrder(any());

        assertThat(service.compensateDeliveredOrders()).isEqualTo(1);
        verify(orderUpdateService, times(2)).deliveryOrder(any());
    }

}
