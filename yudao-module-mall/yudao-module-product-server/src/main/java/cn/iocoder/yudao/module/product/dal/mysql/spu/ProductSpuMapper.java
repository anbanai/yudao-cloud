package cn.iocoder.yudao.module.product.dal.mysql.spu;

import static cn.iocoder.yudao.module.product.dal.mysql.merchant.ProductMerchantMapper.SELLER_PREDICATE;

import cn.hutool.core.util.ObjectUtil;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.framework.mybatis.core.type.IntegerListTypeHandler;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.framework.tenant.core.util.TenantUtils;
import cn.iocoder.yudao.module.product.controller.admin.spu.vo.ProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.controller.app.spu.vo.AppProductSpuPageReqVO;
import cn.iocoder.yudao.module.product.dal.dataobject.spu.ProductSpuDO;
import cn.iocoder.yudao.module.product.enums.ProductConstants;
import cn.iocoder.yudao.module.product.enums.spu.ProductSpuStatusEnum;
import cn.iocoder.yudao.module.product.enums.merchant.ProductMerchantStatusEnum;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.*;
import org.springframework.util.StringUtils;

import java.util.Collection;
import java.util.List;
import java.util.Set;

@Mapper
public interface ProductSpuMapper extends BaseMapperX<ProductSpuDO> {

    @lombok.Data
    class TemplateUsage {
        private Long templateId;
        private Long count;
    }

    @Select({"<script>SELECT delivery_template_id AS templateId, COUNT(*) AS count FROM product_spu",
            "WHERE deleted = 0 AND delivery_template_id IN",
            "<foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>",
            "GROUP BY delivery_template_id</script>"})
    java.util.List<TemplateUsage> countByTemplateIds(@Param("ids") java.util.Collection<Long> ids);

    /** 保存商品表单，可清空选填价格。首次绑定商家时校验归属。 */
    default int updateProduct(ProductSpuDO spu, boolean requireUnboundMerchant) {
        return update(spu, new LambdaUpdateWrapper<ProductSpuDO>()
                .eq(ProductSpuDO::getId, spu.getId())
                .isNull(requireUnboundMerchant, ProductSpuDO::getMerchantId)
                .set(spu.getDeliveryTemplateId() == null, ProductSpuDO::getDeliveryTemplateId, null)
                .set(spu.getMarketPrice() == null, ProductSpuDO::getMarketPrice, null)
                .set(spu.getCostPrice() == null, ProductSpuDO::getCostPrice, null));
    }

    /**
     * 查询商品 SPU（包含已删除）
     * 注意：使用 @Results 手动指定 typeHandler，否则 @Select 不会应用 autoResultMap，sliderPicUrls，deliveryTypes 字段无法解析 JSON
     */
    @Select("SELECT * FROM product_spu WHERE id = #{id}")
    @Results({
            @Result(column = "slider_pic_urls", property = "sliderPicUrls", typeHandler = JacksonTypeHandler.class),
            @Result(column = "delivery_types", property = "deliveryTypes", typeHandler = IntegerListTypeHandler.class),
            @Result(column = "marketing_config", property = "marketingConfig", typeHandler = JacksonTypeHandler.class),
    })
    ProductSpuDO selectByIdIncludeDeleted(@Param("id") Long id);

    /**
     * 获取商品 SPU 分页列表数据
     *
     * @param reqVO       分页请求参数
     * @param categoryIds 分类编号集合，包含子分类
     * @return 商品 SPU 分页列表数据
     */
    default PageResult<ProductSpuDO> selectPage(ProductSpuPageReqVO reqVO, Set<Long> categoryIds) {
        Integer tabType = reqVO.getTabType();
        LambdaQueryWrapperX<ProductSpuDO> queryWrapper = new LambdaQueryWrapperX<ProductSpuDO>()
                .likeIfPresent(ProductSpuDO::getName, reqVO.getName())
                .eqIfPresent(ProductSpuDO::getMerchantId, reqVO.getMerchantId())
                .eqIfPresent(ProductSpuDO::getDeliveryTemplateId, reqVO.getDeliveryTemplateId())
                .eqIfPresent(ProductSpuDO::getMemberShopEnabled, reqVO.getMemberShopEnabled())
                .inIfPresent(ProductSpuDO::getCategoryId, categoryIds)
                .betweenIfPresent(ProductSpuDO::getCreateTime, reqVO.getCreateTime());
        appendGroupQuery(queryWrapper, reqVO.getGroupIds(), reqVO.getUngrouped());
        appendTabQuery(tabType, queryWrapper);
        appendAdminSortQuery(queryWrapper, reqVO.getSortField(), reqVO.getSortAsc());
        return selectPage(reqVO, queryWrapper);
    }

    /**
     * 查询触发警戒库存的 SPU 数量
     *
     * @return 触发警戒库存的 SPU 数量
     */
    default Long selectCount() {
        LambdaQueryWrapperX<ProductSpuDO> queryWrapper = new LambdaQueryWrapperX<>();
        // 库存小于等于警戒库存
        queryWrapper.le(ProductSpuDO::getStock, ProductConstants.ALERT_STOCK)
                // 如果库存触发警戒库存且状态为回收站的话则不计入触发警戒库存的个数
                .notIn(ProductSpuDO::getStatus, ProductSpuStatusEnum.RECYCLE.getStatus());
        return selectCount(queryWrapper);
    }

    /**
     * 获得商品 SPU 分页，提供给用户 App 使用
     */
    default PageResult<ProductSpuDO> selectPage(AppProductSpuPageReqVO pageReqVO, Set<Long> categoryIds) {
        return TenantUtils.executeIgnore(() -> {
            LambdaQueryWrapperX<ProductSpuDO> query = new LambdaQueryWrapperX<ProductSpuDO>()
                    // 分类
                    .inIfPresent(ProductSpuDO::getCategoryId, categoryIds);
            if (Boolean.TRUE.equals(pageReqVO.getHomeSearch())) {
                query.and(StringUtils.hasText(pageReqVO.getKeyword()), keyword -> keyword
                        .like(ProductSpuDO::getName, pageReqVO.getKeyword())
                        .or().like(ProductSpuDO::getIntroduction, pageReqVO.getKeyword())
                        .or().like(ProductSpuDO::getKeyword, pageReqVO.getKeyword()));
            } else {
                query.likeIfPresent(ProductSpuDO::getName, pageReqVO.getKeyword());
            }
            // 上架状态 且有库存
            query.eq(ProductSpuDO::getStatus, ProductSpuStatusEnum.ENABLE.getStatus());
            if (Boolean.TRUE.equals(pageReqVO.getMemberShop())) {
                query.and(memberShopQuery -> memberShopQuery
                        .eq(ProductSpuDO::getMemberShopEnabled, true)
                        .or()
                        .eq(ProductSpuDO::getMemberPriceEnabled, true));
            }
            Long tenantId = TenantContextHolder.getRequiredTenantId();
            // 此查询显式限定全局商品和当前租户商品，避免租户插件只保留当前租户。
            query.apply("product_spu.tenant_id IN (0, {0})", tenantId);
            // 商家未通过审核、冻结或处于资料复审时，不向商城用户展示其商品。
            query.apply("merchant_id IN (SELECT id FROM product_merchant WHERE " + SELLER_PREDICATE + " AND tenant_id IN (0, {0}) "
                            + "AND status = {1} AND deleted = {2})",
                    tenantId, ProductMerchantStatusEnum.APPROVED.getStatus(), false);
            appendGroupQuery(query, pageReqVO.getGroupIds(), null);

            appendSortQuery(query, pageReqVO.getSortField(), pageReqVO.getSortAsc());
            return selectPage(pageReqVO, query);
        });
    }

    default java.util.List<ProductSpuDO> selectAvailableByIds(java.util.Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        return TenantUtils.executeIgnore(() -> selectList(availableSpuQuery().in(ProductSpuDO::getId, ids)));
    }

    /** 在销量排序和分页前应用可售条件、库存和排除名单。 */
    default List<ProductSpuDO> selectTopAvailableBySales(Collection<Long> excludedSpuIds, int limit) {
        if (excludedSpuIds == null || excludedSpuIds.isEmpty()) {
            return List.of();
        }
        return TenantUtils.executeIgnore(() -> selectList(new Page<>(1, limit, false), availableSpuQuery()
                .notIn(ProductSpuDO::getId, excludedSpuIds)
                .gt(ProductSpuDO::getStock, 0)
                .orderByDesc(ProductSpuDO::getSalesCount)
                .orderByDesc(ProductSpuDO::getSort)
                .orderByDesc(ProductSpuDO::getId)));
    }

    private static LambdaQueryWrapperX<ProductSpuDO> availableSpuQuery() {
        Long tenantId = TenantContextHolder.getRequiredTenantId();
        LambdaQueryWrapperX<ProductSpuDO> query = new LambdaQueryWrapperX<>();
        query.eq(ProductSpuDO::getStatus, ProductSpuStatusEnum.ENABLE.getStatus())
                .apply("product_spu.tenant_id IN (0, {0})", tenantId)
                .apply("merchant_id IN (SELECT id FROM product_merchant WHERE " + SELLER_PREDICATE + " AND tenant_id IN (0, {0}) "
                                + "AND status = {1} AND deleted = {2})",
                        tenantId, ProductMerchantStatusEnum.APPROVED.getStatus(), false);
        return query;
    }

    /**
     * 查询交易校验使用的 SPU，保留状态和商家状态校验的错误语义，
     * 但显式限定平台全局租户与当前租户范围。
     */
    default java.util.List<ProductSpuDO> selectByIdsInTenantScope(java.util.Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        return TenantUtils.executeIgnore(() -> selectList(new LambdaQueryWrapperX<ProductSpuDO>()
                .in(ProductSpuDO::getId, ids)
                .apply("product_spu.tenant_id IN (0, {0})", TenantContextHolder.getRequiredTenantId())));
    }

    /**
     * 查询商城详情使用的商品，显式允许平台全局租户和当前租户。
     */
    default ProductSpuDO selectAvailableById(Long id) {
        java.util.List<ProductSpuDO> list = selectAvailableByIds(java.util.Collections.singleton(id));
        return list.isEmpty() ? null : list.get(0);
    }

    default java.util.List<ProductSpuDO> selectListByStatusAndMerchantId(Integer status, Long merchantId) {
        return selectList(new LambdaQueryWrapperX<ProductSpuDO>()
                .eq(ProductSpuDO::getStatus, status)
                .eq(ProductSpuDO::getMerchantId, merchantId)
                .orderByDesc(ProductSpuDO::getSort).orderByDesc(ProductSpuDO::getId));
    }

    static void appendAdminSortQuery(LambdaQueryWrapperX<ProductSpuDO> query, String sortField, Boolean sortAsc) {
        if (ProductSpuPageReqVO.SORT_FIELD_ACTUAL_SALES_COUNT.equals(sortField)) {
            query.orderBy(true, Boolean.TRUE.equals(sortAsc), ProductSpuDO::getSalesCount)
                    .orderByDesc(ProductSpuDO::getSort).orderByDesc(ProductSpuDO::getId);
        } else {
            appendSortQuery(query, sortField, sortAsc);
        }
    }

    static void appendSortQuery(LambdaQueryWrapperX<ProductSpuDO> query, String sortField, Boolean sortAsc) {
        boolean asc = Boolean.TRUE.equals(sortAsc);
        if (AppProductSpuPageReqVO.SORT_FIELD_SALES_COUNT.equals(sortField)) {
            query.last(String.format("ORDER BY (sales_count + virtual_sales_count) %s, sort DESC, id DESC",
                    asc ? "ASC" : "DESC"));
        } else if (AppProductSpuPageReqVO.SORT_FIELD_PRICE.equals(sortField)) {
            query.orderBy(true, asc, ProductSpuDO::getPrice)
                    .orderByDesc(ProductSpuDO::getSort).orderByDesc(ProductSpuDO::getId);
        } else if (AppProductSpuPageReqVO.SORT_FIELD_CREATE_TIME.equals(sortField)) {
            query.orderBy(true, asc, ProductSpuDO::getCreateTime)
                    .orderByDesc(ProductSpuDO::getSort).orderByDesc(ProductSpuDO::getId);
        } else {
            query.orderByDesc(ProductSpuDO::getSort).orderByDesc(ProductSpuDO::getId);
        }
    }

    /**
     * 更新商品 SPU 库存
     *
     * @param id        商品 SPU 编号
     * @param incrCount 增加的库存数量
     */
    default void updateStock(Long id, Integer incrCount) {
        // 拼接 SQL
        if (incrCount == 0) {
            return;
        }
        String sql;
        if (incrCount > 0) {
            sql = " stock = stock + " + incrCount + ", sales_count = sales_count - " + incrCount;
        } else {
            sql = " stock = stock - " + Math.abs(incrCount) + ", sales_count = sales_count + " + Math.abs(incrCount);
        }
        // 执行更新，交易可能处理平台全局商品，因此显式允许平台全局与当前租户。
        TenantUtils.executeIgnore(() -> {
            LambdaUpdateWrapper<ProductSpuDO> updateWrapper = new LambdaUpdateWrapper<ProductSpuDO>()
                    .setSql(sql)
                    .eq(ProductSpuDO::getId, id)
                    .apply("product_spu.tenant_id IN (0, {0})", TenantContextHolder.getRequiredTenantId());
            update(null, updateWrapper);
        });
    }

    /**
     * PolarDB 热点行优化：更新 SPU 库存（增加）。
     *
     * @param id        SPU 编号
     * @param incrCount 增加库存数量（正数）
     * @return 更新条数
     */
    @Update("UPDATE /*+ COMMIT_ON_SUCCESS ROLLBACK_ON_FAIL */ product_spu "
            + "SET stock = stock + #{incrCount}, sales_count = sales_count - #{incrCount} "
            + "WHERE id = #{id} AND tenant_id IN (0, #{tenantId})")
    int updateStockIncrHotspot(@Param("id") Long id, @Param("incrCount") Integer incrCount,
                               @Param("tenantId") Long tenantId);

    /**
     * PolarDB 热点行优化：更新 SPU 库存（减少）。
     *
     * @param id    SPU 编号
     * @param count 减少库存数量（正数）
     * @return 更新条数
     */
    @Update("UPDATE /*+ COMMIT_ON_SUCCESS ROLLBACK_ON_FAIL */ product_spu "
            + "SET stock = stock - #{count}, sales_count = sales_count + #{count} "
            + "WHERE id = #{id} AND tenant_id IN (0, #{tenantId})")
    int updateStockDecrHotspot(@Param("id") Long id, @Param("count") Integer count,
                               @Param("tenantId") Long tenantId);

    /**
     * 添加后台 Tab 选项的查询条件
     *
     * @param tabType 标签类型
     * @param query   查询条件
     */
    static void appendTabQuery(Integer tabType, LambdaQueryWrapperX<ProductSpuDO> query) {
        // 出售中商品
        if (ObjectUtil.equals(ProductSpuPageReqVO.FOR_SALE, tabType)) {
            query.eqIfPresent(ProductSpuDO::getStatus, ProductSpuStatusEnum.ENABLE.getStatus());
        }
        // 仓储中商品
        if (ObjectUtil.equals(ProductSpuPageReqVO.IN_WAREHOUSE, tabType)) {
            query.eqIfPresent(ProductSpuDO::getStatus, ProductSpuStatusEnum.DISABLE.getStatus());
        }
        // 已售空商品
        if (ObjectUtil.equals(ProductSpuPageReqVO.SOLD_OUT, tabType)) {
            query.eqIfPresent(ProductSpuDO::getStock, 0);
        }
        // 警戒库存
        if (ObjectUtil.equals(ProductSpuPageReqVO.ALERT_STOCK, tabType)) {
            query.le(ProductSpuDO::getStock, ProductConstants.ALERT_STOCK)
                    // 如果库存触发警戒库存且状态为回收站的话则不在警戒库存列表展示
                    .notIn(ProductSpuDO::getStatus, ProductSpuStatusEnum.RECYCLE.getStatus());
        }
        // 回收站
        if (ObjectUtil.equals(ProductSpuPageReqVO.RECYCLE_BIN, tabType)) {
            query.eqIfPresent(ProductSpuDO::getStatus, ProductSpuStatusEnum.RECYCLE.getStatus());
        }
    }

    /**
     * 按筛选条件 + Tab 统计商品 SPU 数量（用于带筛选的 tab count）
     *
     * @param reqVO       筛选条件（name/categoryId/createTime）
     * @param tabType     Tab 标签类型
     * @param categoryIds 分类编号集合，包含子分类
     * @return 数量
     */
    default Long selectCountByTab(ProductSpuPageReqVO reqVO, Integer tabType, Set<Long> categoryIds) {
        LambdaQueryWrapperX<ProductSpuDO> queryWrapper = new LambdaQueryWrapperX<ProductSpuDO>()
                .likeIfPresent(ProductSpuDO::getName, reqVO.getName())
                .eqIfPresent(ProductSpuDO::getMerchantId, reqVO.getMerchantId())
                .eqIfPresent(ProductSpuDO::getDeliveryTemplateId, reqVO.getDeliveryTemplateId())
                .inIfPresent(ProductSpuDO::getCategoryId, categoryIds)
                .betweenIfPresent(ProductSpuDO::getCreateTime, reqVO.getCreateTime());
        appendGroupQuery(queryWrapper, reqVO.getGroupIds(), reqVO.getUngrouped());
        appendTabQuery(tabType, queryWrapper);
        return selectCount(queryWrapper);
    }

    static void appendGroupQuery(LambdaQueryWrapperX<ProductSpuDO> query, java.util.List<Long> groupIds, Boolean ungrouped) {
        Long tenantId = cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder.getRequiredTenantId();
        if (Boolean.TRUE.equals(ungrouped)) {
            query.notInSql(ProductSpuDO::getId, "SELECT spu_id FROM product_group_spu WHERE tenant_id=" + tenantId + " AND deleted=b'0'");
        } else if (groupIds != null && !groupIds.isEmpty()) {
            String ids = groupIds.stream().filter(java.util.Objects::nonNull).filter(id -> id > 0)
                    .distinct().map(String::valueOf).collect(java.util.stream.Collectors.joining(","));
            if (!ids.isEmpty()) query.inSql(ProductSpuDO::getId,
                    "SELECT spu_id FROM product_group_spu WHERE tenant_id=" + tenantId + " AND deleted=b'0' AND group_id IN (" + ids + ")");
        }
    }

    /**
     * 更新商品 SPU 浏览量
     *
     * @param id        商品 SPU 编号
     * @param incrCount 增加的数量
     */
    default void updateBrowseCount(Long id, int incrCount) {
        TenantUtils.executeIgnore(() -> {
            LambdaUpdateWrapper<ProductSpuDO> updateWrapper = new LambdaUpdateWrapper<ProductSpuDO>()
                    .setSql(" browse_count = browse_count +" + incrCount)
                    .eq(ProductSpuDO::getId, id)
                    .apply("product_spu.tenant_id IN (0, {0})", TenantContextHolder.getRequiredTenantId());
            update(null, updateWrapper);
        });
    }

}
