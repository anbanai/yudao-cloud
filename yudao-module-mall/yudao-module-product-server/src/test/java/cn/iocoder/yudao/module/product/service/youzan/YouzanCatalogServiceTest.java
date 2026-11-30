package cn.iocoder.yudao.module.product.service.youzan;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.product.controller.admin.property.vo.value.ProductPropertyValueSaveReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.category.ProductCategoryDO;
import cn.iocoder.yudao.module.product.dal.dataobject.group.ProductGroupDO;
import cn.iocoder.yudao.module.product.dal.mysql.group.ProductGroupMapper;
import cn.iocoder.yudao.module.product.service.category.ProductCategoryService;
import cn.iocoder.yudao.module.product.service.group.ProductGroupService;
import cn.iocoder.yudao.module.product.service.property.ProductPropertyService;
import cn.iocoder.yudao.module.product.service.property.ProductPropertyValueService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_IMAGE_INVALID;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class YouzanCatalogServiceTest {

    private final ProductCategoryService categories = mock(ProductCategoryService.class);
    private final ProductGroupMapper groupMapper = mock(ProductGroupMapper.class);
    private final ProductGroupService groups = mock(ProductGroupService.class);
    private final ProductPropertyService properties = mock(ProductPropertyService.class);
    private final ProductPropertyValueService values = mock(ProductPropertyValueService.class);
    private final YouzanCatalogService service = new YouzanCatalogService(categories, groupMapper, groups, properties, values);
    private final YouzanCatalogService.Options options = new YouzanCatalogService.Options(8, 9, List.of(1), 77L, Map.of(), Map.of());
    private final YouzanMediaService.Assets media = new YouzanMediaService.Assets(
            List.of("cover", "second"), Map.of("001", "red"), "<p>source</p>", 3, List.of());

    private ImportPlan.Item item(String id, String spec, Map<String, String> hints) {
        return new ImportPlan.Item(new ImportPlan.Key("p", id), "茶", spec, 1200, 3, hints);
    }

    @Test
    void previewDeduplicatesPathsAndRequiresSelectionForAmbiguousOrDisabledNames() {
        when(categories.getCategoryList(any())).thenReturn(List.of(category(2, "绿茶", 0), category(3, "绿茶", 1),
                category(4, "红茶", 1), category(5, "普洱", 0)));
        var a = item("1", "", Map.of("一级类目", "茶", "三级类目", " 绿茶 "));
        var result = service.preview(List.of(a, a, item("2", "", Map.of("五级类目", "红茶")),
                item("3", "", Map.of()), item("4", "", Map.of("四级类目", "普洱"))));
        assertEquals(List.of(new YouzanCatalogService.PathChoice("茶 > 绿茶", "绿茶", "CHOOSE", List.of(2L, 3L)),
                new YouzanCatalogService.PathChoice("红茶", "红茶", "CHOOSE", List.of(4L)),
                new YouzanCatalogService.PathChoice("待分类", "待分类", "CREATE", List.of()),
                new YouzanCatalogService.PathChoice("普洱", "普洱", "MATCH", List.of(5L))), result);
    }

    @Test
    void preservesSkuIdsAndMultiDimensionValuesAndUnionsSemicolonSeparatedGroups() {
        when(categories.getCategoryList(any())).thenReturn(List.of(category(3, "茶类", 0)));
        when(groupMapper.selectByName("礼品/热卖+红茶")).thenReturn(new ProductGroupDO().setId(4L).setStatus(0));
        when(groups.createGroup(argThat(g -> g.getName().equals("新品")))).thenReturn(5L);
        when(properties.createProperty(argThat(p -> p != null && p.getName().equals("款式")))).thenReturn(11L);
        when(properties.createProperty(argThat(p -> p.getName().equals("尺寸")))).thenReturn(2L);
        when(values.createPropertyValue(any())).thenAnswer(call -> {
            String name = call.<ProductPropertyValueSaveReqVO>getArgument(0).getName();
            return Map.of("红", 101L, "蓝", 102L, "20cm", 103L).get(name);
        });
        var red = item("001", "红-20cm", Map.of("一级类目", "茶类", "商品分组", "礼品/热卖+红茶", "商品规格名称", "款式-尺寸", "规格条码", "0009"));
        var blue = item("002", "蓝-20cm", Map.of("一级类目", "茶类", "商品分组", " 新品 ;礼品/热卖+红茶;", "商品规格名称", "款式-尺寸"));
        var result = service.prepare(List.of(red, blue), options, media);
        assertEquals(List.of(), result.issues());
        var form = result.form();
        assertEquals("茶", form.getName());
        assertEquals(8L, form.getMerchantId());
        assertEquals(9L, form.getBrandId());
        assertEquals(77L, form.getDeliveryTemplateId());
        assertEquals(3L, form.getCategoryId());
        assertEquals(List.of(4L, 5L), form.getGroupIds());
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
    void createsRootCategoryUsingOperatorImageForAnUncategorizedSingleSku() {
        when(categories.getCategoryList(any())).thenReturn(List.of(category(3, "待分类", 0).setParentId(12L)));
        when(categories.createCategory(argThat(c -> c.getName().equals("待分类") && c.getParentId() == 0
                && c.getStatus() == 0 && c.getPicUrl().equals("manual")))).thenReturn(42L);
        var selected = new YouzanCatalogService.Options(8, 9, List.of(2), null, Map.of(), Map.of("待分类", "manual"));
        var result = service.prepare(List.of(item("000", "", Map.of())), selected, media);
        assertEquals(List.of(), result.issues());
        assertEquals(false, result.form().getSpecType());
        assertEquals(42L, result.form().getCategoryId());
        assertEquals(Map.of("", "000"), result.sourceByProperties());
    }

    @Test
    void honorsCurrentEnabledPathOverrideAndReportsDisabledGroupAndMissingData() {
        when(categories.getCategory(7L)).thenReturn(category(7, "自选分类", 0));
        when(groupMapper.selectByName("旧")).thenReturn(new ProductGroupDO().setId(6L).setStatus(1));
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
        for (String fragment : List.of("停用", "价格", "库存", "封面", "详情", "预售", "第2张转存失败")) {
            assertTrue(issues.contains(fragment), issues);
        }
        assertEquals(List.of("旧"), service.disabledGroups(List.of(item)));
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
    void usesCoverWhenCreatingCategoryAndNeverCreatesAnAmbiguousName() {
        when(categories.createCategory(argThat(c -> c.getPicUrl().equals("cover") && c.getName().equals("茶类")))).thenReturn(45L);
        var source = List.of(item("00", "", Map.of("一级类目", "茶类")));
        assertEquals(45L, service.prepare(source, options, media).form().getCategoryId());
        when(categories.getCategoryList(any())).thenReturn(List.of(category(2, "茶类", 1)));
        var blocked = service.prepare(source, options, media);
        assertNull(blocked.form().getCategoryId());
        assertFalse(blocked.issues().isEmpty());
        verify(categories, times(1)).createCategory(any());
    }

    @Test
    void invalidCategoryImageKeepsUsableProductAndSkuFieldsInTheDraft() {
        when(categories.createCategory(any())).thenThrow(new ServiceException(SPU_IMAGE_INVALID));
        var draft = service.prepare(List.of(item("000", "", Map.of())), options, media);
        assertNull(draft.form().getCategoryId());
        assertTrue(String.join(" ", draft.issues()).contains("分类图片"));
        assertEquals("cover", draft.form().getPicUrl());
        assertEquals(Map.of("", "000"), draft.sourceByProperties());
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
