package cn.iocoder.yudao.module.trade.service.price.calculator;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.module.member.api.level.dto.MemberLevelRespDTO;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.trade.service.price.bo.TradePriceCalculateRespBO;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class TradeDiscountActivityPriceCalculatorTest {

    @Test
    void getMemberLevel_whenUserIdIsNull_returnsNullWithoutCallingMemberApi() {
        MemberUserApi memberUserApi = mock(MemberUserApi.class);
        TradeDiscountActivityPriceCalculator calculator = new TradeDiscountActivityPriceCalculator();
        ReflectionTestUtils.setField(calculator, "memberUserApi", memberUserApi);

        assertThat(calculator.getMemberLevel(null)).isNull();
        verifyNoInteractions(memberUserApi);
    }

    @Test
    void calculateVipPrice_usesFixedSkuPriceForMemberLevel() {
        TradeDiscountActivityPriceCalculator calculator = new TradeDiscountActivityPriceCalculator();
        MemberLevelRespDTO level = new MemberLevelRespDTO();
        level.setId(2L);
        level.setStatus(CommonStatusEnum.ENABLE.getStatus());
        TradePriceCalculateRespBO.OrderItem item = new TradePriceCalculateRespBO.OrderItem()
                .setPrice(1000).setPayPrice(3000).setCount(3).setMemberPrices(Map.of(2L, 700));

        assertThat(calculator.calculateVipPrice(level, item)).isEqualTo(900);
    }

    @Test
    void calculateVipPrice_doesNotFallbackWhenSkuHasPricesForOtherLevels() {
        TradeDiscountActivityPriceCalculator calculator = new TradeDiscountActivityPriceCalculator();
        MemberLevelRespDTO level = new MemberLevelRespDTO();
        level.setId(3L);
        level.setStatus(CommonStatusEnum.ENABLE.getStatus());
        level.setDiscountPercent(80);
        TradePriceCalculateRespBO.OrderItem item = new TradePriceCalculateRespBO.OrderItem()
                .setPrice(1000).setPayPrice(1000).setCount(1).setMemberPrices(Map.of(2L, 700));

        assertThat(calculator.calculateVipPrice(level, item)).isZero();
    }

    @Test
    void calculateVipPrice_keepsLegacyDiscountWhenSkuHasNoFixedPrices() {
        TradeDiscountActivityPriceCalculator calculator = new TradeDiscountActivityPriceCalculator();
        MemberLevelRespDTO level = new MemberLevelRespDTO();
        level.setId(3L);
        level.setStatus(CommonStatusEnum.ENABLE.getStatus());
        level.setDiscountPercent(80);
        TradePriceCalculateRespBO.OrderItem item = new TradePriceCalculateRespBO.OrderItem()
                .setPrice(1000).setPayPrice(1000).setCount(1);

        assertThat(calculator.calculateVipPrice(level, item)).isEqualTo(200);
    }

}
