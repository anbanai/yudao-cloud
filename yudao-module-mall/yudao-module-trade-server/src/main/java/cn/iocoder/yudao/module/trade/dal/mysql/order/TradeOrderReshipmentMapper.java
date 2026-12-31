package cn.iocoder.yudao.module.trade.dal.mysql.order;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderReshipmentDO;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface TradeOrderReshipmentMapper extends BaseMapperX<TradeOrderReshipmentDO> {

    default List<TradeOrderReshipmentDO> selectListByOrderId(Long orderId) {
        return selectList(new LambdaQueryWrapperX<TradeOrderReshipmentDO>()
                .eq(TradeOrderReshipmentDO::getOrderId, orderId).orderByAsc(TradeOrderReshipmentDO::getId));
    }

    default TradeOrderReshipmentDO selectByOrderIdAndId(Long orderId, Long id) {
        return selectOne(TradeOrderReshipmentDO::getOrderId, orderId, TradeOrderReshipmentDO::getId, id);
    }
}
