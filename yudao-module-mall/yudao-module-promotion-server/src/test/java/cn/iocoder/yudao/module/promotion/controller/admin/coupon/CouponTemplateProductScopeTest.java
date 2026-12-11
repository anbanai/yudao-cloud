package cn.iocoder.yudao.module.promotion.controller.admin.coupon;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.module.product.api.category.ProductCategoryApi;
import cn.iocoder.yudao.module.product.api.sku.ProductSkuApi;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateCreateReqVO;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplateUpdateReqVO;
import cn.iocoder.yudao.module.promotion.enums.common.PromotionProductScopeEnum;
import cn.iocoder.yudao.module.promotion.service.coupon.CouponTemplateServiceImpl;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.BeanUtils;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;

import static cn.iocoder.yudao.framework.test.core.util.AssertUtils.assertServiceException;
import static cn.iocoder.yudao.module.promotion.enums.ErrorCodeConstants.COUPON_TEMPLATE_NOT_ENOUGH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Import({CouponTemplateController.class, CouponTemplateServiceImpl.class})
class CouponTemplateProductScopeTest extends BaseDbUnitTest {

    @Resource
    private CouponTemplateController controller;

    @MockitoBean
    private ProductSpuApi spuApi;
    @MockitoBean
    private ProductCategoryApi categoryApi;
    @MockitoBean
    private ProductSkuApi skuApi;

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
