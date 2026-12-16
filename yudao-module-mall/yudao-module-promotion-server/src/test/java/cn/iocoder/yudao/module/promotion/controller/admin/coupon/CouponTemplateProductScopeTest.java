package cn.iocoder.yudao.module.promotion.controller.admin.coupon;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.product.api.category.ProductCategoryApi;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateCreateReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateUpdateReqVO;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.AppCouponTemplateController;
import cn.iocoder.yudao.module.promotion.controller.app.coupon.vo.template.AppCouponTemplatePageReqVO;
import cn.iocoder.yudao.module.promotion.enums.common.PromotionProductScopeEnum;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponNewcomerService;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponService;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponTemplateServiceImpl;
import cn.iocoder.yudao.module.system.api.social.SocialUserApi;
import jakarta.annotation.Resource;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.LongStream;

import static cn.iocoder.yudao.framework.test.core.util.AssertUtils.assertServiceException;
import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.COUPON_TEMPLATE_NOT_ENOUGH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Import({CouponTemplateController.class, AppCouponTemplateController.class, CouponTemplateServiceImpl.class})
class CouponTemplateProductScopeTest extends BaseDbUnitTest {

    @Resource
    private CouponTemplateController controller;
    @Resource
    private AppCouponTemplateController appController;

    @MockitoBean
    private CouponService couponService;
    @MockitoBean
    private CouponNewcomerService newcomerService;
    @MockitoBean
    private SocialUserApi socialUserApi;
    @MockitoBean
    private ProductSpuApi spuApi;
    @MockitoBean
    private ProductCategoryApi categoryApi;
    @MockitoBean
    private ProductSkuApi skuApi;

    @Test
    void generalCoupon_appFiltersBySpuUsingSavedRules() {
        List<Long> ids = List.of(11L, 12L);
        when(spuApi.validateSpuList(ids)).thenReturn(CommonResult.success(List.of()));
        Long included = controller.createCouponTemplate(generalCoupon(2, ids)).getCheckedData();
        Long excluded = controller.createCouponTemplate(generalCoupon(3, ids)).getCheckedData();

        var list = appController.getCouponTemplateList(11L, 1, 10).getCheckedData();
        assertEquals(1, list.size());
        assertEquals(included, list.get(0).getId());
        assertEquals(2, list.get(0).getGeneralProductScope());
        assertEquals(ids, list.get(0).getProductScopeValues());

        var query = new AppCouponTemplatePageReqVO().setProductScope(1).setSpuId(13L);
        var page = appController.getCouponTemplatePage(query).getCheckedData();
        assertEquals(1L, page.getTotal());
        assertEquals(excluded, page.getList().get(0).getId());
        assertEquals(3, page.getList().get(0).getGeneralProductScope());
        assertEquals(2, appController.getCouponTemplateList(null, 1, 10).getCheckedData().size());
    }

    @Test
    void generalCoupon_persistsScopeAndClearsStaleProductsOnUpdate() {
        List<Long> ids = List.of(11L, 12L);
        when(spuApi.validateSpuList(ids)).thenReturn(CommonResult.success(List.of()));
        var request = generalCoupon(3, ids);
        Long id = controller.createCouponTemplate(request).getCheckedData();
        var saved = controller.getCouponTemplate(id).getCheckedData();
        assertEquals(1, saved.getProductScope());
        assertEquals(3, saved.getGeneralProductScope());
        assertEquals(ids, saved.getProductScopeValues());
        verify(spuApi).validateSpuList(ids);

        var update = new CouponTemplateUpdateReqVO();
        BeanUtils.copyProperties(generalCoupon(1, ids), update);
        update.setId(id);
        controller.updateCouponTemplate(update).checkError();
        var all = controller.getCouponTemplate(id).getCheckedData();
        assertEquals(1, all.getGeneralProductScope());
        assertTrue(all.getProductScopeValues() == null || all.getProductScopeValues().isEmpty());
    }

    @Test
    void generalCoupon_legacyEditorDoesNotResetRestrictedTemplate() {
        List<Long> ids = List.of(11L, 12L);
        when(spuApi.validateSpuList(ids)).thenReturn(CommonResult.success(List.of()));
        for (int mode : List.of(2, 3)) {
            Long id = controller.createCouponTemplate(generalCoupon(mode, ids)).getCheckedData();
            // 旧后台没有 generalProductScope，保存通用券时会传空的商品数组。
            var update = new CouponTemplateUpdateReqVO();
            BeanUtils.copyProperties(generalCoupon(1, List.of()), update, "generalProductScope");
            update.setId(id);
            update.setName("改名后");
            controller.updateCouponTemplate(update).checkError();

            var saved = controller.getCouponTemplate(id).getCheckedData();
            assertEquals("改名后", saved.getName());
            assertEquals(mode, saved.getGeneralProductScope());
            assertEquals(ids, saved.getProductScopeValues());
        }
    }

    @Test
    void generalCoupon_rejectsListsThatWouldTruncateStoredProductIds() {
        var ids = new ArrayList<>(LongStream.range(1000, 1099).boxed().toList());
        ids.add(10000L); // 99 个四位编号、99 个逗号和一个五位编号，刚好 500 字符。
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertTrue(validator.validate(generalCoupon(3, ids)).isEmpty());
            ids.set(99, 100000L);
            for (int mode : List.of(2, 3)) {
                assertTrue(validator.validate(generalCoupon(mode, ids)).stream()
                        .anyMatch(error -> error.getMessage().contains("选择的商品过多")));
            }
            assertTrue(validator.validate(generalCoupon(1, ids)).isEmpty());
        }
    }

    @Test
    void generalCoupon_requiresValidModeAndProductsForBothRestrictions() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            assertTrue(validator.validate(generalCoupon(1, null)).isEmpty());
            for (int mode : List.of(2, 3)) {
                assertFalse(validator.validate(generalCoupon(mode, null)).isEmpty());
                assertFalse(validator.validate(generalCoupon(mode, List.of())).isEmpty());
                assertFalse(validator.validate(generalCoupon(mode, List.of(0L))).isEmpty());
                assertTrue(validator.validate(generalCoupon(mode, List.of(10L))).isEmpty());
            }
            assertFalse(validator.validate(generalCoupon(99, List.of(10L))).isEmpty());
        }
    }

    private CouponTemplateCreateReqVO generalCoupon(int mode, List<Long> ids) {
        var request = new CouponTemplateCreateReqVO();
        request.setGeneralProductScope(mode);
        request.setName("通用券").setTakeType(1).setTotalCount(20).setTakeLimitCount(1)
                .setProductScope(1).setProductScopeValues(ids).setUsePrice(0).setDiscountType(1)
                .setDiscountPrice(100).setValidityType(2).setFixedStartTerm(0).setFixedEndTerm(7);
        return request;
    }

    @Test
    void testCreateAndGetTemplate_productSelectionSurvivesPersistence() {
        List<Long> productIds = List.of(11L, 12L);
        when(spuApi.validateSpuList(productIds)).thenReturn(CommonResult.success(List.of()));
        CouponTemplateCreateReqVO request = new CouponTemplateCreateReqVO();
        request.setName("指定商品券").setTakeType(1).setTotalCount(20).setTakeLimitCount(1)
                .setProductScope(PromotionProductScopeEnum.SPU.getScope()).setProductScopeValues(productIds)
                .setUsePrice(0).setDiscountType(1).setDiscountPrice(100)
                .setValidityType(2).setFixedStartTerm(0).setFixedEndTerm(7);

        Long id = controller.createCouponTemplate(request).getCheckedData();
        var saved = controller.getCouponTemplate(id).getCheckedData();

        assertEquals(true, saved.getStackWithPromotion());
        assertEquals(false, saved.getCanStack());
        verify(spuApi).validateSpuList(productIds);
        assertEquals(PromotionProductScopeEnum.SPU.getScope(), saved.getProductScope());
        assertEquals(productIds, saved.getProductScopeValues());
    }

    @Test
    void testCreateAndUpdateTemplate_persistsLargeTakeLimits() {
        CouponTemplateCreateReqVO request = new CouponTemplateCreateReqVO();
        request.setName("高限领数优惠券").setTakeType(1).setTotalCount(444).setTakeLimitCount(444)
                .setProductScope(PromotionProductScopeEnum.ALL.getScope()).setUsePrice(1000)
                .setDiscountType(1).setDiscountPrice(100).setValidityType(2)
                .setFixedStartTerm(0).setFixedEndTerm(1);

        Long id = controller.createCouponTemplate(request).getCheckedData();
        assertEquals(444, controller.getCouponTemplate(id).getCheckedData().getTakeLimitCount());
        assertEquals(1, controller.getCouponTemplate(id).getCheckedData().getGeneralProductScope());

        CouponTemplateUpdateReqVO update = new CouponTemplateUpdateReqVO();
        BeanUtils.copyProperties(request, update);
        update.setId(id);
        update.setTotalCount(5555).setTakeLimitCount(5554);
        controller.updateCouponTemplate(update).checkError();
        assertEquals(5554, controller.getCouponTemplate(id).getCheckedData().getTakeLimitCount());

        update.setTakeLimitCount(5556);
        assertServiceException(() -> controller.updateCouponTemplate(update), COUPON_TEMPLATE_NOT_ENOUGH);
        assertEquals(5554, controller.getCouponTemplate(id).getCheckedData().getTakeLimitCount());
    }

    @Test
    void testCreateAndGetTemplate_stackingFlagsSurviveAllFourCombinations() {
        for (boolean originalOnly : List.of(false, true)) {
            for (boolean canStack : List.of(false, true)) {
                CouponTemplateCreateReqVO request = new CouponTemplateCreateReqVO();
                request.setName("满减券").setTakeType(1).setTotalCount(20).setTakeLimitCount(1)
                        .setProductScope(PromotionProductScopeEnum.ALL.getScope()).setUsePrice(0)
                        .setDiscountType(1).setDiscountPrice(100).setValidityType(2).setFixedStartTerm(0)
                        .setFixedEndTerm(7).setCanStack(canStack).setStackWithPromotion(!originalOnly);
                var id = controller.createCouponTemplate(request).getCheckedData();
                var saved = controller.getCouponTemplate(id).getCheckedData();
                assertEquals(!originalOnly, saved.getStackWithPromotion());
                assertEquals(canStack, saved.getCanStack());
                assertEquals(canStack ? 3 : 1, saved.getStackLimit());
            }
        }
    }
}
