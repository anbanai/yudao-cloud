package cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule;

import lombok.Data;
import java.util.List;

@Data
public class MemberSignInRuleRespVO extends MemberSignInRuleBaseVO {
    private Long id;
    private List<MemberSignInRewardVO> rewards;
}
