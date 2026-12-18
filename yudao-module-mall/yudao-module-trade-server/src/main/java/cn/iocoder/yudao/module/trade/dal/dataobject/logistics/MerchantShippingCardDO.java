package cn.iocoder.yudao.module.trade.dal.dataobject.logistics;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.ToString;

import java.math.BigDecimal;

@Data
@TableName(value = "trade_merchant_shipping_card", autoResultMap = true)
public class MerchantShippingCardDO extends TenantBaseDO {
    @TableId
    private Long id;
    private Long merchantId;
    @TableField(typeHandler = EncryptTypeHandler.class)
    @ToString.Exclude
    @JsonIgnore
    private String monthlyCard;
    private String status;
    private String verificationMessage;
    private String name;
    private String senderName;
    private String senderPhone;
    private String senderProvince;
    private String senderCity;
    private String senderDistrict;
    private String senderAddress;
    private String serviceCode;
    private String returnServiceCode;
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
