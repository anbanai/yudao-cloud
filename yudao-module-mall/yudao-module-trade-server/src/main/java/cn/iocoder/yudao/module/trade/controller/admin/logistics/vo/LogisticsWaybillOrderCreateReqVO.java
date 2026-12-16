package cn.iocoder.yudao.module.trade.controller.admin.logistics.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class LogisticsWaybillOrderCreateReqVO {

    @NotNull
    private Long orderId;
    @NotNull(message = "请选择在线打印工作站")
    private Long deviceId;
    /** 必须指定履约商家，打单范围限定为该商家发货档案内的商品。 */
    @NotNull(message = "请选择履约商家")
    private Long merchantId;
    /** 必须指定本次履约使用的商家发货档案。 */
    @NotNull(message = "请选择商家发货档案")
    private Long shippingCardId;
}
