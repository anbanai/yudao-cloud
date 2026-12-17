package cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;

public record ShippingCardDefaultsSaveReqVO(
        @NotNull @Positive @Digits(integer = 7, fraction = 3) BigDecimal defaultWeightKg,
        Integer paperWidthMm, Integer paperHeightMm, Integer dpi) {
}
