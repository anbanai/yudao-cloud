package cn.iocoder.yudao.module.trade.dal.mysql.order;

import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.MPJLambdaWrapperX;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.AppTradeOrderPageReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderTypeEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Mapper
public interface TradeOrderMapper extends BaseMapperX<TradeOrderDO> {

    // Legacy items follow the parent order. Split orders use their own fulfillment status.
    String PENDING_SHIPMENT_ORDER_IDS = """
            SELECT i.order_id FROM trade_order_item i
            LEFT JOIN trade_order_sub s ON s.id = i.sub_order_id AND s.deleted = FALSE
            WHERE i.deleted = FALSE AND COALESCE(i.after_sale_status, 0) = 0
              AND (i.sub_order_id IS NULL OR s.status = 10)
            """;

    String PENDING_COMMENT_ORDER_IDS = """
            SELECT i.order_id FROM trade_order_item i
            WHERE i.deleted = FALSE AND COALESCE(i.after_sale_status, 0) = 0
              AND COALESCE(i.comment_status, FALSE) = FALSE
            """;

    default int updateByIdAndStatus(Long id, Integer status, TradeOrderDO update) {
        return update(update, new LambdaUpdateWrapper<TradeOrderDO>()
                .eq(TradeOrderDO::getId, id).eq(TradeOrderDO::getStatus, status));
    }

    default TradeOrderDO selectByIdAndUserId(Long id, Long userId) {
        return selectOne(TradeOrderDO::getId, id, TradeOrderDO::getUserId, userId);
    }

    // The member-facing logical delete only hides the order from the buyer. Admins still need
    // the original order as a transaction record, for example when opening its after-sale.
    @org.apache.ibatis.annotations.Select("SELECT * FROM trade_order WHERE id = #{id}")
    TradeOrderDO selectByIdIncludingDeleted(@org.apache.ibatis.annotations.Param("id") Long id);

    default TradeOrderDO selectByIdForUpdate(Long id) {
        return selectOne(new LambdaQueryWrapperX<TradeOrderDO>()
                .eq(TradeOrderDO::getId, id).last("FOR UPDATE"));
    }

    default PageResult<TradeOrderDO> selectPage(TradeOrderPageReqVO reqVO, Set<Long> userIds) {
        return selectPage(reqVO, new LambdaQueryWrapperX<TradeOrderDO>()
                .likeIfPresent(TradeOrderDO::getNo, reqVO.getNo())
                .likeIfPresent(TradeOrderDO::getReceiverMobile, reqVO.getReceiverMobile())
                .eq(reqVO.getUserId() != null, TradeOrderDO::getUserId, reqVO.getUserId())
                .eqIfPresent(TradeOrderDO::getDeliveryType, reqVO.getDeliveryType())
                .inIfPresent(TradeOrderDO::getUserId, userIds)
                .eqIfPresent(TradeOrderDO::getType, reqVO.getType())
                .eqIfPresent(TradeOrderDO::getStatus, reqVO.getStatus())
                .eqIfPresent(TradeOrderDO::getPayChannelCode, reqVO.getPayChannelCode())
                .eqIfPresent(TradeOrderDO::getTerminal, reqVO.getTerminal())
                .eqIfPresent(TradeOrderDO::getLogisticsId, reqVO.getLogisticsId())
                .inIfPresent(TradeOrderDO::getPickUpStoreId, reqVO.getPickUpStoreIds())
                .likeIfPresent(TradeOrderDO::getPickUpVerifyCode, reqVO.getPickUpVerifyCode())
                .betweenIfPresent(TradeOrderDO::getCreateTime, reqVO.getCreateTime())
                .apply(hasFulfillmentFilter(reqVO), fulfillmentFilterSql("trade_order", reqVO),
                        reqVO.getMerchantId(), reqVO.getShippingCardId(),
                        cn.hutool.core.util.StrUtil.isBlank(reqVO.getMerchantName()) ? null : "%" + reqVO.getMerchantName() + "%")
                .apply(cn.hutool.core.util.StrUtil.isNotBlank(reqVO.getProductName()),
                        productFilterSql("trade_order", reqVO), productFilterParams(reqVO))
                .apply(cn.hutool.core.util.StrUtil.isNotBlank(reqVO.getLogisticsNo()),
                        "(trade_order.logistics_no LIKE {0} OR EXISTS (SELECT 1 FROM trade_order_sub tos " +
                                "WHERE tos.order_id = trade_order.id AND tos.deleted = FALSE " +
                                "AND tos.logistics_no LIKE {0}))", "%" + reqVO.getLogisticsNo() + "%")
                .inSql(TradeOrderStatusEnum.isUndelivered(reqVO.getStatus()), TradeOrderDO::getId, PENDING_SHIPMENT_ORDER_IDS)
                .orderByDesc(TradeOrderDO::getId)
                .apply(cn.hutool.core.util.StrUtil.isNotBlank(reqVO.getSubNo()),
                        "EXISTS (SELECT 1 FROM trade_order_sub tos WHERE tos.order_id = trade_order.id " +
                                "AND tos.no LIKE {0})", "%" + reqVO.getSubNo() + "%"));
    }

    static boolean hasFulfillmentFilter(TradeOrderPageReqVO reqVO) {
        return reqVO.getMerchantId() != null || reqVO.getShippingCardId() != null
                || cn.hutool.core.util.StrUtil.isNotBlank(reqVO.getMerchantName());
    }

    static String productFilterSql(String orderAlias, TradeOrderPageReqVO reqVO) {
        String sql = "EXISTS (SELECT 1 FROM trade_order_item item WHERE item.order_id = " + orderAlias
                + ".id AND item.deleted = FALSE AND item.spu_name LIKE " + (hasFulfillmentFilter(reqVO) ? "{3}" : "{0}");
        if (hasFulfillmentFilter(reqVO)) {
            sql += " AND EXISTS (SELECT 1 FROM trade_order_sub sub WHERE sub.id = item.sub_order_id"
                    + " AND sub.order_id = " + orderAlias + ".id AND sub.deleted = FALSE"
                    + " AND ({0} IS NULL OR sub.merchant_id = {0})"
                    + " AND ({1} IS NULL OR sub.shipping_card_id = {1})"
                    + " AND ({2} IS NULL OR sub.merchant_name LIKE {2}))";
        }
        return sql + ")";
    }

    static Object[] productFilterParams(TradeOrderPageReqVO reqVO) {
        String productName = "%" + reqVO.getProductName() + "%";
        if (!hasFulfillmentFilter(reqVO)) {
            return new Object[]{productName};
        }
        return new Object[]{reqVO.getMerchantId(), reqVO.getShippingCardId(),
                cn.hutool.core.util.StrUtil.isBlank(reqVO.getMerchantName()) ? null : "%" + reqVO.getMerchantName() + "%",
                productName};
    }

    static String fulfillmentFilterSql(String orderAlias, TradeOrderPageReqVO reqVO) {
        String sql = "EXISTS (SELECT 1 FROM trade_order_sub sub WHERE sub.order_id = " + orderAlias
                + ".id AND sub.deleted = FALSE"
                + " AND ({0} IS NULL OR sub.merchant_id = {0})"
                + " AND ({1} IS NULL OR sub.shipping_card_id = {1})"
                + " AND ({2} IS NULL OR sub.merchant_name LIKE {2})";
        if (TradeOrderStatusEnum.isUndelivered(reqVO.getStatus())) {
            sql += " AND sub.status = 10 AND EXISTS (SELECT 1 FROM trade_order_item item"
                    + " WHERE item.sub_order_id = sub.id AND item.deleted = FALSE"
                    + " AND COALESCE(item.after_sale_status, 0) = 0)";
        }
        return sql + ")";
    }

    // TODO @疯狂：如果用 map 返回，要不这里直接用 TradeOrderSummaryRespVO 返回？也算合理，就当  sql 查询出这么个玩意~~
    default List<Map<String, Object>> selectOrderSummaryGroupByRefundStatus(TradeOrderPageReqVO reqVO, Set<Long> userIds) {
        return selectMaps(new MPJLambdaWrapperX<TradeOrderDO>()
                .selectAs(TradeOrderDO::getRefundStatus, TradeOrderDO::getRefundStatus)  // 售后状态
                .selectCount(TradeOrderDO::getId, "count") // 售后状态对应的数量
                .selectSum(TradeOrderDO::getPayPrice, "price")  // 售后状态对应的支付金额
                .selectSum(TradeOrderDO::getProductCount, "productCount") // 售后状态对应的商品数量
                .likeIfPresent(TradeOrderDO::getNo, reqVO.getNo())
                .likeIfPresent(TradeOrderDO::getReceiverMobile, reqVO.getReceiverMobile())
                .eq(reqVO.getUserId() != null, TradeOrderDO::getUserId, reqVO.getUserId())
                .eqIfPresent(TradeOrderDO::getDeliveryType, reqVO.getDeliveryType())
                .inIfPresent(TradeOrderDO::getUserId, userIds)
                .eqIfPresent(TradeOrderDO::getType, reqVO.getType())
                .eqIfPresent(TradeOrderDO::getStatus, reqVO.getStatus())
                .eqIfPresent(TradeOrderDO::getPayChannelCode, reqVO.getPayChannelCode())
                .eqIfPresent(TradeOrderDO::getTerminal, reqVO.getTerminal())
                .eqIfPresent(TradeOrderDO::getLogisticsId, reqVO.getLogisticsId())
                .inIfPresent(TradeOrderDO::getPickUpStoreId, reqVO.getPickUpStoreIds())
                .likeIfPresent(TradeOrderDO::getPickUpVerifyCode, reqVO.getPickUpVerifyCode())
                .betweenIfPresent(TradeOrderDO::getCreateTime, reqVO.getCreateTime())
                .apply(hasFulfillmentFilter(reqVO), fulfillmentFilterSql("t", reqVO),
                        reqVO.getMerchantId(), reqVO.getShippingCardId(),
                        cn.hutool.core.util.StrUtil.isBlank(reqVO.getMerchantName()) ? null : "%" + reqVO.getMerchantName() + "%")
                .apply(cn.hutool.core.util.StrUtil.isNotBlank(reqVO.getProductName()),
                        productFilterSql("t", reqVO), productFilterParams(reqVO))
                .apply(cn.hutool.core.util.StrUtil.isNotBlank(reqVO.getLogisticsNo()),
                        "(t.logistics_no LIKE {0} OR EXISTS (SELECT 1 FROM trade_order_sub tos " +
                                "WHERE tos.order_id = t.id AND tos.deleted = FALSE " +
                                "AND tos.logistics_no LIKE {0}))", "%" + reqVO.getLogisticsNo() + "%")
                .inSql(TradeOrderStatusEnum.isUndelivered(reqVO.getStatus()), TradeOrderDO::getId, PENDING_SHIPMENT_ORDER_IDS)
                .groupBy(TradeOrderDO::getRefundStatus) // 按售后状态分组
                .apply(cn.hutool.core.util.StrUtil.isNotBlank(reqVO.getSubNo()),
                        "EXISTS (SELECT 1 FROM trade_order_sub tos WHERE tos.order_id = t.id " +
                                "AND tos.no LIKE {0})", "%" + reqVO.getSubNo() + "%"));
    }

    default PageResult<TradeOrderDO> selectPage(AppTradeOrderPageReqVO reqVO, Long userId) {
        return selectPage(reqVO, new LambdaQueryWrapperX<TradeOrderDO>()
                .eq(TradeOrderDO::getUserId, userId)
                .eqIfPresent(TradeOrderDO::getStatus, reqVO.getStatus())
                .eqIfPresent(TradeOrderDO::getCommentStatus, reqVO.getCommentStatus())
                .inSql(TradeOrderStatusEnum.isUndelivered(reqVO.getStatus()), TradeOrderDO::getId, PENDING_SHIPMENT_ORDER_IDS)
                .inSql(TradeOrderStatusEnum.isCompleted(reqVO.getStatus()) && Boolean.FALSE.equals(reqVO.getCommentStatus()),
                        TradeOrderDO::getId, PENDING_COMMENT_ORDER_IDS)
                .orderByDesc(TradeOrderDO::getId)); // TODO 芋艿：未来不同的 status，不同的排序
    }

    default Long selectCountByUserIdAndStatus(Long userId, Integer status, Boolean commentStatus) {
        return selectCount(new LambdaQueryWrapperX<TradeOrderDO>()
                .eq(TradeOrderDO::getUserId, userId)
                .eqIfPresent(TradeOrderDO::getStatus, status)
                .eqIfPresent(TradeOrderDO::getCommentStatus, commentStatus)
                .inSql(TradeOrderStatusEnum.isUndelivered(status), TradeOrderDO::getId, PENDING_SHIPMENT_ORDER_IDS)
                .inSql(TradeOrderStatusEnum.isCompleted(status) && Boolean.FALSE.equals(commentStatus),
                        TradeOrderDO::getId, PENDING_COMMENT_ORDER_IDS));
    }

    @org.apache.ibatis.annotations.Select("SELECT status FROM trade_order WHERE id = #{id}")
    Integer selectCouponOrderStatus(@org.apache.ibatis.annotations.Param("id") Long id);

    // Logical deletion of an order does not restore newcomer eligibility; tenant interceptor still applies.
    @org.apache.ibatis.annotations.Select("SELECT COUNT(*) > 0 FROM trade_order WHERE user_id = #{userId}")
    boolean selectExistsByUserId(@org.apache.ibatis.annotations.Param("userId") Long userId);

    default TradeOrderDO selectOrderByIdAndUserId(Long orderId, Long loginUserId) {
        return selectOne(new LambdaQueryWrapperX<TradeOrderDO>()
                .eq(TradeOrderDO::getId, orderId)
                .eq(TradeOrderDO::getUserId, loginUserId));
    }

    default List<TradeOrderDO> selectListByStatusAndCreateTimeLt(Integer status, LocalDateTime createTime) {
        return selectList(new LambdaUpdateWrapper<TradeOrderDO>()
                .eq(TradeOrderDO::getStatus, status)
                .lt(TradeOrderDO::getCreateTime, createTime));
    }

    default List<TradeOrderDO> selectListByStatusAndDeliveryTimeLt(Integer status, LocalDateTime deliveryTime) {
        return selectList(new LambdaUpdateWrapper<TradeOrderDO>()
                .eq(TradeOrderDO::getStatus, status)
                .lt(TradeOrderDO::getDeliveryTime, deliveryTime));
    }

    default List<TradeOrderDO> selectListByStatusAndReceiveTimeLt(Integer status, LocalDateTime receive,
                                                                  Boolean commentStatus) {
        return selectList(new LambdaUpdateWrapper<TradeOrderDO>()
                .eq(TradeOrderDO::getStatus, status)
                .lt(TradeOrderDO::getReceiveTime, receive)
                .eq(TradeOrderDO::getCommentStatus, commentStatus));
    }

    default List<TradeOrderDO> selectListByUserIdAndActivityId(Long userId, Long activityId, TradeOrderTypeEnum type) {
        LambdaQueryWrapperX<TradeOrderDO> queryWrapperX = new LambdaQueryWrapperX<>();
        queryWrapperX.eq(TradeOrderDO::getUserId, userId);
        if (TradeOrderTypeEnum.isSeckill(type.getType())) {
            queryWrapperX.eq(TradeOrderDO::getSeckillActivityId, activityId);
        }
        if (TradeOrderTypeEnum.isBargain(type.getType())) {
            queryWrapperX.eq(TradeOrderDO::getBargainActivityId, activityId);
        }
        if (TradeOrderTypeEnum.isCombination(type.getType())) {
            queryWrapperX.eq(TradeOrderDO::getCombinationActivityId, activityId);
        }
        if (TradeOrderTypeEnum.isPoint(type.getType())) {
            queryWrapperX.eq(TradeOrderDO::getPointActivityId, activityId);
        }
        return selectList(queryWrapperX);
    }

    default TradeOrderDO selectOneByPickUpVerifyCode(String pickUpVerifyCode) {
        return selectOne(TradeOrderDO::getPickUpVerifyCode, pickUpVerifyCode);
    }

    default TradeOrderDO selectByUserIdAndCombinationActivityIdAndStatus(Long userId, Long combinationActivityId, Integer status) {
        return selectOne(new LambdaQueryWrapperX<TradeOrderDO>()
                .eq(TradeOrderDO::getUserId, userId)
                .eq(TradeOrderDO::getStatus, status)
                .eq(TradeOrderDO::getCombinationActivityId, combinationActivityId)
        );
    }

}
