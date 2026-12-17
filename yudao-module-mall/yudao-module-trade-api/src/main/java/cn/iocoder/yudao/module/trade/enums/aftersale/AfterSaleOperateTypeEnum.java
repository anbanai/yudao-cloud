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
    ADMIN_AGREE_APPLY(11, "商家同意退款"),
    ADMIN_DISAGREE_APPLY(12, "商家拒绝退款"),
    SYSTEM_AUTO_AGREE_APPLY(13, "系统快速退款自动审核通过"),
    MEMBER_DELIVERY(20, "会员填写退货物流信息，快递公司：{deliveryName}，快递单号：{logisticsNo}"),
    ADMIN_MANUAL_DELIVERY(23, "平台补录退货运单"),
    ADMIN_CORRECT_DELIVERY(24, "平台更正退货运单"),
    ADMIN_AGREE_RECEIVE(21, "商家收货"),
    ADMIN_DISAGREE_RECEIVE(22, "商家拒绝收货，原因：{reason}"),
    ADMIN_REFUND(30, "商家发起退款"),
    SYSTEM_REFUND_SUCCESS(31, "退款成功"),
    SYSTEM_REFUND_FAIL(32, "退款失败"),
    SYSTEM_AUTO_REFUND(33, "系统快速退款自动发起退款"),
    MEMBER_CANCEL(40, "会员取消退款"),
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
