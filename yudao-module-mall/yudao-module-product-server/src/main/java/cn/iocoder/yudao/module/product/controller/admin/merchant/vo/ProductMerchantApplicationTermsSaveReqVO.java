package cn.iocoder.yudao.module.product.controller.admin.merchant.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.experimental.Accessors;

@Data
@Accessors(chain = true)
public class ProductMerchantApplicationTermsSaveReqVO {

    @NotNull
    @PositiveOrZero
    private Integer expectedRevision;
    @NotBlank
    @Size(max = 64)
    private String agreementVersion;
    @NotBlank
    @Size(max = 2048)
    private String agreementUrl;
    @NotBlank
    @Size(max = 64)
    private String privacyPolicyVersion;
    @NotBlank
    @Size(max = 2048)
    private String privacyPolicyUrl;
}
