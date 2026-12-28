package cn.iocoder.yudao.module.trade.controller.app.order.vo;

import cn.iocoder.yudao.module.trade.service.order.TradeWechatShippingService;
import cn.iocoder.yudao.module.trade.controller.app.order.vo.item.AppTradeOrderItemRespVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Schema(description = "用户 App - 订单交易的分页项 Response VO")
@Data
public class AppTradeOrderPageItemRespVO {

    @Schema(description = "易宝小程序订单收货验证和微信组件参数")
    private TradeWechatShippingService.Receipt wechatReceipt;

    @Schema(description = "订单编号", requiredMode = Schema.RequiredMode.REQUIRED, example = "1024")
    private Long id;

    @Schema(description = "订单流水号", requiredMode = Schema.RequiredMode.REQUIRED, example = "1146347329394184195")
    private String no;

    @Schema(description = "订单类型", requiredMode = Schema.RequiredMode.REQUIRED, example = "0")
    private Integer type;

    @Schema(description = "拼团状态（0 进行中、1 成功、2 失败）")
    private Integer combinationStatus;

    @Schema(description = "订单状态", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    private Integer status;

    @Schema(description = "用户备注", example = "请工作日送达")
    private String userRemark;

    @Schema(description = "购买的商品数量", requiredMode = Schema.RequiredMode.REQUIRED, example = "10")
    private Integer productCount;

    private Integer preSaleDays;
    private LocalDateTime promisedDeliveryTime;

    @Schema(description = "是否评价", requiredMode = Schema.RequiredMode.REQUIRED, example = "true")
    private Boolean commentStatus;

    @Schema(description = "创建时间", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDateTime createTime;

    // ========== 价格 + 支付基本信息 ==========

    @Schema(description = "是否已支付")
    private Boolean payStatus;

    @Schema(description = "支付订单编号", requiredMode = Schema.RequiredMode.REQUIRED, example = "1024")
    private Long payOrderId;

    @Schema(description = "待付款订单的支付截止时间")
    private LocalDateTime payExpireTime;

    @Schema(description = "已完成订单的售后申请截止时间")
    private LocalDateTime afterSaleExpireTime;

    @Schema(description = "应付金额，单位：分", requiredMode = Schema.RequiredMode.REQUIRED, example = "1000")
    private Integer payPrice;

    // ========== 收件 + 物流基本信息 ==========

    @Schema(description = "配送方式", requiredMode = Schema.RequiredMode.REQUIRED, example = "1")
    private Integer deliveryType;

    @Schema(description = "发货运单号")
    private String logisticsNo;

    /**
     * 订单项数组
     */
    private List<AppTradeOrderItemRespVO> items;

    private List<AppTradeOrderSubRespVO> subOrders;

    @Schema(description = "整单包裹总数，不受列表筛选影响")
    private Integer parcelCount;

    // ========== 营销基本信息 ==========

    @Schema(description = "拼团记录编号", example = "100")
    private Long combinationRecordId;

}
