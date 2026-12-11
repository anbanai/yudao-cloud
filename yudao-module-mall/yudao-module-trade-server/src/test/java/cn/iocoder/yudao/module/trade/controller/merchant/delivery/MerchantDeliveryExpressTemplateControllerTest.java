package cn.iocoder.yudao.module.trade.controller.merchant.delivery;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.expresstemplate.*;
import cn.iocoder.yudao.module.trade.dal.dataobject.delivery.DeliveryExpressTemplateDO;
import cn.iocoder.yudao.module.trade.framework.merchant.MerchantSecurityService;
import cn.iocoder.yudao.module.trade.service.delivery.DeliveryExpressTemplateService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class MerchantDeliveryExpressTemplateControllerTest {
    private final MerchantSecurityService security = mock(MerchantSecurityService.class);
    private final DeliveryExpressTemplateService templates = mock(DeliveryExpressTemplateService.class);
    private final MerchantDeliveryExpressTemplateController controller = new MerchantDeliveryExpressTemplateController(security, templates);

    @Test
    void pageAlwaysUsesCurrentMerchant() {
        when(security.requireOperatingMerchantId()).thenReturn(3L);
        var request = new DeliveryExpressTemplatePageReqVO().setMerchantId(4L);
        controller.page(request);
        assertThat(request.getMerchantId()).isEqualTo(3L);
        verify(templates).getDeliveryExpressTemplatePage(request);
    }

    @Test
    void rejectsForgedMerchantAndForeignOrUnassignedTemplate() {
        when(security.requireOperatingMerchantId()).thenReturn(3L);
        var create = new DeliveryExpressTemplateCreateReqVO();
        create.setMerchantId(4L);
        assertThatThrownBy(() -> controller.create(create)).isInstanceOf(ServiceException.class);
        when(templates.validateDeliveryExpressTemplate(12L)).thenReturn(new DeliveryExpressTemplateDO().setMerchantId(4L));
        assertThatThrownBy(() -> controller.delete(12L)).isInstanceOf(ServiceException.class);
        assertThatThrownBy(() -> controller.get(12L)).isInstanceOf(ServiceException.class);
        when(templates.validateDeliveryExpressTemplate(12L)).thenReturn(new DeliveryExpressTemplateDO());
        var update = new DeliveryExpressTemplateUpdateReqVO().setId(12L);
        update.setMerchantId(3L);
        assertThatThrownBy(() -> controller.update(update)).isInstanceOf(ServiceException.class);
        verify(templates, never()).deleteDeliveryExpressTemplate(any());
        verify(templates, never()).updateDeliveryExpressTemplate(any());
    }
}
