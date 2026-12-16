package cn.iocoder.yudao.module.trade.controller.admin.logistics.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class LogisticsWaybillOrderCreateReqVO {

    @NotNull
    private Long orderId;
    @NotNull(message = "请选择在线打印工作站")
    private Long deviceId;
    /** 可选的订单列表履约范围，省略时沿用整单打单。 */
    private Long merchantId;
    private Long shippingCardId;
}
