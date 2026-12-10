package cn.iocoder.yudao.module.promotion.controller.app.coupon;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.util.object.BeanUtils;
import cn.iocoder.yudao.module.promotion.controller.coupon.vo.CouponPromotionRespVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponPromotionDO;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponPromotionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.annotation.security.PermitAll;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "用户 App - 优惠券推广")
@RestController
@RequestMapping("/promotion/coupon-promotion")
@Validated
public class AppCouponPromotionController {

    @Resource
    private CouponPromotionService couponPromotionService;

    @GetMapping("/resolve")
    @Operation(summary = "解析优惠券推广码")
    @PermitAll
    public CommonResult<CouponPromotionRespVO> resolve(@RequestParam("code") String code) {
        CouponPromotionDO promotion = couponPromotionService.resolve(code);
        return success(BeanUtils.toBean(promotion, CouponPromotionRespVO.class));
    }

    @PostMapping("/take")
    @Operation(summary = "领取推广优惠券")
    public CommonResult<List<Long>> take(@RequestParam("code") String code) {
        return success(couponPromotionService.claim(code, getLoginUserId()));
    }

}
