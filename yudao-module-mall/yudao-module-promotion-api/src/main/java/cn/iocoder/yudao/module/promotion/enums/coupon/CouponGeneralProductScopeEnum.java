package cn.iocoder.yudao.module.promotion.enums.coupon;

import cn.iocoder.yudao.framework.common.core.ArrayValuable;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * 通用券适用商品。指定范围的编号均为 SPU 编号。
 */
@Getter
@AllArgsConstructor
public enum CouponGeneralProductScopeEnum implements ArrayValuable<Integer> {

    ALL(1, "全部商品可用"),
    INCLUDE(2, "指定商品可用"),
    EXCLUDE(3, "指定商品不可用");

    private static final Integer[] VALUES = Arrays.stream(values())
            .map(CouponGeneralProductScopeEnum::getScope).toArray(Integer[]::new);

    private final Integer scope;
    private final String name;

    @Override
    public Integer[] array() {
        return VALUES;
    }

    public static boolean isAll(Integer scope) {
        // 未携带新字段的历史通用券沿用全场规则。
        return scope == null || ALL.scope.equals(scope);
    }

    public static boolean matches(Integer scope, List<Long> spuIds, Long spuId) {
        if (isAll(scope)) {
            return true;
        }
        if (spuId == null || spuIds == null || spuIds.isEmpty()) {
            return false;
        }
        return INCLUDE.scope.equals(scope) && spuIds.contains(spuId)
                || EXCLUDE.scope.equals(scope) && !spuIds.contains(spuId);
    }

}
