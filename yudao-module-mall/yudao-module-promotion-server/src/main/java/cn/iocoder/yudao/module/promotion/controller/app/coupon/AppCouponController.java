package cn.iocoder.yudao.module.promotion.controller.app.coupon;

import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.coupon.AppCouponPageReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.coupon.AppCouponRespVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.coupon.AppCouponTakeReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.template.AppNewcomerCouponRespVO;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponClaimResult;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponClaimStatus;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponNewcomerService;
import cn.iocoder.yudao.module.promotion.convert.coupon.CouponConvert;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponService;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponTemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "用户 App - 优惠劵")
@RestController
@RequestMapping("/promotion/coupon")
@Validated
public class AppCouponController {

    @Resource
    private CouponService couponService;
    @Resource
    private CouponTemplateService couponTemplateService;

    @PostMapping("/take")
    @Operation(summary = "领取优惠劵")
    @Parameter(name = "templateId", description = "优惠券模板编号", required = true, example = "1024")
    public CommonResult<Boolean> takeCoupon(@Valid @RequestBody AppCouponTakeReqVO reqVO) {
        CouponClaimResult claim = couponService.claimUserCoupon(reqVO.getTemplateId(), getLoginUserId(), false);
        claim.status().requireAvailable();
        return success(claim.canTakeAgain());
    }

    @PostMapping("/take-newcomer")
    @Operation(summary = "领取首页新人券")
    public CommonResult<AppNewcomerCouponRespVO> takeNewcomerCoupon(@Valid @RequestBody AppCouponTakeReqVO reqVO) {
        CouponClaimResult claim = couponService.claimUserCoupon(reqVO.getTemplateId(), getLoginUserId(), true);
        if (claim.template() == null) {
            return success(new AppNewcomerCouponRespVO().setTemplateId(reqVO.getTemplateId())
                    .setCanTake(false).setReasonCode(claim.status().reasonCode()).setReason(claim.status().getReason()));
        }
        AppNewcomerCouponRespVO response = CouponNewcomerService.toResponse(claim.template(), claim.status());
        if (claim.status() == CouponClaimStatus.AVAILABLE) {
            response.setCanTake(false).setReasonCode("CLAIMED").setReason("领取成功");
        }
        return success(response);
    }

    @GetMapping("/page")
    @Operation(summary = "我的优惠劵列表")
    public CommonResult<PageResult<AppCouponRespVO>> getCouponPage(AppCouponPageReqVO pageReqVO) {
        PageResult<CouponDO> pageResult = couponService.getCouponPage(
                CouponConvert.INSTANCE.convert(pageReqVO, Collections.singleton(getLoginUserId())));
        PageResult<AppCouponRespVO> response = BeanUtils.toBean(pageResult, AppCouponRespVO.class);
        if (CollUtil.isEmpty(pageResult.getList())) {
            return success(response);
        }
        Map<Long, CouponTemplateDO> templates = couponTemplateService.getCouponTemplateList(
                        CollUtil.newHashSet(pageResult.getList().stream().map(CouponDO::getTemplateId).toList()))
                .stream().collect(Collectors.toMap(CouponTemplateDO::getId, Function.identity()));
        for (int index = 0; index < pageResult.getList().size(); index++) {
            CouponTemplateDO template = templates.get(pageResult.getList().get(index).getTemplateId());
            if (template != null) {
                response.getList().get(index).setDescription(template.getDescription()).setUseUrl(template.getUseUrl());
            }
        }
        return success(response);
    }

    @GetMapping("/get")
    @Operation(summary = "获得优惠劵")
    @Parameter(name = "id", description = "优惠劵编号", required = true, example = "1024")
    public CommonResult<AppCouponRespVO> getCoupon(@RequestParam("id") Long id) {
        CouponDO coupon = couponService.getCoupon(getLoginUserId(), id);
        if (coupon == null) {
            return success(null);
        }
        AppCouponRespVO response = BeanUtils.toBean(coupon, AppCouponRespVO.class);
        CouponTemplateDO template = couponTemplateService.getCouponTemplate(coupon.getTemplateId());
        if (template != null) {
            response.setDescription(template.getDescription()).setUseUrl(template.getUseUrl());
        }
        return success(response);
    }

    @GetMapping(value = "/get-unused-count")
    @Operation(summary = "获得未使用的优惠劵数量")
    public CommonResult<Long> getUnusedCouponCount() {
        return success(couponService.getUnusedCouponCount(getLoginUserId()));
    }

}
