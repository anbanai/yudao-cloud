package cn.iocoder.yudao.module.trade.dal.dataobject.order;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

@TableName("trade_wechat_shipping_task")
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true, exclude = {"transactionId", "merchantTradeNo", "receiptTransactionId", "receiptMerchantTradeNo",
        "payerOpenId", "trackingNo", "receiverContact"})
public class TradeWechatShippingTaskDO extends TenantBaseDO {

    @TableId
    private Long id;
    private Long orderId;
    private Long subOrderId;
    private Long payOrderId;
    private String appId;
    private String transactionId;
    private String merchantId;
    private String merchantTradeNo;
    private String receiptTransactionId;
    private String receiptMerchantId;
    private String receiptMerchantTradeNo;
    private String payerOpenId;
    private Integer logisticsType;
    private String expressCompany;
    private String trackingNo;
    private String itemDesc;
    private String receiverContact;
    private String status;
    private Integer attempts;
    private String errorCode;
    private LocalDateTime nextRetryTime;
}
