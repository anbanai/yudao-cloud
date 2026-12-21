package cn.iocoder.yudao.module.trade.controller.admin.logistics.vo;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

@Data
@Accessors(chain = true)
public class LogisticsWaybillRespVO {
    private Long id;
    private Long orderId;
    private Long subOrderId;
    /** 实际使用月结卡与打印设备的代发商家，空表示履约商家自发。 */
    private Long sfDelegateMerchantId;
    private Long merchantId;
    private String merchantName;
    private Long shippingCardId;
    private String shippingCardName;
    private String serviceCode;
    private String senderCity;
    private String merchantMonthlyCardMasked;
    private String orderNo;
    private String providerOrderNo;
    private String waybillNo;
    private String status;
    private String deliveryStatus;
    private String printStatus;
    private String jobId;
    private Long deviceId;
    /** 列表查询时关联的当前工作站名称。 */
    private String deviceName;
    private boolean reused;
    private boolean cancellable;
    private boolean reprintable;
    private String errorCode;
    private String errorMessage;
    private LocalDateTime createTime;
}
