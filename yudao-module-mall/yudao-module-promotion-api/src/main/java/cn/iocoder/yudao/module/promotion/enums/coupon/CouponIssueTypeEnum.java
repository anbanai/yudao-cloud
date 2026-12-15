package cn.iocoder.yudao.module.promotion.enums.coupon;

import cn.iocoder.yudao.framework.common.core.ArrayValuable;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 优惠券实际发放来源。
 *
 * 模板类型只决定优惠券如何对用户开放；实际券实例单独记录是谁触发了发放。
 */
@AllArgsConstructor
@Getter
public enum CouponIssueTypeEnum implements ArrayValuable<Integer> {

    USER(1, "用户领取"),
    ADMIN(2, "后台发放"),
    REGISTER(3, "注册赠送"),
    ;

    public static final Integer[] ARRAYS = Arrays.stream(values())
            .map(CouponIssueTypeEnum::getType).toArray(Integer[]::new);

    private final Integer type;
    private final String name;

    @Override
    public Integer[] array() {
        return ARRAYS;
    }
}
