package cn.iocoder.yudao.module.trade.dal.dataobject.order;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderItemAfterSaleStatusEnum;
import cn.iocoder.yudao.module.trade.enums.order.TradeOrderRefundStatusEnum;
import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.*;

import java.time.LocalDateTime;

/** 商家履约订单。一个平台主订单按商家拆分出一条或多条记录。 */
@TableName(value = "trade_order_sub", autoResultMap = true)
@KeySequence("trade_order_sub_seq")
@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TradeOrderSubDO extends BaseDO {

    @TableId
    private Long id;
    private Long orderId;
    private String no;
    private Long userId;
    private Long merchantId;
    private String merchantName;
    private Long shippingCardId;
    private String shippingCardName;
    @TableField(typeHandler = EncryptTypeHandler.class)
    @ToString.Exclude
    @JsonIgnore
    private String monthlyCard;
    private String senderName;
    private String senderPhone;
    private String senderProvince;
    private String senderCity;
    private String senderDistrict;
    private String senderAddress;
    private String buyerRemark;
    private String merchantRemark;
    private Integer status;
    private Integer productCount;
    private Integer totalPrice;
    private Integer discountPrice;
    private Integer couponPrice;
    private Integer pointPrice;
    private Integer vipPrice;
    private Integer adjustPrice;
    private Integer deliveryPrice;
    private Integer payPrice;
    private Integer deliveryType;
    private Long logisticsId;
    private String logisticsNo;
    private LocalDateTime deliveryTime;
    private LocalDateTime receiveTime;
    private Integer refundStatus;
    private Integer afterSaleStatus;

    public boolean isShippableAfterSale() {
        return (afterSaleStatus == null || TradeOrderItemAfterSaleStatusEnum.isNone(afterSaleStatus))
                && (TradeOrderRefundStatusEnum.NONE.getStatus().equals(refundStatus)
                    || TradeOrderRefundStatusEnum.PART.getStatus().equals(refundStatus));
    }
}
