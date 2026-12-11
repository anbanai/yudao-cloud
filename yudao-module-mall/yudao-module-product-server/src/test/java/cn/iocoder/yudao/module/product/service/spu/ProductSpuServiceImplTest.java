package cn.iocoder.yudao.module.product.service.spu;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.product.controller.admin.category.vo.ProductCategoryListReqVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSkuSaveReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuSaveReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.category.ProductCategoryDO;
import cn.iocoder.yudao.module.product.dal.dataobject.brand.ProductBrandDO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.dal.mysql.spu.ProductSpuMapper;
import cn.iocoder.yudao.module.product.enums.spu.ProductSpuStatusEnum;
import cn.iocoder.yudao.module.product.service.brand.ProductBrandService;
import cn.iocoder.yudao.module.product.service.category.ProductCategoryService;
import cn.iocoder.yudao.module.product.service.group.ProductGroupService;
import cn.iocoder.yudao.module.product.service.merchant.ProductMerchantService;
import cn.iocoder.yudao.module.product.service.sku.ProductSkuService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception;
import static cn.iocoder.yudao.framework.test.core.util.AssertUtils.assertServiceException;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.CATEGORY_DISABLED;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_IMAGE_INVALID;
import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_MERCHANT_CHANGE_FORBIDDEN;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ProductSpuServiceImplTest {

    @InjectMocks
    private ProductSpuServiceImpl productSpuService;

    @Mock
    private ProductSpuMapper productSpuMapper;
    @Mock
    private ProductCategoryService categoryService;
    @Mock
    private ProductBrandService brandService;
    @Mock
    private ProductSkuService productSkuService;
    @Mock
    private ProductGroupService productGroupService;
    @Mock
    private ProductMerchantService merchantService;
    @Mock
    private FileApi fileApi;

    @Test
    void testGetAppSpuPageIncludesTopLevelCategoryAndEnabledChildren() {
        AppProductSpuPageReqVO reqVO = new AppProductSpuPageReqVO().setCategoryId(10L);
        when(categoryService.getCategoryList(any())).thenReturn(List.of(
                new ProductCategoryDO().setId(11L).setParentId(10L)));
        when(productSpuMapper.selectPage(reqVO, Set.of(10L, 11L))).thenReturn(PageResult.empty());

        productSpuService.getSpuPage(reqVO);

        ArgumentCaptor<ProductCategoryListReqVO> categoryReqCaptor =
                ArgumentCaptor.forClass(ProductCategoryListReqVO.class);
        verify(categoryService).getCategoryList(categoryReqCaptor.capture());
        assertEquals(10L, categoryReqCaptor.getValue().getParentId());
        assertEquals(CommonStatusEnum.ENABLE.getStatus(), categoryReqCaptor.getValue().getStatus());
        verify(productSpuMapper).selectPage(reqVO, Set.of(10L, 11L));
    }

    @Test
    void testGetAppSpuPageExpandsAllSelectedCategoryChildren() {
        AppProductSpuPageReqVO reqVO = new AppProductSpuPageReqVO().setCategoryIds(List.of(10L, 20L));
        when(categoryService.getCategoryList(any())).thenReturn(List.of(
                new ProductCategoryDO().setId(11L).setParentId(10L),
                new ProductCategoryDO().setId(21L).setParentId(20L)));
        when(productSpuMapper.selectPage(same(reqVO), anySet())).thenReturn(PageResult.empty());

        productSpuService.getSpuPage(reqVO);

        ArgumentCaptor<ProductCategoryListReqVO> categoryReqCaptor =
                ArgumentCaptor.forClass(ProductCategoryListReqVO.class);
        verify(categoryService).getCategoryList(categoryReqCaptor.capture());
        assertEquals(CommonStatusEnum.ENABLE.getStatus(), categoryReqCaptor.getValue().getStatus());
        assertEquals(List.of(10L, 20L), categoryReqCaptor.getValue().getParentIds());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<Long>> categoryIdsCaptor = ArgumentCaptor.forClass(Set.class);
        verify(productSpuMapper).selectPage(same(reqVO), categoryIdsCaptor.capture());
        assertEquals(Set.of(10L, 11L, 20L, 21L), categoryIdsCaptor.getValue());
    }

    @Test
    void testUpdateSpuKeepsExistingCategoryAndSynchronizesOptionalGroups() {
        ProductSkuSaveReqVO sku = new ProductSkuSaveReqVO()
                .setPrice(100).setMarketPrice(120).setCostPrice(80).setStock(5);
        ProductSpuSaveReqVO reqVO = new ProductSpuSaveReqVO().setId(100L)
                .setCategoryId(9L).setBrandId(8L).setMerchantId(1L).setSpecType(false)
                .setSkus(List.of(sku)).setGroupIds(null);
        when(productSpuMapper.selectById(100L)).thenReturn(
                new ProductSpuDO().setId(100L).setCategoryId(9L).setMerchantId(1L).setStatus(1));
        when(brandService.getBrand(8L)).thenReturn(new ProductBrandDO().setId(8L).setMerchantId(1L));

        productSpuService.updateSpu(reqVO);

        ArgumentCaptor<ProductSpuDO> spuCaptor = ArgumentCaptor.forClass(ProductSpuDO.class);
        verify(productSpuMapper).updateProduct(spuCaptor.capture(), eq(false));
        assertNull(spuCaptor.getValue().getCategoryId());
        verify(categoryService).validateCategory(9L);
        verify(productGroupService).syncSpuGroups(100L, null);
    }

    @Test
    void testUpdateSpuBindsLegacyMerchantAndWritesChangedCategory() {
        ProductSkuSaveReqVO sku = new ProductSkuSaveReqVO()
                .setPrice(100).setMarketPrice(120).setCostPrice(80).setStock(5);
        ProductSpuSaveReqVO reqVO = new ProductSpuSaveReqVO().setId(100L)
                .setCategoryId(9L).setBrandId(8L).setMerchantId(1L).setSpecType(false)
                .setSkus(List.of(sku));
        when(productSpuMapper.selectById(100L)).thenReturn(new ProductSpuDO().setId(100L).setCategoryId(10L).setStatus(1));
        when(brandService.getBrand(8L)).thenReturn(new ProductBrandDO().setId(8L).setMerchantId(1L));

        when(productSpuMapper.updateProduct(any(), eq(true))).thenReturn(1);
        productSpuService.updateSpu(reqVO);

        ArgumentCaptor<ProductSpuDO> spuCaptor = ArgumentCaptor.forClass(ProductSpuDO.class);
        verify(productSpuMapper).updateProduct(spuCaptor.capture(), eq(true));
        assertEquals(1L, spuCaptor.getValue().getMerchantId());
        assertEquals(9L, spuCaptor.getValue().getCategoryId());
        verify(categoryService).validateCategory(9L);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = 2L)
    void testUpdateSpuRejectsChangingBoundMerchant(Long merchantId) {
        ProductSpuSaveReqVO reqVO = new ProductSpuSaveReqVO().setId(100L).setMerchantId(merchantId);
        when(productSpuMapper.selectById(100L))
                .thenReturn(new ProductSpuDO().setId(100L).setMerchantId(1L));

        assertServiceException(() -> productSpuService.updateSpu(reqVO), SPU_MERCHANT_CHANGE_FORBIDDEN);
        verify(productSpuMapper, never()).updateProduct(any(ProductSpuDO.class), anyBoolean());
    }

    @Test
    void testUpdateSpuRejectsDisabledCategory() {
        ProductSpuSaveReqVO reqVO = new ProductSpuSaveReqVO().setId(100L).setCategoryId(9L);
        when(productSpuMapper.selectById(100L)).thenReturn(new ProductSpuDO().setId(100L).setCategoryId(9L));
        doThrow(exception(CATEGORY_DISABLED, "茶器"))
                .when(categoryService).validateCategory(9L);

        assertServiceException(() -> productSpuService.updateSpu(reqVO), CATEGORY_DISABLED, "茶器");
        verify(productSpuMapper, never()).updateProduct(any(ProductSpuDO.class), anyBoolean());
    }

    @Test
    void testCreateSpuIgnoresUnsetPricesWhenAggregatingSkus() {
        ProductSkuSaveReqVO first = new ProductSkuSaveReqVO().setPrice(100).setMarketPrice(150).setStock(1);
        ProductSkuSaveReqVO second = new ProductSkuSaveReqVO().setPrice(200).setStock(2);
        ProductSpuSaveReqVO request = new ProductSpuSaveReqVO().setCategoryId(9L).setBrandId(8L)
                .setMerchantId(1L).setSpecType(true).setSkus(List.of(first, second));
        when(brandService.getBrand(8L)).thenReturn(new ProductBrandDO().setId(8L).setMerchantId(1L));

        productSpuService.createSpu(request);

        ArgumentCaptor<ProductSpuDO> saved = ArgumentCaptor.forClass(ProductSpuDO.class);
        verify(productSpuMapper).insert(saved.capture());
        assertEquals(150, saved.getValue().getMarketPrice());
        assertNull(saved.getValue().getCostPrice());
    }

    @Test
    void testCreateSpuRejectsTotalStockAboveIntegerLimit() {
        ProductSpuSaveReqVO request = new ProductSpuSaveReqVO().setCategoryId(9L).setBrandId(8L)
                .setMerchantId(1L).setSpecType(true).setSkus(List.of(
                        new ProductSkuSaveReqVO().setPrice(100).setStock(1_100_000_000),
                        new ProductSkuSaveReqVO().setPrice(100).setStock(500_000_000),
                        new ProductSkuSaveReqVO().setPrice(100).setStock(800_000_000)));
        when(brandService.getBrand(8L)).thenReturn(new ProductBrandDO().setId(8L).setMerchantId(1L));

        ServiceException exception = assertThrows(ServiceException.class, () -> productSpuService.createSpu(request));

        assertEquals(1_008_005_008, exception.getCode());
        assertEquals("商品总库存超过系统支持上限", exception.getMessage());
        verify(productSpuMapper, never()).insert(any(ProductSpuDO.class));
    }

    @Test
    void testCreateSpuRejectsNegativeSkuStock() {
        ProductSpuSaveReqVO request = new ProductSpuSaveReqVO().setCategoryId(9L).setBrandId(8L)
                .setMerchantId(1L).setSpecType(false).setSkus(List.of(
                        new ProductSkuSaveReqVO().setPrice(100).setStock(-1)));
        when(brandService.getBrand(8L)).thenReturn(new ProductBrandDO().setId(8L).setMerchantId(1L));

        ServiceException exception = assertThrows(ServiceException.class, () -> productSpuService.createSpu(request));

        assertEquals(1_008_006_005, exception.getCode());
        assertEquals("商品 SKU 库存不能为负数", exception.getMessage());
        verify(productSpuMapper, never()).insert(any(ProductSpuDO.class));
    }

    @Test
    void testCreateSpuAcceptsTotalStockAtIntegerLimit() {
        ProductSpuSaveReqVO request = new ProductSpuSaveReqVO().setCategoryId(9L).setBrandId(8L)
                .setMerchantId(1L).setSpecType(false).setSkus(List.of(
                        new ProductSkuSaveReqVO().setPrice(100).setStock(Integer.MAX_VALUE)));
        when(brandService.getBrand(8L)).thenReturn(new ProductBrandDO().setId(8L).setMerchantId(1L));

        productSpuService.createSpu(request);

        ArgumentCaptor<ProductSpuDO> saved = ArgumentCaptor.forClass(ProductSpuDO.class);
        verify(productSpuMapper).insert(saved.capture());
        assertEquals(Integer.MAX_VALUE, saved.getValue().getStock());
    }

    @Test
    void testCreateSpuAcceptsEnabledTopLevelCategory() {
        ProductSkuSaveReqVO sku = new ProductSkuSaveReqVO()
                .setPrice(100).setMarketPrice(120).setCostPrice(80).setStock(5);
        ProductSpuSaveReqVO reqVO = new ProductSpuSaveReqVO().setCategoryId(9L)
                .setBrandId(8L).setMerchantId(1L).setSpecType(false).setSkus(List.of(sku));
        when(brandService.getBrand(8L)).thenReturn(new ProductBrandDO().setId(8L).setMerchantId(1L));
        when(productSpuMapper.insert(any(ProductSpuDO.class))).thenAnswer(invocation -> {
            invocation.<ProductSpuDO>getArgument(0).setId(100L);
            return 1;
        });

        assertEquals(100L, productSpuService.createSpu(reqVO));

        ArgumentCaptor<ProductSpuDO> spuCaptor = ArgumentCaptor.forClass(ProductSpuDO.class);
        verify(productSpuMapper).insert(spuCaptor.capture());
        assertEquals(9L, spuCaptor.getValue().getCategoryId());
        verify(categoryService).validateCategory(9L);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "<img src=https://example.com/large.gif>",
            "<picture><source srcset='https://example.com/large.gif 2x'><img src='https://example.com/ok.jpg'></picture>",
            "<video poster='https://example.com/large.gif' src='https://example.com/video.mp4'></video>",
            "<img data-src='https://example.com/large.gif'>",
            "<img src='' data-src='https://example.com/large.gif'>",
            "<img src='https://example.com/ok.jpg' original-src='https://example.com/large.gif'>",
            "<img src='data&#58;image/png;base64,abc'>",
            "<video poster='data&#58;image/png;base64,abc'></video>",
            "<svg><image href='data:image/png;base64,abc'></image></svg>",
            "<p style='background-image:url(data:image/png;base64,abc)'>商品详情</p>",
            "<p style='background-image:url(https://example.com/large.gif)'>商品详情</p>",
            "<p style='background-image:image-set(\"https://example.com/large.gif\" 1x)'>商品详情</p>",
            "<style>.hero{background-image:-webkit-image-set(\"data:image/png;base64,abc\" 1x)}</style>",
            "<style>@import \"https://example.com/product.css\";</style>",
            "<link rel='stylesheet' href='https://example.com/product.css'>",
            "<p style='background-image:u&#92;72l(data:image/png;base64,abc)'>商品详情</p>",
            "<p style='background-image:u/**/rl(data:image/png;base64,abc)'>商品详情</p>"
    })
    void testCreateSpuRejectsImageUrlOutsideProductImagePolicy(String description) {
        ProductSpuSaveReqVO reqVO = new ProductSpuSaveReqVO().setName("商品")
                .setKeyword("关键词").setIntroduction("简介").setDescription(description)
                .setCategoryId(9L).setBrandId(8L).setMerchantId(1L)
                .setPicUrl(null).setSpecType(false)
                .setSkus(List.of(new ProductSkuSaveReqVO().setPicUrl(null)
                        .setPrice(100).setStock(1)));
        when(brandService.getBrand(8L)).thenReturn(new ProductBrandDO().setId(8L).setMerchantId(1L));
        if (description.contains("large.gif") && !description.contains("style=")) {
            when(fileApi.validateImageUrl(anyString(), eq("product"))).thenAnswer(invocation ->
                    CommonResult.success(!invocation.<String>getArgument(0).contains("large.gif")));
        }

        assertServiceException(() -> productSpuService.createSpu(reqVO), SPU_IMAGE_INVALID);

        verify(productSpuMapper, org.mockito.Mockito.never()).insert(any(ProductSpuDO.class));
    }

    @Test
    void testValidateSpuListChecksMerchantAvailability() {
        ProductSpuDO spu = new ProductSpuDO().setId(100L).setName("茶叶")
                .setStatus(ProductSpuStatusEnum.ENABLE.getStatus()).setMerchantId(9L);
        when(productSpuMapper.selectByIdsInTenantScope(Set.of(100L))).thenReturn(List.of(spu));

        productSpuService.validateSpuList(Set.of(100L));

        verify(merchantService).validateMerchantAvailable(9L);
    }

    @Test
    void brandPresentationIsNotConsultedForPurchaseEligibility() {
        var spu = new ProductSpuDO().setId(7L).setBrandId(9L).setMerchantId(2L).setStatus(1);
        when(productSpuMapper.selectById(7L)).thenReturn(spu);
        assertEquals(true, productSpuService.checkAccess(7L, null, 1).getPurchasable());
        spu.setBuyLimit(1);
        assertEquals(false, productSpuService.checkAccess(7L, null, 2).getPurchasable());
        spu.setStatus(0);
        assertEquals(false, productSpuService.checkAccess(7L, null, 1).getPurchasable());
        org.mockito.Mockito.verifyNoInteractions(brandService);
    }

    @Test
    void supplementedProductKeepsRealBrandAndIsInsertedUnlisted() {
        var sku = new ProductSkuSaveReqVO().setMarketPrice(120).setCostPrice(80).setPrice(100).setStock(0);
        var form = new ProductSpuSaveReqVO().setMerchantId(1L).setCategoryId(9L).setBrandId(8L)
                .setPicUrl("/synthetic/cover.png").setSpecType(false).setSkus(List.of(sku));
        when(brandService.getBrand(8L)).thenReturn(new ProductBrandDO().setId(8L).setMerchantId(1L));
        when(fileApi.validateImageUrl("/synthetic/cover.png", "product")).thenReturn(CommonResult.success(true));
        productSpuService.createUnlistedSpu(form);
        verify(categoryService).validateCategory(9L);
        var inserted = ArgumentCaptor.forClass(ProductSpuDO.class);
        verify(productSpuMapper).insert(inserted.capture());
        assertEquals(ProductSpuStatusEnum.DISABLE.getStatus(), inserted.getValue().getStatus());
        assertEquals(8L, inserted.getValue().getBrandId());
        assertEquals(0, inserted.getValue().getSalesCount());
    }

}
