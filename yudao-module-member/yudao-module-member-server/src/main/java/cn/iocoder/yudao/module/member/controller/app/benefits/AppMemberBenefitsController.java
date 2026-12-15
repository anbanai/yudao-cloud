package cn.iocoder.yudao.module.member.controller.app.benefits;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.member.controller.app.benefits.vo.AppMemberBenefitRespVO;
import cn.iocoder.yudao.module.member.controller.app.benefits.vo.AppMemberBenefitsLevelRespVO;
import cn.iocoder.yudao.module.member.controller.app.benefits.vo.AppMemberBenefitsOverviewRespVO;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelDO;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelRecordDO;
import cn.iocoder.yudao.module.member.dal.dataobject.benefit.MemberBenefitDefinitionDO;
import cn.iocoder.yudao.module.member.dal.dataobject.benefit.MemberLevelBenefitDO;
import cn.iocoder.yudao.module.member.dal.mysql.benefit.MemberBenefitDefinitionMapper;
import cn.iocoder.yudao.module.member.dal.mysql.benefit.MemberLevelBenefitMapper;
import cn.iocoder.yudao.module.member.dal.mysql.level.MemberLevelRecordMapper;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.service.level.MemberLevelService;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import cn.iocoder.yudao.module.member.service.config.MemberConfigService;
import cn.iocoder.yudao.module.member.service.youzan.YouzanAssetClaimService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.annotation.Resource;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Set;
import java.util.Objects;
import java.util.List;
import java.util.Comparator;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.USER_NOT_EXISTS;

@Tag(name = "用户 App - 会员权益")
@RestController
@RequestMapping("/member/benefits")
@Validated
public class AppMemberBenefitsController {

    @Resource
    private MemberUserService userService;
    @Resource
    private MemberConfigService configService;
    @Resource
    private MemberLevelService levelService;
    @Resource
    private YouzanAssetClaimService claimService;
    @Resource
    private MemberBenefitDefinitionMapper benefitDefinitionMapper;
    @Resource
    private MemberLevelBenefitMapper levelBenefitMapper;
    @Resource
    private MemberLevelRecordMapper levelRecordMapper;

    @GetMapping("/overview")
    @Operation(summary = "获得当前会员等级和权益")
    public CommonResult<AppMemberBenefitsOverviewRespVO> getOverview() {
        MemberUserDO user = userService.getUser(getLoginUserId());
        if (user == null) {
            throw exception(USER_NOT_EXISTS);
        }
        MemberLevelDO level = levelService.getLevel(user.getLevelId());
        AppMemberBenefitsOverviewRespVO result = buildOverview(user, level);
        result.setYouzanAssetsRecovered(claimService.hasCompletedRecovery(user));
        return success(result);
    }

    @GetMapping("/levels")
    @Operation(summary = "获得全部启用会员等级及对应权益")
    public CommonResult<List<AppMemberBenefitsLevelRespVO>> getLevels() {
        return success(levelService.getEnableLevelList().stream()
                .sorted(Comparator.comparing(MemberLevelDO::getLevel))
                .map(this::buildLevelBenefits)
                .collect(Collectors.toList()));
    }

    private AppMemberBenefitsOverviewRespVO buildOverview(MemberUserDO user, MemberLevelDO level) {
        AppMemberBenefitsOverviewRespVO result = new AppMemberBenefitsOverviewRespVO();
        result.setLevel(level == null ? 0 : level.getLevel());
        result.setLevelName(level == null ? "普通会员" : level.getName());
        result.setNickname(user.getNickname());
        result.setAvatar(user.getAvatar());
        result.setPoint(user.getPoint());
        result.setConsumptionThreshold(level == null ? 0 : Objects.requireNonNullElse(level.getConsumptionThreshold(), 0));
        result.setLevelIcon(level == null ? null : level.getIcon());
        result.setLevelBackgroundUrl(level == null ? null : level.getBackgroundUrl());
        result.setLevelExpireTime(findLevelExpireTime(user, level));
        var memberConfig = configService.getConfig();
        result.setLevelReviewPeriodDays(memberConfig == null ? null : memberConfig.getLevelReviewPeriodDays());
        result.setBenefits(level == null ? Collections.emptyList() : buildBenefits(level));
        result.setLevels(levelService.getEnableLevelList().stream()
                .sorted(Comparator.comparing(MemberLevelDO::getLevel))
                .map(this::buildLevelBenefits)
                .collect(Collectors.toList()));
        if (level != null && level.getPointTradeGiveMultiplier() != null) {
            result.setPointTradeGiveMultiplier(level.getPointTradeGiveMultiplier());
        }
        return result;
    }

    private LocalDateTime findLevelExpireTime(MemberUserDO user, MemberLevelDO level) {
        if (user.getId() == null || level == null || level.getId() == null) {
            return null;
        }
        LocalDateTime periodStart = user.getLevelCycleStartTime();
        if (periodStart == null) {
            MemberLevelRecordDO latestRecord = levelRecordMapper.selectOne(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MemberLevelRecordDO>()
                            .eq(MemberLevelRecordDO::getUserId, user.getId())
                            .eq(MemberLevelRecordDO::getLevelId, level.getId())
                            .orderByDesc(MemberLevelRecordDO::getId).last("LIMIT 1"));
            periodStart = latestRecord == null ? user.getCreateTime() : latestRecord.getCreateTime();
        }
        var config = configService.getConfig();
        if (periodStart == null || config == null || config.getLevelReviewPeriodDays() == null
                || config.getLevelReviewPeriodDays() <= 0) {
            return null;
        }
        return periodStart.plusDays(config.getLevelReviewPeriodDays());
    }

    private List<AppMemberBenefitRespVO> buildBenefits(MemberLevelDO level) {
        List<MemberBenefitDefinitionDO> definitions = benefitDefinitionMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<>());
        Set<Long> enabledBenefits = levelBenefitMapper.selectList(
                        new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MemberLevelBenefitDO>()
                                .eq(MemberLevelBenefitDO::getLevelId, level.getId())
                                .eq(MemberLevelBenefitDO::getStatus, 0))
                .stream().map(MemberLevelBenefitDO::getBenefitId).collect(Collectors.toSet());
        return definitions.stream().filter(definition -> Objects.equals(definition.getStatus(), 0))
                .sorted(Comparator.comparing(MemberBenefitDefinitionDO::getSort, Comparator.nullsLast(Integer::compareTo)))
                .map(definition -> new AppMemberBenefitRespVO().setCode(definition.getCode())
                        .setName(definition.getName()).setDescription(definition.getDescription())
                        .setIcon(definition.getIcon()).setPopupEnabled(definition.getPopupEnabled())
                        .setPopupImageUrl(definition.getPopupImageUrl())
                        .setActive(enabledBenefits.contains(definition.getId())))
                .collect(Collectors.toList());
    }

    private AppMemberBenefitsLevelRespVO buildLevelBenefits(MemberLevelDO level) {
        AppMemberBenefitsLevelRespVO result = new AppMemberBenefitsLevelRespVO();
        result.setLevel(level.getLevel());
        result.setName(level.getName());
        result.setConsumptionThreshold(level.getConsumptionThreshold());
        result.setIcon(level.getIcon());
        result.setBackgroundUrl(level.getBackgroundUrl());
        result.setBenefits(buildBenefits(level));
        return result;
    }
}
