package cn.iocoder.yudao.module.trade.dal.dataobject.logistics;

import cn.iocoder.yudao.framework.mybatis.core.type.EncryptTypeHandler;
import cn.iocoder.yudao.framework.tenant.core.db.TenantBaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

@TableName(value = "trade_merchant_logistics_config", autoResultMap = true)
@KeySequence("trade_merchant_logistics_config_seq")
@Data
@EqualsAndHashCode(callSuper = true)
public class TradeMerchantLogisticsConfigDO extends TenantBaseDO {

    @TableId
    private Long id;
    private Long merchantId;
    @TableField(typeHandler = EncryptTypeHandler.class)
    private String monthlyCard;
    /** 发货产品编码。 */
    private String serviceCode;
    /** 签收后新建退货运单的产品编码。 */
    private String returnServiceCode;
    private Boolean delegateEnabled;
    private BigDecimal defaultWeightKg;
    private Integer paperWidthMm;
    private Integer paperHeightMm;
    private Integer dpi;
    private String senderName;
    private String senderPhone;
    private String senderProvince;
    private String senderCity;
    private String senderDistrict;
    private String senderAddress;
    private Boolean returnSameAsSender;
    private String returnName;
    private String returnPhone;
    private String returnProvince;
    private String returnCity;
    private String returnDistrict;
    private String returnAddress;

    public String resolveReturnServiceCode() {
        if (returnServiceCode != null) {
            return returnServiceCode;
        }
        // 未单独设置时沿用旧配置。电商标快用于发货，退货新单默认使用顺丰标快。
        return "247".equals(serviceCode) ? "2" : serviceCode;
    }
}
