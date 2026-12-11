package cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo;

import lombok.Data;

@Data
public class ShippingCardRespVO {
    private Long id;
    private Long merchantId;
    private Long defaultDeviceId;
    private String maskedMonthlyCard;
    private boolean shippingDetailsComplete;
    private String status;
    private String verificationMessage;
    private String name;
    private String senderName;
    private String senderPhone;
    private String senderProvince;
    private String senderCity;
    private String senderDistrict;
    private String senderAddress;
}
