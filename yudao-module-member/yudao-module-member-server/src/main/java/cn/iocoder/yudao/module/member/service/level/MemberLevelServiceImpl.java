package cn.iocoder.yudao.module.member.service.level;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.NumberUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.module.member.controller.admin.level.vo.level.MemberLevelCreateReqVO;
import cn.iocoder.yudao.module.member.controller.admin.level.vo.level.MemberLevelListReqVO;
import cn.iocoder.yudao.module.member.controller.admin.level.vo.level.MemberLevelUpdateReqVO;
import cn.iocoder.yudao.module.member.controller.admin.user.vo.MemberUserUpdateLevelReqVO;
import cn.iocoder.yudao.module.member.convert.level.MemberLevelConvert;
import cn.iocoder.yudao.module.member.convert.level.MemberLevelRecordConvert;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelDO;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelRecordDO;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.level.MemberLevelMapper;
import cn.iocoder.yudao.module.member.dal.mysql.level.MemberExperienceRecordMapper;
import cn.iocoder.yudao.module.member.dal.mysql.level.MemberLevelRecordMapper;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberUserMapper;
import cn.iocoder.yudao.module.member.enums.MemberExperienceBizTypeEnum;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import com.google.common.annotations.VisibleForTesting;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.validation.annotation.Validated;

import jakarta.annotation.Resource;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.time.LocalDateTime;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.module.member.enums.ErrorCodeConstants.*;

/**
 * 会员等级 Service 实现类
 *
 * @author owen
 */
@Slf4j
@Service
@Validated
public class MemberLevelServiceImpl implements MemberLevelService {

    @Resource
    private MemberLevelMapper memberLevelMapper;

    @Resource
    private MemberLevelRecordService memberLevelRecordService;
    @Resource
    private MemberExperienceRecordService memberExperienceRecordService;
    @Resource
    private MemberUserService memberUserService;
    @Resource
    private MemberUserMapper memberUserMapper;
    @Resource
    private MemberExperienceRecordMapper memberExperienceRecordMapper;
    @Resource
    private MemberLevelRecordMapper memberLevelRecordMapper;
    @Resource
    private PlatformTransactionManager transactionManager;

    @Override
    public Long createLevel(MemberLevelCreateReqVO createReqVO) {
        // 校验配置是否有效
        validateConfigValid(null, createReqVO.getName(), createReqVO.getLevel(), createReqVO.getExperience());

        // 插入
        MemberLevelDO level = MemberLevelConvert.INSTANCE.convert(createReqVO);
        memberLevelMapper.insert(level);
        // 返回
        return level.getId();
    }

    @Override
    public void updateLevel(MemberLevelUpdateReqVO updateReqVO) {
        // 校验存在
        validateLevelExists(updateReqVO.getId());
        // 校验配置是否有效
        validateConfigValid(updateReqVO.getId(), updateReqVO.getName(), updateReqVO.getLevel(), updateReqVO.getExperience());

        // 更新
        MemberLevelDO updateObj = MemberLevelConvert.INSTANCE.convert(updateReqVO);
        memberLevelMapper.updateById(updateObj);
    }

    @Override
    public void deleteLevel(Long id) {
        // 校验存在
        validateLevelExists(id);
        // 校验分组下是否有用户
        validateLevelHasUser(id);
        // 删除
        memberLevelMapper.deleteById(id);
    }

    @VisibleForTesting
    MemberLevelDO validateLevelExists(Long id) {
        MemberLevelDO levelDO = memberLevelMapper.selectById(id);
        if (levelDO == null) {
            throw exception(LEVEL_NOT_EXISTS);
        }
        return levelDO;
    }

    @VisibleForTesting
    void validateNameUnique(List<MemberLevelDO> list, Long id, String name) {
        for (MemberLevelDO levelDO : list) {
            if (ObjUtil.notEqual(levelDO.getName(), name)) {
                continue;
            }
            if (id == null || !id.equals(levelDO.getId())) {
                throw exception(LEVEL_NAME_EXISTS, levelDO.getName());
            }
        }
    }

    @VisibleForTesting
    void validateLevelUnique(List<MemberLevelDO> list, Long id, Integer level) {
        for (MemberLevelDO levelDO : list) {
            if (ObjUtil.notEqual(levelDO.getLevel(), level)) {
                continue;
            }

            if (id == null || !id.equals(levelDO.getId())) {
                throw exception(LEVEL_VALUE_EXISTS, levelDO.getLevel(), levelDO.getName());
            }
        }
    }

    @VisibleForTesting
    void validateExperienceOutRange(List<MemberLevelDO> list, Long id, Integer level, Integer experience) {
        for (MemberLevelDO levelDO : list) {
            if (levelDO.getId().equals(id)) {
                continue;
            }

            if (levelDO.getLevel() < level) {
                // 经验大于前一个等级
                if (experience <= levelDO.getExperience()) {
                    throw exception(LEVEL_EXPERIENCE_MIN, levelDO.getName(), levelDO.getExperience());
                }
            } else if (levelDO.getLevel() > level) {
                //小于下一个级别
                if (experience >= levelDO.getExperience()) {
                    throw exception(LEVEL_EXPERIENCE_MAX, levelDO.getName(), levelDO.getExperience());
                }
            }
        }
    }

    @VisibleForTesting
    void validateConfigValid(Long id, String name, Integer level, Integer experience) {
        List<MemberLevelDO> list = memberLevelMapper.selectList();
        // 校验名称唯一
        validateNameUnique(list, id, name);
        // 校验等级唯一
        validateLevelUnique(list, id, level);
        // 校验升级所需经验是否有效: 大于前一个等级，小于下一个级别
        validateExperienceOutRange(list, id, level, experience);
    }

    @VisibleForTesting
    void validateLevelHasUser(Long id) {
        Long count = memberUserService.getUserCountByLevelId(id);
        if (count > 0) {
            throw exception(LEVEL_HAS_USER);
        }
    }

    @Override
    public MemberLevelDO getLevel(Long id) {
        return id != null && id > 0 ? memberLevelMapper.selectById(id) : null;
    }

    @Override
    public List<MemberLevelDO> getLevelList(Collection<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return Collections.emptyList();
        }
        return memberLevelMapper.selectByIds(ids);
    }

    @Override
    public List<MemberLevelDO> getLevelList(MemberLevelListReqVO listReqVO) {
        return memberLevelMapper.selectList(listReqVO);
    }

    @Override
    public List<MemberLevelDO> getLevelListByStatus(Integer status) {
        return memberLevelMapper.selectListByStatus(status);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateUserLevel(MemberUserUpdateLevelReqVO updateReqVO) {
        MemberUserDO user = memberUserService.getUserForUpdate(updateReqVO.getId());
        if (user == null) {
            throw exception(USER_NOT_EXISTS);
        }
        // 等级未发生变化
        if (ObjUtil.equal(user.getLevelId(), updateReqVO.getLevelId())) {
            return;
        }

        // 1. 记录等级变动
        MemberLevelRecordDO levelRecord = new MemberLevelRecordDO()
                .setUserId(user.getId()).setRemark(updateReqVO.getReason());
        MemberLevelDO memberLevel = null;
        if (updateReqVO.getLevelId() == null) {
            // 取消用户等级时，需要扣减经验
            levelRecord.setExperience(-user.getExperience());
            levelRecord.setUserExperience(0);
            levelRecord.setDescription("管理员取消了等级");
        } else {
            // 复制等级配置
            memberLevel = validateLevelExists(updateReqVO.getLevelId());
            MemberLevelRecordConvert.INSTANCE.copyTo(memberLevel, levelRecord);
            // 变动经验值 = 等级的升级经验 - 会员当前的经验；正数为增加经验，负数为扣减经验
            levelRecord.setExperience(memberLevel.getExperience() - user.getExperience());
            levelRecord.setUserExperience(memberLevel.getExperience()); // 会员当前的经验 = 等级的升级经验
            levelRecord.setDescription("管理员调整为：" + memberLevel.getName());
        }
        memberLevelRecordService.createLevelRecord(levelRecord);

        // 2. 记录会员经验变动
        memberExperienceRecordService.createExperienceRecord(user.getId(),
                levelRecord.getExperience(), levelRecord.getUserExperience(),
                MemberExperienceBizTypeEnum.ADMIN, String.valueOf(MemberExperienceBizTypeEnum.ADMIN.getType()));

        // 3. 更新会员表上的等级编号、经验值
        memberUserService.updateUserLevel(user.getId(), updateReqVO.getLevelId(),
                levelRecord.getUserExperience());

        // 4. 给会员发送等级变动消息
        notifyMemberLevelChange(user.getId(), memberLevel);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public String restoreHigherLevel(Long userId, Long snapshotLevelId) {
        if (snapshotLevelId == null) {
            return null;
        }
        MemberUserDO user = memberUserService.getUserForUpdate(userId);
        if (user == null) {
            throw exception(USER_NOT_EXISTS);
        }
        MemberLevelDO restored = getLevel(snapshotLevelId);
        if (restored == null || !CommonStatusEnum.isEnable(restored.getStatus())) {
            throw exception(LEVEL_NOT_EXISTS);
        }
        MemberLevelDO current = getLevel(user.getLevelId());
        if (current == null && user.getLevelId() != null && user.getLevelId() != 0L) {
            throw exception(LEVEL_NOT_EXISTS);
        }
        if (current != null && current.getLevel() >= restored.getLevel()) {
            return null;
        }
        if (memberUserMapper.updateById(new MemberUserDO().setId(userId).setLevelId(snapshotLevelId)
                .setRecoveredFloorLevelId(snapshotLevelId)) != 1) {
            throw exception(USER_NOT_EXISTS);
        }
        MemberLevelRecordDO record = MemberLevelRecordConvert.INSTANCE.copyTo(restored, new MemberLevelRecordDO());
        memberLevelRecordService.createLevelRecord(record.setUserId(userId).setExperience(0)
                .setUserExperience(user.getExperience()).setDescription("有赞旧等级恢复"));
        return restored.getName();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addExperience(Long userId, Integer experience, MemberExperienceBizTypeEnum bizType, String bizId) {
        if (experience == 0) {
            return;
        }
        if (!bizType.isAdd() && experience > 0) {
            experience = -experience;
        }

        // 1. 创建经验记录
        MemberUserDO user = memberUserService.getUserForUpdate(userId);
        Integer userExperience = ObjUtil.defaultIfNull(user.getExperience(), 0);
        userExperience = NumberUtil.max(userExperience + experience, 0); // 防止扣出负数
        MemberLevelRecordDO levelRecord = new MemberLevelRecordDO().setUserId(user.getId())
                .setExperience(experience).setUserExperience(userExperience).setLevelId(user.getLevelId());
        memberExperienceRecordService.createExperienceRecord(userId, experience, userExperience,
                bizType, bizId);

        // Only paid order and refund records affect membership levels.
        MemberLevelDO newLevel = isOrderConsumption(bizType)
                ? MemberLevelConsumptionPolicy.findHighestLevel(getEnableLevelList(),
                        ObjUtil.defaultIfNull(memberExperienceRecordMapper.selectLifetimeNetConsumption(userId), 0))
                : null;
        MemberLevelDO currentLevel = getLevel(user.getLevelId());
        if (newLevel != null && currentLevel != null && newLevel.getLevel() <= currentLevel.getLevel()) {
            newLevel = null;
        }

        // 2.1 Save a level-up record when actual net consumption reaches a higher tier.
        if (newLevel != null) {
            MemberLevelRecordConvert.INSTANCE.copyTo(newLevel, levelRecord);
            memberLevelRecordService.createLevelRecord(levelRecord);

            // 2.2 给会员发送等级变动消息
            notifyMemberLevelChange(userId, newLevel);
        }

        // 3. 更新会员表上的等级编号、经验值
        memberUserService.updateUserLevel(user.getId(), levelRecord.getLevelId(), userExperience);
    }

    @Override
    public void processAnnualRetention() {
        LocalDateTime now = LocalDateTime.now();
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        long lastUserId = 0;
        while (true) {
            List<MemberUserDO> users = memberUserMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MemberUserDO>()
                    .gt(MemberUserDO::getId, lastUserId).orderByAsc(MemberUserDO::getId).last("LIMIT 500"));
            if (users.isEmpty()) {
                return;
            }
            for (MemberUserDO listedUser : users) {
                lastUserId = listedUser.getId();
                try {
                    transactionTemplate.executeWithoutResult(status -> processAnnualRetentionUser(listedUser.getId(), now));
                } catch (RuntimeException exception) {
                    log.warn("[processAnnualRetention][userId({}) failed]", listedUser.getId(), exception);
                }
            }
        }
    }

    private void processAnnualRetentionUser(Long userId, LocalDateTime now) {
        MemberUserDO user = memberUserService.getUserForUpdate(userId);
        MemberLevelDO current = user == null ? null : getLevel(user.getLevelId());
        if (current == null || current.getConsumptionThreshold() == null) {
            return;
        }
        MemberLevelRecordDO latestLevelRecord = memberLevelRecordMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<MemberLevelRecordDO>()
                        .eq(MemberLevelRecordDO::getUserId, userId)
                        .eq(MemberLevelRecordDO::getLevelId, current.getId())
                        .orderByDesc(MemberLevelRecordDO::getId).last("LIMIT 1"));
        LocalDateTime periodStart = latestLevelRecord == null
                ? user.getCreateTime() : latestLevelRecord.getCreateTime();
        if (periodStart == null || now.isBefore(periodStart.plusYears(1))) {
            return;
        }
        LocalDateTime periodEnd = periodStart.plusYears(1);
        int annualConsumption = ObjUtil.defaultIfNull(
                memberExperienceRecordMapper.selectNetConsumptionBetween(userId, periodStart, periodEnd), 0);
        MemberLevelDO renewedLevel = current;
        if (annualConsumption < current.getConsumptionThreshold()) {
            renewedLevel = getEnableLevelList().stream()
                    .filter(level -> level.getLevel() < current.getLevel())
                    .max(Comparator.comparing(MemberLevelDO::getLevel)).orElse(null);
        }
        MemberLevelRecordDO renewalRecord = new MemberLevelRecordDO().setUserId(userId)
                .setExperience(0).setUserExperience(ObjUtil.defaultIfNull(user.getExperience(), 0))
                .setDescription(renewedLevel == current ? "年度消费达标，保留会员等级" : "年度消费未达标，会员等级降级");
        if (renewedLevel != null) {
            MemberLevelRecordConvert.INSTANCE.copyTo(renewedLevel, renewalRecord);
        }
        renewalRecord.setUserId(userId).setExperience(0)
                .setUserExperience(ObjUtil.defaultIfNull(user.getExperience(), 0))
                .setDescription(renewedLevel == current ? "年度消费达标，保留会员等级" : "年度消费未达标，会员等级降级");
        memberLevelRecordService.createLevelRecord(renewalRecord);
        memberUserService.updateUserLevel(userId, renewedLevel == null ? null : renewedLevel.getId(), user.getExperience());
    }

    private boolean isOrderConsumption(MemberExperienceBizTypeEnum bizType) {
        return bizType == MemberExperienceBizTypeEnum.ORDER_GIVE
                || bizType == MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL
                || bizType == MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL_ITEM;
    }

    /**
     * 计算会员等级
     *
     * @param user           会员
     * @param userExperience 会员当前的经验值
     * @return 会员新的等级，null表示无变化
     */
    private MemberLevelDO calculateNewLevel(MemberUserDO user, int userExperience) {
        List<MemberLevelDO> list = getEnableLevelList();
        MemberLevelDO floor = null;
        if (user.getRecoveredFloorLevelId() != null) {
            floor = list.stream().filter(level -> level.getId().equals(user.getRecoveredFloorLevelId()))
                    .findFirst().orElseThrow(() -> exception(LEVEL_NOT_EXISTS));
        }
        if (CollUtil.isEmpty(list)) {
            log.warn("计算会员等级失败：会员等级配置不存在");
            return null;
        }

        MemberLevelDO matchLevel = list.stream()
                .filter(level -> userExperience >= level.getExperience())
                .max(Comparator.nullsFirst(Comparator.comparing(MemberLevelDO::getLevel)))
                .orElse(null);
        if (floor != null && (matchLevel == null || floor.getLevel() > matchLevel.getLevel())) {
            matchLevel = floor;
        }
        if (matchLevel == null) {
            log.warn("计算会员等级失败：未找到会员{}经验{}对应的等级配置", user.getId(), userExperience);
            return null;
        }

        // 等级没有变化
        if (ObjectUtil.equal(matchLevel.getId(), user.getLevelId())) {
            return null;
        }

        return matchLevel;
    }

    private void notifyMemberLevelChange(Long userId, MemberLevelDO level) {
        //todo: 给会员发消息
    }

}
