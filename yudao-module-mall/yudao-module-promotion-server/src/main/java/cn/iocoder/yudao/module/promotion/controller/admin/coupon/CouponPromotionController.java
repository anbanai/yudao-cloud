package cn.iocoder.yudao.module.promotion.controller.admin.coupon;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.CouponPromotionCreateReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.CouponPromotionPosterProductRespVO;
import cn.iocoder.yudao.module.promotion.controller.coupon.vo.CouponPromotionRespVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponPromotionDO;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponPromotionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 优惠券推广")
@RestController
@RequestMapping("/promotion/coupon-promotion")
@Validated
public class CouponPromotionController {

    @Resource
    private CouponPromotionService couponPromotionService;

    @GetMapping("/poster-products")
    @Operation(summary = "获得优惠券推广海报商品")
    @PreAuthorize("@ss.hasPermission('promotion:coupon-template:query')")
    public CommonResult<List<CouponPromotionPosterProductRespVO>> getPosterProducts(@RequestParam("templateId") Long templateId) {
        return success(couponPromotionService.getPosterProducts(templateId));
    }

    @PostMapping("/create")
    @Operation(summary = "生成优惠券推广内容")
    @PreAuthorize("@ss.hasPermission('promotion:coupon-template:query')")
    public CommonResult<CouponPromotionRespVO> create(@Valid @RequestBody CouponPromotionCreateReqVO reqVO) {
        CouponPromotionDO promotion = couponPromotionService.create(reqVO);
        return success(BeanUtils.toBean(promotion, CouponPromotionRespVO.class));
    }

}
