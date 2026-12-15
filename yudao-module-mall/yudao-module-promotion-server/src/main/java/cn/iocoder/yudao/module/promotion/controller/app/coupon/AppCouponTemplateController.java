package cn.iocoder.yudao.module.promotion.controller.app.coupon;

import cn.iocoder.yudao.module.system.api.social.SocialUserApi;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponNewcomerService;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import jakarta.validation.Valid;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponClaimStatus;
import cn.iocoder.yudao.framework.common.util.object.ObjectUtils;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.template.AppCouponTemplatePageReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.template.AppCouponTemplateRespVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.template.AppNewcomerCouponRespVO;
import cn.iocoder.yudao.module.promotion.convert.coupon.CouponTemplateConvert;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.enums.common.PromotionProductScopeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTakeTypeEnum;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponService;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponTemplateService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.Parameters;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.*;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils.getLoginUserId;
import static java.util.Collections.singletonList;

@Tag(name = "用户 App - 优惠劵模板")
@RestController
@RequestMapping("/promotion/coupon-template")
@Validated
public class AppCouponTemplateController {

    @Resource
    private CouponTemplateService couponTemplateService;
    @Resource
    private CouponService couponService;
    @Resource
    private CouponNewcomerService newcomerService;
    @Resource
    private SocialUserApi socialUserApi;

    @Resource
    private ProductSpuApi productSpuApi;

    @GetMapping("/get")
    @Operation(summary = "获得优惠劵模版")
    @Parameter(name = "id", description = "优惠券模板编号", required = true, example = "1024")
    @PermitAll
    public CommonResult<AppCouponTemplateRespVO> getCouponTemplate(@RequestParam("id") Long id) {
        CouponTemplateDO template = couponTemplateService.getCouponTemplate(id);
        if (template == null) {
            return success(null);
        }
        return success(convertAppListWithClaimed(singletonList(template), getLoginUserId()).get(0));
    }

    public record WeixinVisitorReqVO(@NotBlank @Size(max = 512) String code) {}

    @PostMapping("/newcomer-weixin-visitor")
    @PermitAll
    @Operation(summary = "验证微信访客身份并判断新人专区是否可见")
    public CommonResult<Boolean> canShowWeixinVisitorEntry(@Valid @RequestBody WeixinVisitorReqVO visitor) {
        Long memberId = socialUserApi.getBoundWeixinMember(visitor.code()).getCheckedData();
        return success(memberId != null && newcomerService.canShowVisitorEntry(memberId));
    }

    @GetMapping("/newcomer-entry")
    @Operation(summary = "判断当前会员能否查看新人专区")
    public CommonResult<Boolean> canShowMemberEntry() {
        Long userId = getLoginUserId();
        return success(userId != null && newcomerService.canShowVisitorEntry(userId));
    }

    @GetMapping("/newcomer")
    @Operation(summary = "首页新人券配置与当前领取资格")
    @Parameter(name = "id", description = "首页 DIY 配置的优惠券模板编号", required = true, example = "1024")
    @PermitAll
    public CommonResult<AppNewcomerCouponRespVO> getNewcomerCoupon(@RequestParam("id") Long id,
                                                                  @RequestParam(defaultValue = "false") boolean newcomerZone) {
        return success(newcomerService.qualification(id, getLoginUserId(), newcomerZone));
    }

    @GetMapping("/list")
    @Operation(summary = "获得优惠劵模版列表")
    @Parameters({
            @Parameter(name = "spuId", description = "商品 SPU 编号"), // 目前主要给商品详情使用
            @Parameter(name = "productScope", description = "使用类型"),
            @Parameter(name = "count", description = "数量", required = true)
    })
    @PermitAll
    public CommonResult<List<AppCouponTemplateRespVO>> getCouponTemplateList(
            @RequestParam(value = "spuId", required = false) Long spuId,
            @RequestParam(value = "productScope", required = false) Integer productScope,
            @RequestParam(value = "count", required = false, defaultValue = "10") Integer count) {
        // 1.1 处理查询条件：商品范围编号
        Long productScopeValue = getProductScopeValue(productScope, spuId);
        // 1.2 处理查询条件：领取方式 = 直接领取
        List<Integer> canTakeTypes = singletonList(CouponTakeTypeEnum.USER.getType());

        // 2. 查询
        List<CouponTemplateDO> list = couponTemplateService.getCouponTemplateList(canTakeTypes, productScope,
                productScopeValue, count);

        return success(convertAppListWithClaimed(list, getLoginUserId()));
    }

    @GetMapping("/list-by-ids")
    @Operation(summary = "获得优惠劵模版列表")
    @Parameter(name = "ids", description = "优惠券模板编号列表")
    @PermitAll
    public CommonResult<List<AppCouponTemplateRespVO>> getCouponTemplateList(
            @RequestParam(value = "ids", required = false) Set<Long> ids,
            @RequestParam(value = "claimableOnly", defaultValue = "false") boolean claimableOnly) {
        // 1. 查询
        List<CouponTemplateDO> list = claimableOnly ? couponTemplateService.getDirectClaimableTemplates(ids)
                : couponTemplateService.getCouponTemplateList(ids);

        Long userId = getLoginUserId();
        return success(convertAppListWithClaimed(list, userId));
    }

    private List<AppCouponTemplateRespVO> convertAppListWithClaimed(List<CouponTemplateDO> templates, Long userId) {
        Map<Long, CouponClaimStatus> statuses = couponService.getClaimStatuses(userId, templates);
        List<AppCouponTemplateRespVO> result = CouponTemplateConvert.INSTANCE.convertAppList(templates, statuses);
        if (userId != null) {
            Map<Long, Integer> takeCounts = couponService.getTakeCountMapByTemplateIds(
                    templates.stream().map(CouponTemplateDO::getId).toList(), userId);
            result.forEach(item -> item.setClaimed(takeCounts.getOrDefault(item.getId(), 0) > 0));
        }
        return result;
    }

    @GetMapping("/page")
    @Operation(summary = "获得优惠劵模版分页")
    @PermitAll
    public CommonResult<PageResult<AppCouponTemplateRespVO>> getCouponTemplatePage(AppCouponTemplatePageReqVO pageReqVO) {
        // 1.1 处理查询条件：商品范围编号
        Long productScopeValue = getProductScopeValue(pageReqVO.getProductScope(), pageReqVO.getSpuId());
        // 1.2 处理查询条件：领取方式 = 直接领取
        List<Integer> canTakeTypes = singletonList(CouponTakeTypeEnum.USER.getType());

        // 2. 分页查询
        PageResult<CouponTemplateDO> pageResult = couponTemplateService.getCouponTemplatePage(
                CouponTemplateConvert.INSTANCE.convert(pageReqVO, canTakeTypes, pageReqVO.getProductScope(), productScopeValue));

        // 3.1 领取数量
        Map<Long, CouponClaimStatus> statuses = couponService.getClaimStatuses(getLoginUserId(), pageResult.getList());
        // 3.2 拼接返回
        return success(CouponTemplateConvert.INSTANCE.convertAppPage(pageResult, statuses));
    }

    /**
     * 获得商品的使用范围编号
     *
     * @param productScope 商品范围
     * @param spuId        商品 SPU 编号
     * @return 商品范围编号
     */
    private Long getProductScopeValue(Integer productScope, Long spuId) {
        // 通用券：没有商品范围
        if (ObjectUtils.equalsAny(productScope, PromotionProductScopeEnum.ALL.getScope(), null)) {
            return null;
        }
        // 品类券：查询商品的品类编号
        if (Objects.equals(productScope, PromotionProductScopeEnum.CATEGORY.getScope()) && spuId != null) {
            ProductSpuRespDTO spu = productSpuApi.getAvailableSpuList(singletonList(spuId)).getCheckedData()
                    .stream().findFirst().orElse(null);
            return spu != null ? spu.getCategoryId() : -1L;
        }
        // 商品劵：仅对当前可售商品匹配
        if (Objects.equals(productScope, PromotionProductScopeEnum.SPU.getScope()) && spuId != null
                && !productSpuApi.getAvailableSpuList(singletonList(spuId)).getCheckedData().isEmpty()) {
            return spuId;
        }
        return -1L;
    }

}
