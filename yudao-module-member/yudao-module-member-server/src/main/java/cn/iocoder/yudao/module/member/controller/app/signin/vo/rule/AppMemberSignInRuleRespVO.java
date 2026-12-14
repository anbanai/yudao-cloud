package cn.iocoder.yudao.module.member.controller.app.signin.vo.rule;

import lombok.Data;
import java.time.LocalDate;
import java.util.List;

@Data
public class AppMemberSignInRuleRespVO {
    private Integer mode;
    private Integer cycleType;
    private Integer cycleDays;
    private Integer dailyPoint;
    private Integer dailyExperience;
    private String ruleDescription;
    private Integer entryEnabled;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private LocalDate nextPeriodStart;
    private LocalDate nextPeriodEnd;
    private List<AppMemberSignInRewardRespVO> rewards;
}
