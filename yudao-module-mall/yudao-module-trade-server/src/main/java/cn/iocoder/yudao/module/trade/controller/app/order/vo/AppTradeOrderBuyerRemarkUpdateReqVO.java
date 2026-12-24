package cn.iocoder.yudao.module.trade.controller.app.order.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "修改履约订单的买家备注")
public class AppTradeOrderBuyerRemarkUpdateReqVO {

    @NotNull(message = "订单编号不能为空")
    private Long id;

    @NotNull(message = "商家编号不能为空")
    private Long merchantId;

    @NotNull(message = "请传入买家备注，清空时传空字符串")
    @Size(max = 200, message = "买家备注不能超过 200 字")
    private String buyerRemark;

}
