package cn.iocoder.yudao.module.trade.dal.mysql.order;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeWechatShippingTaskDO;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import org.apache.ibatis.annotations.Mapper;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Mapper
public interface TradeWechatShippingTaskMapper extends BaseMapperX<TradeWechatShippingTaskDO> {

    default List<TradeWechatShippingTaskDO> selectByOrderIds(Collection<Long> orderIds) {
        if (orderIds.isEmpty()) {
            return List.of();
        }
        return selectList(new LambdaQueryWrapperX<TradeWechatShippingTaskDO>()
                .in(TradeWechatShippingTaskDO::getOrderId, orderIds));
    }

    default List<TradeWechatShippingTaskDO> selectDue(LocalDateTime now) {
        return selectList(new LambdaQueryWrapperX<TradeWechatShippingTaskDO>()
                .in(TradeWechatShippingTaskDO::getStatus, "PENDING", "RETRY")
                .le(TradeWechatShippingTaskDO::getNextRetryTime, now)
                .orderByAsc(TradeWechatShippingTaskDO::getNextRetryTime, TradeWechatShippingTaskDO::getId)
                .last("LIMIT 100"));
    }

    default int queueRetry(TradeWechatShippingTaskDO task, LocalDateTime now) {
        return update(null, new LambdaUpdateWrapper<TradeWechatShippingTaskDO>()
                .eq(TradeWechatShippingTaskDO::getId, task.getId())
                .in(TradeWechatShippingTaskDO::getStatus, "RETRY", "MANUAL_REQUIRED")
                .eq(TradeWechatShippingTaskDO::getAttempts, task.getAttempts())
                .set(TradeWechatShippingTaskDO::getStatus, "PENDING")
                .set(TradeWechatShippingTaskDO::getAttempts, 0)
                .set(TradeWechatShippingTaskDO::getNextRetryTime, now));
    }

    default void updateOutcome(TradeWechatShippingTaskDO task) {
        update(null, new LambdaUpdateWrapper<TradeWechatShippingTaskDO>()
                .eq(TradeWechatShippingTaskDO::getId, task.getId())
                .set(TradeWechatShippingTaskDO::getStatus, task.getStatus())
                .set(TradeWechatShippingTaskDO::getAttempts, task.getAttempts())
                .set(TradeWechatShippingTaskDO::getErrorCode, task.getErrorCode())
                .set(TradeWechatShippingTaskDO::getNextRetryTime, task.getNextRetryTime())
                .set(TradeWechatShippingTaskDO::getTransactionId, task.getTransactionId())
                .set(TradeWechatShippingTaskDO::getMerchantId, task.getMerchantId())
                .set(TradeWechatShippingTaskDO::getMerchantTradeNo, task.getMerchantTradeNo())
                .set(TradeWechatShippingTaskDO::getReceiptTransactionId, task.getReceiptTransactionId())
                .set(TradeWechatShippingTaskDO::getReceiptMerchantId, task.getReceiptMerchantId())
                .set(TradeWechatShippingTaskDO::getReceiptMerchantTradeNo, task.getReceiptMerchantTradeNo())
                .set(TradeWechatShippingTaskDO::getPayerOpenId, task.getPayerOpenId()));
    }
}
