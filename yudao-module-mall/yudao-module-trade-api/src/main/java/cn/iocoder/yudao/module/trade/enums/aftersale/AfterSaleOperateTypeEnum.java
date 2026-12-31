package cn.iocoder.yudao.module.trade.enums.aftersale;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 售后操作类型的枚举
 *
 * @author 陈賝
 * @since 2023/6/13 13:53
 */
@RequiredArgsConstructor
@Getter
public enum AfterSaleOperateTypeEnum {

    MEMBER_CREATE(10, "会员申请退款"),
    MEMBER_EXCHANGE_CREATE(14, "买家申请换货"),
    ADMIN_AGREE_EXCHANGE_APPLY(15, "商家同意换货申请"),
    ADMIN_DISAGREE_EXCHANGE_APPLY(16, "商家拒绝换货申请"),
    ADMIN_AGREE_APPLY(11, "商家同意退款"),
    ADMIN_DISAGREE_APPLY(12, "商家拒绝退款"),
    SYSTEM_AUTO_AGREE_APPLY(13, "系统快速退款自动审核通过"),
    MEMBER_DELIVERY(20, "会员填写退货物流信息，快递公司：{deliveryName}，快递单号：{logisticsNo}"),
    ADMIN_MANUAL_DELIVERY(23, "平台补录退货运单"),
    ADMIN_CORRECT_DELIVERY(24, "平台更正退货运单"),
    ADMIN_EXCHANGE_SHIPMENT(25, "商家登记换货运单：{deliveryName} / {logisticsNo}"),
    ADMIN_EXCHANGE_RECEIVE(26, "商家确认收到换货旧件"),
    ADMIN_AGREE_RECEIVE(21, "商家收货"),
    ADMIN_DISAGREE_RECEIVE(22, "商家拒绝收货，原因：{reason}"),
    ADMIN_REFUND(30, "商家发起退款"),
    SYSTEM_REFUND_SUCCESS(31, "退款成功"),
    SYSTEM_REFUND_FAIL(32, "退款失败"),
    SYSTEM_AUTO_REFUND(33, "系统快速退款自动发起退款"),
    SYSTEM_AUTO_EXCHANGE_COMPLETE(34, "换货超时自动确认收货"),
    MEMBER_CANCEL(40, "会员取消退款"),
    MEMBER_EXCHANGE_RECEIVE(41, "买家确认收到换货商品"),
    MEMBER_CANCEL_EXCHANGE(42, "买家取消换货申请"),
    ;

    /**
     * 操作类型
     */
    private final Integer type;
    /**
     * 操作描述
     */
    private final String content;

}
