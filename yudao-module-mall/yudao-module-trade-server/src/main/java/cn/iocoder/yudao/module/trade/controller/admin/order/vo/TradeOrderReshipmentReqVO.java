package cn.iocoder.yudao.module.trade.controller.admin.order.vo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record TradeOrderReshipmentReqVO(
        @NotNull @Positive Long logisticsId,
        @NotBlank @Pattern(regexp = "[A-Za-z0-9-]{1,64}", message = "物流单号限 1 到 64 位英文字母、数字和连字符")
        String logisticsNo) {

    public record Create(@NotNull Long orderId, Long subOrderId,
                         @NotEmpty List<@NotNull @Valid TradeOrderReshipmentReqVO> items) {
    }

    public record Update(@NotNull Long orderId, @NotNull Long id, @NotNull @Valid TradeOrderReshipmentReqVO item) {
    }
}
