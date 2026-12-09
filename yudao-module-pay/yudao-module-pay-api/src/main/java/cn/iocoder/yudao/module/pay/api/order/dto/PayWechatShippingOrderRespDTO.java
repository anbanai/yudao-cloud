package cn.iocoder.yudao.module.pay.api.order.dto;

import lombok.Data;

/** 微信发货所用订单身份，仅供商城服务读取。 */
@Data
public class PayWechatShippingOrderRespDTO {

    private String appId;
    private String payerOpenId;
    private boolean combined;
    /** 多条易宝明细共用一笔普通微信支付时的明细总数。 */
    private int sharedPaymentDetailCount;
    private String transactionId;
    private String merchantId;
    private String merchantTradeNo;
    private String childTransactionId;
    private String childMerchantId;
    private String childMerchantTradeNo;

}
