package cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo;

import java.math.BigDecimal;
import java.util.List;

public record ShippingCardOptionsRespVO(BigDecimal defaultWeightKg, Integer paperWidthMm,
                                        Integer paperHeightMm, Integer dpi,
                                        List<String> supportedPaperSpecs) {
}
