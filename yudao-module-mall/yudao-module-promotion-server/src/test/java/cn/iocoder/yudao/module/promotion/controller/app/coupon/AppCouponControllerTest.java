package cn.iocoder.yudao.module.promotion.controller.app.coupon;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.web.core.util.WebFrameworkUtils;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.coupon.AppCouponPageReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.coupon.AppCouponTakeReqVO;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponClaimResult;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponClaimStatus;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponService;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponTemplateService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AppCouponControllerTest {

    @Mock
    private CouponService couponService;
    @Mock
    private CouponTemplateService couponTemplateService;
    @InjectMocks
    private AppCouponController controller;

    @Test
    void couponPageIncludesTheTemplateUsageDescription() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        WebFrameworkUtils.setLoginUserId(request, 9L);
        try {
            CouponDO coupon = new CouponDO().setId(12L).setTemplateId(34L).setName("社群福利券");
            CouponTemplateDO template = new CouponTemplateDO().setId(34L)
                    .setDescription("全部商品可用，满30元可用，减免10元优惠券。");
            when(couponService.getCouponPage(any())).thenReturn(new cn.iocoder.yudao.framework.common.pojo.PageResult<>(List.of(coupon), 1L));
            when(couponTemplateService.getCouponTemplateList(Set.of(34L))).thenReturn(List.of(template));

            var result = controller.getCouponPage(new cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.coupon.AppCouponPageReqVO());

            assertEquals("全部商品可用，满30元可用，减免10元优惠券。",
                    result.getCheckedData().getList().get(0).getDescription());
            verify(couponTemplateService).getCouponTemplateList(Set.of(34L));
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void getCouponPage_filtersTemplateWithinCurrentUser() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(9L), request);
        try {
            AppCouponPageReqVO query = new AppCouponPageReqVO();
            query.setTemplateId(34L);
            query.setStatus(1);
            CouponDO coupon = new CouponDO().setId(12L).setTemplateId(34L).setUserId(9L);
            when(couponService.getCouponPage(any())).thenReturn(new PageResult<>(List.of(coupon), 1L));

            var result = controller.getCouponPage(query).getCheckedData();

            verify(couponService).getCouponPage(argThat(filter -> filter.getUserIds().size() == 1
                    && filter.getUserIds().contains(9L) && Long.valueOf(34L).equals(filter.getTemplateId())
                    && Integer.valueOf(1).equals(filter.getStatus())));
            assertEquals(34L, result.getList().get(0).getTemplateId());
            assertEquals(12L, result.getList().get(0).getId());
        } finally {
            SecurityContextHolder.clearContext();
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void successfulNewcomerClaimReturnsClaimedState() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(9L), request);
        try {
            CouponTemplateDO template = new CouponTemplateDO().setId(34L).setNewcomerOnly(true);
            when(couponService.claimUserCoupon(34L, 9L, true))
                    .thenReturn(new CouponClaimResult(template, CouponClaimStatus.AVAILABLE, 123L, false));
            AppCouponTakeReqVO reqVO = new AppCouponTakeReqVO();
            reqVO.setTemplateId(34L);
            var result = controller.takeNewcomerCoupon(reqVO);

            assertEquals("CLAIMED", result.getCheckedData().getReasonCode());
            assertEquals("领取成功", result.getCheckedData().getReason());
            verify(couponService).claimUserCoupon(34L, 9L, true);
        } finally {
            SecurityContextHolder.clearContext();
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void couponDetailIncludesTemplateUseUrl() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        SecurityFrameworkUtils.setLoginUser(new LoginUser().setId(9L), request);
        try {
            CouponDO coupon = new CouponDO().setId(12L).setTemplateId(34L).setName("社群福利券")
                    .setProductScope(1).setGeneralProductScope(3).setProductScopeValues(List.of(11L));
            CouponTemplateDO template = new CouponTemplateDO().setId(34L).setUseUrl("/pages/goods/list")
                    .setProductScope(1).setGeneralProductScope(2).setProductScopeValues(List.of(12L));
            when(couponService.getCoupon(9L, 12L)).thenReturn(coupon);
            when(couponTemplateService.getCouponTemplate(34L)).thenReturn(template);

            var result = controller.getCoupon(12L);

            assertEquals("/pages/goods/list", result.getCheckedData().getUseUrl());
            assertEquals(3, result.getCheckedData().getGeneralProductScope());
            assertEquals(List.of(11L), result.getCheckedData().getProductScopeValues());
        } finally {
            SecurityContextHolder.clearContext();
            RequestContextHolder.resetRequestAttributes();
        }
    }
}
