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
    private Integer experience;
    private Integer consumption;
    private Integer consumptionThreshold;
    private String levelIcon;
    private String levelBackgroundUrl;
    private Integer nextExperience;
    private LocalDateTime levelExpireTime;
    @Schema(description = "当前会员绑定手机号的旧资产已恢复")
    private boolean youzanAssetsRecovered;
    private Integer pointTradeGiveMultiplier = 1000;
    private List<AppMemberBenefitRespVO> benefits;
    private List<AppMemberBenefitsLevelRespVO> levels;
}
