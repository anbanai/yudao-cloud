package cn.iocoder.yudao.module.trade.dal.mysql.logistics;

import cn.iocoder.yudao.framework.mybatis.core.mapper.BaseMapperX;
import cn.iocoder.yudao.framework.mybatis.core.query.LambdaQueryWrapperX;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.MerchantShippingCardDO;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

@Mapper
public interface MerchantShippingCardMapper extends BaseMapperX<MerchantShippingCardDO> {

    default List<MerchantShippingCardDO> selectOrderFilterOptions() {
        return selectList(new LambdaQueryWrapperX<MerchantShippingCardDO>()
                .select(MerchantShippingCardDO::getId, MerchantShippingCardDO::getMerchantId,
                        MerchantShippingCardDO::getName, MerchantShippingCardDO::getSenderCity)
                .orderByDesc(MerchantShippingCardDO::getId));
    }

    default List<MerchantShippingCardDO> selectByMerchantId(Long merchantId) {
        return selectList(MerchantShippingCardDO::getMerchantId, merchantId);
    }
}
