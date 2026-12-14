package cn.iocoder.yudao.module.member.controller.app.signin.vo.rule;

import lombok.Data;
import java.time.LocalDate;
import java.util.List;

@Data
public class AppMemberSignInOverviewRespVO {
    private AppMemberSignInRuleRespVO rule;
    private Integer totalDay;
    private Integer continuousDay;
    private Boolean todaySignIn;
    private List<LocalDate> signedDates;
}
