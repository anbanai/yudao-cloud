package cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class ShippingCardRespVO {
    private Long id;
    private Long merchantId;
    private String maskedMonthlyCard;
    private boolean shippingDetailsComplete;
    private String name;
    private String senderName;
    private String senderPhone;
    private String senderProvince;
    private String senderCity;
    private String senderDistrict;
    private String senderAddress;
    private String serviceCode;
    private String returnServiceCode;
    private List<String> supportedPaperSpecs;
    private BigDecimal defaultWeightKg;
    private Integer paperWidthMm;
    private Integer paperHeightMm;
    private Integer dpi;
    private Boolean returnSameAsSender;
    private String returnName;
    private String returnPhone;
    private String returnProvince;
    private String returnCity;
    private String returnDistrict;
    private String returnAddress;
}
