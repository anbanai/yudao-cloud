package cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class MemberSignInRuleSaveReqVO extends MemberSignInRuleBaseVO {
    private Long id;
    @Valid
    @NotEmpty(message = "至少配置一条连签奖励")
    private List<MemberSignInRewardVO> rewards;
}
