package cn.iocoder.yudao.module.promotion.controller.app.coupon;

import cn.iocoder.yudao.module.promotion.service.coupon.CouponNewcomerService;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponClaimStatus;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponService;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponTemplateService;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.system.api.social.SocialUserApi;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppCouponTemplateControllerTest {

    @Mock
    private SocialUserApi socialUserApi;
    @Mock
    private CouponNewcomerService newcomerService;
    @Mock
    private CouponService couponService;
    @Mock
    private CouponTemplateService couponTemplateService;
    @InjectMocks
    private AppCouponTemplateController controller;

    private final AppCouponTemplateController.WeixinVisitorReqVO visitor =
            new AppCouponTemplateController.WeixinVisitorReqVO("wx-code");

    @Test
    void returningVisitorUsesBoundMemberOrderHistory() {
        when(socialUserApi.getBoundWeixinMember(visitor.code())).thenReturn(success(9L));
        when(newcomerService.canShowVisitorEntry(9L)).thenReturn(true, false);
        assertTrue(controller.canShowWeixinVisitorEntry(visitor).getCheckedData());
        assertFalse(controller.canShowWeixinVisitorEntry(visitor).getCheckedData());
    }

    @Test
    void memberEntryChecksAuthenticatedOrderHistory() {
        var request = new MockHttpServletRequest();
        var attributes = new ServletRequestAttributes(request);
        RequestContextHolder.setRequestAttributes(attributes);
        try {
            assertFalse(controller.canShowMemberEntry().getCheckedData());
            WebFrameworkUtils.setLoginUserId(request, 9L);
            when(newcomerService.canShowVisitorEntry(9L)).thenReturn(true, false);
            assertTrue(controller.canShowMemberEntry().getCheckedData());
            assertFalse(controller.canShowMemberEntry().getCheckedData());
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void unknownAndUnboundIdentitiesStayHidden() {
        when(socialUserApi.getBoundWeixinMember(visitor.code())).thenReturn(success(null));
        assertFalse(controller.canShowWeixinVisitorEntry(visitor).getCheckedData());
        verifyNoInteractions(newcomerService);
    }

    @Test
    void couponTemplateListReportsPreviouslyClaimedUnlimitedCoupon() {
        var request = new MockHttpServletRequest();
        var attributes = new ServletRequestAttributes(request);
        RequestContextHolder.setRequestAttributes(attributes);
        try {
            WebFrameworkUtils.setLoginUserId(request, 9L);
            CouponTemplateDO template = new CouponTemplateDO().setId(5L);
            when(couponTemplateService.getCouponTemplateList(java.util.Set.of(5L))).thenReturn(java.util.List.of(template));
            when(couponService.getClaimStatuses(eq(9L), anyList()))
                    .thenReturn(java.util.Map.of(5L, CouponClaimStatus.AVAILABLE));
            when(couponService.getTakeCountMapByTemplateIds(anyCollection(), eq(9L)))
                    .thenReturn(java.util.Map.of(5L, 1));

            var result = controller.getCouponTemplateList(java.util.Set.of(5L), false).getCheckedData();

            assertTrue(result.get(0).getCanTake());
            assertTrue(result.get(0).getClaimed());
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
