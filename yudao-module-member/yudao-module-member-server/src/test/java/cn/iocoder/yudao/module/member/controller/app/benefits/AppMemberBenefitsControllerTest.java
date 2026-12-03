package cn.iocoder.yudao.module.member.controller.app.benefits;

import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import cn.iocoder.yudao.module.member.dal.dataobject.level.MemberLevelDO;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.service.level.MemberLevelService;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import cn.iocoder.yudao.module.member.service.youzan.YouzanAssetClaimService;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;

class AppMemberBenefitsControllerTest extends BaseMockitoUnitTest {

    @InjectMocks
    private AppMemberBenefitsController controller;
    @Mock
    private MemberUserService users;
    @Mock
    private MemberLevelService levels;
    @Mock
    private YouzanAssetClaimService claims;

    @ParameterizedTest
    @CsvSource({"1500,1500", "0,0", ",1000"})
    void testOverview_displaysConfiguredLevelMultiplier(Integer multiplier, int expected) {
        when(users.getUser(null)).thenReturn(new MemberUserDO().setLevelId(12L));
        when(levels.getLevel(12L)).thenReturn(MemberLevelDO.builder()
                .id(12L).level(3).pointTradeGiveMultiplier(multiplier).build());

        assertEquals(expected, controller.getOverview().getCheckedData().getPointTradeGiveMultiplier());
    }
}
