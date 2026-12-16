package cn.iocoder.yudao.module.promotion.service.coupon;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.product.api.spu.ProductSpuApi;
import cn.iocoder.yudao.module.product.api.spu.dto.ProductSpuRespDTO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.dal.mysql.coupon.CouponTemplateMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CouponPromotionPosterProductTest {

    @InjectMocks
    private CouponPromotionService service;
    @Mock
    private CouponTemplateMapper templateMapper;
    @Mock
    private ProductSpuApi productSpuApi;

    @Test
    void selectedProducts_keepConfiguredFirstThreeOrder() {
        when(templateMapper.selectById(1L)).thenReturn(new CouponTemplateDO()
                .setId(1L).setCouponType(1).setProductScope(2).setProductScopeValues(List.of(3L, 1L, 5L, 7L)));
        when(productSpuApi.getSpuList(List.of(3L, 1L, 5L))).thenReturn(CommonResult.success(List.of(
                spu(3L, "三", "3.png"), spu(1L, "一", "1.png"), spu(5L, "五", "5.png"))));

        var result = service.getPosterProducts(1L);

        assertEquals(List.of(3L, 1L, 5L), result.stream().map(p -> p.getId()).toList());
        verify(productSpuApi, never()).getTopActualSalesSpuList(any(), any());
    }

    @Test
    void generalCoupon_skipsUnavailableProductsBeforePickingThree() {
        List<Long> ids = List.of(6L, 7L, 8L, 9L, 10L);
        var template = new CouponTemplateDO().setGeneralProductScope(2)
                .setProductScope(1).setProductScopeValues(ids);
        when(templateMapper.selectById(1L)).thenReturn(template);
        ProductSpuRespDTO soldOut = spu(7L, "七", "7.png");
        soldOut.setStock(0);
        when(productSpuApi.getAvailableSpuList(ids)).thenReturn(CommonResult.success(List.of(
                soldOut, spu(8L, "八", "8.png"), spu(9L, "九", "9.png"), spu(10L, "十", "10.png"))));

        assertEquals(List.of(8L, 9L, 10L), service.getPosterProducts(1L).stream().map(p -> p.getId()).toList());
    }

    @Test
    void generalCoupon_skipsExcludedBestSellers() {
        List<Long> excluded = java.util.stream.LongStream.rangeClosed(1, 100).boxed().toList();
        var template = new CouponTemplateDO().setGeneralProductScope(3)
                .setProductScope(1).setProductScopeValues(excluded);
        when(templateMapper.selectById(1L)).thenReturn(template);
        when(productSpuApi.getTopAvailableSpuListExcluding(excluded, 3)).thenReturn(CommonResult.success(List.of(
                spu(101L, "春茶", "101.png"), spu(102L, "秋茶", "102.png"), spu(103L, "冬茶", "103.png"))));
        assertEquals(List.of(101L, 102L, 103L), service.getPosterProducts(1L).stream().map(p -> p.getId()).toList());
    }

    @Test
    void generalCoupon_invalidRestrictionDoesNotLoadUnrestrictedSalesRanking() {
        for (int mode : List.of(2, 3, 99)) {
            when(templateMapper.selectById(1L)).thenReturn(new CouponTemplateDO()
                    .setGeneralProductScope(mode).setProductScope(1).setProductScopeValues(List.of()));
            assertEquals(List.of(), service.getPosterProducts(1L));
        }
        verifyNoInteractions(productSpuApi);
    }

    @Test
    void generalCoupon_usesTopThreeActualSalesProducts() {
        when(templateMapper.selectById(2L)).thenReturn(new CouponTemplateDO()
                .setId(2L).setCouponType(1).setProductScope(1).setProductScopeValues(List.of()));
        when(productSpuApi.getTopActualSalesSpuList(null, 3)).thenReturn(CommonResult.success(List.of(
                spu(8L, "八", "8.png"), spu(6L, "六", "6.png"), spu(4L, "四", "4.png"))));

        var result = service.getPosterProducts(2L);

        assertEquals(List.of(8L, 6L, 4L), result.stream().map(p -> p.getId()).toList());
        verify(productSpuApi, never()).getSpuList(any());
    }

    @Test
    void categoryCoupon_limitsSalesRankingToConfiguredCategories() {
        when(templateMapper.selectById(3L)).thenReturn(new CouponTemplateDO()
                .setId(3L).setCouponType(1).setProductScope(3).setProductScopeValues(List.of(10L, 20L)));
        when(productSpuApi.getTopActualSalesSpuList(List.of(10L, 20L), 3))
                .thenReturn(CommonResult.success(List.of(spu(9L, "九", "9.png"))));

        assertEquals(List.of(9L), service.getPosterProducts(3L).stream().map(p -> p.getId()).toList());
    }

    @Test
    void exchangeCoupon_usesExchangeProduct() {
        when(templateMapper.selectById(4L)).thenReturn(new CouponTemplateDO()
                .setGeneralProductScope(3).setId(4L).setCouponType(2).setProductScope(1)
                .setProductScopeValues(List.of(99L)).setExchangeSpuId(99L));
        when(productSpuApi.getSpuList(List.of(99L)))
                .thenReturn(CommonResult.success(List.of(spu(99L, "兑换商品", "99.png"))));

        assertEquals(List.of(99L), service.getPosterProducts(4L).stream().map(p -> p.getId()).toList());
    }

    private static ProductSpuRespDTO spu(Long id, String name, String picUrl) {
        ProductSpuRespDTO dto = new ProductSpuRespDTO();
        dto.setId(id);
        dto.setName(name);
        dto.setPicUrl(picUrl);
        return dto;
    }
}
