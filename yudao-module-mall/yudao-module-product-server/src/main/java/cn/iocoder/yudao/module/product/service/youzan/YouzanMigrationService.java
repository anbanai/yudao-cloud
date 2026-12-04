package cn.iocoder.yudao.module.product.service.youzan;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.product.service.brand.ProductBrandService;
import cn.iocoder.yudao.module.product.service.category.ProductCategoryService;
import cn.iocoder.yudao.module.product.service.group.ProductGroupService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;

@Service
public class YouzanMigrationService {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final YouzanImportService batches;
    private final YouzanCatalogService catalog;
    private final ProductCategoryService categories;
    private final ProductBrandService brands;
    private final ProductGroupService groups;

    public YouzanMigrationService(JdbcTemplate db, ObjectMapper json, YouzanImportService batches,
                                  YouzanCatalogService catalog, ProductCategoryService categories,
                                  ProductBrandService brands, ProductGroupService groups) {
        this.db = db;
        this.json = json;
        this.batches = batches;
        this.catalog = catalog;
        this.categories = categories;
        this.brands = brands;
        this.groups = groups;
    }

    public record Category(long id, String name, Long parentId) {}
    public record GroupOption(long id, String name) {}
    public record GroupChoice(String name, String action, List<Long> candidates) {}
    public record Product(String product, String name) {}
    public record Preview(List<YouzanCatalogService.PathChoice> paths, List<String> disabledGroups,
                          List<GroupChoice> groupChoices, List<GroupOption> groupOptions,
                          List<Category> categories, List<Product> products) {}
    public record Task(String product, String name, String status, int imageCount, List<String> issues,
                       String spuId, String merchantId, Long brandId) {}
    public record Progress(boolean started, String merchantId, List<String> merchantIds,
                           Options options, List<Task> items) {}
    public record ProductOptions(@JsonFormat(shape = JsonFormat.Shape.STRING) long merchantId, long brandId) {}
    public record MerchantOptions(List<Integer> deliveryTypes, Long deliveryTemplateId) {
        public MerchantOptions { deliveryTypes = deliveryTypes == null ? List.of() : List.copyOf(deliveryTypes); }
    }
    public record Options(Map<String, ProductOptions> products, Map<String, MerchantOptions> merchants,
                          Map<String, Long> categoryOverrides,
                          Map<String, Long> groupOverrides,
                          @JsonFormat(shape = JsonFormat.Shape.STRING) Long merchantId,
                          Long brandId, List<Integer> deliveryTypes, Long deliveryTemplateId,
                          Map<String, String> categoryPictures) {
        public Options {
            products = products == null ? Map.of() : Map.copyOf(products);
            merchants = merchants == null ? Map.of() : Map.copyOf(merchants);
            categoryOverrides = categoryOverrides == null ? Map.of() : Map.copyOf(categoryOverrides);
            groupOverrides = groupOverrides == null ? Map.of() : Map.copyOf(groupOverrides);
            deliveryTypes = deliveryTypes == null ? List.of() : List.copyOf(deliveryTypes);
            categoryPictures = categoryPictures == null ? Map.of() : Map.copyOf(categoryPictures);
        }

        public YouzanCatalogService.Options forProduct(String product) {
            ProductOptions assignment = products.get(product);
            long selectedMerchant = assignment == null ? Objects.requireNonNull(merchantId) : assignment.merchantId();
            long selectedBrand = assignment == null ? Objects.requireNonNull(brandId) : assignment.brandId();
            MerchantOptions delivery = merchants.get(String.valueOf(selectedMerchant));
            List<Integer> selectedTypes = delivery == null ? deliveryTypes : delivery.deliveryTypes();
            Long selectedTemplate = delivery == null ? deliveryTemplateId : delivery.deliveryTemplateId();
            return new YouzanCatalogService.Options(selectedMerchant, selectedBrand, selectedTypes,
                    selectedTemplate, categoryOverrides, categoryPictures, groupOverrides);
        }
    }

    @Transactional(readOnly = true)
    public Preview preview(UUID batchId) throws Exception {
        var batch = batches.result(null, batchId);
        var items = pendingItems(batch);
        var enabled = categories.getEnableCategoryList().stream()
                .map(c -> new Category(c.getId(), c.getName(), c.getParentId())).toList();
        var enabledGroups = groups.getGroupList(null, true);
        Map<String, List<Long>> groupsByName = new HashMap<>();
        enabledGroups.forEach(group -> groupsByName.computeIfAbsent(group.getName(), key -> new ArrayList<>()).add(group.getId()));
        Set<String> sourceGroupNames = new LinkedHashSet<>();
        items.forEach(item -> sourceGroupNames.addAll(item.groupNames()));
        List<GroupChoice> groupChoices = sourceGroupNames.stream().map(name -> {
            List<Long> candidates = groupsByName.getOrDefault(name, List.of()).stream().sorted().toList();
            return new GroupChoice(name, candidates.size() == 1 ? "MATCH" : "CHOOSE", candidates);
        }).toList();
        Map<String, String> products = new LinkedHashMap<>();
        items.forEach(item -> products.putIfAbsent(item.key().product(), item.name()));
        return new Preview(catalog.preview(items), List.of(), groupChoices,
                enabledGroups.stream().map(group -> new GroupOption(group.getId(), group.getName())).toList(), enabled,
                products.entrySet().stream().map(entry -> new Product(entry.getKey(), entry.getValue())).toList());
    }

    private List<ImportPlan.Item> pendingItems(YouzanImportService.Batch batch) {
        if (batch.merchantId() != null) throw invalid("该批次已按商家导入，请使用原补资料入口");
        return batch.lines().stream().filter(line -> "PENDING".equals(line.action()))
                .map(line -> line.row().item()).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public Progress start(UUID batchId, Options options) throws Exception {
        var batch = batches.confirm(null, batchId); // locks the owner's batch across concurrent starts
        var items = pendingItems(batch);
        var current = options(batchId);
        if (current != null) {
            if (!current.equals(options)) throw invalid("迁移已开始，请使用批次原配置");
            return snapshot(batchId, current);
        }
        if (items.isEmpty()) throw invalid("批次没有可迁移商品");
        if (batch.lines().stream().anyMatch(l -> "ERROR".equals(l.action()) || "CONFLICT".equals(l.action()))) {
            throw invalid("请修正错误或冲突的规格行后重新预览，避免只导入部分规格");
        }
        Set<String> productKeys = new LinkedHashSet<>();
        items.forEach(item -> productKeys.add(item.key().product()));
        if (!options.products().keySet().equals(productKeys)) throw invalid("请为批次内每个商品选择商家和品牌");
        Set<String> merchantKeys = new LinkedHashSet<>();
        options.products().values().forEach(assignment -> merchantKeys.add(String.valueOf(assignment.merchantId())));
        if (!options.merchants().keySet().equals(merchantKeys)) throw invalid("请为每个目标商家配置配送方式");
        for (var entry : options.merchants().entrySet()) {
            long merchant = parseMerchant(entry.getKey());
            MerchantOptions delivery = entry.getValue();
            batches.checkDelivery(merchant, delivery.deliveryTypes(), delivery.deliveryTemplateId());
        }
        for (var assignment : options.products().values()) {
            batches.checkMerchant(assignment.merchantId(), true);
            brands.validateProductBrand(assignment.brandId());
            var brand = brands.getBrand(assignment.brandId());
            if (brand == null || !Objects.equals(brand.getMerchantId(), assignment.merchantId())) {
                throw invalid("品牌与商家不匹配");
            }
        }
        var existing = db.query("""
                SELECT product_key, merchant_id FROM product_yz_import_item
                WHERE batch_id=? AND tenant_id=? AND spu_id IS NOT NULL
                """, (rs, rowNum) -> Map.entry(rs.getString(1), rs.getLong(2)),
                batchId.toString(), TenantContextHolder.getRequiredTenantId());
        for (var item : existing) {
            ProductOptions assignment = options.products().get(item.getKey());
            if (assignment != null && item.getValue() != assignment.merchantId()) {
                throw invalid("已有商品在其他商家建档，请核对商品分配");
            }
        }
        var paths = catalog.preview(items);
        Set<String> known = new HashSet<>();
        for (var path : paths) {
            known.add(path.path());
            if ("CHOOSE".equals(path.action()) && !options.categoryOverrides().containsKey(path.path())) {
                throw invalid("请选择分类：" + path.path());
            }
        }
        if (!known.containsAll(options.categoryOverrides().keySet())) {
            throw invalid("分类配置与当前批次不符");
        }
        for (Long id : new HashSet<>(options.categoryOverrides().values())) categories.validateCategory(id);
        Set<String> sourceGroupNames = new LinkedHashSet<>();
        items.forEach(item -> sourceGroupNames.addAll(item.groupNames()));
        if (!sourceGroupNames.equals(options.groupOverrides().keySet())) {
            throw invalid("请为批次内每个来源分组选择商城分组");
        }
        Set<Long> groupIds = new HashSet<>(options.groupOverrides().values());
        if (!groupIds.isEmpty() && groups.getGroupList(groupIds, true).stream()
                .map(group -> group.getId()).collect(java.util.stream.Collectors.toSet()).size() != groupIds.size()) {
            throw invalid("所选分组不存在或已停用");
        }
        long tenant = TenantContextHolder.getRequiredTenantId();
        db.update("INSERT INTO product_yz_migration_catalog_lock(tenant_id) VALUES(?) ON DUPLICATE KEY UPDATE tenant_id=?",
                tenant, tenant);
        db.update("INSERT INTO product_yz_migration_job(batch_id,tenant_id,operator_id,merchant_id,options_json) VALUES(?,?,?,?,?)",
                batchId.toString(), tenant, SecurityFrameworkUtils.getLoginUserId(), null, json.writeValueAsString(options));
        Map<String, String> products = new LinkedHashMap<>();
        items.forEach(i -> products.putIfAbsent(i.key().product(), i.name()));
        int ordinal = 0;
        for (var product : products.entrySet()) {
            ProductOptions assignment = options.products().get(product.getKey());
            db.update("""
                    INSERT INTO product_yz_migration_task(batch_id,product_key,name,ordinal_no,state,issues,merchant_id,brand_id)
                    VALUES(?,?,?,?,'QUEUED','[]',?,?)
                    """, batchId.toString(), product.getKey(), product.getValue(), ++ordinal,
                    assignment.merchantId(), assignment.brandId());
        }
        // A batch can already contain manually saved drafts or completed items from the single-item workflow.
        db.update("""
                UPDATE product_yz_migration_task SET state='DRAFT', manually_edited=TRUE, issues='["已有手动草稿，请核对后建档"]'
                WHERE batch_id=? AND product_key IN (SELECT product_key FROM product_yz_import_item WHERE tenant_id=? AND batch_id=? AND spu_id IS NULL)
                """, batchId.toString(), tenant, batchId.toString());
        db.update("""
                UPDATE product_yz_migration_task SET state='DONE' WHERE batch_id=? AND product_key IN
                (SELECT product_key FROM product_yz_import_item WHERE tenant_id=? AND batch_id=? AND spu_id IS NOT NULL)
                """, batchId.toString(), tenant, batchId.toString());
        return snapshot(batchId, options);
    }

    @Transactional(readOnly = true)
    public Progress progress(UUID batchId) throws Exception {
        batches.checkBatchOwner(batchId, false);
        return snapshot(batchId, options(batchId));
    }

    @Transactional(rollbackFor = Exception.class)
    public Progress retry(UUID batchId, String product) throws Exception {
        batches.checkBatchOwner(batchId, true);
        var options = options(batchId);
        if (options == null) throw invalid("迁移尚未开始");
        Long merchant = db.queryForObject("SELECT merchant_id FROM product_yz_migration_task WHERE batch_id=? AND product_key=?",
                Long.class, batchId.toString(), product);
        if (merchant == null) merchant = options.merchantId();
        if (merchant == null) throw invalid("商品迁移配置缺失");
        batches.checkMerchant(merchant, true);
        db.update("""
                UPDATE product_yz_migration_task SET state='QUEUED', attempt=NULL, lease_until=NULL
                WHERE batch_id=? AND product_key=? AND state='DRAFT'
                """, batchId.toString(), product);
        return snapshot(batchId, options);
    }

    private Progress snapshot(UUID id, Options options) {
        if (options == null) return new Progress(false, null, List.of(), null, List.of());
        var tasks = db.query("""
                SELECT t.product_key,t.name,t.state,t.image_count,t.issues,i.spu_id,t.merchant_id,t.brand_id
                FROM product_yz_migration_task t LEFT JOIN product_yz_import_item i
                ON i.batch_id=t.batch_id AND i.product_key=t.product_key AND i.tenant_id=?
                WHERE t.batch_id=? ORDER BY t.ordinal_no
                """, (rs, n) -> new Task(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getInt(4), readIssues(rs.getString(5)), rs.getString(6),
                rs.getObject(7) == null ? (options.merchantId() == null ? null : String.valueOf(options.merchantId())) : String.valueOf(rs.getLong(7)),
                rs.getObject(8) == null ? options.brandId() : rs.getLong(8)), TenantContextHolder.getRequiredTenantId(), id.toString());
        List<String> merchantIds = tasks.stream().map(Task::merchantId).filter(Objects::nonNull).distinct().toList();
        String merchantId = merchantIds.size() == 1 ? merchantIds.get(0) : null;
        return new Progress(true, merchantId, merchantIds, options, tasks);
    }

    private List<String> readIssues(String data) {
        try { return json.readValue(data, new TypeReference<>() {}); }
        catch (java.io.IOException e) { throw new IllegalStateException("迁移结果格式错误", e); }
    }

    private Options options(UUID id) throws Exception {
        var rows = db.queryForList("SELECT options_json FROM product_yz_migration_job WHERE batch_id=? AND tenant_id=? AND operator_id=?",
                String.class, id.toString(), TenantContextHolder.getRequiredTenantId(), SecurityFrameworkUtils.getLoginUserId());
        return rows.isEmpty() ? null : json.readValue(rows.get(0), Options.class);
    }

    private static ServiceException invalid(String message) {
        return new ServiceException(BAD_REQUEST.getCode(), message);
    }

    private static long parseMerchant(String merchantId) {
        try {
            long id = Long.parseLong(merchantId);
            if (id <= 0) throw invalid("目标商家无效");
            return id;
        } catch (NumberFormatException ex) {
            throw invalid("目标商家无效");
        }
    }
}
