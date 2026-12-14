package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.infra.api.file.dto.FileCreateRespDTO;
import cn.iocoder.yudao.module.infra.api.config.ConfigApi;
import cn.iocoder.yudao.module.product.api.merchant.ProductMerchantApi;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.SfLogisticsAccountSaveReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintDeviceDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressDO;
import cn.iocoder.yudao.module.trade.dal.mysql.delivery.DeliveryExpressMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsPrintDeviceMapper;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfOpenApiClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.util.List;

import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsPrintDeviceSaveReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsPrintTaskRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsPrintTaskDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsPrintTaskMapper;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class LogisticsManagementServiceImplTest {

    @Mock private TradeLogisticsAccountMapper accountMapper;
    @Mock private TradeLogisticsPrintDeviceMapper deviceMapper;
    @Mock private DeliveryExpressMapper expressMapper;
    @Mock private FileApi fileApi;
    @Mock private TradeLogisticsPrintTaskMapper taskMapper;
    @Mock private PrintBridgeConfigFileGenerator configFileGenerator;
    @Mock private ConfigApi configApi;
    @Mock private ProductMerchantApi productMerchantApi;
    private LogisticsManagementServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new LogisticsManagementServiceImpl();
        ReflectionTestUtils.setField(service, "accountMapper", accountMapper);
        ReflectionTestUtils.setField(service, "deviceMapper", deviceMapper);
        ReflectionTestUtils.setField(service, "expressMapper", expressMapper);
        ReflectionTestUtils.setField(service, "fileApi", fileApi);
        ReflectionTestUtils.setField(service, "taskMapper", taskMapper);
        ReflectionTestUtils.setField(service, "configFileGenerator", configFileGenerator);
        ReflectionTestUtils.setField(service, "configApi", configApi);
        ReflectionTestUtils.setField(service, "productMerchantApi", productMerchantApi);
        ReflectionTestUtils.setField(service, "printBridgeTaskEndpoint",
                "https://api.example.test/internal-api/trade/logistics/printbridge/tasks");
        ReflectionTestUtils.setField(service, "printBridgeMerchantOrigin", "https://admin.example.test");
        ReflectionTestUtils.setField(service, "printBridgePollIntervalSeconds", 3L);
    }

    @Test
    void saveAccountAutomaticallyUsesSfExpressAndOfficialEndpoint() {
        SfLogisticsAccountSaveReqVO request = validRequest();
        when(expressMapper.selectByCode("SF")).thenReturn(new DeliveryExpressDO().setId(6L).setCode("SF"));

        service.saveAccount(request);

        var captor = org.mockito.ArgumentCaptor.forClass(TradeLogisticsAccountDO.class);
        verify(accountMapper).insert(captor.capture());
        assertThat(captor.getValue().getLogisticsId()).isEqualTo(6L);
        assertThat(captor.getValue().getEndpoint()).isEqualTo(SfOpenApiClient.PRODUCTION_ENDPOINT);
        assertThat(captor.getValue().getSigningMode()).isEqualTo("STANDARD_MD5");
    }

    @Test
    void saveAccountPersistsSelectedSigningMode() {
        SfLogisticsAccountSaveReqVO request = validRequest().setSigningMode("SIMPLE_MD5");
        when(expressMapper.selectByCode("SF")).thenReturn(new DeliveryExpressDO().setId(6L).setCode("SF"));

        service.saveAccount(request);

        var captor = org.mockito.ArgumentCaptor.forClass(TradeLogisticsAccountDO.class);
        verify(accountMapper).insert(captor.capture());
        assertThat(captor.getValue().getSigningMode()).isEqualTo("SIMPLE_MD5");
    }

    @Test
    void saveAccountRejectsMissingExpress() {
        SfLogisticsAccountSaveReqVO request = validRequest();
        when(expressMapper.selectByCode("SF")).thenReturn(null);

        assertThatThrownBy(() -> service.saveAccount(request))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("顺丰");
        verifyNoInteractions(accountMapper);
    }

    @Test
    void saveAccountKeepsVerifiedTemplateWhenHiddenOnEdit() {
        SfLogisticsAccountSaveReqVO request = validRequest().setId(7L);
        TradeLogisticsAccountDO existing = new TradeLogisticsAccountDO().setId(7L)
                .setTemplateCode("fm_verified_merchant_template")
                .setPartnerId("partner").setCheckWord("check-word");
        when(expressMapper.selectByCode("SF")).thenReturn(new DeliveryExpressDO().setId(6L).setCode("SF"));
        when(accountMapper.selectById(7L)).thenReturn(existing);

        service.saveAccount(request);

        var captor = org.mockito.ArgumentCaptor.forClass(TradeLogisticsAccountDO.class);
        verify(accountMapper).updateById(captor.capture());
        assertThat(captor.getValue().getTemplateCode()).isEqualTo("fm_verified_merchant_template");
    }

    @Test
    void saveAccountClearsDedicatedTemplateWhenPartnerChanges() {
        var request = validRequest().setId(7L).setPartnerId("new-partner");
        var existing = new TradeLogisticsAccountDO().setId(7L).setPartnerId("partner")
                .setTemplateCode("fm_verified_merchant_template").setPaperWidthMm(100).setPaperHeightMm(150);
        when(expressMapper.selectByCode("SF")).thenReturn(new DeliveryExpressDO().setId(6L));
        when(accountMapper.selectById(7L)).thenReturn(existing);

        service.saveAccount(request);

        verify(accountMapper).updateById(existing);
        assertThat(existing.getPartnerId()).isEqualTo("new-partner");
        assertThat(existing.getTemplateCode()).isNull();
        assertThat(new SfLabelTemplateResolver("", "").supportedPaperSpecs(existing)).containsExactly("76x130");
    }

    @Test
    void saveDisabledAccountDoesNotReplaceDefaultAccount() {
        var request = validRequest().setStatus(1).setDefaultFlag(true);
        when(expressMapper.selectByCode("SF")).thenReturn(new DeliveryExpressDO().setId(6L));

        service.saveAccount(request);

        var captor = org.mockito.ArgumentCaptor.forClass(TradeLogisticsAccountDO.class);
        verify(accountMapper).insert(captor.capture());
        assertThat(captor.getValue().getDefaultFlag()).isFalse();
        verify(accountMapper, never()).clearDefault(null);
    }

    @Test
    void enrollDeviceUsesOnlyServerConfigurationAndDoesNotExposeToken() {
        when(deviceMapper.selectPendingEnrollmentForUpdate(null)).thenReturn(null);
        when(deviceMapper.selectDefaultEnabled(null)).thenReturn(null);
        doAnswer(invocation -> {
            invocation.<TradeLogisticsPrintDeviceDO>getArgument(0).setId(42L);
            return 1;
        }).when(deviceMapper).insert(any(TradeLogisticsPrintDeviceDO.class));
        when(configFileGenerator.generate(any(), any(), any(), any(), any(), anyLong())).thenReturn("encrypted-config");

        var response = service.enrollDevice();

        var captor = org.mockito.ArgumentCaptor.forClass(TradeLogisticsPrintDeviceDO.class);
        verify(deviceMapper).insert(captor.capture());
        assertThat(captor.getValue().getMerchantId()).isNull();
        assertThat(captor.getValue().getEnrollmentKey()).isEqualTo("ACTIVE");
        assertThat(captor.getValue().getDeviceCode()).doesNotStartWith("pending-");
        assertThat(captor.getValue().getDeviceName()).isEqualTo("PrintStation-42");
        var updatedCaptor = org.mockito.ArgumentCaptor.forClass(TradeLogisticsPrintDeviceDO.class);
        verify(deviceMapper).updateById(updatedCaptor.capture());
        assertThat(updatedCaptor.getValue().getId()).isEqualTo(42L);
        assertThat(updatedCaptor.getValue().getDeviceName()).isEqualTo("PrintStation-42");
        assertThat(response.getConfigFile()).isEqualTo("encrypted-config");
        assertThat(response.getEnrollmentExpiresTime()).isAfter(LocalDateTime.now().plusMinutes(9));
        verify(configFileGenerator).generate(
                eq("https://api.example.test/internal-api/trade/logistics/printbridge/tasks"),
                eq("https://admin.example.test"), any(), eq(captor.getValue().getDeviceCode()),
                eq(captor.getValue().getDeviceName()), anyLong());
    }

    @Test
    void enrollDeviceUsesAsciiNameInExportAndPersistsIt() {
        when(deviceMapper.selectPendingEnrollmentForUpdate(null)).thenReturn(null);
        when(deviceMapper.selectDefaultEnabled(null)).thenReturn(null);
        doAnswer(invocation -> {
            invocation.<TradeLogisticsPrintDeviceDO>getArgument(0).setId(42L);
            return 1;
        }).when(deviceMapper).insert(any(TradeLogisticsPrintDeviceDO.class));
        when(configFileGenerator.generate(any(), any(), any(), any(), any(), anyLong())).thenReturn("encrypted-config");

        var response = service.enrollDevice(41L);

        var captor = org.mockito.ArgumentCaptor.forClass(TradeLogisticsPrintDeviceDO.class);
        verify(deviceMapper).insert(captor.capture());
        String deviceName = captor.getValue().getDeviceName();
        assertThat(deviceName).isEqualTo("PrintStation-42");
        assertThat(deviceName).matches("^[A-Za-z0-9-]+$");
        assertThat(response.getDeviceName()).isEqualTo(deviceName);
        verify(configFileGenerator).generate(any(), any(), any(), eq(captor.getValue().getDeviceCode()),
                eq(deviceName), anyLong());
    }

    @Test
    void enrollDeviceUsesPlatformConfigurationBeforeEnvironmentFallback() {
        when(configApi.getConfigValueByKey("trade.logistics.printbridge.task-endpoint"))
                .thenReturn(CommonResult.success("https://platform.example.test/tasks"));
        when(configApi.getConfigValueByKey("trade.logistics.printbridge.merchant-origin"))
                .thenReturn(CommonResult.success("https://merchant.example.test"));
        when(deviceMapper.selectPendingEnrollmentForUpdate(null)).thenReturn(null);
        when(deviceMapper.selectDefaultEnabled(null)).thenReturn(null);
        when(configFileGenerator.generate(any(), any(), any(), any(), any(), anyLong())).thenReturn("encrypted-config");

        service.enrollDevice();

        verify(configFileGenerator).generate(eq("https://platform.example.test/tasks"),
                eq("https://merchant.example.test"), any(), any(), any(), anyLong());
    }

    @Test
    void enrollDeviceWritesConfiguredPollIntervalToExport() {
        when(configApi.getConfigValueByKey("trade.logistics.printbridge.task-endpoint"))
                .thenReturn(CommonResult.success(""));
        when(configApi.getConfigValueByKey("trade.logistics.printbridge.merchant-origin"))
                .thenReturn(CommonResult.success(""));
        when(configApi.getConfigValueByKey("trade.logistics.printbridge.poll-interval-seconds"))
                .thenReturn(CommonResult.success("7"));
        when(deviceMapper.selectPendingEnrollmentForUpdate(null)).thenReturn(null);
        when(deviceMapper.selectDefaultEnabled(null)).thenReturn(null);
        when(configFileGenerator.generate(any(), any(), any(), any(), any(), anyLong()))
                .thenReturn("encrypted-config");

        service.enrollDevice();

        verify(configFileGenerator).generate(any(), any(), any(), any(), any(), eq(7L));
    }

    @Test
    void enrollDeviceRejectsPollIntervalBelowPrintBridgeMinimum() {
        when(configApi.getConfigValueByKey("trade.logistics.printbridge.task-endpoint"))
                .thenReturn(CommonResult.success(""));
        when(configApi.getConfigValueByKey("trade.logistics.printbridge.merchant-origin"))
                .thenReturn(CommonResult.success(""));
        when(configApi.getConfigValueByKey("trade.logistics.printbridge.poll-interval-seconds"))
                .thenReturn(CommonResult.success("2"));

        assertThatThrownBy(() -> service.enrollDevice())
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("必须是大于等于 3");
        verifyNoInteractions(deviceMapper, configFileGenerator);
    }

    @Test
    void enrollDeviceRegeneratesConfigForFreshPendingEnrollment() {
        TradeLogisticsPrintDeviceDO pendingDevice = new TradeLogisticsPrintDeviceDO()
                .setId(9L).setMerchantId(null).setDeviceCode("old-device-code")
                .setTokenHash("old-token-hash").setEnrollmentKey("ACTIVE")
                .setTokenCreatedTime(LocalDateTime.now());
        when(deviceMapper.selectPendingEnrollmentForUpdate(null)).thenReturn(pendingDevice);
        when(configFileGenerator.generate(any(), any(), any(), any(), any(), anyLong())).thenReturn("new-encrypted-config");

        var response = service.enrollDevice();

        verify(deviceMapper).updateById(pendingDevice);
        verify(deviceMapper, never()).insert(any(TradeLogisticsPrintDeviceDO.class));
        assertThat(pendingDevice.getDeviceCode()).isNotEqualTo("old-device-code");
        assertThat(pendingDevice.getTokenHash()).isNotEqualTo("old-token-hash");
        assertThat(response.getConfigFile()).isEqualTo("new-encrypted-config");
        verify(configFileGenerator).generate(any(), any(), any(), eq(pendingDevice.getDeviceCode()),
                eq(pendingDevice.getDeviceName()), anyLong());
    }

    @Test
    void enrollDeviceRejectsMissingServerConfiguration() {
        ReflectionTestUtils.setField(service, "printBridgeTaskEndpoint", "");

        assertThatThrownBy(() -> service.enrollDevice())
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("PRINTBRIDGE_TASK_ENDPOINT");
        verifyNoInteractions(deviceMapper, configFileGenerator);
    }

    @Test
    void enrollDeviceRejectsAdminOriginWithPathOrTrailingSlash() {
        ReflectionTestUtils.setField(service, "printBridgeMerchantOrigin", "https://admin.example.test/");

        assertThatThrownBy(() -> service.enrollDevice())
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("不能带路径或尾部斜杠");
        verifyNoInteractions(deviceMapper, configFileGenerator);
    }

    @Test
    void saveDeviceRejectsAnotherMerchantDevice() {
        var request = new LogisticsPrintDeviceSaveReqVO()
                .setId(7L).setPrinterName("printer").setDefaultFlag(true);
        assertThatThrownBy(() -> service.saveDevice(41L, request)).hasMessageContaining("打印设备不存在");
        verify(deviceMapper).selectByIdAndMerchantId(7L, 41L);
        org.mockito.Mockito.verifyNoMoreInteractions(deviceMapper);
    }

    @Test
    void saveDeviceClearsLegacyPrinterNameWhenUpdatingWorkstationSettings() {
        var device = new TradeLogisticsPrintDeviceDO().setId(7L).setMerchantId(41L)
                .setPrinterName("Old printer");
        when(deviceMapper.selectByIdAndMerchantId(7L, 41L)).thenReturn(device);
        var request = new LogisticsPrintDeviceSaveReqVO().setId(7L).setPrinterName("Packing").setDefaultFlag(true);

        var response = service.saveDevice(41L, request);

        assertThat(response.getPrinterName()).isNull();
        assertThat(device.getPrinterName()).isNull();
        verify(deviceMapper).clearDefault(41L, 7L);
        verify(deviceMapper).updateSettings(device);
    }

    @Test
    void diagnosticRejectsMissingDeviceBeforeCreatingFile() {
        assertThatThrownBy(() -> service.createTestPrint(7L, 76, 130))
                .hasMessageContaining("打印设备不存在");
        verifyNoInteractions(fileApi);
    }

    @Test
    void testPrintQueuesRequested76x130LabelForTenantWideDevice() throws Exception {
        doReturn(new FileCreateRespDTO().setId(88L).setUrl("https://files.example/diagnostic"))
                .when(fileApi).createPrivateFile(any(byte[].class), eq("printbridge-test-76x130.png"),
                        eq("trade/logistics/9/diagnostics"), eq("image/png"));

        when(deviceMapper.selectById(7L)).thenReturn(new TradeLogisticsPrintDeviceDO()
                .setId(7L).setMerchantId(null).setStatus(0));
        TenantContextHolder.setTenantId(9L);
        LogisticsPrintTaskRespVO response;
        try {
            response = service.createTestPrint(7L, 76, 130);
        } finally {
            TenantContextHolder.clear();
        }

        var contentCaptor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        org.mockito.Mockito.verify(fileApi).createPrivateFile(contentCaptor.capture(),
                eq("printbridge-test-76x130.png"), eq("trade/logistics/9/diagnostics"), eq("image/png"));
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(contentCaptor.getValue()));
        assertThat(image.getWidth()).isEqualTo(607);
        assertThat(image.getHeight()).isEqualTo(1039);
        var taskCaptor = org.mockito.ArgumentCaptor.forClass(TradeLogisticsPrintTaskDO.class);
        verify(taskMapper).insert(taskCaptor.capture());
        TradeLogisticsPrintTaskDO task = taskCaptor.getValue();
        assertThat(task.getMerchantId()).isNull();
        assertThat(task.getDeviceId()).isEqualTo(7L);
        assertThat(task.getLabelFileId()).isEqualTo(88L);
        assertThat(task.getTestFlag()).isTrue();
        assertThat(response.getStatus()).isEqualTo("PENDING");
    }

    private static SfLogisticsAccountSaveReqVO validRequest() {
        return new SfLogisticsAccountSaveReqVO().setPartnerId("partner").setCheckWord("check-word");
    }
}
