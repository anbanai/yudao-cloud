package cn.iocoder.yudao.module.member.controller.app.benefits.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Schema(description = "用户 App - 会员权益概览")
public class AppMemberBenefitsOverviewRespVO {
    private Integer level;
    private String levelName;
    private Integer point;
    private String nickname;
    private String avatar;
    private Integer consumptionThreshold;
    private String levelIcon;
    private String levelBackgroundUrl;
    private LocalDateTime levelExpireTime;
    private Integer pointTradeGiveMultiplier = 1000;
    private Integer levelReviewPeriodDays;
    private List<AppMemberBenefitRespVO> benefits;
    private List<AppMemberBenefitsLevelRespVO> levels;
}
