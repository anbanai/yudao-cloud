package cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo;

import jakarta.validation.constraints.*;
import lombok.Data;

@Data
@lombok.EqualsAndHashCode(callSuper = true)
public class ShippingCardCreateReqVO extends ShippingCardUpdateReqVO {
    @NotBlank @Pattern(regexp = "[0-9]{10}", message = "请输入十位顺丰月结账号")
    @lombok.ToString.Exclude
    private String monthlyCard;
}
