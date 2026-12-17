package cn.iocoder.yudao.module.trade.controller.admin.logistics;

import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillBatchCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillCreateReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.LogisticsWaybillOrderCreateReqVO;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LogisticsWaybillRequestValidationTest {

    @Test
    void allCreationRequestsRequireAnExplicitDevice() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var single = new LogisticsWaybillCreateReqVO().setOrderId(1L).setSubOrderId(2L);
            var order = new LogisticsWaybillOrderCreateReqVO().setOrderId(1L).setMerchantId(4L).setShippingCardId(5L);
            var batch = new LogisticsWaybillBatchCreateReqVO().setOrderIds(List.of(1L))
                    .setMerchantId(4L).setShippingCardId(5L);
            assertThat(validator.validate(single)).anyMatch(v -> v.getPropertyPath().toString().equals("deviceId"));
            assertThat(validator.validate(order)).anyMatch(v -> v.getPropertyPath().toString().equals("deviceId"));
            assertThat(validator.validate(batch)).anyMatch(v -> v.getPropertyPath().toString().equals("deviceId"));
            assertThat(validator.validate(single.setDeviceId(3L))).isEmpty();
            assertThat(validator.validate(order.setDeviceId(3L))).isEmpty();
            assertThat(validator.validate(batch.setDeviceId(3L))).isEmpty();
        }
    }
}
