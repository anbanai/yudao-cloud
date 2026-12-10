package cn.iocoder.yudao.module.trade.service.price.calculator;

import cn.iocoder.yudao.module.promotion.api.coupon.dto.CouponRespDTO;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTypeEnum;

import java.util.List;

final class TradeCouponStackPolicy {

    private TradeCouponStackPolicy() {
    }

    static String exclusion(CouponRespDTO candidate, List<CouponRespDTO> applied) {
        if (!applied.isEmpty() && (!canStack(candidate) || applied.stream().anyMatch(coupon -> !canStack(coupon)))) {
            return "所选优惠券不允许相互叠加";
        }
        return null;
    }

    static boolean canStack(CouponRespDTO coupon) {
        return Boolean.TRUE.equals(coupon.getCanStack())
                && CouponTypeEnum.supportsStacking(coupon.getCouponType(), coupon.getDiscountType());
    }
}
