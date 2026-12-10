package cn.iocoder.yudao.module.trade.service.price.calculator;

import cn.iocoder.yudao.module.promotion.api.coupon.dto.CouponRespDTO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class TradeCouponStackPolicyTest {

    @Test
    void eitherCouponCanVetoStacking() {
        CouponRespDTO stackable = new CouponRespDTO().setDiscountType(1).setCanStack(true);
        CouponRespDTO single = new CouponRespDTO().setDiscountType(1).setCanStack(false);
        assertNotNull(TradeCouponStackPolicy.exclusion(single, List.of(stackable)));
        assertNotNull(TradeCouponStackPolicy.exclusion(stackable, List.of(single)));
        assertNull(TradeCouponStackPolicy.exclusion(single, List.of()));
    }

    @Test
    void percentageCouponsAreSingleUseEvenWithLegacyStackingEnabled() {
        CouponRespDTO percent = new CouponRespDTO().setCouponType(1).setDiscountType(2).setCanStack(true);
        CouponRespDTO exchange = new CouponRespDTO().setCouponType(2).setCanStack(true);
        assertNull(TradeCouponStackPolicy.exclusion(percent, List.of()));
        assertNotNull(TradeCouponStackPolicy.exclusion(percent, List.of(exchange)));
        assertNotNull(TradeCouponStackPolicy.exclusion(exchange, List.of(percent)));
        assertNull(TradeCouponStackPolicy.exclusion(exchange, List.of(exchange)));
    }
}
