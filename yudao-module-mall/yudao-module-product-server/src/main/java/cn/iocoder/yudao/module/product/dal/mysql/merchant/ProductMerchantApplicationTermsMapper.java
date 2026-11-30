package cn.iocoder.yudao.module.product.dal.mysql.merchant;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantApplicationTermsDO;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface ProductMerchantApplicationTermsMapper extends BaseMapperX<ProductMerchantApplicationTermsDO> {

    default ProductMerchantApplicationTermsDO selectLatest(Long tenantId) {
        return selectOne(latestByTenant(tenantId).last("LIMIT 1"));
    }

    default ProductMerchantApplicationTermsDO selectLatestForUpdate(Long tenantId) {
        return selectOne(latestByTenant(tenantId).last("LIMIT 1 FOR UPDATE"));
    }

    private LambdaQueryWrapperX<ProductMerchantApplicationTermsDO> latestByTenant(Long tenantId) {
        LambdaQueryWrapperX<ProductMerchantApplicationTermsDO> query = new LambdaQueryWrapperX<>();
        query.eq(ProductMerchantApplicationTermsDO::getTenantId, tenantId)
                .orderByDesc(ProductMerchantApplicationTermsDO::getRevision);
        return query;
    }

    default List<ProductMerchantApplicationTermsDO> selectByVersions(Long tenantId, String agreementVersion,
                                                                      String privacyPolicyVersion) {
        return selectList(new LambdaQueryWrapperX<ProductMerchantApplicationTermsDO>()
                .eq(ProductMerchantApplicationTermsDO::getTenantId, tenantId)
                .and(wrapper -> wrapper.eq(ProductMerchantApplicationTermsDO::getAgreementVersion, agreementVersion)
                        .or().eq(ProductMerchantApplicationTermsDO::getPrivacyPolicyVersion, privacyPolicyVersion)));
    }
}
