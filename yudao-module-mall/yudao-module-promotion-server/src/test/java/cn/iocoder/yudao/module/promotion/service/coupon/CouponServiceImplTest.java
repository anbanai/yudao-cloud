package cn.iocoder.yudao.module.promotion.service.coupon;

import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.member.api.user.MemberUserApi;
import cn.iocoder.yudao.module.product.api.category.ProductCategoryApi;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponDO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponMapper;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponTemplateMapper;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponIssueTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTakeTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTemplateValidityTypeEnum;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.framework.common.enums.CommonStatusEnum.ENABLE;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;

@Import({CouponServiceImpl.class, CouponTemplateServiceImpl.class})
class CouponServiceImplTest extends BaseDbUnitTest {

    @Resource
    private CouponServiceImpl couponService;
    @Resource
    private CouponMapper couponMapper;
    @Resource
    private CouponTemplateMapper couponTemplateMapper;
    @Resource
    private PlatformTransactionManager transactionManager;

    @MockitoBean
    private MemberUserApi memberUserApi;
    @MockitoBean
    private ProductCategoryApi productCategoryApi;
    @MockitoBean
    private ProductSpuApi productSpuApi;
    @MockitoBean
    private cn.iocoder.yudao.module.product.api.sku.ProductSkuApi skuApi;
    @MockitoBean
    private CouponNewcomerService newcomerService;

    @Test
    void normalCouponCanBeIssuedByAdmin() {
        CouponTemplateDO template = insertTermTemplate("normal", 0, 7)
                .setTakeType(CouponTakeTypeEnum.USER.getType()).setTakeLimitCount(1);
        couponTemplateMapper.updateById(template);

        Long couponId = couponService.takeCouponByAdmin(template.getId(), Set.of(7L)).get(7L).get(0);

        assertEquals(CouponTakeTypeEnum.USER.getType(), couponTemplateMapper.selectById(template.getId()).getTakeType());
        assertEquals(CouponIssueTypeEnum.ADMIN.getType(), couponMapper.selectById(couponId).getIssueType());
    }

    @Test
    void manualClaimAndAdminIssuanceShareInventoryAndPerMemberLimit() {
        CouponTemplateDO template = insertTermTemplate("normal", 0, 7)
                .setTakeType(CouponTakeTypeEnum.USER.getType()).setTakeLimitCount(1).setTotalCount(3);
        couponTemplateMapper.updateById(template);

        CouponClaimResult claim = couponService.claimUserCoupon(template.getId(), 7L, false);
        assertEquals(CouponIssueTypeEnum.USER.getType(), couponMapper.selectById(claim.couponId()).getIssueType());
        var issued = couponService.takeCouponByAdmin(template.getId(), Set.of(7L, 8L));
        assertEquals(Set.of(8L), issued.keySet());
        assertEquals(CouponClaimStatus.TAKE_LIMIT_REACHED,
                couponService.claimUserCoupon(template.getId(), 8L, false).status());
        couponService.takeCouponByAdmin(template.getId(), Set.of(9L));
        assertEquals(CouponClaimStatus.TEMPLATE_EXHAUSTED,
                couponService.claimUserCoupon(template.getId(), 10L, false).status());
        assertEquals(3, couponTemplateMapper.selectById(template.getId()).getTakeCount());
    }

    @Test
    void registrationCouponCannotBeClaimedFromAUserFacingPage() {
        CouponTemplateDO template = insertTermTemplate("registration", 0, 7);
        assertEquals(CouponClaimStatus.REGISTER_AUTO_ISSUE, couponService.getClaimStatuses(null, List.of(template)).get(template.getId()));
        assertEquals(CouponClaimStatus.REGISTER_AUTO_ISSUE, couponService.claimUserCoupon(template.getId(), 7L, false).status());
        assertEquals(0L, couponMapper.selectCount());
    }

    @Test
    void simultaneousClaimsForLastCouponIssueOnlyOne() throws Exception {
        CouponTemplateDO template = insertTermTemplate("last", 0, 7)
                .setTakeType(CouponTakeTypeEnum.USER.getType()).setTotalCount(1);
        couponTemplateMapper.updateById(template);
        var start = new java.util.concurrent.CyclicBarrier(2);
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<CouponClaimResult> claim = () -> {
                start.await(10, java.util.concurrent.TimeUnit.SECONDS);
                return couponService.claimUserCoupon(template.getId(), 7L, false);
            };
            var first = executor.submit(claim);
            var second = executor.submit(claim);
            var results = List.of(first.get(15, java.util.concurrent.TimeUnit.SECONDS),
                    second.get(15, java.util.concurrent.TimeUnit.SECONDS));
            assertEquals(Set.of(CouponClaimStatus.AVAILABLE, CouponClaimStatus.TEMPLATE_EXHAUSTED),
                    results.stream().map(CouponClaimResult::status).collect(Collectors.toSet()));
            assertEquals(false, results.stream().anyMatch(CouponClaimResult::canTakeAgain));
            assertEquals(1L, couponMapper.selectCount());
            assertEquals(1, couponTemplateMapper.selectById(template.getId()).getTakeCount());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void mixedLimitsKeepUnlimitedCouponAvailableAfterClaim() {
        CouponTemplateDO unlimited = insertTermTemplate("unlimited", 0, 7).setTakeType(CouponTakeTypeEnum.USER.getType());
        CouponTemplateDO limited = insertTermTemplate("once", 0, 7).setTakeType(CouponTakeTypeEnum.USER.getType()).setTakeLimitCount(1);
        couponTemplateMapper.updateById(unlimited);
        couponTemplateMapper.updateById(limited);
        assertEquals(true, couponService.claimUserCoupon(unlimited.getId(), 7L, false).canTakeAgain());
        assertEquals(false, couponService.claimUserCoupon(limited.getId(), 7L, false).canTakeAgain());
        var statuses = couponService.getClaimStatuses(7L, List.of(unlimited, limited));
        assertEquals(CouponClaimStatus.AVAILABLE, statuses.get(unlimited.getId()));
        assertEquals(CouponClaimStatus.TAKE_LIMIT_REACHED, statuses.get(limited.getId()));
    }

    @Test
    void testTakeCouponByRegister_rollsBackOnlyFailedTemplate() {
        CouponTemplateDO firstTemplate = insertTermTemplate("first", 0, 7);
        CouponTemplateDO exhaustedTemplate = insertTermTemplate("exhausted", 0, 7)
                .setTotalCount(0);
        couponTemplateMapper.updateById(exhaustedTemplate);
        CouponTemplateDO lastTemplate = insertTermTemplate("last", 0, 30);
        Long userId = 330L;

        assertDoesNotThrow(() -> couponService.takeCouponByRegister(userId));

        List<CouponDO> coupons = couponMapper.selectList();
        assertEquals(2, coupons.size());
        assertEquals(Set.of(firstTemplate.getId(), lastTemplate.getId()),
                coupons.stream().map(CouponDO::getTemplateId).collect(Collectors.toSet()));
        assertEquals(0, couponTemplateMapper.selectById(exhaustedTemplate.getId()).getTakeCount());
    }

    @Test
    void testTakeCouponByRegister_isolatesTemplateFailureFromOuterTransaction() {
        CouponTemplateDO firstTemplate = insertTermTemplate("first", 0, 7);
        CouponTemplateDO exhaustedTemplate = insertTermTemplate("exhausted", 0, 7)
                .setTotalCount(0);
        couponTemplateMapper.updateById(exhaustedTemplate);
        CouponTemplateDO lastTemplate = insertTermTemplate("last", 0, 30);
        Long userId = 330L;

        assertDoesNotThrow(() -> new TransactionTemplate(transactionManager).executeWithoutResult(
                status -> couponService.takeCouponByRegister(userId)));

        List<CouponDO> coupons = couponMapper.selectList();
        assertEquals(2, coupons.size());
        assertEquals(Set.of(firstTemplate.getId(), lastTemplate.getId()),
                coupons.stream().map(CouponDO::getTemplateId).collect(Collectors.toSet()));
    }

    private CouponTemplateDO insertTermTemplate(String name, Integer fixedStartTerm, Integer fixedEndTerm) {
        CouponTemplateDO template = new CouponTemplateDO()
                .setName(name)
                .setStatus(ENABLE.getStatus())
                .setTotalCount(CouponTemplateDO.TOTAL_COUNT_MAX)
                .setTakeLimitCount(CouponTemplateDO.TAKE_LIMIT_COUNT_MAX)
                .setTakeType(CouponTakeTypeEnum.REGISTER.getType())
                .setUsePrice(0)
                .setProductScope(1)
                .setValidityType(CouponTemplateValidityTypeEnum.TERM.getType())
                .setFixedStartTerm(fixedStartTerm)
                .setFixedEndTerm(fixedEndTerm)
                .setDiscountType(1)
                .setDiscountPrice(1000)
                .setTakeCount(0)
                .setUseCount(0);
        couponTemplateMapper.insert(template);
        return template;
    }

}
