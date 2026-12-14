package cn.iocoder.yudao.module.member.service.level;

import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.member.controller.admin.level.vo.level.MemberLevelCreateReqVO;
import cn.iocoder.yudao.module.member.controller.admin.level.vo.level.MemberLevelUpdateReqVO;
import cn.iocoder.yudao.module.member.controller.admin.user.vo.MemberUserUpdateLevelReqVO;
import cn.iocoder.yudao.module.member.convert.level.MemberLevelConvert;
import cn.iocoder.yudao.module.member.convert.user.MemberUserConvert;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelRecordDO;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.user.MemberUserMapper;
import cn.iocoder.yudao.module.member.enums.MemberExperienceBizTypeEnum;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import cn.iocoder.yudao.module.member.service.config.MemberConfigService;
import cn.iocoder.yudao.module.member.dal.dataobject.config.MemberConfigDO;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Import({MemberLevelServiceImpl.class, MemberExperienceRecordServiceImpl.class})
class RecoveredLevelTest extends BaseDbUnitTest {
    @Resource private MemberLevelService levels;
    @Resource private MemberUserMapper users;
    @Resource private javax.sql.DataSource dataSource;
    @Resource private PlatformTransactionManager transactions;
    @MockBean private MemberUserService userService;
    @MockBean private MemberConfigService memberConfigService;
    @SpyBean private MemberExperienceRecordServiceImpl experienceRecords;
    @MockBean private MemberLevelRecordService levelRecords;

    @BeforeEach
    void seed() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        int[] ids = {95, 42, 37, 23, 71};
        int[] thresholds = {0, 100, 1000, 5000, 10000};
        for (int index = 0; index < ids.length; index++) {
            jdbc.update("INSERT INTO member_level (id,name,level,consumption_threshold,discount_percent,icon,background_url) VALUES (?,?,?,?,?,'','')",
                    ids[index], "L" + (index + 1), index + 1, thresholds[index], 100 - index);
        }
        jdbc.update("INSERT INTO member_user (id,mobile,status,register_ip,experience,level_id,point) VALUES (11,'synthetic',0,'test',120,42,30)");
        when(userService.getUserForUpdate(11L)).thenAnswer(call -> users.selectByIdForUpdate(11L));
        when(memberConfigService.getConfig()).thenReturn(MemberConfigDO.builder().levelReviewPeriodDays(365).build());
        doAnswer(call -> users.updateById(new MemberUserDO().setId(11L).setLevelId(call.getArgument(1)).setExperience(call.getArgument(2))))
                .when(userService).updateUserLevel(eq(11L), anyLong(), anyInt());
    }

    private void restore(long tier) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> levels.restoreHigherLevel(11L, tier));
    }

    private void check(long tier, int growth) {
        MemberUserDO user = users.selectById(11L);
        assertEquals(tier, user.getLevelId());
        assertEquals(growth, user.getExperience());
        assertEquals(30, user.getPoint());
    }

    @Test
    void createAndUpdateLevelWithOnlyConsumptionThreshold() {
        var request = new MemberLevelCreateReqVO();
        request.setName("L6").setLevel(6).setConsumptionThreshold(20000).setDiscountPercent(90)
                .setStatus(0).setIcon("").setBackgroundUrl("");
        Long id = levels.createLevel(request);
        var update = new MemberLevelUpdateReqVO();
        update.setId(id);
        update.setName("L6").setLevel(6).setConsumptionThreshold(30000).setDiscountPercent(90)
                .setStatus(0).setIcon("").setBackgroundUrl("");
        levels.updateLevel(update);
        assertEquals(30000, levels.getLevel(id).getConsumptionThreshold());
    }

    @Test
    void levelsWithSameConsumptionThresholdCanBeSaved() {
        var request = new MemberLevelCreateReqVO();
        request.setName("L6").setLevel(6).setConsumptionThreshold(10000).setDiscountPercent(90)
                .setStatus(0).setIcon("").setBackgroundUrl("");
        Long id = levels.createLevel(request);
        levels.addExperience(11L, 10000, MemberExperienceBizTypeEnum.ORDER_GIVE, "order");
        check(id, 10120);
    }

    @Test
    void lifetimeNetOrderPaymentsQualifyForUpgrade() {
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.update("INSERT INTO member_experience_record (user_id,biz_type,biz_id,experience,total_experience,create_time)"
                + " VALUES (11,11,'old',5000,5000,?)", java.time.LocalDateTime.now().minusMonths(13));
        levels.addExperience(11L, 5000, MemberExperienceBizTypeEnum.SIGN_IN, "sign");
        check(42, 5120);
        levels.addExperience(11L, 500, MemberExperienceBizTypeEnum.ORDER_GIVE, "payment1");
        check(23, 5620);
        levels.addExperience(11L, 200, MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL_ITEM, "refund");
        check(23, 5420);
        levels.addExperience(11L, 699, MemberExperienceBizTypeEnum.ORDER_GIVE, "payment2");
        check(23, 6119);
        levels.addExperience(11L, 1, MemberExperienceBizTypeEnum.ORDER_GIVE, "payment3");
        check(23, 6120);
    }

    @Test
    void retriedPaymentAndRefundAreCountedOnce() {
        for (int retry = 0; retry < 2; retry++) {
            levels.addExperience(11L, 600, MemberExperienceBizTypeEnum.ORDER_GIVE, "order");
        }
        check(42, 720);
        for (int retry = 0; retry < 2; retry++) {
            levels.addExperience(11L, 200, MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL_ITEM, "item");
        }
        check(42, 520);
        levels.addExperience(11L, 30, MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL_PARTIAL, "7");
        levels.addExperience(11L, 30, MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL_PARTIAL, "7");
        levels.addExperience(11L, 10, MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL_PARTIAL, "8");
        levels.addExperience(11L, 639, MemberExperienceBizTypeEnum.ORDER_GIVE, "second");
        check(42, 1119);
        levels.addExperience(11L, 1, MemberExperienceBizTypeEnum.ORDER_GIVE, "another");
        check(37, 1120);
        assertEquals(1000L, users.selectById(11L).getLifetimeConsumption());
        assertNotNull(users.selectById(11L).getLevelCycleStartTime());
        var recentPayment = new JdbcTemplate(dataSource).queryForObject(
                "SELECT create_time FROM member_experience_record WHERE biz_id = 'another'",
                java.sql.Timestamp.class);
        assertEquals(0, recentPayment.getNanos());
    }

    @Test
    void retentionUsesConfiguredPeriodAndDowngradesExactlyOneTier() {
        var jdbc = new JdbcTemplate(dataSource);
        var cycleStart = java.time.LocalDateTime.now().minusDays(31);
        jdbc.update("UPDATE member_user SET level_id = 23, level_cycle_start_time = ? WHERE id = 11", cycleStart);
        jdbc.update("INSERT INTO member_experience_record (user_id,biz_type,biz_id,experience,total_experience,create_time)"
                + " VALUES (11,11,'cycle-payment',1000,1000,?)", java.time.LocalDateTime.now().minusDays(5));
        when(memberConfigService.getConfig()).thenReturn(MemberConfigDO.builder().levelReviewPeriodDays(30).build());

        levels.processTierRetention();

        verify(userService).updateUserLevel(eq(11L), eq(37L), anyInt());
        verify(levelRecords).createLevelRecord(argThat(record -> record.getLevelId().equals(37L)
                && record.getReviewPeriodDays() == 30 && record.getReviewThreshold() == 5000
                && record.getReviewConsumption() == 1000L && "DOWNGRADED".equals(record.getReviewResult())
                && record.getReviewPeriodStart().equals(cycleStart)));
        assertEquals(cycleStart.plusDays(30), users.selectById(11L).getLevelCycleStartTime());
    }

    @Test
    void retentionDoesNotRunBeforeConfiguredPeriod() {
        var jdbc = new JdbcTemplate(dataSource);
        jdbc.update("UPDATE member_user SET level_id = 23, level_cycle_start_time = ? WHERE id = 11",
                java.time.LocalDateTime.now().minusDays(29));
        when(memberConfigService.getConfig()).thenReturn(MemberConfigDO.builder().levelReviewPeriodDays(30).build());

        levels.processTierRetention();

        verify(levelRecords, never()).createLevelRecord(any(MemberLevelRecordDO.class));
        verify(userService, never()).updateUserLevel(eq(11L), any(), any());
    }

    @Test
    void manuallyAdjustingLevelPreservesExperience() {
        levels.updateUserLevel(new MemberUserUpdateLevelReqVO().setId(11L).setLevelId(37L).setReason("调整"));
        check(37, 120);
        verifyNoInteractions(experienceRecords);
    }

    @Test
    void restoredFloorSurvivesEarnAndRefundUntilAnnualRetention() {
        restore(37); restore(37);
        check(37, 120);
        verifyNoInteractions(experienceRecords);
        verify(levelRecords).createLevelRecord(argThat(record -> record.getExperience() == 0 && record.getUserExperience() == 120));
        levels.addExperience(11L, 1, MemberExperienceBizTypeEnum.SIGN_IN, "earn");
        check(37, 121);
        levels.addExperience(11L, 5000, MemberExperienceBizTypeEnum.ORDER_GIVE, "order");
        check(23, 5121);
        levels.addExperience(11L, 5100, MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL, "refund");
        check(23, 21);
    }

    @Test
    void refundDoesNotImmediatelyDowngradeOrdinaryAccount() {
        restore(95);
        check(42, 120);
        assertNull(users.selectById(11L).getRecoveredFloorLevelId());
        levels.addExperience(11L, 100, MemberExperienceBizTypeEnum.ORDER_GIVE_CANCEL, "refund");
        check(42, 20);
    }

    @Test
    void failedAuditRollsBackFloorAndLevel() {
        doThrow(new IllegalStateException("synthetic audit failure")).when(levelRecords).createLevelRecord(any(MemberLevelRecordDO.class));
        assertThrows(IllegalStateException.class, () -> restore(37));
        check(42, 120);
        assertNull(users.selectById(11L).getRecoveredFloorLevelId());
        verifyNoInteractions(experienceRecords);
    }

    @Test
    void configuredTiersExposeConsumptionThresholds() {
        var list = MemberLevelConvert.INSTANCE.convertList02(levels.getEnableLevelList());
        assertEquals(java.util.List.of(95L,42L,37L,23L,71L), list.stream().map(row -> row.getId()).toList());
        assertEquals(1000, list.get(2).getConsumptionThreshold());
        assertEquals(1000, list.get(2).getPointTradeGiveMultiplier());
        restore(37);
        var info = MemberUserConvert.INSTANCE.convert(users.selectById(11L), levels.getLevel(37L));
        assertEquals(37L, info.getLevel().getId());
        assertEquals(98, info.getLevel().getDiscountPercent());
        assertEquals(120, info.getExperience());
        assertEquals(30, info.getPoint());
    }
}
