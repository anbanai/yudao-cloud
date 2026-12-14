package cn.iocoder.yudao.module.member.service.signin;

import cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule.MemberSignInRuleRespVO;
import cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule.MemberSignInRuleSaveReqVO;
import cn.iocoder.yudao.module.member.controller.app.signin.vo.rule.AppMemberSignInOverviewRespVO;
import cn.iocoder.yudao.module.member.dal.dataobject.signin.MemberSignInRecordDO;
import cn.iocoder.yudao.module.member.dal.dataobject.signin.MemberSignInRuleDO;

import java.time.LocalDate;

public interface MemberSignInRuleService {
    Long saveRule(MemberSignInRuleSaveReqVO reqVO);
    MemberSignInRuleRespVO getRule();
    MemberSignInRuleRespVO getEnabledRule();
    AppMemberSignInOverviewRespVO getOverview(Long userId);
    MemberSignInRecordDO createSignRecord(Long userId);
    LocalDate[] getPeriod(MemberSignInRuleDO rule, LocalDate date);
}
