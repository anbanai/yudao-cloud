package cn.iocoder.yudao.module.trade.controller.admin.aftersale;

import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleDisagreeReqVO;
import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.AfterSaleRefuseReqVO;
import cn.iocoder.yudao.module.trade.controller.app.aftersale.vo.AppAfterSaleCreateReqVO;
import jakarta.validation.Valid;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class AfterSaleControllerValidationTest {

    @Test
    void mutationRequests_areValidatedBeforeServiceInvocation() throws NoSuchMethodException {
        Method disagree = AfterSaleController.class.getMethod("disagreeAfterSale", AfterSaleDisagreeReqVO.class);
        Method refuse = AfterSaleController.class.getMethod("refuseAfterSale", AfterSaleRefuseReqVO.class);

        assertThat(Arrays.stream(disagree.getParameterAnnotations()[0]).anyMatch(annotation -> annotation.annotationType() == Valid.class)).isTrue();
        assertThat(Arrays.stream(refuse.getParameterAnnotations()[0]).anyMatch(annotation -> annotation.annotationType() == Valid.class)).isTrue();
    }

    @Test
    void applicationRejectsBlankReasonExcessImagesAndEmptyImageEntries() {
        var request = new AppAfterSaleCreateReqVO().setOrderItemId(1L).setWay(10)
                .setRefundPrice(100).setApplyReason("质量问题");
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            request.setApplyPicUrls(Collections.nCopies(9, "https://example.org/photo.jpg"));
            assertThat(validator.validate(request)).isEmpty();
            request.setApplyPicUrls(Collections.nCopies(10, "https://example.org/photo.jpg"));
            assertThat(validator.validate(request)).isNotEmpty();
            request.setApplyPicUrls(List.of(" "));
            assertThat(validator.validate(request)).isNotEmpty();
            request.setApplyPicUrls(List.of()).setApplyReason("  ");
            assertThat(validator.validate(request)).isNotEmpty();
        }
    }

}
