package cn.iocoder.yudao.module.product.service.merchant;

import cn.iocoder.yudao.framework.common.pojo.PageParam;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.product.controller.admin.merchant.vo.ProductMerchantPageReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.merchant.ProductMerchantDO;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.invalidParamException;

public interface ProductMerchantService {

    static void validateSellerName(String name) {
        if (name != null && ("平台自营".equals(name.strip()) || "平台自营商家".equals(name.strip()))) {
            throw invalidParamException("请填写实际经营商家的名称");
        }
    }

    ProductMerchantDO getMerchant(Long id);
    /**
     * 查询交易链路使用的商家，显式保留平台全局租户与当前租户数据。
     */
    ProductMerchantDO getMerchantForTrade(Long id);
    PageResult<ProductMerchantDO> getMerchantPage(ProductMerchantPageReqVO reqVO);
    PageResult<ProductMerchantDO> getSelectableMerchantPage(PageParam pageParam);
    /**
     * Approves an application after checking the merchant is still in the expected review state.
     * The expected state is part of the transition contract so a stale review cannot approve a
     * different application type after another operation changed the merchant status.
     */
    void approveByApplication(Long id, Long reviewerId, Integer expectedStatus);
    void freezeMerchant(Long id, Long reviewerId);
    void unfreezeMerchant(Long id, Long reviewerId);
    void updateStoreProfile(Long merchantId, String storeName, String logoUrl, String description);
    void validateMerchantAvailable(Long id);
    /** 校验商家属于当前租户且处于可经营状态。 */
    void validateMerchantForManagement(Long id);
    /** 校验商品或品牌可以关联该商家。 */
    void validateSelectableMerchant(Long id);
}
