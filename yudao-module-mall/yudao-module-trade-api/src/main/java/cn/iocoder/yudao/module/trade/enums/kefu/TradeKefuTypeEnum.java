package cn.iocoder.yudao.module.trade.enums.kefu;

import cn.iocoder.yudao.framework.common.core.ArrayValuable;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Arrays;

/**
 * 客服展示类型枚举
 */
@AllArgsConstructor
@Getter
public enum TradeKefuTypeEnum implements ArrayValuable<Integer> {

    /**
     * 通用聊天客服
     */
    CHAT(1, "通用聊天客服"),
    /**
     * 图片弹框客服
     */
    IMAGE(2, "图片弹框客服"),
    ;

    public static final Integer[] ARRAYS = Arrays.stream(values()).map(TradeKefuTypeEnum::getType)
            .toArray(Integer[]::new);

    private final Integer type;
    private final String name;

    @Override
    public Integer[] array() {
        return ARRAYS;
    }

}
