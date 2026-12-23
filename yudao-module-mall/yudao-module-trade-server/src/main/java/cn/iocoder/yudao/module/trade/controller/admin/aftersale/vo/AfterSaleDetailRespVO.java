package cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo;

import cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo.log.AfterSaleLogRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.base.product.property.ProductPropertyValueDetailRespVO;
import cn.iocoder.yudao.module.trade.controller.admin.order.vo.TradeOrderItemBaseVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "管理后台 - 售后订单的详情 Response VO")
@Data
public class AfterSaleDetailRespVO extends AfterSaleBaseVO {

    @Schema(description = "售后编号", requiredMode = Schema.RequiredMode.REQUIRED, example = "1024")
    private Long id;

    @Schema(description = "支付退款状态：0 待处理，10 成功，20 失败")
    private Integer payRefundStatus;

    @Schema(description = "退货物流公司名称")
    private String logisticsName;

    /**
     * 订单基本信息
     */
    private OriginalOrder order;
    /**
     * 订单项列表
     */
    private OrderItem orderItem;

    /**
     * 售后日志
     */
    private List<AfterSaleLogRespVO> logs;

    // 单独维护售后可见的字段，收货资料仅对有订单查询权限的用户开放。
    @Schema(description = "管理后台 - 售后原始订单摘要")
    @Data
    public static class OriginalOrder {
        private String no;
        private Integer status;
        private Integer type;
        private Integer terminal;
        private LocalDateTime createTime;
        private Boolean payStatus;
        private String payChannelName;
        private LocalDateTime payTime;
        @Schema(description = "订单应付金额，单位：分")
        private Integer payPrice;
        @Schema(description = "订单累计已退金额，单位：分")
        private Integer refundPrice;
        private Integer deliveryType;
        private String receiverName;
        private String receiverMobile;
        private String receiverAreaName;
        private String receiverDetailAddress;
        private AfterSaleOrderShipmentRespVO shipment;
    }

    @Schema(description = "管理后台 - 交易订单的详情的订单项目")
    @Data
    public static class OrderItem extends TradeOrderItemBaseVO {

        /**
         * 属性数组
         */
        private List<ProductPropertyValueDetailRespVO> properties;

    }

}
