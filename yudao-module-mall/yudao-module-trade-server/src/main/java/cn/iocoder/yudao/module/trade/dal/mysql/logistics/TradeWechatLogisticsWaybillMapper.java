package cn.iocoder.yudao.module.trade.dal.mysql.logistics;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeWechatLogisticsWaybillDO;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;

@Mapper
public interface TradeWechatLogisticsWaybillMapper extends BaseMapperX<TradeWechatLogisticsWaybillDO> {

    /** 包括失败和已取消的制单记录，仅查询归属编号。 */
    default List<TradeWechatLogisticsWaybillDO> selectRemarkLocks(Collection<Long> orderIds) {
        return selectList(new LambdaQueryWrapperX<TradeWechatLogisticsWaybillDO>()
                .select(TradeWechatLogisticsWaybillDO::getOrderId)
                .in(TradeWechatLogisticsWaybillDO::getOrderId, orderIds));
    }

    default TradeWechatLogisticsWaybillDO selectByOrderId(Long orderId) {
        return selectOne(new LambdaQueryWrapperX<TradeWechatLogisticsWaybillDO>()
                .eq(TradeWechatLogisticsWaybillDO::getOrderId, orderId));
    }

    default TradeWechatLogisticsWaybillDO selectByOrderIdForUpdate(Long orderId) {
        return selectOne(new LambdaQueryWrapperX<TradeWechatLogisticsWaybillDO>()
                .eq(TradeWechatLogisticsWaybillDO::getOrderId, orderId).last("FOR UPDATE"));
    }

    default TradeWechatLogisticsWaybillDO selectByIdForUpdate(Long id) {
        return selectOne(new LambdaQueryWrapperX<TradeWechatLogisticsWaybillDO>()
                .eq(TradeWechatLogisticsWaybillDO::getId, id).last("FOR UPDATE"));
    }

    default List<TradeWechatLogisticsWaybillDO> selectListByOrderIdsAndStatuses(
            Collection<Long> orderIds, Collection<String> statuses) {
        return selectList(new LambdaQueryWrapperX<TradeWechatLogisticsWaybillDO>()
                .in(TradeWechatLogisticsWaybillDO::getOrderId, orderIds)
                .in(TradeWechatLogisticsWaybillDO::getStatus, statuses));
    }

    default TradeWechatLogisticsWaybillDO selectByWechatOrderId(String wechatOrderId) {
        return selectOne(new LambdaQueryWrapperX<TradeWechatLogisticsWaybillDO>()
                .eq(TradeWechatLogisticsWaybillDO::getWechatOrderId, wechatOrderId));
    }

    default List<TradeWechatLogisticsWaybillDO> selectListByPendingPrint() {
        return selectList(new LambdaQueryWrapperX<TradeWechatLogisticsWaybillDO>()
                .eq(TradeWechatLogisticsWaybillDO::getStatus, "CREATED")
                .eq(TradeWechatLogisticsWaybillDO::getPrintStatus, "PENDING")
                .orderByAsc(TradeWechatLogisticsWaybillDO::getId));
    }

    default List<TradeWechatLogisticsWaybillDO> selectListForTraceSync() {
        return selectList(new LambdaQueryWrapperX<TradeWechatLogisticsWaybillDO>()
                .eq(TradeWechatLogisticsWaybillDO::getStatus, "CREATED")
                .isNotNull(TradeWechatLogisticsWaybillDO::getWaybillId)
                .orderByAsc(TradeWechatLogisticsWaybillDO::getId));
    }

    default List<TradeWechatLogisticsWaybillDO> selectListHistory() {
        return selectList(new LambdaQueryWrapperX<TradeWechatLogisticsWaybillDO>()
                .orderByDesc(TradeWechatLogisticsWaybillDO::getId));
    }
}
