package cn.iocoder.yudao.module.trade.controller.app.order.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AppTradeOrderSubRespVO {
    private Long id;
    /** 整单内的包裹序号，从 1 开始，不受列表筛选影响。 */
    private Integer parcelIndex;
    private String no;
    private Long merchantId;
    private String merchantName;
    private String senderCity;
    private String buyerRemark;
    private Boolean buyerRemarkEditable;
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
    private String logisticsName;
    private String logisticsNo;
    private LocalDateTime deliveryTime;
    private LocalDateTime receiveTime;
}
