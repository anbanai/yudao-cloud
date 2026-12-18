package cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo;

import cn.iocoder.yudao.module.trade.enums.logistics.SfProductCodes;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record ShippingCardReturnSaveReqVO(
        @NotNull Boolean returnSameAsSender,
        @Size(max = 64) String returnName, @Size(max = 64) String returnPhone,
        @Size(max = 64) String returnProvince, @Size(max = 64) String returnCity,
        @Size(max = 64) String returnDistrict, @Size(max = 512) String returnAddress,
        @Pattern(regexp = SfProductCodes.RETURN_PRODUCT_PATTERN, message = "请选择有效的退货新单产品")
        String returnServiceCode) {
}
