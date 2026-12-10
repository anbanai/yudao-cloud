package cn.iocoder.yudao.module.trade.service.delivery;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.expresstemplate.DeliveryExpressTemplateChargeBaseVO;
import cn.iocoder.yudao.module.trade.controller.admin.delivery.vo.expresstemplate.DeliveryExpressTemplateFreeBaseVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DeliveryExpressTemplateRulesTest {

    @Test
    void rejectsEmptyRulesAndDuplicateRegionsWithinTheSameRuleType() {
        var charge = new DeliveryExpressTemplateChargeBaseVO().setAreaIds(List.of(110000));
        var free = new DeliveryExpressTemplateFreeBaseVO().setAreaIds(List.of(110000));
        assertThrows(ServiceException.class, () -> DeliveryExpressTemplateServiceImpl.validateRules(null, List.of()));
        assertThrows(ServiceException.class, () -> DeliveryExpressTemplateServiceImpl.validateRules(List.of(charge, charge), null));
        assertThrows(ServiceException.class, () -> DeliveryExpressTemplateServiceImpl.validateRules(null, List.of(free, free)));
        assertDoesNotThrow(() -> DeliveryExpressTemplateServiceImpl.validateRules(List.of(charge), List.of(free)));
        assertDoesNotThrow(() -> DeliveryExpressTemplateServiceImpl.validateRules(null, List.of(free)));
    }
}
