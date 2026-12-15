package cn.iocoder.yudao.module.promotion.service.coupon;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.member.api.user.*;
import cn.iocoder.yudao.module.member.api.user.dto.MemberUserRespDTO;
import cn.iocoder.yudao.module.member.api.level.*;
import cn.iocoder.yudao.module.member.api.level.dto.MemberLevelRespDTO;
import cn.iocoder.yudao.module.trade.api.order.TradeOrderApi;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTakeTypeEnum;
import org.junit.jupiter.api.*;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
class CouponNewcomerServiceTest {
 CouponNewcomerService service;CouponTemplateService templates;CouponService coupons;MemberUserApi users;MemberLevelApi levels;TradeOrderApi orders;CouponTemplateDO template;
 @BeforeEach void init(){service=new CouponNewcomerService();templates=mock(CouponTemplateService.class);coupons=spy(new CouponServiceImpl());ReflectionTestUtils.setField(coupons,"newcomerService",service);users=mock(MemberUserApi.class);levels=mock(MemberLevelApi.class);orders=mock(TradeOrderApi.class);
 ReflectionTestUtils.setField(service,"couponTemplateService",templates);ReflectionTestUtils.setField(service,"couponService",coupons);ReflectionTestUtils.setField(service,"memberUserApi",users);ReflectionTestUtils.setField(service,"memberLevelApi",levels);ReflectionTestUtils.setField(service,"tradeOrderApi",orders);
 template=new CouponTemplateDO().setId(1L).setStatus(0).setNewcomerOnly(true).setTakeType(CouponTakeTypeEnum.USER.getType()).setTotalCount(100).setTakeCount(0).setValidityType(2);
 when(templates.getCouponTemplate(1L)).thenReturn(template);when(users.getUser(9L)).thenReturn(CommonResult.success(new MemberUserRespDTO().setId(9L).setLevelId(10L)));when(levels.getMemberLevel(10L)).thenReturn(CommonResult.success(new MemberLevelRespDTO().setLevel(0)));when(orders.hasOrderHistory(9L)).thenReturn(CommonResult.success(false));doReturn(Map.of()).when(coupons).getTakeCountMapByTemplateIds(anyCollection(), anyLong());}

    @Test
    void unidentifiedVisitorCannotSeeEntry() {
        var qualification = service.qualification(1L, null, false);
        assertFalse(qualification.getShowEntry());
        assertEquals("LOGIN_REQUIRED", qualification.getReasonCode());
    }

    @Test
    void registrationCouponShowsAsAutomaticForVisitorsWithoutAClaimAction() {
        template.setTakeType(CouponTakeTypeEnum.REGISTER.getType()).setNewcomerOnly(false);
        var qualification = service.qualification(1L, null, false);
        assertTrue(qualification.getShowEntry());
        assertFalse(qualification.getCanTake());
        assertEquals("REGISTER_AUTO_ISSUE", qualification.getReasonCode());
        assertEquals("注册即送，无需领取", qualification.getReason());
    }

    @Test
    void placingAnOrdinaryCouponInTheNewcomerZoneDoesNotChangeItsEligibility() {
        template.setNewcomerOnly(false);
        when(orders.hasOrderHistory(9L)).thenReturn(CommonResult.success(true));
        var qualification = service.qualification(1L, 9L, true);
        assertTrue(qualification.getShowEntry());
        assertTrue(qualification.getCanTake());
        assertFalse(qualification.getNewcomerOnly());
    }

    @Test
    void firstOrderHidesEntryEvenForAutomaticTemplates() {
        assertTrue(service.qualification(1L, 9L, false).getShowEntry());
        assertTrue(service.qualification(1L, 9L, false).getCanTake());
        when(orders.hasOrderHistory(9L)).thenReturn(CommonResult.success(true));
        for (var type : List.of(CouponTakeTypeEnum.USER, CouponTakeTypeEnum.REGISTER)) {
            template.setTakeType(type.getType());
            var qualification = service.qualification(1L, 9L, false);
            assertFalse(qualification.getShowEntry());
            assertFalse(qualification.getCanTake());
            assertEquals(type == CouponTakeTypeEnum.USER ? "ORDER_HISTORY_EXISTS" : "REGISTER_AUTO_ISSUE", qualification.getReasonCode());
        }
    }

    @Test
    void unknownOrderHistoryHidesEntry() {
        when(orders.hasOrderHistory(9L)).thenReturn(CommonResult.success(null));
        assertFalse(service.qualification(1L, 9L, false).getShowEntry());
    }

    @Test
    void upgradedMemberWithNoOrdersCanSeeButCannotClaim() {
        when(levels.getMemberLevel(10L)).thenReturn(CommonResult.success(new MemberLevelRespDTO().setLevel(1)));
        var qualification = service.qualification(1L, 9L, false);
        assertTrue(qualification.getShowEntry());
        assertFalse(qualification.getCanTake());
        when(levels.getMemberLevel(10L)).thenReturn(CommonResult.success(null));
        assertFalse(service.qualification(1L, 9L, false).getCanTake());
    }
 @Test void alreadyTakenAndUnavailableTemplatesCannotTake(){doReturn(Map.of(1L, 1)).when(coupons).getTakeCountMapByTemplateIds(anyCollection(), anyLong());assertEquals("ALREADY_TAKEN",service.qualification(1L, 9L, false).getReasonCode());template.setStatus(1);assertNull(service.qualification(1L, 9L, false));}
 @Test void ordinaryTemplatesCannotBeClaimedAsNewcomer(){template.setNewcomerOnly(false);assertNull(service.qualification(1L, 9L, false));}

    @Test
    void claimedCouponRemainsVisibleAfterLevelUpgrade() {
        doReturn(Map.of(1L, 1)).when(coupons).getTakeCountMapByTemplateIds(anyCollection(), anyLong());
        when(levels.getMemberLevel(10L)).thenReturn(CommonResult.success(new MemberLevelRespDTO().setLevel(1)));
        var qualification = service.qualification(1L, 9L, false);
        assertTrue(qualification.getShowEntry());
        assertFalse(qualification.getCanTake());
        assertEquals("ALREADY_TAKEN", qualification.getReasonCode());
    }

    @Test
    void guestPreviewRequiresAnExistingMemberWithoutOrders() {
        assertTrue(service.canShowVisitorEntry(9L));
        when(orders.hasOrderHistory(9L)).thenReturn(CommonResult.success(true));
        assertFalse(service.canShowVisitorEntry(9L));
        when(users.getUser(9L)).thenReturn(CommonResult.success(null));
        assertFalse(service.canShowVisitorEntry(9L));
    }

}
