package cn.iocoder.yudao.module.member.controller.app.benefits;

import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.member.dal.dataobject.benefit.MemberBenefitDefinitionDO;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelDO;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelRecordDO;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.dal.mysql.benefit.MemberBenefitDefinitionMapper;
import cn.iocoder.yudao.module.member.dal.mysql.benefit.MemberLevelBenefitMapper;
import cn.iocoder.yudao.module.member.dal.mysql.level.MemberLevelRecordMapper;
import cn.iocoder.yudao.module.member.controller.app.benefits.vo.AppMemberBenefitRespVO;
import cn.iocoder.yudao.module.member.service.level.MemberLevelService;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import cn.iocoder.yudao.module.member.service.config.MemberConfigService;
import cn.iocoder.yudao.module.member.dal.dataobject.config.MemberConfigDO;
import cn.iocoder.yudao.module.member.service.youzan.YouzanAssetClaimService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import java.util.List;
import java.time.LocalDateTime;

import static org.mockito.ArgumentMatchers.any;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

class AppMemberBenefitsControllerTest extends BaseMockitoUnitTest {

    @InjectMocks
    private AppMemberBenefitsController controller;
    @Mock
    private MemberUserService users;
    @Mock private MemberConfigService configs;
    @Mock
    private MemberLevelService levels;
    @Mock
    private YouzanAssetClaimService claims;
    @Mock private MemberBenefitDefinitionMapper definitions;
    @Mock private MemberLevelBenefitMapper bindings;
    @Mock private MemberLevelRecordMapper levelRecords;

    @org.junit.jupiter.api.Test
    void testOverview_includesConfiguredBenefitPopup() {
        MemberUserDO user = new MemberUserDO().setId(7L).setLevelId(12L);
        when(users.getUser(null)).thenReturn(user);
        when(levels.getLevel(12L)).thenReturn(MemberLevelDO.builder()
                .id(12L).level(3).name("V3").build());
        when(levels.getEnableLevelList()).thenReturn(List.of());
        when(definitions.selectList(any())).thenReturn(List.of(MemberBenefitDefinitionDO.builder()
                .id(23L).code("FREE_SHIPPING").name("免邮权益").status(0)
                .popupEnabled(true).popupImageUrl("/member/benefit-popup.png").build()));
        when(bindings.selectList(any())).thenReturn(List.of());
        when(configs.getConfig()).thenReturn(MemberConfigDO.builder().levelReviewPeriodDays(365).build());
        when(claims.hasCompletedRecovery(user)).thenReturn(false);

        AppMemberBenefitRespVO benefit = controller.getOverview().getCheckedData().getBenefits().get(0);

        assertTrue(benefit.getPopupEnabled());
        assertEquals("/member/benefit-popup.png", benefit.getPopupImageUrl());
    }

    @org.junit.jupiter.api.Test
    void testOverview_returnsExpirationFromLatestLevelPeriod() {
        LocalDateTime periodStart = LocalDateTime.of(2026, 1, 1, 12, 0);
        MemberUserDO user = new MemberUserDO();
        user.setId(7L);
        user.setLevelId(12L);
        user.setCreateTime(periodStart.minusYears(1));
        MemberLevelDO level = MemberLevelDO.builder().id(12L).level(3).name("悦选会员").build();
        MemberLevelRecordDO record = new MemberLevelRecordDO();
        record.setCreateTime(periodStart);
        when(users.getUser(null)).thenReturn(user);
        when(levels.getLevel(12L)).thenReturn(level);
        when(levels.getEnableLevelList()).thenReturn(List.of(level));
        when(levelRecords.selectOne(any())).thenReturn(record);
        when(definitions.selectList(any())).thenReturn(List.of());
        when(bindings.selectList(any())).thenReturn(List.of());
        when(configs.getConfig()).thenReturn(MemberConfigDO.builder().levelReviewPeriodDays(365).build());
        when(claims.hasCompletedRecovery(user)).thenReturn(false);

        assertEquals(periodStart.plusDays(365), controller.getOverview().getCheckedData().getLevelExpireTime());
    }

    @ParameterizedTest
    @CsvSource({"1500,1500", "0,0", ",1000"})
    void testOverview_displaysConfiguredLevelMultiplier(Integer multiplier, int expected) {
        when(users.getUser(null)).thenReturn(new MemberUserDO().setLevelId(12L));
        when(levels.getLevel(12L)).thenReturn(MemberLevelDO.builder()
                .id(12L).level(3).pointTradeGiveMultiplier(multiplier).build());
        when(levels.getEnableLevelList()).thenReturn(List.of(MemberLevelDO.builder()
                .id(12L).level(3).consumptionThreshold(10000).build()));
        when(definitions.selectList(any())).thenReturn(List.of());
        when(bindings.selectList(any())).thenReturn(List.of());
        when(configs.getConfig()).thenReturn(MemberConfigDO.builder().levelReviewPeriodDays(365).build());

        assertEquals(expected, controller.getOverview().getCheckedData().getPointTradeGiveMultiplier());
    }
}
