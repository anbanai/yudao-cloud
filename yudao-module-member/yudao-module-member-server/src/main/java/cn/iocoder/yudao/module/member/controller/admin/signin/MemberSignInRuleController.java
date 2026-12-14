package cn.iocoder.yudao.module.member.controller.admin.signin;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule.MemberSignInRuleRespVO;
import cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule.MemberSignInRuleSaveReqVO;
import cn.iocoder.yudao.module.member.service.signin.MemberSignInRuleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@Tag(name = "管理后台 - 签到活动规则")
@RestController
@RequestMapping("/member/sign-in/rule")
@Validated
public class MemberSignInRuleController {
    @Resource private MemberSignInRuleService ruleService;

    @GetMapping("/get")
    @Operation(summary = "获得签到活动规则")
    @PreAuthorize("@ss.hasPermission('point:sign-in-config:query')")
    public CommonResult<MemberSignInRuleRespVO> get() { return success(ruleService.getRule()); }

    @PostMapping("/save")
    @Operation(summary = "保存签到活动规则")
    @PreAuthorize("@ss.hasPermission('point:sign-in-config:update')")
    public CommonResult<Long> save(@Valid @RequestBody MemberSignInRuleSaveReqVO reqVO) { return success(ruleService.saveRule(reqVO)); }
}
