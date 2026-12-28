package cn.iocoder.yudao.module.trade.service.aftersale;

import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderItemAfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderStatusEnum;

import java.time.LocalDateTime;
import java.util.List;

/** 仅限制新申请，已受理的售后单不受截止时间影响。 */
public final class AfterSalePeriod {

    private AfterSalePeriod() {}

    public static LocalDateTime deadline(TradeOrderDO order) {
        if (!TradeOrderStatusEnum.isCompleted(order.getStatus())) {
            return null;
        }
        LocalDateTime normal = order.getReceiveTime() == null ? null : order.getReceiveTime().plusDays(15);
        LocalDateTime reopened = order.getAfterSaleReopenUntil();
        return normal == null || (reopened != null && reopened.isAfter(normal)) ? reopened : normal;
    }

    public static boolean isExpired(TradeOrderDO order, LocalDateTime now) {
        return isExpired(order.getStatus(), deadline(order), now);
    }

    public static boolean isExpired(Integer status, LocalDateTime deadline, LocalDateTime now) {
        return TradeOrderStatusEnum.isCompleted(status) && (deadline == null || !now.isBefore(deadline));
    }

    public static boolean canReopen(TradeOrderDO order, List<TradeOrderItemDO> items, LocalDateTime now) {
        return !Boolean.TRUE.equals(order.getDeleted()) && isExpired(order, now)
                && items.stream().anyMatch(item -> TradeOrderItemAfterSaleStatusEnum.isNone(item.getAfterSaleStatus()));
    }
}
