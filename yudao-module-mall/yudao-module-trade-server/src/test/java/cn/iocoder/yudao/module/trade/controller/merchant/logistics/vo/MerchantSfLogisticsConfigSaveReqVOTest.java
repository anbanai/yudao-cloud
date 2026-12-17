package cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MerchantSfLogisticsConfigSaveReqVOTest {

    @Test
    void acceptsEcommerceOutboundAndStandardReturnButRejectsEcommerceReturn() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            var request = new MerchantSfLogisticsConfigSaveReqVO().setServiceCode("247").setReturnServiceCode("2");
            assertThat(validator.validate(request)).isEmpty();

            assertThat(validator.validate(request.setReturnServiceCode("247")))
                    .extracting(ConstraintViolation::getPropertyPath).map(Object::toString)
                    .containsExactly("returnServiceCode");
        }
    }
}
