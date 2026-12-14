package cn.iocoder.yudao.module.member.controller.app.signin;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.member.controller.app.signin.vo.rule.AppMemberSignInOverviewRespVO;
import cn.iocoder.yudao.module.member.service.signin.MemberSignInRuleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@Tag(name = "用户 App - 签到活动")
@RestController
@RequestMapping("/member/sign-in/rule")
@Validated
public class AppMemberSignInRuleController {
    @Resource private MemberSignInRuleService ruleService;

    @GetMapping("/overview")
    @Operation(summary = "获得当前周期签到概览")
    public CommonResult<AppMemberSignInOverviewRespVO> overview() {
        return success(ruleService.getOverview(getLoginUserId()));
    }
}
