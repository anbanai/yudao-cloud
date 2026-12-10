package cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Data
public class CouponPromotionCreateReqVO {

    @Schema(description = "优惠券模板编号", requiredMode = Schema.RequiredMode.REQUIRED, example = "2048")
    @NotNull
    private Long templateId;

    @Schema(description = "推广来源", example = "admin")
    @Size(max = 128)
    private String source;

    @Schema(description = "推广渠道", example = "miniapp")
    @Size(max = 64)
    private String channel;

    @Schema(description = "幂等键", requiredMode = Schema.RequiredMode.REQUIRED, example = "request-123")
    @jakarta.validation.constraints.NotBlank
    @jakarta.validation.constraints.Size(max = 64)
    private String idempotencyKey;
}
