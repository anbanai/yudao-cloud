package cn.iocoder.yudao.module.trade.convert.config;

import cn.iocoder.yudao.module.trade.controller.admin.config.vo.TradeConfigSaveReqVO;
import cn.iocoder.yudao.module.trade.controller.app.config.vo.AppTradeConfigRespVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TradeConfigConvertTest {

    @Test
    void convert_shippingNoticeFromAdminConfigIntoAppConfig() {
        String notice = "因打包时预估运费和快递实际收取费用存在差异，若多收取了运费，请联系小助理退还多余的运费。";
        TradeConfigSaveReqVO request = new TradeConfigSaveReqVO();
        request.setDeliveryShippingNotice(notice);

        TradeConfigDO config = TradeConfigConvert.INSTANCE.convert(request);
        AppTradeConfigRespVO response = TradeConfigConvert.INSTANCE.convert02(config);

        assertThat(config.getDeliveryShippingNotice()).isEqualTo(notice);
        assertThat(response.getDeliveryShippingNotice()).isEqualTo(notice);
    }

    @Test
    void convert_fastRefundFlagFromAdminConfigIntoAppConfig() {
        TradeConfigSaveReqVO request = new TradeConfigSaveReqVO();
        request.setAfterSaleFastRefundEnabled(true);

        TradeConfigDO config = TradeConfigConvert.INSTANCE.convert(request);
        AppTradeConfigRespVO response = TradeConfigConvert.INSTANCE.convert02(config);

        assertThat(config.getAfterSaleFastRefundEnabled()).isTrue();
        assertThat(response.getAfterSaleFastRefundEnabled()).isTrue();
    }

    @Test
    void convert_legacyMissingFastRefundFlagKeepsItDisabled() {
        TradeConfigDO config = new TradeConfigDO();
        AppTradeConfigRespVO response = TradeConfigConvert.INSTANCE.convert02(config);
        assertThat(response.getAfterSaleFastRefundEnabled()).isFalse();
    }

    @Test
    void validate_rejectsShippingNoticeLongerThanOneThousandCharacters() {
        TradeConfigSaveReqVO request = new TradeConfigSaveReqVO();
        request.setDeliveryShippingNotice("a".repeat(1001));

        try (var validatorFactory = Validation.buildDefaultValidatorFactory()) {
            assertThat(validatorFactory.getValidator().validate(request))
                    .anySatisfy(violation -> assertThat(violation.getPropertyPath().toString())
                            .isEqualTo("deliveryShippingNotice"));
        }
    }
}
