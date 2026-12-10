package cn.iocoder.yudao.module.product.controller.app.comment.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Schema(description = "用户 App - 商品评价率 Response VO")
@Data
public class AppProductCommentRateRespVO {

    @Schema(description = "全部可见评价中的好评率，评分 4 分及以上为好评", example = "100")
    private Integer goodCommentRate;
}
