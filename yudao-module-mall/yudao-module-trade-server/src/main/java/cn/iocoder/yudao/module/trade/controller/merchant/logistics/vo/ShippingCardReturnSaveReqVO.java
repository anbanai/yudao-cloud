package cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ShippingCardReturnSaveReqVO(
        @NotNull Boolean returnSameAsSender,
        @Size(max = 64) String returnName, @Size(max = 64) String returnPhone,
        @Size(max = 64) String returnProvince, @Size(max = 64) String returnCity,
        @Size(max = 64) String returnDistrict, @Size(max = 512) String returnAddress) {
}
