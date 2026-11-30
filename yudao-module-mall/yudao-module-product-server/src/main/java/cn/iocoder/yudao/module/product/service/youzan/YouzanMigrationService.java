package cn.iocoder.yudao.module.product.service.youzan;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.product.service.brand.ProductBrandService;
import cn.iocoder.yudao.module.product.service.category.ProductCategoryService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

import static cn.iocoder.yudao.framework.common.exception.enums.GlobalErrorCodeConstants.BAD_REQUEST;

@Service
@RequiredArgsConstructor
public class YouzanMigrationService {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final YouzanImportService batches;
    private final YouzanCatalogService catalog;
    private final ProductCategoryService categories;
    private final ProductBrandService brands;

    public record Category(long id, String name, Long parentId) {}
    public record Preview(List<YouzanCatalogService.PathChoice> paths, List<String> disabledGroups, List<Category> categories) {}
    public record Task(String product, String name, String status, int imageCount, List<String> issues, String spuId) {}
    public record Progress(boolean started, String merchantId, YouzanCatalogService.Options options, List<Task> items) {}

    @Transactional(readOnly = true)
    public Preview preview(UUID batchId) throws Exception {
        var batch = batches.result(null, batchId);
        var items = pendingItems(batch);
        var enabled = categories.getEnableCategoryList().stream()
                .map(c -> new Category(c.getId(), c.getName(), c.getParentId())).toList();
        return new Preview(catalog.preview(items), catalog.disabledGroups(items), enabled);
    }

    private List<ImportPlan.Item> pendingItems(YouzanImportService.Batch batch) {
        if (batch.merchantId() != null) throw invalid("该批次已按商家导入，请使用原补资料入口");
        return batch.lines().stream().filter(line -> "PENDING".equals(line.action()))
                .map(line -> line.row().item()).toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public Progress start(UUID batchId, YouzanCatalogService.Options options) throws Exception {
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
        batches.checkDelivery(options.merchantId(), options.deliveryTypes(), options.deliveryTemplateId());
        brands.validateProductBrand(options.brandId());
        var brand = brands.getBrand(options.brandId());
        if (brand == null || !Objects.equals(brand.getMerchantId(), options.merchantId())) throw invalid("品牌与商家不匹配");
        if (!db.queryForList("""
                SELECT product_key FROM product_yz_import_item
                WHERE batch_id=? AND tenant_id=? AND spu_id IS NOT NULL AND merchant_id<>? LIMIT 1
                """, String.class, batchId.toString(), TenantContextHolder.getRequiredTenantId(), options.merchantId()).isEmpty()) {
            throw invalid("批次中已有商品在其他商家建档，请重新上传并选择目标商家");
        }
        var paths = catalog.preview(items);
        Set<String> known = new HashSet<>();
        for (var path : paths) {
            known.add(path.path());
            if ("CHOOSE".equals(path.action()) && !options.categoryOverrides().containsKey(path.path())) {
                throw invalid("请选择分类：" + path.path());
            }
        }
        if (!known.containsAll(options.categoryOverrides().keySet()) || !known.containsAll(options.categoryPictures().keySet())) {
            throw invalid("分类配置与当前批次不符");
        }
        for (Long id : new HashSet<>(options.categoryOverrides().values())) categories.validateCategory(id);
        long tenant = TenantContextHolder.getRequiredTenantId();
        db.update("INSERT INTO product_yz_migration_catalog_lock(tenant_id) VALUES(?) ON DUPLICATE KEY UPDATE tenant_id=?",
                tenant, tenant);
        db.update("INSERT INTO product_yz_migration_job(batch_id,tenant_id,operator_id,merchant_id,options_json) VALUES(?,?,?,?,?)",
                batchId.toString(), tenant, SecurityFrameworkUtils.getLoginUserId(), options.merchantId(), json.writeValueAsString(options));
        Map<String, String> products = new LinkedHashMap<>();
        items.forEach(i -> products.putIfAbsent(i.key().product(), i.name()));
        int ordinal = 0;
        for (var product : products.entrySet()) {
            db.update("""
                    INSERT INTO product_yz_migration_task(batch_id,product_key,name,ordinal_no,state,issues)
                    VALUES(?,?,?,?,'QUEUED','[]')
                    """, batchId.toString(), product.getKey(), product.getValue(), ++ordinal);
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
        batches.checkMerchant(options.merchantId(), true);
        db.update("""
                UPDATE product_yz_migration_task SET state='QUEUED', attempt=NULL, lease_until=NULL
                WHERE batch_id=? AND product_key=? AND state='DRAFT'
                """, batchId.toString(), product);
        return snapshot(batchId, options);
    }

    private Progress snapshot(UUID id, YouzanCatalogService.Options options) {
        if (options == null) return new Progress(false, null, null, List.of());
        var tasks = db.query("""
                SELECT t.product_key,t.name,t.state,t.image_count,t.issues,i.spu_id
                FROM product_yz_migration_task t LEFT JOIN product_yz_import_item i
                ON i.batch_id=t.batch_id AND i.product_key=t.product_key AND i.tenant_id=?
                WHERE t.batch_id=? ORDER BY t.ordinal_no
                """, (rs, n) -> new Task(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getInt(4), readIssues(rs.getString(5)), rs.getString(6)), TenantContextHolder.getRequiredTenantId(), id.toString());
        return new Progress(true, String.valueOf(options.merchantId()), options, tasks);
    }

    private List<String> readIssues(String data) {
        try { return json.readValue(data, new TypeReference<>() {}); }
        catch (java.io.IOException e) { throw new IllegalStateException("迁移结果格式错误", e); }
    }

    private YouzanCatalogService.Options options(UUID id) throws Exception {
        var rows = db.queryForList("SELECT options_json FROM product_yz_migration_job WHERE batch_id=? AND tenant_id=? AND operator_id=?",
                String.class, id.toString(), TenantContextHolder.getRequiredTenantId(), SecurityFrameworkUtils.getLoginUserId());
        return rows.isEmpty() ? null : json.readValue(rows.get(0), YouzanCatalogService.Options.class);
    }

    private static ServiceException invalid(String message) {
        return new ServiceException(BAD_REQUEST.getCode(), message);
    }
}
