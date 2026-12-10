package cn.iocoder.yudao.module.promotion.controller.coupon.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Schema(description = "优惠券推广 Response VO")
@Data
public class CouponPromotionRespVO {

    @Schema(description = "推广编号", requiredMode = Schema.RequiredMode.REQUIRED, example = "1024")
    private Long id;

    @Schema(description = "优惠券模板编号", requiredMode = Schema.RequiredMode.REQUIRED, example = "2048")
    private Long templateId;

    @Schema(description = "推广来源", example = "admin")
    private String source;

    @Schema(description = "推广渠道", example = "miniapp")
    private String channel;

    @Schema(description = "推广码", requiredMode = Schema.RequiredMode.REQUIRED, example = "a1b2c3")
    private String shortCode;

    @Schema(description = "小程序分享路径", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "/pages/coupon/detail?id=2048&promotionCode=a1b2c3")
    private String miniProgramPath;

    @Schema(description = "领取数量", requiredMode = Schema.RequiredMode.REQUIRED, example = "12")
    private Integer takeCount;

}
