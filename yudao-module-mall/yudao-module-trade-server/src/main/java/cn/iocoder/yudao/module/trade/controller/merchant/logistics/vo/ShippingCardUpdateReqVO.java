package cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo;

import jakarta.validation.constraints.*;
import lombok.Data;

@Data
public class ShippingCardUpdateReqVO {
    @NotNull
    private Long defaultDeviceId;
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
}
