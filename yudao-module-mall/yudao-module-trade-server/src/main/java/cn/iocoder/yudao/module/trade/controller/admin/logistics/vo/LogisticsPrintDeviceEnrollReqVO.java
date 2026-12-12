package cn.iocoder.yudao.module.trade.controller.admin.logistics.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class LogisticsPrintDeviceEnrollReqVO {

    @NotNull
    private Long merchantId;
}
