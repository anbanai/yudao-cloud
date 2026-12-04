package cn.iocoder.yudao.module.product.service.youzan;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.security.core.LoginUser;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuSaveReqVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.*;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
@Slf4j
public class YouzanMigrationWorker {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final PlatformTransactionManager transactionManager;
    private final YouzanImportService batches;
    private final YouzanMediaService media;
    private final YouzanCatalogService catalog;
    private final Validator validator;
    private final SecurityFrameworkService permissions;

    record Claim(UUID batch, String product, long tenant, long operator, long merchantId, long brandId,
                 YouzanMigrationService.Options options, String attempt) {}
    private static final String READY = "(state='QUEUED' OR (state='RUNNING' AND lease_until<CURRENT_TIMESTAMP))";

    @Scheduled(fixedDelayString = "${yudao.product.youzan.migration-delay-ms:1000}", scheduler = "youzanMigrationScheduler")
    public void tick() {
        var claim = transaction(() -> claim());
        if (claim == null) return;
        var previous = SecurityContextHolder.getContext();
        try {
            var user = new LoginUser().setId(claim.operator).setTenantId(claim.tenant).setUserType(UserTypeEnum.ADMIN.getValue());
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
            SecurityContextHolder.setContext(context);
            TenantUtils.execute(claim.tenant, (Runnable) () -> process(claim));
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    private Claim claim() {
        var candidates = db.query("""
                SELECT t.batch_id,t.product_key,j.tenant_id,j.operator_id,j.options_json,t.merchant_id,t.brand_id
                FROM product_yz_migration_task t JOIN product_yz_migration_job j ON j.batch_id=t.batch_id
                WHERE """ + " " + READY + " ORDER BY t.batch_id,t.ordinal_no LIMIT 1",
                (rs, n) -> {
                    var options = readOptions(rs.getString(5));
                    long merchant = rs.getObject(6) == null ? options.merchantId() : rs.getLong(6);
                    long brand = rs.getObject(7) == null ? options.brandId() : rs.getLong(7);
                    return new Claim(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getLong(3), rs.getLong(4),
                            merchant, brand, options, UUID.randomUUID().toString());
                });
        if (candidates.isEmpty()) return null;
        var c = candidates.get(0);
        int claimed = db.update("""
                UPDATE product_yz_migration_task SET state='RUNNING',attempt=?,lease_until=TIMESTAMPADD(MINUTE,15,CURRENT_TIMESTAMP)
                WHERE batch_id=? AND product_key=? AND
                """ + READY, c.attempt, c.batch.toString(), c.product);
        return claimed == 1 ? c : null;
    }

    private YouzanMigrationService.Options readOptions(String data) {
        try { return json.readValue(data, YouzanMigrationService.Options.class); }
        catch (java.io.IOException ex) { throw new IllegalStateException("迁移配置格式错误", ex); }
    }

    private void process(Claim c) {
        try {
            checkPermissions();
            var work = transaction(() -> {
                if (!owns(c) || batches.reuseMigrationProduct(c.batch, c.product, c.merchantId) != null) return null;
                return batches.migrationItems(c.batch, c.product);
            });
            if (work == null) return;
            var skus = work.stream().map(i -> i.key().sku()).collect(Collectors.toSet());
            var links = work.stream().map(i -> i.hints().get("商品链接")).filter(Objects::nonNull)
                    .filter(link -> !link.isBlank()).distinct().toList();
            var assets = links.size() == 1 ? media.fetch(c.product, links.get(0), skus)
                    : new YouzanMediaService.Assets(List.of(), Map.of(), "", 0, List.of("商品链接缺失或同一商品的链接不一致"));
            boolean ready = transaction(() -> prepare(c, work, assets));
            if (!ready) return;
            transaction(() -> {
                if (!owns(c)) return null;
                checkPermissions();
                var saved = batches.draft(c.batch, c.product);
                batches.publish(c.batch, c.product, c.merchantId, saved.form(), saved.sourceByProperties());
                return null;
            });
        } catch (Exception ex) {
            String message = ex instanceof ServiceException || ex instanceof AccessDeniedException ? ex.getMessage() : "商品处理失败，可重试或编辑草稿";
            log.warn("有赞商品迁移未建档 batch={} product={} reason={}", c.batch, c.product, ex.getClass().getSimpleName());
            db.update("""
                    UPDATE product_yz_migration_task SET state='DRAFT',issues=?,attempt=NULL,lease_until=NULL
                    WHERE batch_id=? AND product_key=? AND attempt=?
                    """, encodeIssues(List.of(message)), c.batch.toString(), c.product, c.attempt);
        }
    }

    private boolean prepare(Claim c, List<ImportPlan.Item> items, YouzanMediaService.Assets assets) throws Exception {
        if (!owns(c)) return false;
        checkPermissions();
        batches.checkMerchant(c.merchantId, true);
        YouzanCatalogService.Options productOptions = c.options.forProduct(c.product);
        var edited = db.queryForObject("SELECT manually_edited FROM product_yz_migration_task WHERE batch_id=? AND product_key=?",
                Boolean.class, c.batch.toString(), c.product);
        db.queryForObject("SELECT tenant_id FROM product_yz_migration_catalog_lock WHERE tenant_id=? FOR UPDATE", Long.class, c.tenant);
        ProductSpuSaveReqVO form;
        Map<String, String> mapping;
        Set<String> issues = new LinkedHashSet<>();
        if (Boolean.TRUE.equals(edited)) {
            var saved = batches.draft(c.batch, c.product);
            form = saved.form();
            mapping = saved.sourceByProperties();
            issues.addAll(assets.issues());
            if (form.getPicUrl() == null || form.getPicUrl().isBlank()) form.setPicUrl(assets.cover());
            if (form.getSliderPicUrls() == null || form.getSliderPicUrls().isEmpty()) form.setSliderPicUrls(assets.gallery());
            if (form.getDescription() == null || form.getDescription().isBlank()) form.setDescription(assets.description());
            if (form.getGroupIds() == null) form.setGroupIds(catalog.resolveGroups(items, productOptions, issues));
            if (form.getSkus() != null) {
                for (var sku : form.getSkus()) {
                    if (sku.getPicUrl() != null && !sku.getPicUrl().isBlank()) continue;
                    String signature = !Boolean.TRUE.equals(form.getSpecType()) || sku.getProperties() == null ? "" : sku.getProperties().stream()
                            .map(p -> p.getPropertyId() + ":" + p.getValueId()).sorted().collect(Collectors.joining(","));
                    String sourceSku = mapping.get(signature);
                    if (sourceSku != null) sku.setPicUrl(assets.skuImages().getOrDefault(sourceSku, form.getPicUrl()));
                }
            }
            if (form.getCategoryId() == null) form.setCategoryId(catalog.resolveCategory(items, productOptions, form.getPicUrl(), issues));
            // Creator-confirmed draft values take precedence. The user can submit the edited draft after review.
            issues.add("已保留手动修改并补充缺失资料，请核对草稿后建为下架商品");
        } else {
            var prepared = catalog.prepare(items, productOptions, assets);
            form = prepared.form();
            mapping = prepared.sourceByProperties();
            issues.addAll(prepared.issues());
        }
        form.setMerchantId(c.merchantId);
        if (!Boolean.TRUE.equals(edited) || form.getBrandId() == null || !c.options.products().isEmpty()) {
            form.setBrandId(c.brandId);
        }
        if (!c.options.products().isEmpty()) {
            form.setDeliveryTypes(productOptions.deliveryTypes());
            form.setDeliveryTemplateId(productOptions.deliveryTemplateId());
        }
        validator.validate(form).forEach(v -> issues.add(v.getMessage()));
        batches.storeMigrationDraft(c.batch, c.product, form, mapping);
        boolean ready = issues.isEmpty();
        db.update("""
                UPDATE product_yz_migration_task SET image_count=?, issues=?,state=? WHERE batch_id=? AND product_key=? AND attempt=?
                """, assets.imageCount(), encodeIssues(issues), ready ? "RUNNING" : "DRAFT", c.batch.toString(), c.product, c.attempt);
        return ready;
    }

    private void checkPermissions() {
        if (!permissions.hasPermission("product:youzan:import") || !permissions.hasPermission("product:spu:create")) {
            throw new AccessDeniedException("导入或商品建档权限已撤销");
        }
    }

    // Lock batch before task, matching both manual draft edits and final SPU binding.
    private boolean owns(Claim c) {
        batches.checkBatchOwner(c.batch, true);
        return !db.queryForList("""
                SELECT product_key FROM product_yz_migration_task WHERE batch_id=? AND product_key=? AND state='RUNNING' AND attempt=? FOR UPDATE
                """, String.class, c.batch.toString(), c.product, c.attempt).isEmpty();
    }

    private String encodeIssues(Collection<String> issues) {
        try { return json.writeValueAsString(issues); }
        catch (java.io.IOException ex) { throw new IllegalStateException(ex); }
    }

    @FunctionalInterface
    private interface Step<T> { T execute() throws Exception; }

    private <T> T transaction(Step<T> step) {
        var tx = new TransactionTemplate(transactionManager);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        return tx.execute(status -> {
            try { return step.execute(); }
            catch (RuntimeException ex) { throw ex; }
            catch (Exception ex) { throw new IllegalStateException(ex); }
        });
    }
}
