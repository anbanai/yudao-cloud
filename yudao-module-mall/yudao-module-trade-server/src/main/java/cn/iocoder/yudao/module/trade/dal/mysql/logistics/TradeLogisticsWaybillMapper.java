package cn.iocoder.yudao.module.trade.dal.mysql.logistics;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.framework.tenant.core.aop.TenantIgnore;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsWaybillDO;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.util.Collection;
import java.util.List;

@Mapper
public interface TradeLogisticsWaybillMapper extends BaseMapperX<TradeLogisticsWaybillDO> {

    /** 包括失败和已取消的制单记录，仅查询归属编号。 */
    default List<TradeLogisticsWaybillDO> selectRemarkLocks(Collection<Long> orderIds) {
        return selectList(new LambdaQueryWrapperX<TradeLogisticsWaybillDO>()
                .select(TradeLogisticsWaybillDO::getOrderId, TradeLogisticsWaybillDO::getSubOrderId)
                .in(TradeLogisticsWaybillDO::getOrderId, orderIds));
    }

    default void updateDelegateMerchant(Long id, Long merchantId) {
        update(null, new LambdaUpdateWrapper<TradeLogisticsWaybillDO>()
                .eq(TradeLogisticsWaybillDO::getId, id)
                .set(TradeLogisticsWaybillDO::getSfDelegateMerchantId, merchantId));
    }

    default TradeLogisticsWaybillDO selectByIdForUpdate(Long id) {
        return selectOne(new LambdaQueryWrapperX<TradeLogisticsWaybillDO>()
                .eq(TradeLogisticsWaybillDO::getId, id).last("FOR UPDATE"));
    }

    default TradeLogisticsWaybillDO selectByOrderIdForUpdate(Long orderId) {
        return selectByOrderIdForUpdate(orderId, null);
    }

    default TradeLogisticsWaybillDO selectByOrderIdForUpdate(Long orderId, Long subOrderId) {
        return selectOne(new LambdaQueryWrapperX<TradeLogisticsWaybillDO>()
                .eq(TradeLogisticsWaybillDO::getOrderId, orderId)
                .eqIfPresent(TradeLogisticsWaybillDO::getSubOrderId, subOrderId)
                .orderByDesc(TradeLogisticsWaybillDO::getId).last("LIMIT 1 FOR UPDATE"));
    }

    default TradeLogisticsWaybillDO selectActiveByOrderId(Long orderId) {
        return selectActiveByOrderId(orderId, null);
    }

    default TradeLogisticsWaybillDO selectActiveByOrderId(Long orderId, Long subOrderId) {
        return selectOne(new LambdaQueryWrapperX<TradeLogisticsWaybillDO>()
                .eq(TradeLogisticsWaybillDO::getOrderId, orderId)
                .eqIfPresent(TradeLogisticsWaybillDO::getSubOrderId, subOrderId)
                .in(TradeLogisticsWaybillDO::getStatus, List.of("CREATING", "CREATED", "UNKNOWN",
                        "CANCELLING", "CANCEL_UNKNOWN"))
                .orderByDesc(TradeLogisticsWaybillDO::getId).last("LIMIT 1"));
    }

    default TradeLogisticsWaybillDO selectCreatedByOrderIdAndWaybillNo(Long orderId, String waybillNo) {
        return selectOne(new LambdaQueryWrapperX<TradeLogisticsWaybillDO>()
                .eq(TradeLogisticsWaybillDO::getOrderId, orderId)
                .eq(TradeLogisticsWaybillDO::getWaybillNo, waybillNo)
                .eq(TradeLogisticsWaybillDO::getStatus, "CREATED")
                .orderByDesc(TradeLogisticsWaybillDO::getId)
                .last("LIMIT 1"));
    }

    default List<TradeLogisticsWaybillDO> selectListWithLabelByOrderIdsAndStatuses(
            Collection<Long> orderIds, Collection<String> statuses) {
        return selectList(new LambdaQueryWrapperX<TradeLogisticsWaybillDO>()
                .in(TradeLogisticsWaybillDO::getActiveOrderId, orderIds)
                .in(TradeLogisticsWaybillDO::getStatus, statuses)
                .isNotNull(TradeLogisticsWaybillDO::getLabelFileId));
    }

    default TradeLogisticsWaybillDO selectByProviderOrderNo(String providerOrderNo) {
        return selectOne(TradeLogisticsWaybillDO::getProviderOrderNo, providerOrderNo);
    }

    @TenantIgnore
    default List<TradeLogisticsWaybillDO> selectForRoutePushIgnoreTenant(String waybillNo,
                                                                        String providerOrderNo) {
        return selectList(new LambdaQueryWrapperX<TradeLogisticsWaybillDO>()
                .eq(TradeLogisticsWaybillDO::getWaybillNo, waybillNo)
                .eq(TradeLogisticsWaybillDO::getProviderOrderNo, providerOrderNo)
                .eq(TradeLogisticsWaybillDO::getStatus, "CREATED")
                .last("LIMIT 2"));
    }

    default List<TradeLogisticsWaybillDO> selectListByOrderId(Long orderId) {
        return selectList(new LambdaQueryWrapperX<TradeLogisticsWaybillDO>()
                .eqIfPresent(TradeLogisticsWaybillDO::getOrderId, orderId)
                .orderByDesc(TradeLogisticsWaybillDO::getId));
    }

    default List<TradeLogisticsWaybillDO> selectListByStatus(String status) {
        return selectList(TradeLogisticsWaybillDO::getStatus, status);
    }

    default List<TradeLogisticsWaybillDO> selectListByStatuses(Collection<String> statuses) {
        return selectList(new LambdaQueryWrapperX<TradeLogisticsWaybillDO>()
                .in(TradeLogisticsWaybillDO::getStatus, statuses));
    }
}
