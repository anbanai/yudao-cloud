package cn.iocoder.yudao.module.trade.controller.admin.logistics.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class LogisticsWaybillCreateReqVO {
    @NotNull private Long orderId;
    /** 商家履约订单编号。 */
    @NotNull
    private Long subOrderId;
    /** 实际使用月结卡与打印设备的代发商家，空表示履约商家自发。 */
    private Long sfDelegateMerchantId;
    private Long accountId;
    @NotNull(message = "请选择在线打印工作站")
    private Long deviceId;
}
