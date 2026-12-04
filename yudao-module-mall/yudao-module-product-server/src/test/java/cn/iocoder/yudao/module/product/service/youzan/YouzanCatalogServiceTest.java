package cn.iocoder.yudao.module.product.service.youzan;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.product.controller.admin.property.vo.value.ProductPropertyValueSaveReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.category.ProductCategoryDO;
import cn.iocoder.yudao.module.product.service.category.ProductCategoryService;
import cn.iocoder.yudao.module.product.service.property.ProductPropertyService;
import cn.iocoder.yudao.module.product.service.property.ProductPropertyValueService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_IMAGE_INVALID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class YouzanCatalogServiceTest {

    private final ProductCategoryService categories = mock(ProductCategoryService.class);
    private final ProductPropertyService properties = mock(ProductPropertyService.class);
    private final ProductPropertyValueService values = mock(ProductPropertyValueService.class);
    private final YouzanCatalogService service = new YouzanCatalogService(categories, properties, values);
    private final YouzanCatalogService.Options options = new YouzanCatalogService.Options(8, 9, List.of(1), 77L, Map.of(), Map.of());
    private final YouzanMediaService.Assets media = new YouzanMediaService.Assets(
            List.of("cover", "second"), Map.of("001", "red"), "<p>source</p>", 3, List.of());

    @Test
    void readsLegacySingleMerchantMigrationOptions() throws Exception {
        var mapper = new ObjectMapper();
        var options = mapper.readValue("""
                {"merchantId":"8","brandId":9,"deliveryTypes":[1,2],"deliveryTemplateId":77,
                 "categoryOverrides":{"茶类":3},"categoryPictures":{"茶类":"/category.png"}}
                """, YouzanMigrationService.Options.class);

        var productOptions = options.forProduct("legacy-product");

        assertEquals(8L, productOptions.merchantId());
        assertEquals(9L, productOptions.brandId());
        assertEquals(List.of(1, 2), productOptions.deliveryTypes());
        assertEquals(77L, productOptions.deliveryTemplateId());
        assertEquals(Map.of("茶类", 3L), productOptions.categoryOverrides());
        assertEquals(Map.of("茶类", "/category.png"), productOptions.categoryPictures());
    }

    private ImportPlan.Item item(String id, String spec, Map<String, String> hints) {
        return new ImportPlan.Item(new ImportPlan.Key("p", id), "茶", spec, 1200, 3, hints);
    }

    @Test
    void splitsAndDeduplicatesSourceGroups() {
        var source = item("1", "", Map.of("商品分组", " 香甜红茶 ; 私藏好茶;红茶;;香甜红茶; "));

        assertEquals(List.of("香甜红茶", "私藏好茶", "红茶"), source.groupNames());
        assertEquals(List.of(), item("2", "", Map.of("商品分组", " ; ; ")).groupNames());
    }

    @Test
    void previewDeduplicatesPathsAndRequiresSelectionForAmbiguousOrDisabledNames() {
        when(categories.getCategoryList(any())).thenReturn(List.of(
                category(1, "茶", 0).setParentId(0L),
                category(2, "绿茶", 0).setParentId(1L),
                category(3, "绿茶", 0).setParentId(1L),
                category(4, "红茶", 0).setParentId(0L),
                category(5, "普洱", 0).setParentId(0L)));
        var a = item("1", "", Map.of("一级类目", "茶", "三级类目", " 绿茶 "));
        var result = service.preview(List.of(a, a, item("2", "", Map.of("五级类目", "红茶")),
                item("3", "", Map.of()), item("4", "", Map.of("四级类目", "普洱"))));
        assertEquals(List.of(new YouzanCatalogService.PathChoice("茶 > 绿茶", "绿茶", "CHOOSE", List.of(2L, 3L)),
                new YouzanCatalogService.PathChoice("红茶", "红茶", "MATCH", List.of(4L)),
                new YouzanCatalogService.PathChoice("待分类", "待分类", "CHOOSE", List.of()),
                new YouzanCatalogService.PathChoice("普洱", "普洱", "MATCH", List.of(5L))), result);
    }

    @Test
    void preservesSkuIdsAndImportsMappedGroupsAcrossSkuRows() {
        when(categories.getCategoryList(any())).thenReturn(List.of(category(3, "茶类", 0)));
        when(properties.createProperty(argThat(p -> p != null && p.getName().equals("款式")))).thenReturn(11L);
        when(properties.createProperty(argThat(p -> p.getName().equals("尺寸")))).thenReturn(2L);
        when(values.createPropertyValue(any())).thenAnswer(call -> {
            String name = call.<ProductPropertyValueSaveReqVO>getArgument(0).getName();
            return Map.of("红", 101L, "蓝", 102L, "20cm", 103L).get(name);
        });
        var red = item("001", "红-20cm", Map.of("一级类目", "茶类", "商品分组", "礼品/热卖+红茶", "商品规格名称", "款式-尺寸", "规格条码", "0009"));
        var blue = item("002", "蓝-20cm", Map.of("一级类目", "茶类", "商品分组", " 新品 ;礼品/热卖+红茶;", "商品规格名称", "款式-尺寸"));
        var mapped = new YouzanCatalogService.Options(8, 9, List.of(1), 77L, Map.of(), Map.of(),
                Map.of("礼品/热卖+红茶", 31L, "新品", 32L));
        var result = service.prepare(List.of(red, blue), mapped, media);
        assertEquals(List.of(), result.issues());
        var form = result.form();
        assertEquals("茶", form.getName());
        assertEquals(0, form.getBuyLimit());
        assertEquals("ALL", form.getBuyLimitLevel());
        assertEquals(java.math.BigDecimal.ZERO, form.getPointDiscountRate());
        assertEquals(8L, form.getMerchantId());
        assertEquals(9L, form.getBrandId());
        assertEquals(77L, form.getDeliveryTemplateId());
        assertEquals(3L, form.getCategoryId());
        assertEquals(List.of(31L, 32L), form.getGroupIds());
        assertEquals(List.of("cover", "second"), form.getSliderPicUrls());
        assertEquals("<p>source</p>", form.getDescription());
        assertTrue(form.getSpecType());
        var sku = form.getSkus().get(0);
        assertEquals(1200, sku.getPrice());
        assertEquals(0, sku.getMarketPrice());
        assertEquals(0, sku.getCostPrice());
        assertEquals(0.0, sku.getWeight());
        assertEquals(0.0, sku.getVolume());
        assertEquals(3, sku.getStock());
        assertEquals("0009", sku.getBarCode());
        assertEquals("red", sku.getPicUrl());
        assertEquals("cover", form.getSkus().get(1).getPicUrl());
        assertEquals(Map.of("11:101,2:103", "001", "11:102,2:103", "002"), result.sourceByProperties());
    }

    @Test
    void requiresMappingForEachDistinctSourceGroup() {
        var prepared = service.prepare(List.of(item("1", "", Map.of("商品分组", "热卖; 新品;热卖"))), options, media);

        assertNull(prepared.form().getGroupIds());
        assertTrue(prepared.issues().containsAll(List.of(
                "请为来源分组选择商城分组：热卖", "请为来源分组选择商城分组：新品")));
    }

    @Test
    void requiresSelectingAnExistingCategoryForAnUnmatchedSourcePath() {
        when(categories.getCategoryList(any())).thenReturn(List.of(category(3, "其他", 0).setParentId(0L)));
        var source = List.of(item("000", "", Map.of()));
        var result = service.prepare(source, options, media);
        assertNull(result.form().getCategoryId());
        assertTrue(String.join(" ", result.issues()).contains("选择已有分类"));
        verify(categories, never()).createCategory(any());

        when(categories.getCategory(3L)).thenReturn(category(3, "其他", 0).setParentId(0L));
        var selected = new YouzanCatalogService.Options(8, 9, List.of(2), null, Map.of("待分类", 3L), Map.of());
        assertEquals(3L, service.prepare(source, selected, media).form().getCategoryId());
        verify(categories, never()).createCategory(any());
    }

    @Test
    void honorsCurrentEnabledPathOverrideAndReportsMissingData() {
        when(categories.getCategory(7L)).thenReturn(category(7, "自选分类", 0));
        var item = new ImportPlan.Item(new ImportPlan.Key("p", "s"), "茶", "", null, null,
                Map.of("一级类目", "茶类", "商品分组", "旧", "售卖方式", "全款预售"));
        var selected = new YouzanCatalogService.Options(8, 9, List.of(2), null, Map.of("茶类", 7L), Map.of());
        var result = service.prepare(List.of(item), selected,
                new YouzanMediaService.Assets(List.of(), Map.of(), "", 0, List.of("第2张转存失败")));
        assertEquals(7L, result.form().getCategoryId());
        assertTrue(result.form().getIsPreSale());
        assertNull(result.form().getSkus().get(0).getPrice());
        assertNull(result.form().getSkus().get(0).getStock());
        String issues = String.join(" ", result.issues());
        for (String fragment : List.of("价格", "库存", "封面", "预售", "第2张转存失败")) {
            assertTrue(issues.contains(fragment), issues);
        }
        assertFalse(issues.contains("缺少商品详情"), issues);
    }

    @Test
    void allowsEmptyDescriptionWhenPreparingImport() {
        when(categories.getCategory(7L)).thenReturn(category(7, "自选分类", 0));
        var selected = new YouzanCatalogService.Options(8, 9, List.of(2), null, Map.of("茶类", 7L), Map.of());
        var assets = new YouzanMediaService.Assets(List.of("cover"), Map.of(), "", 0, List.of());

        var prepared = service.prepare(List.of(item("s1", "", Map.of("一级类目", "茶类"))), selected, assets);

        assertTrue(prepared.issues().isEmpty());
        assertEquals("", prepared.form().getDescription());
    }

    @Test
    void incompleteAndDuplicateVariantSelectorsRemainDrafts() {
        when(categories.getCategoryList(any())).thenReturn(List.of(category(3, "待分类", 0)));
        when(properties.createProperty(any())).thenReturn(11L);
        when(values.createPropertyValue(any())).thenReturn(12L);
        var valid = item("s1", "90-100g", Map.of("商品规格名称", "重量"));
        var duplicate = item("s2", "90-100g", Map.of("商品规格名称", "重量"));
        var missing = item("s3", "", Map.of("商品规格名称", "重量"));
        var result = service.prepare(List.of(valid, duplicate, missing), options, media);
        assertEquals("90-100g", result.form().getSkus().get(0).getProperties().get(0).getValueName());
        assertEquals(3, result.form().getSkus().size());
        String issues = String.join(" ", result.issues());
        assertTrue(issues.contains("s2") && issues.contains("s3"), issues);
        assertEquals("s1", result.sourceByProperties().get("11:12"));
    }

    @Test
    void matchesTheCompleteEnabledCategoryPathAndNeverCreatesCategories() {
        when(categories.getCategoryList(any())).thenReturn(List.of(
                category(2, "食品", 0).setParentId(0L),
                category(3, "茶类", 0).setParentId(2L),
                category(4, "其他", 0).setParentId(0L)));
        var source = List.of(item("00", "", Map.of("一级类目", "茶类")));
        var unmatched = service.prepare(source, options, media);
        assertNull(unmatched.form().getCategoryId());
        assertTrue(String.join(" ", unmatched.issues()).contains("选择已有分类"));
        assertEquals("MATCH", service.preview(List.of(item("01", "", Map.of("一级类目", "食品", "二级类目", "茶类")))).get(0).action());
        when(categories.getCategoryList(any())).thenReturn(List.of(
                category(2, "食品", 0).setParentId(0L),
                category(3, "茶类", 0).setParentId(2L),
                category(5, "茶类", 1).setParentId(2L)));
        var ambiguous = service.preview(List.of(item("02", "", Map.of("一级类目", "食品", "二级类目", "茶类")))).get(0);
        assertEquals("CHOOSE", ambiguous.action());
        assertEquals(List.of(3L), ambiguous.candidates());
        when(categories.getCategoryList(any())).thenReturn(List.of(category(2, "茶类", 1).setParentId(0L)));
        var blocked = service.prepare(source, options, media);
        assertNull(blocked.form().getCategoryId());
        assertFalse(blocked.issues().isEmpty());
        verify(categories, never()).createCategory(any());
    }

    @Test
    void unmatchedCategoryKeepsUsableProductAndSkuFieldsInTheDraft() {
        when(categories.createCategory(any())).thenThrow(new ServiceException(SPU_IMAGE_INVALID));
        var draft = service.prepare(List.of(item("000", "", Map.of())), options, media);
        assertNull(draft.form().getCategoryId());
        assertTrue(String.join(" ", draft.issues()).contains("选择已有分类"));
        assertEquals("cover", draft.form().getPicUrl());
        assertEquals(Map.of("", "000"), draft.sourceByProperties());
        verify(categories, never()).createCategory(any());
    }

    @Test
    void firstGalleryFailureLeavesProductAndCategoryCoverMissing() {
        var assets = new YouzanMediaService.Assets(List.of("second"), Map.of(), "<p>详情</p>", 1, List.of("首图失败"), null);
        var prepared = service.prepare(List.of(item("001", "", Map.of())), options, assets);
        assertNull(prepared.form().getPicUrl());
        assertNull(prepared.form().getCategoryId());
        assertEquals(List.of("second"), prepared.form().getSliderPicUrls());
        verify(categories, never()).createCategory(any());
    }

    private ProductCategoryDO category(long id, String name, int status) {
        return ProductCategoryDO.builder().id(id).name(name).status(status).build();
    }
}
