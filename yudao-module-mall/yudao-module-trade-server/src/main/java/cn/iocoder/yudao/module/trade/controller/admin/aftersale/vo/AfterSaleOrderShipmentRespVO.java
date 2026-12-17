package cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

@Schema(description = "管理后台 - 售后商品所属的原订单包裹")
@Data
@Accessors(chain = true)
public class AfterSaleOrderShipmentRespVO {

    @Schema(description = "商品所属履约订单状态")
    private Integer status;
    private LocalDateTime deliveryTime;
    private LocalDateTime receiveTime;
    private boolean noExpress;
    private String carrier;
    private String maskedWaybillNo;
    private String trackStatus;
    private LocalDateTime trackTime;
}
