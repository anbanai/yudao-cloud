package cn.iocoder.yudao.module.trade.dal.dataobject.logistics;

import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import com.baomidou.mybatisplus.annotation.*;
import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.ToString;

@Data
@TableName(value = "trade_merchant_shipping_card", autoResultMap = true)
public class MerchantShippingCardDO extends TenantBaseDO {
    @TableId
    private Long id;
    private Long merchantId;
    private Long defaultDeviceId;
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
}
