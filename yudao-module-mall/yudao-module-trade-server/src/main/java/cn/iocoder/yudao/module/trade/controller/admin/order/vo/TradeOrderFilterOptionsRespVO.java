package cn.iocoder.yudao.module.trade.controller.admin.order.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

@Schema(description = "管理后台 - 订单履约筛选选项，包含历史商家和发货卡")
@Data
public class TradeOrderFilterOptionsRespVO {

    private List<MerchantOption> merchants;
    private List<ShippingCardOption> shippingCards;

    @Data
    public static class MerchantOption {
        private Long id;
        private String name;
    }

    @Data
    public static class ShippingCardOption {
        private Long id;
        private String name;
        private Long merchantId;
        private String merchantName;
        private String senderCity;
        @Schema(description = "仅保留在历史履约单中的发货档案")
        private boolean historical;
    }
}
