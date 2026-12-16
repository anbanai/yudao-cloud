package cn.iocoder.yudao.module.promotion.service.coupon;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.product.api.category.ProductCategoryApi;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateCreateReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplatePageReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateUpdateReqVO;
import cn.iocoder.yudao.module.promotion.convert.coupon.CouponTemplateConvert;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponTemplateMapper;
import cn.iocoder.yudao.module.promotion.enums.common.PromotionProductScopeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponGeneralProductScopeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTakeTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTypeEnum;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.*;

/**
 * 优惠劵模板 Service 实现类
 *
 * @author 芋道源码
 */
@Service
@Validated
public class CouponTemplateServiceImpl implements CouponTemplateService {

    @Resource
    private CouponTemplateMapper couponTemplateMapper;

    @Resource
    private ProductCategoryApi productCategoryApi;
    @Resource
    private ProductSpuApi productSpuApi;
    @Resource
    private cn.iocoder.yudao.module.product.api.sku.ProductSkuApi skuApi;

    private void validateExchange(cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateBaseVO req) {
        if (!Integer.valueOf(1).equals(req.getCouponType()) && !Integer.valueOf(2).equals(req.getCouponType())) { throw new IllegalArgumentException("券类型无效"); }
        if (!Integer.valueOf(2).equals(req.getCouponType())) { return; }
        cn.iocoder.yudao.module.product.api.sku.dto.ProductSkuRespDTO sku = req.getExchangeSkuId() == null ? null : skuApi.getSku(req.getExchangeSkuId()).getCheckedData();
        if (sku == null || !Objects.equals(sku.getSpuId(), req.getExchangeSpuId())) { throw new IllegalArgumentException("兑换SKU必须属于绑定SPU"); }
    }

    @Override
    public boolean isTakeLimitCountUnlimited(Integer takeLimitCount) {
        return CouponTemplateDO.TAKE_LIMIT_COUNT_MAX.equals(takeLimitCount);
    }

    @Override
    public boolean isTotalCountUnlimited(Integer totalCount) {
        return CouponTemplateDO.TOTAL_COUNT_MAX.equals(totalCount);
    }

    @Override
    public Long createCouponTemplate(CouponTemplateCreateReqVO createReqVO) {
        // 校验发放数量不能小于每人限领数量（仅在 CouponTakeTypeEnum.USER 用户领取时）
        validateTotalCountNotLessThanTakeLimitCount(createReqVO.getTakeType(), createReqVO.getTotalCount(),
                createReqVO.getTakeLimitCount());
        validateExchange(createReqVO);
        // 插入
        CouponTemplateDO couponTemplate = CouponTemplateConvert.INSTANCE.convert(createReqVO)
                .setStatus(CommonStatusEnum.ENABLE.getStatus());
        validateAndNormalizeProductScope(couponTemplate, null);
        if (couponTemplate.getStackWithPromotion() == null) {
            couponTemplate.setStackWithPromotion(true);
        }
        normalizeRegistrationTemplate(couponTemplate);
        setStackLimit(couponTemplate);
        couponTemplateMapper.insert(couponTemplate);
        // 返回
        return couponTemplate.getId();
    }

    @Override
    public void updateCouponTemplate(CouponTemplateUpdateReqVO updateReqVO) {
        // 校验存在
        CouponTemplateDO couponTemplate = validateCouponTemplateExists(updateReqVO.getId());
        // 校验发放数量不能小于每人限领数量（仅在 CouponTakeTypeEnum.USER 用户领取时）
        validateTotalCountNotLessThanTakeLimitCount(updateReqVO.getTakeType(), updateReqVO.getTotalCount(),
                updateReqVO.getTakeLimitCount());
        // 校验发放数量不能过小（仅在 CouponTakeTypeEnum.USER 用户领取时）
        if (CouponTakeTypeEnum.isUser(updateReqVO.getTakeType())
                && !isTotalCountUnlimited(updateReqVO.getTotalCount()) // 非不限制总发放数量
                && updateReqVO.getTotalCount() < couponTemplate.getTakeCount()) {
            throw exception(COUPON_TEMPLATE_TOTAL_COUNT_TOO_SMALL, couponTemplate.getTakeCount());
        }
        validateExchange(updateReqVO);
        // 更新
        CouponTemplateDO updateObj = CouponTemplateConvert.INSTANCE.convert(updateReqVO);
        validateAndNormalizeProductScope(updateObj, couponTemplate);
        normalizeRegistrationTemplate(updateObj);
        setStackLimit(updateObj);
        couponTemplateMapper.updateById(updateObj);
    }

    private void normalizeRegistrationTemplate(CouponTemplateDO template) {
        if (CouponTakeTypeEnum.REGISTER.getType().equals(template.getTakeType())) {
            template.setNewcomerOnly(false).setTakeLimitCount(1);
        }
    }

    private void setStackLimit(CouponTemplateDO template) {
        if (CouponTypeEnum.isExchange(template.getCouponType())) {
            template.setStackWithPromotion(true);
        }
        boolean canStack = Boolean.TRUE.equals(template.getCanStack())
                && CouponTypeEnum.supportsStacking(template.getCouponType(), template.getDiscountType());
        template.setCanStack(canStack).setStackLimit(canStack ? CouponTypeEnum.MAX_STACK_COUNT : 1);
    }

    @Override
    public void updateCouponTemplateStatus(Long id, Integer status) {
        // 校验存在
        validateCouponTemplateExists(id);
        // 更新
        couponTemplateMapper.updateById(new CouponTemplateDO().setId(id).setStatus(status));
    }

    @Override
    public void deleteCouponTemplate(Long id) {
        // 校验存在
        validateCouponTemplateExists(id);
        // 删除
        couponTemplateMapper.deleteById(id);
    }

    private CouponTemplateDO validateCouponTemplateExists(Long id) {
        CouponTemplateDO couponTemplate = couponTemplateMapper.selectById(id);
        if (couponTemplate == null) {
            throw exception(COUPON_TEMPLATE_NOT_EXISTS);
        }
        return couponTemplate;
    }

    private void validateTotalCountNotLessThanTakeLimitCount(Integer takeType, Integer totalCount, Integer takeLimitCount) {
        // 修复 https://gitee.com/yudaocode/yudao-mall-uniapp/issues/IJLP6Q 反馈
        if (CouponTakeTypeEnum.isUser(takeType)
                && !isTakeLimitCountUnlimited(takeLimitCount)
                && !isTotalCountUnlimited(totalCount)
                && takeLimitCount > totalCount) {
            throw exception(COUPON_TEMPLATE_NOT_ENOUGH);
        }
    }

    private void validateAndNormalizeProductScope(CouponTemplateDO template, CouponTemplateDO existing) {
        Integer productScope = template.getProductScope();
        boolean general = PromotionProductScopeEnum.isAll(productScope) && !CouponTypeEnum.isExchange(template.getCouponType());
        if (general && template.getGeneralProductScope() == null && existing != null
                && PromotionProductScopeEnum.isAll(existing.getProductScope())) {
            // 旧版后台不携带通用券子范围且会提交空数组。两个字段均留空，让 updateById 保留原规则。
            template.setProductScopeValues(null);
            return;
        }
        if (!general || template.getGeneralProductScope() == null) {
            template.setGeneralProductScope(CouponGeneralProductScopeEnum.ALL.getScope());
        }
        if (PromotionProductScopeEnum.isAll(productScope)
                && CouponGeneralProductScopeEnum.isAll(template.getGeneralProductScope())) {
            // updateById 忽略 null，用空列表清除之前选中的商品。
            template.setProductScopeValues(List.of());
        } else if (PromotionProductScopeEnum.isCategory(productScope)) {
            productCategoryApi.validateCategoryList(template.getProductScopeValues()).checkError();
        } else {
            productSpuApi.validateSpuList(template.getProductScopeValues()).checkError();
        }
    }

    @Override
    public CouponTemplateDO getCouponTemplate(Long id) {
        return couponTemplateMapper.selectById(id);
    }

    @Override
    public PageResult<CouponTemplateDO> getCouponTemplatePage(CouponTemplatePageReqVO pageReqVO) {
        return couponTemplateMapper.selectPage(pageReqVO);
    }

    @Override
    public void updateCouponTemplateTakeCount(Long id, int incrCount) {
        int updateCount = couponTemplateMapper.updateTakeCount(id, incrCount);
        if (updateCount == 0) {
            throw exception(COUPON_TEMPLATE_NOT_ENOUGH);
        }
    }

    @Override
    public List<CouponTemplateDO> getCouponTemplateListByTakeType(CouponTakeTypeEnum takeType) {
        return couponTemplateMapper.selectListByTakeType(takeType.getType());
    }

    @Override
    public List<CouponTemplateDO> getCouponTemplateList(List<Integer> canTakeTypes, Integer productScope,
                                                        Long productScopeValue, Integer count) {
        return couponTemplateMapper.selectList(canTakeTypes, productScope, productScopeValue, count);
    }

    @Override
    public List<CouponTemplateDO> getDirectClaimableTemplates(Collection<Long> ids) {
        return couponTemplateMapper.selectDirectClaimableByIds(ids);
    }

    @Override
    public List<CouponTemplateDO> getCouponTemplateList(Collection<Long> ids) {
        return couponTemplateMapper.selectByIds(ids);
    }

}
