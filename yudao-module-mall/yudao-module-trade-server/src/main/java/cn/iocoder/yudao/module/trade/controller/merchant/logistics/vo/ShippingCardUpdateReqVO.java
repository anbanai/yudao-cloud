package cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo;

import cn.iocoder.yudao.module.trade.enums.logistics.SfProductCodes;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;

@Data
public class ShippingCardUpdateReqVO {
    @NotBlank @Size(max = 64)
    private String name;
    @NotBlank @Size(max = 64)
    private String senderName;
    @NotBlank @Size(max = 64)
    private String senderPhone;
    @NotBlank @Size(max = 64)
    private String senderProvince;
    @NotBlank @Size(max = 64)
    private String senderCity;
    @NotBlank @Size(max = 64)
    private String senderDistrict;
    @NotBlank @Size(max = 512)
    private String senderAddress;
    @NotBlank(message = "请选择发货产品")
    @Pattern(regexp = SfProductCodes.SHIPPING_PRODUCT_PATTERN, message = "请选择有效的顺丰发货产品")
    private String serviceCode;
    @Valid
    private ShippingCardDefaultsSaveReqVO defaults;
    @Valid
    private ShippingCardReturnSaveReqVO returns;
}
