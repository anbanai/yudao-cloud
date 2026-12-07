package cn.iocoder.yudao.module.trade.controller.admin.order.vo;

import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeWechatShippingTaskDO;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

public record TradeOrderWechatShippingRespVO(String status, int attempts, String errorCode,
                                            LocalDateTime nextRetryTime, boolean retryable) {

    public static TradeOrderWechatShippingRespVO summarize(List<TradeWechatShippingTaskDO> tasks) {
        return tasks.stream().min(Comparator.comparingInt(task -> switch (task.getStatus()) {
            case "MANUAL_REQUIRED" -> 0;
            case "RETRY" -> 1;
            case "PENDING" -> 2;
            default -> 3;
        })).map(task -> new TradeOrderWechatShippingRespVO(task.getStatus(), task.getAttempts(),
                task.getErrorCode(), task.getNextRetryTime(),
                "RETRY".equals(task.getStatus()) || "MANUAL_REQUIRED".equals(task.getStatus()))).orElse(null);
    }
}
