package cn.iocoder.yudao.module.promotion.dal.mysql.coupon;

import cn.hutool.core.collection.CollUtil;
import cn.iocoder.yudao.framework.common.enums.CommonStatusEnum;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.framework.mybatis.core.util.MyBatisUtils;
import cn.iocoder.yudao.module.promotion.controller.admin.coupon.vo.template.CouponTemplatePageReqVO;
import cn.iocoder.yudao.module.promotion.dal.dataobject.coupon.CouponTemplateDO;
import cn.iocoder.yudao.module.promotion.enums.common.PromotionProductScopeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponGeneralProductScopeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTakeTypeEnum;
import cn.iocoder.yudao.module.promotion.enums.coupon.CouponTemplateValidityTypeEnum;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

/**
 * 优惠劵模板 Mapper
 *
 * @author 芋道源码
 */
@Mapper
public interface CouponTemplateMapper extends BaseMapperX<CouponTemplateDO> {

    default PageResult<CouponTemplateDO> selectPage(CouponTemplatePageReqVO reqVO) {
        // 构建可领取的查询条件
        Consumer<LambdaQueryWrapper<CouponTemplateDO>> canTakeConsumer = buildCanTakeQueryConsumer(reqVO.getCanTakeTypes());
        // 执行分页查询
        return selectPage(reqVO, new LambdaQueryWrapperX<CouponTemplateDO>()
                .likeIfPresent(CouponTemplateDO::getName, reqVO.getName())
                .eqIfPresent(CouponTemplateDO::getStatus, reqVO.getStatus())
                .eqIfPresent(CouponTemplateDO::getNewcomerOnly, reqVO.getNewcomerOnly())
                .eqIfPresent(CouponTemplateDO::getDiscountType, reqVO.getDiscountType())
                .betweenIfPresent(CouponTemplateDO::getCreateTime, reqVO.getCreateTime())
                .eqIfPresent(CouponTemplateDO::getProductScope, reqVO.getProductScope())
                .and(reqVO.getProductScopeValue() != null, productScopeFilter(reqVO.getProductScope(), reqVO.getProductScopeValue()))
                .and(canTakeConsumer != null, canTakeConsumer)
                .eq(Boolean.TRUE.equals(reqVO.getNewcomerZone()), CouponTemplateDO::getStatus,
                        CommonStatusEnum.ENABLE.getStatus())
                .in(Boolean.TRUE.equals(reqVO.getNewcomerZone()), CouponTemplateDO::getTakeType,
                        List.of(CouponTakeTypeEnum.ARRAYS))
                .orderByDesc(CouponTemplateDO::getId));
    }

    default int updateTakeCount(Long id, Integer incrCount) {
        LambdaUpdateWrapper<CouponTemplateDO> updateWrapper = new LambdaUpdateWrapper<CouponTemplateDO>()
                .eq(CouponTemplateDO::getId, id)
                .setSql("take_count = take_count + " + incrCount);
        // 增加已领取的数量（incrCount 为正数），需要考虑发放数量 totalCount 的限制
        if (incrCount > 0) {
            updateWrapper.and(i -> i.apply("take_count + {0} <= total_count", incrCount)
                    .or().eq(CouponTemplateDO::getTotalCount, CouponTemplateDO.TOTAL_COUNT_MAX));
        }
        return update(updateWrapper);
    }

    default List<CouponTemplateDO> selectListByTakeType(Integer takeType) {
        return selectList(new LambdaQueryWrapperX<CouponTemplateDO>()
                .eq(CouponTemplateDO::getTakeType, takeType)
                .eq(CouponTemplateDO::getStatus, CommonStatusEnum.ENABLE.getStatus())
                .and(w -> w.eq(CouponTemplateDO::getValidityType, CouponTemplateValidityTypeEnum.TERM.getType())
                        .or(ww -> ww.eq(CouponTemplateDO::getValidityType, CouponTemplateValidityTypeEnum.DATE.getType())
                                .gt(CouponTemplateDO::getValidEndTime, LocalDateTime.now()))));
    }

    default List<CouponTemplateDO> selectList(List<Integer> canTakeTypes, Integer productScope, Long productScopeValue, Integer count) {
        // 构建可领取的查询条件
        Consumer<LambdaQueryWrapper<CouponTemplateDO>> canTakeConsumer = buildCanTakeQueryConsumer(canTakeTypes);
        return selectList(new LambdaQueryWrapperX<CouponTemplateDO>()
                .eqIfPresent(CouponTemplateDO::getProductScope, productScope)
                .and(productScopeValue != null, productScopeFilter(productScope, productScopeValue))
                .and(canTakeConsumer != null, canTakeConsumer)
                .last(" LIMIT " + count)
                .orderByDesc(CouponTemplateDO::getId));
    }

    // 在分页和 LIMIT 前筛选，避免不适用的通用券占用名额。
    private static Consumer<LambdaQueryWrapper<CouponTemplateDO>> productScopeFilter(Integer scope, Long value) {
        return query -> {
            String contains = MyBatisUtils.findInSet("product_scope_values");
            if (!PromotionProductScopeEnum.isAll(scope)) {
                query.apply(contains, value);
                return;
            }
            query.eq(CouponTemplateDO::getGeneralProductScope, CouponGeneralProductScopeEnum.ALL.getScope())
                    .or(w -> w.eq(CouponTemplateDO::getGeneralProductScope, CouponGeneralProductScopeEnum.INCLUDE.getScope())
                            .apply(contains, value))
                    .or(w -> w.eq(CouponTemplateDO::getGeneralProductScope, CouponGeneralProductScopeEnum.EXCLUDE.getScope())
                            .ne(CouponTemplateDO::getProductScopeValues, List.of())
                            .apply("NOT (" + contains + ")", value));
        };
    }

    default List<CouponTemplateDO> selectDirectClaimableByIds(Collection<Long> ids) {
        if (CollUtil.isEmpty(ids)) return List.of();
        return selectList(new LambdaQueryWrapperX<CouponTemplateDO>().in(CouponTemplateDO::getId, ids)
                .and(buildCanTakeQueryConsumer(List.of(CouponTakeTypeEnum.USER.getType()))));
    }

    static Consumer<LambdaQueryWrapper<CouponTemplateDO>> buildCanTakeQueryConsumer(List<Integer> canTakeTypes) {
        Consumer<LambdaQueryWrapper<CouponTemplateDO>> canTakeConsumer = null;
        if (CollUtil.isNotEmpty(canTakeTypes)) {
            canTakeConsumer = w ->
                    w.eq(CouponTemplateDO::getStatus, CommonStatusEnum.ENABLE.getStatus()) // 1. 状态为可用的
                            .in(CouponTemplateDO::getTakeType, canTakeTypes) // 2. 领取方式一致
                            .and(ww -> ww.gt(CouponTemplateDO::getValidEndTime, LocalDateTime.now())  // 3.1 未过期
                                    .or().eq(CouponTemplateDO::getValidityType, CouponTemplateValidityTypeEnum.TERM.getType())) // 3.2 领取之后
                            .apply(" (take_count < total_count OR total_count = " + CouponTemplateDO.TOTAL_COUNT_MAX + ")"); // 4. 剩余数量大于 0，或者无限领取
        }
        return canTakeConsumer;
    }

}
