package cn.iocoder.yudao.module.trade.controller.admin.aftersale.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

@Schema(description = "管理后台 - 售后商品所属的原订单包裹")
@Data
@Accessors(chain = true)
public class AfterSaleOrderShipmentRespVO {

    public static final String TRACK_SIGNED = "已签收";
    public static final String TRACK_RETURN_TO_SENDER = "原单退回";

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
