package cn.iocoder.yudao.module.member.service.signin;

import cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule.MemberSignInRewardVO;
import cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule.MemberSignInRuleRespVO;
import cn.iocoder.yudao.module.member.controller.admin.signin.vo.rule.MemberSignInRuleSaveReqVO;
import cn.iocoder.yudao.module.member.controller.app.signin.vo.rule.AppMemberSignInOverviewRespVO;
import cn.iocoder.yudao.module.member.controller.app.signin.vo.rule.AppMemberSignInRewardRespVO;
import cn.iocoder.yudao.module.member.controller.app.signin.vo.rule.AppMemberSignInRuleRespVO;
import cn.iocoder.yudao.module.member.dal.dataobject.signin.*;
import cn.iocoder.yudao.module.member.dal.mysql.signin.*;
import cn.iocoder.yudao.module.member.enums.MemberExperienceBizTypeEnum;
import cn.iocoder.yudao.module.member.enums.point.MemberPointBizTypeEnum;
import cn.iocoder.yudao.module.member.service.level.MemberLevelService;
import cn.iocoder.yudao.module.member.service.point.MemberPointRecordService;
import cn.iocoder.yudao.framework.common.util.object.ObjectUtils;
import jakarta.annotation.Resource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.SIGN_IN_CONFIG_NOT_EXISTS;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.SIGN_IN_RECORD_TODAY_EXISTS;

@Service
@Validated
public class MemberSignInRuleServiceImpl implements MemberSignInRuleService {
    private static final ZoneId ZONE_ID = ZoneId.of("GMT+8");
    private static final int MODE_DAILY = 1;
    private static final int CYCLE_MONTH = 1;
    private static final int CLAIM_EACH_PERIOD = 1;

    @Resource private MemberSignInRuleMapper ruleMapper;
    @Resource private MemberSignInRewardMapper rewardMapper;
    @Resource private MemberSignInRewardRecordMapper rewardRecordMapper;
    @Resource private MemberSignInRecordMapper recordMapper;
    @Resource private MemberPointRecordService pointRecordService;
    @Resource private MemberLevelService memberLevelService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long saveRule(MemberSignInRuleSaveReqVO reqVO) {
        MemberSignInRuleDO rule = MemberSignInRuleDO.builder()
                .id(reqVO.getId()).mode(reqVO.getMode()).cycleType(reqVO.getCycleType())
                .cycleDays(reqVO.getCycleDays()).dailyPoint(reqVO.getDailyPoint())
                .dailyExperience(reqVO.getDailyExperience()).ruleDescription(reqVO.getRuleDescription())
                .entryEnabled(reqVO.getEntryEnabled()).status(reqVO.getStatus()).build();
        if (rule.getId() == null) {
            ruleMapper.insert(rule);
        } else {
            ruleMapper.updateById(rule);
        }
        saveRewards(rule.getId(), reqVO.getRewards());
        return rule.getId();
    }

    private void saveRewards(Long ruleId, List<MemberSignInRewardVO> rewardVOs) {
        List<MemberSignInRewardDO> existingRewards = rewardMapper.selectAllListByRuleId(ruleId);
        Map<Long, MemberSignInRewardDO> existingById = existingRewards.stream()
                .filter(reward -> reward.getId() != null)
                .collect(Collectors.toMap(MemberSignInRewardDO::getId, Function.identity()));
        Map<Integer, MemberSignInRewardDO> existingByDay = existingRewards.stream()
                .filter(reward -> reward.getContinuousDay() != null)
                .collect(Collectors.toMap(MemberSignInRewardDO::getContinuousDay, Function.identity(), (left, right) -> left));
        Set<Long> retainedIds = new HashSet<>();
        Set<Integer> rewardDays = new HashSet<>();
        for (MemberSignInRewardVO rewardVO : rewardVOs) {
            if (!rewardDays.add(rewardVO.getContinuousDay())) {
                throw new IllegalArgumentException("连签奖励天数不能重复");
            }
            MemberSignInRewardDO existing = rewardVO.getId() == null ? null : existingById.get(rewardVO.getId());
            if (existing == null) {
                existing = existingByDay.get(rewardVO.getContinuousDay());
            }
            MemberSignInRewardDO reward = MemberSignInRewardDO.builder()
                    .id(existing == null ? null : existing.getId()).ruleId(ruleId)
                    .continuousDay(rewardVO.getContinuousDay()).point(rewardVO.getPoint())
                    .experience(rewardVO.getExperience()).claimLimit(rewardVO.getClaimLimit())
                    .status(rewardVO.getStatus()).build();
            if (existing == null) {
                rewardMapper.insert(reward);
            } else {
                rewardMapper.updateById(reward);
            }
            retainedIds.add(reward.getId());
        }
        for (MemberSignInRewardDO existing : existingRewards) {
            if (!retainedIds.contains(existing.getId())) {
                rewardMapper.deletePhysicalById(existing.getId());
            }
        }
    }

    @Override
    public MemberSignInRuleRespVO getRule() {
        return toAdminRule(ruleMapper.selectConfigured());
    }

    @Override
    public MemberSignInRuleRespVO getEnabledRule() {
        return toAdminRule(ruleMapper.selectEnabled());
    }

    private MemberSignInRuleRespVO toAdminRule(MemberSignInRuleDO rule) {
        if (rule == null) return null;
        MemberSignInRuleRespVO vo = new MemberSignInRuleRespVO();
        vo.setId(rule.getId()); vo.setMode(rule.getMode()); vo.setCycleType(rule.getCycleType());
        vo.setCycleDays(rule.getCycleDays()); vo.setDailyPoint(rule.getDailyPoint());
        vo.setDailyExperience(rule.getDailyExperience()); vo.setRuleDescription(rule.getRuleDescription());
        vo.setEntryEnabled(rule.getEntryEnabled() == null ? 1 : rule.getEntryEnabled()); vo.setStatus(rule.getStatus());
        vo.setRewards(rewardMapper.selectListByRuleId(rule.getId()).stream().map(item -> {
            MemberSignInRewardVO reward = new MemberSignInRewardVO(); reward.setId(item.getId());
            reward.setContinuousDay(item.getContinuousDay()); reward.setPoint(item.getPoint());
            reward.setExperience(item.getExperience()); reward.setClaimLimit(item.getClaimLimit());
            reward.setStatus(item.getStatus()); return reward;
        }).toList());
        return vo;
    }

    @Override
    public AppMemberSignInOverviewRespVO getOverview(Long userId) {
        MemberSignInRuleDO rule = ruleMapper.selectEnabled();
        if (rule == null) throw exception(SIGN_IN_CONFIG_NOT_EXISTS);
        LocalDate today = today(); LocalDate[] period = getPeriod(rule, today);
        List<MemberSignInRecordDO> records = selectRecords(userId, rule, period);
        AppMemberSignInOverviewRespVO overview = new AppMemberSignInOverviewRespVO();
        overview.setTotalDay(records.size()); overview.setTodaySignIn(records.stream().anyMatch(r -> today.equals(recordDate(r))));
        overview.setSignedDates(records.stream().map(this::recordDate).filter(java.util.Objects::nonNull)
                .filter(date -> !date.isBefore(period[0]) && !date.isAfter(period[1])).distinct().sorted().toList());
        LocalDate streakEnd = overview.getTodaySignIn() ? today : today.minusDays(1);
        overview.setContinuousDay(calculateContinuousDay(records, streakEnd)); overview.setRule(toAppRule(rule, period, today));
        return overview;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public MemberSignInRecordDO createSignRecord(Long userId) {
        MemberSignInRuleDO rule = ruleMapper.selectEnabled();
        if (rule == null) throw exception(SIGN_IN_CONFIG_NOT_EXISTS);
        LocalDate today = today(); LocalDate[] period = getPeriod(rule, today);
        List<MemberSignInRecordDO> records = selectRecords(userId, rule, period);
        if (records.stream().anyMatch(r -> today.equals(recordDate(r)))) throw exception(SIGN_IN_RECORD_TODAY_EXISTS);
        int continuousDay = calculateContinuousDay(records, today.minusDays(1)) + 1;
        if (records.isEmpty() || !records.stream().anyMatch(r -> today.minusDays(1).equals(recordDate(r)))) continuousDay = 1;
        MemberSignInRecordDO record = new MemberSignInRecordDO().setUserId(userId).setDay(continuousDay)
                .setPoint(rule.getDailyPoint()).setExperience(rule.getDailyExperience())
                .setPeriodStart(period[0]).setPeriodEnd(period[1]).setSignDate(today);
        try {
            recordMapper.insert(record);
        } catch (DuplicateKeyException ex) {
            // The unique user/date index is the final concurrency guard.
            throw exception(SIGN_IN_RECORD_TODAY_EXISTS);
        }
        addAward(userId, record, rule, continuousDay, period);
        return record;
    }

    private void addAward(Long userId, MemberSignInRecordDO record, MemberSignInRuleDO rule, int day, LocalDate[] period) {
        int point = rule.getDailyPoint(); int experience = rule.getDailyExperience();
        for (MemberSignInRewardDO reward : rewardMapper.selectListByRuleId(rule.getId())) {
            if (reward.getContinuousDay() != day) continue;
            if (reward.getClaimLimit() == CLAIM_EACH_PERIOD) {
                if (rewardRecordMapper.exists(userId, reward.getId(), period[0], period[1])) continue;
                try {
                    rewardRecordMapper.insert(MemberSignInRewardRecordDO.builder().userId(userId).rewardId(reward.getId())
                            .periodStart(period[0]).periodEnd(period[1]).signInRecordId(record.getId()).build());
                } catch (DuplicateKeyException ex) {
                    // A concurrent request already claimed this period reward.
                    continue;
                }
            }
            point += reward.getPoint(); experience += reward.getExperience();
        }
        record.setPoint(point).setExperience(experience); recordMapper.updateById(record);
        if (!ObjectUtils.equalsAny(point, null, 0)) pointRecordService.createPointRecord(userId, point, MemberPointBizTypeEnum.SIGN, String.valueOf(record.getId()));
        if (!ObjectUtils.equalsAny(experience, null, 0)) memberLevelService.addExperience(userId, experience, MemberExperienceBizTypeEnum.SIGN_IN, String.valueOf(record.getId()));
    }

    private List<MemberSignInRecordDO> selectRecords(Long userId, MemberSignInRuleDO rule, LocalDate[] period) {
        List<MemberSignInRecordDO> records = recordMapper.selectListByUserId(userId);
        if (rule.getMode() == MODE_DAILY) return records;
        return records.stream().filter(record -> {
            LocalDate date = recordDate(record);
            return date != null && !date.isBefore(period[0]) && !date.isAfter(period[1]);
        }).toList();
    }

    private AppMemberSignInRuleRespVO toAppRule(MemberSignInRuleDO rule, LocalDate[] period, LocalDate today) {
        AppMemberSignInRuleRespVO vo = new AppMemberSignInRuleRespVO(); vo.setMode(rule.getMode()); vo.setCycleType(rule.getCycleType());
        vo.setCycleDays(rule.getCycleDays()); vo.setDailyPoint(rule.getDailyPoint()); vo.setDailyExperience(rule.getDailyExperience());
        vo.setRuleDescription(rule.getRuleDescription()); vo.setEntryEnabled(rule.getEntryEnabled() == null ? 1 : rule.getEntryEnabled());
        vo.setPeriodStart(period[0]); vo.setPeriodEnd(period[1]); LocalDate[] next = getPeriod(rule, period[1].plusDays(1));
        vo.setNextPeriodStart(next[0]); vo.setNextPeriodEnd(next[1]);
        long periodDays = ChronoUnit.DAYS.between(period[0], period[1]) + 1;
        vo.setRewards(rewardMapper.selectListByRuleId(rule.getId()).stream()
                .filter(reward -> reward.getContinuousDay() <= periodDays)
                .map(reward -> {
                    AppMemberSignInRewardRespVO item = new AppMemberSignInRewardRespVO();
                    item.setContinuousDay(reward.getContinuousDay());
                    item.setPoint(reward.getPoint());
                    item.setExperience(reward.getExperience());
                    return item;
                }).toList());
        return vo;
    }

    private int calculateContinuousDay(List<MemberSignInRecordDO> records, LocalDate endDate) {
        if (endDate == null) return 0; java.util.Set<LocalDate> dates = records.stream().map(this::recordDate).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        int count = 0; LocalDate cursor = endDate; while (dates.contains(cursor)) { count++; cursor = cursor.minusDays(1); } return count;
    }
    private LocalDate recordDate(MemberSignInRecordDO r) { return r.getSignDate() != null ? r.getSignDate() : (r.getCreateTime() == null ? null : r.getCreateTime().toLocalDate()); }
    private LocalDate today() { return LocalDate.now(ZONE_ID); }

    @Override
    public LocalDate[] getPeriod(MemberSignInRuleDO rule, LocalDate date) {
        if (rule.getMode() == MODE_DAILY) {
            return new LocalDate[]{date.withDayOfMonth(1), date.with(TemporalAdjusters.lastDayOfMonth())};
        }
        if (rule.getCycleType() == CYCLE_MONTH) return new LocalDate[]{date.withDayOfMonth(1), date.with(TemporalAdjusters.lastDayOfMonth())};
        int cycleDays = rule.getCycleDays() == null || rule.getCycleDays() <= 0 ? 1 : rule.getCycleDays();
        long offset = Math.floorMod(date.toEpochDay(), cycleDays);
        LocalDate start = date.minusDays(offset);
        return new LocalDate[]{start, start.plusDays(cycleDays - 1L)};
    }
}
