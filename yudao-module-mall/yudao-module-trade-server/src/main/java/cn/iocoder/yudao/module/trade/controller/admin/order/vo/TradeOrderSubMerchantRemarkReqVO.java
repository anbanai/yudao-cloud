package cn.iocoder.yudao.module.trade.controller.admin.order.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
@Schema(description = "修改履约订单的商家备注")
public class TradeOrderSubMerchantRemarkReqVO {

    @NotNull(message = "订单编号不能为空")
    private Long id;

    @NotNull(message = "子单编号不能为空")
    private Long subOrderId;

    @NotNull(message = "请传入商家备注，清空时传空字符串")
    @Size(max = 500, message = "商家备注不能超过 500 字")
    private String merchantRemark;

}
