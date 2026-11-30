package cn.iocoder.yudao.module.product.dal.dataobject.merchant;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@TableName("product_merchant_application_terms")
@KeySequence("product_merchant_application_terms_seq")
@Data
@EqualsAndHashCode(callSuper = true)
public class ProductMerchantApplicationTermsDO extends TenantBaseDO {

    private Long id;
    private Integer revision;
    private String agreementVersion;
    private String agreementUrl;
    private String privacyPolicyVersion;
    private String privacyPolicyUrl;
}
