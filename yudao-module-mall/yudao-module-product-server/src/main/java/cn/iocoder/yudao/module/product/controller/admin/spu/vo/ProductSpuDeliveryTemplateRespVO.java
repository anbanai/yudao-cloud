package cn.iocoder.yudao.module.product.controller.admin.spu.vo;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "管理后台 - 商品已绑定的运费模板摘要")
public record ProductSpuDeliveryTemplateRespVO(Long id, String name, String senderCity, Integer chargeMode) {
}
