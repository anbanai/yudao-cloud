package cn.iocoder.yudao.module.trade.controller.merchant.logistics;

import cn.iocoder.yudao.module.trade.framework.merchant.MerchantSecurityService;
import cn.iocoder.yudao.module.trade.service.logistics.LogisticsManagementService;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MerchantSfPrintDeviceControllerTest {

    @Test
    void merchantPrintDeviceControllerOnlyExposesReadOnlyStatus() {
        var security = mock(MerchantSecurityService.class);
        var management = mock(LogisticsManagementService.class);
        when(security.requireOperatingMerchantId()).thenReturn(41L);
        when(management.getMerchantDevices(41L)).thenReturn(List.of());

        assertThat(new MerchantSfPrintDeviceController(security, management).getDevices().getData()).isEmpty();

        verify(management).getMerchantDevices(41L);
    }
}
