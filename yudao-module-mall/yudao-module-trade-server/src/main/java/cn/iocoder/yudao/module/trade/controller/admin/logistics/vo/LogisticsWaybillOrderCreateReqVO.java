package cn.iocoder.yudao.module.trade.controller.admin.logistics.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class LogisticsWaybillOrderCreateReqVO {

    @NotNull
    private Long orderId;
    private Long deviceId;
}
