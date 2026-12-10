package cn.iocoder.yudao.module.promotion.convert.coupon;

import cn.iocoder.yudao.module.promotion.service.coupon.CouponClaimStatus;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateCreateReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplatePageReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateRespVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateUpdateReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.template.AppCouponTemplatePageReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.template.AppCouponTemplateRespVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

import java.util.List;
import java.util.Map;

/**
 * 优惠劵模板 Convert
 *
 * @author 芋道源码
 */
@Mapper
public interface CouponTemplateConvert {

    CouponTemplateConvert INSTANCE = Mappers.getMapper(CouponTemplateConvert.class);

    CouponTemplateDO convert(CouponTemplateCreateReqVO bean);

    CouponTemplateDO convert(CouponTemplateUpdateReqVO bean);

    CouponTemplateRespVO convert(CouponTemplateDO bean);

    PageResult<CouponTemplateRespVO> convertPage(PageResult<CouponTemplateDO> page);

    CouponTemplatePageReqVO convert(AppCouponTemplatePageReqVO pageReqVO, List<Integer> canTakeTypes, Integer productScope, Long productScopeValue);

    PageResult<AppCouponTemplateRespVO> convertAppPage(PageResult<CouponTemplateDO> pageResult);

    @Mapping(target = "canTake", ignore = true)
    @Mapping(target = "claimed", ignore = true)
    @Mapping(target = "reasonCode", ignore = true)
    @Mapping(target = "reason", ignore = true)
    List<AppCouponTemplateRespVO> convertAppList(List<CouponTemplateDO> list);

    default PageResult<AppCouponTemplateRespVO> convertAppPage(PageResult<CouponTemplateDO> pageResult, Map<Long, CouponClaimStatus> statuses) {
        PageResult<AppCouponTemplateRespVO> result = convertAppPage(pageResult);
        copyTo(result.getList(), statuses);
        return result;
    }

    default List<AppCouponTemplateRespVO> convertAppList(List<CouponTemplateDO> list, Map<Long, CouponClaimStatus> statuses) {
        List<AppCouponTemplateRespVO> result = convertAppList(list);
        copyTo(result, statuses);
        return result;
    }

    default void copyTo(List<AppCouponTemplateRespVO> list, Map<Long, CouponClaimStatus> statuses) {
        for (AppCouponTemplateRespVO template : list) {
            CouponClaimStatus status = statuses.getOrDefault(template.getId(), CouponClaimStatus.TEMPLATE_NOT_CLAIMABLE);
            template.setCanTake(status == CouponClaimStatus.AVAILABLE)
                    .setReasonCode(status.reasonCode()).setReason(status.getReason());
        }
    }

    List<CouponTemplateRespVO> convertList(List<CouponTemplateDO> list);

}
