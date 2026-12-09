package cn.iocoder.yudao.module.system.api.social.dto;

import cn.hutool.core.util.StrUtil;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

/** 易宝间连支付单使用的微信发货管理契约。 */
public final class SocialWxaShippingOrderDTO {

    private SocialWxaShippingOrderDTO() {
    }

    public record OrderKey(String transactionId, String merchantId, String merchantTradeNo) {

        public boolean hasTransactionId() {
            return StrUtil.isNotBlank(transactionId);
        }

        public boolean valid() {
            return hasTransactionId() || StrUtil.isAllNotBlank(merchantId, merchantTradeNo);
        }
    }

    public record Query(@NotBlank String appId, @NotNull @Valid OrderKey orderKey) {
    }

    public record Upload(@NotBlank String appId, @NotBlank String openId, @NotNull @Valid OrderKey orderKey,
                         @Valid OrderKey childOrderKey, @NotNull Integer logisticsType, String expressCompany,
                         String trackingNo, @NotBlank String itemDesc, String receiverContact,
                         @NotBlank String uploadTime, List<@Valid ShippingParcel> splitParcels, Boolean allDelivered) {
    }

    public record ShippingParcel(@NotBlank String expressCompany, @NotBlank String trackingNo,
                                 @NotBlank String itemDesc, String receiverContact) {
    }

    public record Parcel(String expressCompany, String trackingNo) {
    }

    public record Result(String errorCode, String transactionId, String merchantId, String subMerchantId,
                         String merchantTradeNo, String openId, Integer orderState, Integer logisticsType,
                         boolean finishShipping, List<Parcel> parcels, Integer deliveryMode) {

        public static Result withError(String code) {
            return new Result(code, null, null, null, null, null, null, null, false, List.of(), null);
        }

        public static Result uploaded() {
            return withError(null);
        }
    }
}
