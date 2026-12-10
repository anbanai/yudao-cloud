package cn.iocoder.yudao.module.promotion.enums.coupon;

import cn.iocoder.yudao.module.promotion.enums.common.PromotionDiscountTypeEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public enum CouponTypeEnum {
    DISCOUNT(1), EXCHANGE(2);
    public static final int MAX_STACK_COUNT = 3;
    private final int type;

    public static boolean isExchange(Integer couponType) {
        return Integer.valueOf(EXCHANGE.type).equals(couponType);
    }

    public static boolean supportsStacking(Integer couponType, Integer discountType) {
        return isExchange(couponType) || PromotionDiscountTypeEnum.PRICE.getType().equals(discountType);
    }
}
