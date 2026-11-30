package cn.iocoder.yudao.module.product.controller.admin.merchant.vo;

import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.experimental.Accessors;

@Data
@Accessors(chain = true)
public class ProductMerchantApplicationSubmitReqVO {

    @Size(max = 64)
    private String agreementVersion;
    @Size(max = 64)
    private String privacyPolicyVersion;
    private Boolean accepted;
}
