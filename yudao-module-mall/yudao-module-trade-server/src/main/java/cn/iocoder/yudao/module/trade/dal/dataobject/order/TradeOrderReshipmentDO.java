package cn.iocoder.yudao.module.trade.dal.dataobject.order;

import cn.iocoder.yudao.framework.mybatis.core.dataobject.BaseDO;
import com.baomidou.mybatisplus.annotation.KeySequence;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;

@TableName("trade_order_reshipment")
@KeySequence("trade_order_reshipment_seq")
@Data
@EqualsAndHashCode(callSuper = true)
public class TradeOrderReshipmentDO extends BaseDO {

    @TableId
    private Long id;
    private Long orderId;
    private Long subOrderId;
    private Long logisticsId;
    private String logisticsName;
    private String logisticsNo;
}
