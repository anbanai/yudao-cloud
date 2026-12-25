package cn.iocoder.yudao.module.trade.dal.mysql.order;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.framework.common.pojo.PageResult;
import cn.iocoder.yudao.module.trade.controller.merchant.order.vo.MerchantOrderPageReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import org.apache.ibatis.annotations.Mapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import java.util.Collection;
import java.util.List;

@Mapper
public interface TradeOrderSubMapper extends BaseMapperX<TradeOrderSubDO> {
    /** 只读取筛选所需的历史快照，不加载月结卡号和寄件人资料。 */
    default List<TradeOrderSubDO> selectFilterOptions() {
        return selectList(new QueryWrapper<TradeOrderSubDO>()
                .select("merchant_id", "merchant_name", "shipping_card_id", "shipping_card_name", "sender_city", "MAX(id) AS id")
                .groupBy("merchant_id", "merchant_name", "shipping_card_id", "shipping_card_name", "sender_city")
                .orderByDesc("id"));
    }

    default PageResult<TradeOrderSubDO> selectPageByMerchantId(MerchantOrderPageReqVO reqVO, Long merchantId) {
        return selectPage(reqVO, new LambdaQueryWrapperX<TradeOrderSubDO>()
                .eq(TradeOrderSubDO::getMerchantId, merchantId)
                .likeIfPresent(TradeOrderSubDO::getNo, reqVO.getNo())
                .eqIfPresent(TradeOrderSubDO::getStatus, reqVO.getStatus())
                .betweenIfPresent(TradeOrderSubDO::getCreateTime, reqVO.getCreateTime())
                .orderByDesc(TradeOrderSubDO::getId));
    }

    default TradeOrderSubDO selectByIdAndMerchantId(Long id, Long merchantId) {
        return selectOne(TradeOrderSubDO::getId, id, TradeOrderSubDO::getMerchantId, merchantId);
    }

    default List<TradeOrderSubDO> selectListByOrderId(Long orderId) {
        return selectList(TradeOrderSubDO::getOrderId, orderId);
    }

    default List<TradeOrderSubDO> selectListByOrderIds(Collection<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return List.of();
        }
        // 使用实际存在的列，兼容尚未添加 buyer_remark 的旧库。
        return selectList(new QueryWrapper<TradeOrderSubDO>().select("*").lambda()
                .in(TradeOrderSubDO::getOrderId, orderIds).orderByAsc(TradeOrderSubDO::getId));
    }

    default List<TradeOrderSubDO> selectStatusesByIds(Collection<Long> ids) {
        return selectList(new LambdaQueryWrapperX<TradeOrderSubDO>()
                .select(TradeOrderSubDO::getId, TradeOrderSubDO::getStatus)
                .in(TradeOrderSubDO::getId, ids));
    }

    @org.apache.ibatis.annotations.Select("""
            SELECT status, logistics_id, logistics_no, delivery_time, receive_time FROM trade_order_sub
            WHERE order_id = #{orderId} AND id = #{subOrderId}
            """)
    TradeOrderSubDO selectShipmentIncludingDeleted(@org.apache.ibatis.annotations.Param("orderId") Long orderId,
                                                   @org.apache.ibatis.annotations.Param("subOrderId") Long subOrderId);

    @org.apache.ibatis.annotations.Select("SELECT * FROM trade_order_sub WHERE order_id = #{orderId} ORDER BY id")
    List<TradeOrderSubDO> selectListByOrderIdIncludingDeleted(
            @org.apache.ibatis.annotations.Param("orderId") Long orderId);

    default List<TradeOrderSubDO> selectListByOrderIdForUpdate(Long orderId) {
        return selectList(new LambdaQueryWrapperX<TradeOrderSubDO>().eq(TradeOrderSubDO::getOrderId, orderId)
                .orderByAsc(TradeOrderSubDO::getId).last("FOR UPDATE"));
    }

    default int updateBuyerRemark(Collection<Long> subOrderIds, String remark) {
        return update(null, new LambdaUpdateWrapper<TradeOrderSubDO>()
                .in(TradeOrderSubDO::getId, subOrderIds).set(TradeOrderSubDO::getBuyerRemark, remark));
    }

    default int updateMerchantRemark(Long subOrderId, String remark) {
        return update(null, new LambdaUpdateWrapper<TradeOrderSubDO>()
                .eq(TradeOrderSubDO::getId, subOrderId).set(TradeOrderSubDO::getMerchantRemark, remark));
    }

    default int updateStatusByOrderId(Long orderId, Integer oldStatus, Integer newStatus) {
        return update(new TradeOrderSubDO().setStatus(newStatus), new LambdaUpdateWrapper<TradeOrderSubDO>()
                .eq(TradeOrderSubDO::getOrderId, orderId).eq(TradeOrderSubDO::getStatus, oldStatus));
    }

    default int updateByOrderIdAndStatus(Long orderId, Integer oldStatus, TradeOrderSubDO update) {
        return update(update, new LambdaUpdateWrapper<TradeOrderSubDO>()
                .eq(TradeOrderSubDO::getOrderId, orderId).eq(TradeOrderSubDO::getStatus, oldStatus));
    }

    default int updateByIdAndStatus(Long id, Integer status, TradeOrderSubDO update) {
        return update(update, new LambdaUpdateWrapper<TradeOrderSubDO>()
                .eq(TradeOrderSubDO::getId, id).eq(TradeOrderSubDO::getStatus, status));
    }

    default int updateByOrderId(Long orderId, TradeOrderSubDO update) {
        return update(update, new LambdaUpdateWrapper<TradeOrderSubDO>()
                .eq(TradeOrderSubDO::getOrderId, orderId));
    }

    default int deleteByOrderId(Long orderId) {
        return delete(new LambdaUpdateWrapper<TradeOrderSubDO>()
                .eq(TradeOrderSubDO::getOrderId, orderId));
    }
}
