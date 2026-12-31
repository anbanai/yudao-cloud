package cn.iocoder.yudao.module.trade.controller.admin.order.vo;

/** 订单详情中的有效补寄包裹，历史未拆单订单的 subOrderId 为空。 */
public record TradeOrderReshipmentRespVO(Long id, Long subOrderId, Long logisticsId,
                                         String logisticsName, String logisticsNo) {
}
