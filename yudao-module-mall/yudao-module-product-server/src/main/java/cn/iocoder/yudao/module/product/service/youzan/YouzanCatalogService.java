package cn.iocoder.yudao.module.product.service.youzan;

import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.product.controller.admin.category.vo.ProductCategoryListReqVO;
import cn.iocoder.yudao.module.product.controller.admin.category.vo.ProductCategorySaveReqVO;
import cn.iocoder.yudao.module.product.controller.admin.group.vo.ProductGroupSaveReqVO;
import cn.iocoder.yudao.module.product.controller.admin.property.vo.property.ProductPropertySaveReqVO;
import cn.iocoder.yudao.module.product.controller.admin.property.vo.value.ProductPropertyValueSaveReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSkuSaveReqVO;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuSaveReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.category.ProductCategoryDO;
import cn.iocoder.yudao.module.product.dal.dataobject.group.ProductGroupDO;
import cn.iocoder.yudao.module.product.dal.mysql.group.ProductGroupMapper;
import cn.iocoder.yudao.module.product.service.category.ProductCategoryService;
import cn.iocoder.yudao.module.product.service.group.ProductGroupService;
import cn.iocoder.yudao.module.product.service.property.ProductPropertyService;
import cn.iocoder.yudao.module.product.service.property.ProductPropertyValueService;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static cn.iocoder.yudao.module.product.enums.ErrorCodeConstants.SPU_IMAGE_INVALID;

@Service
public class YouzanCatalogService {

    private static final List<String> CATEGORY_COLUMNS = List.of("一级类目", "二级类目", "三级类目", "四级类目", "五级类目");
    private static final Integer ENABLED = CommonStatusEnum.ENABLE.getStatus();

    private final ProductCategoryService categories;
    private final ProductGroupMapper groupMapper;
    private final ProductGroupService groups;
    private final ProductPropertyService properties;
    private final ProductPropertyValueService values;

    public YouzanCatalogService(ProductCategoryService categories, ProductGroupMapper groupMapper, ProductGroupService groups,
                                ProductPropertyService properties, ProductPropertyValueService values) {
        this.categories = categories;
        this.groupMapper = groupMapper;
        this.groups = groups;
        this.properties = properties;
        this.values = values;
    }

    public record Options(@JsonFormat(shape = JsonFormat.Shape.STRING) long merchantId, long brandId, List<Integer> deliveryTypes, Long deliveryTemplateId,
                          Map<String, Long> categoryOverrides, Map<String, String> categoryPictures) {
        public Options {
            categoryOverrides = categoryOverrides == null ? Map.of() : Map.copyOf(categoryOverrides);
            categoryPictures = categoryPictures == null ? Map.of() : Map.copyOf(categoryPictures);
        }
    }

    public record PathChoice(String path, String name, String action, List<Long> candidates) {}
    public record Prepared(ProductSpuSaveReqVO form, Map<String, String> sourceByProperties, List<String> issues) {}

    public List<PathChoice> preview(List<ImportPlan.Item> items) {
        Map<String, List<ProductCategoryDO>> byName = categories.getCategoryList(new ProductCategoryListReqVO())
                .stream().collect(Collectors.groupingBy(ProductCategoryDO::getName));
        Map<String, PathChoice> paths = new LinkedHashMap<>();
        for (var item : items) {
            List<String> levels = CATEGORY_COLUMNS.stream().map(column -> hint(item, column)).filter(s -> !s.isEmpty()).toList();
            String name = levels.isEmpty() ? "待分类" : levels.get(levels.size() - 1);
            String path = levels.isEmpty() ? name : String.join(" > ", levels);
            paths.computeIfAbsent(path, key -> {
                List<ProductCategoryDO> matches = byName.getOrDefault(name, List.of());
                if (levels.isEmpty()) {
                    matches = matches.stream().filter(c -> ProductCategoryDO.PARENT_ID_NULL.equals(c.getParentId())).toList();
                }
                String action = "CHOOSE";
                if (matches.isEmpty()) {
                    action = "CREATE";
                } else if (matches.size() == 1 && ENABLED.equals(matches.get(0).getStatus())) {
                    action = "MATCH";
                }
                return new PathChoice(path, name, action, matches.stream().map(ProductCategoryDO::getId).sorted().toList());
            });
        }
        return List.copyOf(paths.values());
    }

    private static String hint(ImportPlan.Item item, String column) {
        return item.hints().getOrDefault(column, "").strip();
    }

    private static Set<String> groupNames(List<ImportPlan.Item> items) {
        Set<String> names = new LinkedHashSet<>();
        for (var item : items) {
            Arrays.stream(hint(item, "商品分组").split(";")).map(String::strip).filter(s -> !s.isEmpty()).forEach(names::add);
        }
        return names;
    }

    public List<String> disabledGroups(List<ImportPlan.Item> items) {
        return groupNames(items).stream().filter(name -> {
            ProductGroupDO group = groupMapper.selectByName(name);
            return group != null && !ENABLED.equals(group.getStatus());
        }).toList();
    }

    private List<Long> resolveGroups(List<ImportPlan.Item> items, Set<String> issues) {
        Set<Long> ids = new LinkedHashSet<>();
        for (String name : groupNames(items)) {
            if (name.length() > 64) {
                issues.add("分组名称超过 64 个字符：" + name);
                continue;
            }
            ProductGroupDO group = groupMapper.selectByName(name);
            if (group == null) {
                ids.add(groups.createGroup(new ProductGroupSaveReqVO().setName(name).setSort(0).setStatus(ENABLED)));
            } else if (ENABLED.equals(group.getStatus())) {
                ids.add(group.getId());
            } else {
                issues.add("分组已停用：" + name);
            }
        }
        return List.copyOf(ids);
    }

    Long resolveCategory(List<ImportPlan.Item> items, Options options, String cover, Set<String> issues) {
        var choices = preview(items);
        // 有赞同一商品的多行规格通常重复类目；空白行沿用该商品其他行给出的类目。
        if (choices.size() > 1) {
            choices = choices.stream().filter(c -> !c.path().equals("待分类")).toList();
        }
        if (choices.size() != 1) {
            issues.add("同一商品包含多个来源类目，请选择商品分类");
            return null;
        }
        PathChoice choice = choices.get(0);
        Long selected = options.categoryOverrides().get(choice.path());
        if (selected != null) {
            var category = categories.getCategory(selected);
            if (category != null && ENABLED.equals(category.getStatus())) {
                return selected;
            }
            issues.add("所选分类不存在或已停用：" + choice.path());
            return null;
        }
        if (choice.action().equals("MATCH")) {
            return choice.candidates().get(0);
        }
        if (choice.action().equals("CHOOSE")) {
            issues.add("同名分类重复或已停用，请手动选择：" + choice.path());
            return null;
        }
        String picture = options.categoryPictures().get(choice.path());
        if (picture == null || picture.isBlank()) {
            picture = cover;
        }
        if (picture == null || picture.isBlank()) {
            issues.add("新建分类需要分类图片：" + choice.path());
            return null;
        }
        if (choice.name().length() > 255) {
            issues.add("分类名称超过 255 个字符：" + choice.path());
            return null;
        }
        try {
            return categories.createCategory(new ProductCategorySaveReqVO().setParentId(ProductCategoryDO.PARENT_ID_NULL)
                    .setName(choice.name()).setPicUrl(picture).setSort(0).setStatus(ENABLED));
        } catch (ServiceException ex) {
            if (!SPU_IMAGE_INVALID.getCode().equals(ex.getCode())) {
                throw ex;
            }
            issues.add("分类图片无效，请重新选择：" + choice.path());
            return null;
        }
    }

    public Prepared prepare(List<ImportPlan.Item> items, Options options, YouzanMediaService.Assets assets) {
        Set<String> issues = new LinkedHashSet<>(assets.issues());
        String name = items.stream().map(ImportPlan.Item::name).filter(s -> s != null && !s.isBlank()).findFirst().orElse("");
        if (name.isBlank() || name.length() > 128) {
            issues.add("请补充 1 至 128 个字符的商品名称");
        }
        String cover = assets.cover();
        if (cover == null) {
            issues.add("缺少商品封面和轮播图");
        }
        if (assets.description() == null || assets.description().isBlank()) {
            issues.add("缺少商品详情");
        }
        boolean presale = items.stream().anyMatch(YouzanCatalogService::isPresale);
        if (presale) {
            issues.add("请补充预售商品发货周期");
        }
        boolean multi = items.size() > 1 || items.stream().anyMatch(item -> !item.specification().isBlank()
                || !hint(item, "商品规格名称").isEmpty());
        ProductSpuSaveReqVO form = new ProductSpuSaveReqVO().setName(name).setKeyword("").setIntroduction("")
                .setMerchantId(options.merchantId()).setBrandId(options.brandId())
                .setPicUrl(cover).setSliderPicUrls(assets.gallery()).setDescription(assets.description())
                .setDeliveryTypes(options.deliveryTypes()).setDeliveryTemplateId(options.deliveryTemplateId())
                .setIsPreSale(presale).setSort(0).setGiveIntegral(0).setSubCommissionType(false)
                .setVirtualSalesCount(0).setSalesCount(0).setBrowseCount(0).setSpecType(multi);
        if (items.isEmpty()) {
            issues.add("缺少来源 SKU");
        } else {
            form.setCategoryId(resolveCategory(items, options, cover, issues));
        }
        form.setGroupIds(resolveGroups(items, issues));
        Map<String, String> sourceByProperties = prepareSkus(items, form, assets.skuImages(), issues);
        return new Prepared(form, sourceByProperties, List.copyOf(issues));
    }

    private Map<String, String> prepareSkus(List<ImportPlan.Item> items, ProductSpuSaveReqVO form,
                                            Map<String, String> skuImages, Set<String> issues) {
        List<ProductSkuSaveReqVO> skus = new ArrayList<>();
        Map<String, String> sourceByProperties = new LinkedHashMap<>();
        Set<Long> dimensions = null;
        long totalStock = 0;
        for (var item : items) {
            String sourceId = item.key().sku();
            ProductSkuSaveReqVO sku = createSku(item, form.getName(), skuImages.getOrDefault(sourceId, form.getPicUrl()), issues);
            if (item.stock() != null && item.stock() >= 0) {
                totalStock += item.stock();
            }
            skus.add(sku);
            if (!form.getSpecType()) {
                sourceByProperties.put("", sourceId);
                continue;
            }
            var selectors = resolveProperties(item, issues);
            sku.setProperties(selectors);
            if (selectors.isEmpty()) {
                continue;
            }
            var propertyIds = selectors.stream().map(ProductSkuSaveReqVO.Property::getPropertyId).collect(Collectors.toSet());
            if (dimensions == null) {
                dimensions = propertyIds;
            }
            if (!dimensions.equals(propertyIds) || propertyIds.size() != selectors.size()) {
                issues.add("规格 " + sourceId + " 的属性项与其他规格不一致或有重复");
            }
            String signature = selectors.stream().map(p -> p.getPropertyId() + ":" + p.getValueId())
                    .sorted().collect(Collectors.joining(","));
            if (sourceByProperties.putIfAbsent(signature, sourceId) != null) {
                issues.add("规格 " + sourceId + " 与其他来源规格的属性组合相同");
            }
        }
        if (totalStock > Integer.MAX_VALUE) {
            issues.add("商品总库存超过商城上限");
        }
        form.setSkus(skus);
        return Map.copyOf(sourceByProperties);
    }

    private ProductSkuSaveReqVO createSku(ImportPlan.Item item, String name, String picture, Set<String> issues) {
        String sourceId = item.key().sku();
        ProductSkuSaveReqVO sku = new ProductSkuSaveReqVO()
                .setName(item.specification().isBlank() ? name : item.specification())
                .setPrice(item.cents()).setStock(item.stock()).setMarketPrice(0).setCostPrice(0)
                .setWeight(0.0).setVolume(0.0)
                .setFirstBrokeragePrice(0).setSecondBrokeragePrice(0)
                .setPicUrl(picture);
        String barcode = hint(item, "规格条码");
        if (barcode.isEmpty()) {
            barcode = hint(item, "商品条码");
        }
        if (barcode.length() > 64) {
            issues.add("规格 " + sourceId + " 的条码超过 64 个字符");
        }
        sku.setBarCode(barcode);
        if (item.cents() == null || item.cents() < 0) {
            issues.add("规格 " + sourceId + " 缺少有效价格");
        }
        if (item.stock() == null || item.stock() < 0) {
            issues.add("规格 " + sourceId + " 缺少有效库存");
        }
        return sku;
    }

    static boolean isPresale(ImportPlan.Item item) {
        return List.of("售卖方式", "商品类型", "商品状态").stream().map(column -> hint(item, column))
                .anyMatch(value -> value.equals("预售") || value.equals("预售商品") || value.equals("全款预售")
                        || value.equals("普通实物商品(预售)") || value.equals("普通实物商品（预售）"));
    }

    private List<ProductSkuSaveReqVO.Property> resolveProperties(ImportPlan.Item item, Set<String> issues) {
        String[] names = hint(item, "商品规格名称").split("-", -1);
        // 一维规格的值可能自带连字符，如「90-100g」。
        String[] labels = names.length == 1 ? new String[]{item.specification()} : item.specification().split("-", -1);
        Map<String, String> dimensions = new LinkedHashMap<>();
        if (names.length == labels.length) {
            for (int i = 0; i < names.length; i++) {
                String name = names[i].strip();
                String value = labels[i].strip();
                if (name.isEmpty() || name.length() > 64 || value.isEmpty() || value.length() > 128
                        || dimensions.putIfAbsent(name, value) != null) {
                    break;
                }
            }
        }
        if (dimensions.size() != names.length) {
            issues.add("规格 " + item.key().sku() + " 的属性名称和值缺失、重复或不匹配");
            return List.of();
        }
        List<ProductSkuSaveReqVO.Property> selectors = new ArrayList<>();
        dimensions.forEach((name, value) -> {
            Long propertyId = properties.createProperty(new ProductPropertySaveReqVO().setName(name));
            Long valueId = values.createPropertyValue(new ProductPropertyValueSaveReqVO().setPropertyId(propertyId).setName(value));
            selectors.add(new ProductSkuSaveReqVO.Property(propertyId, name, valueId, value));
        });
        return selectors;
    }
}
