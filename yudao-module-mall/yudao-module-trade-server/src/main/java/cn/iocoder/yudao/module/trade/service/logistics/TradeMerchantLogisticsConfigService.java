package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.module.trade.controller.admin.logistics.vo.TradeMerchantLogisticsConfigRespVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.MerchantSfLogisticsConfigRespVO;
import cn.iocoder.yudao.module.trade.controller.merchant.logistics.vo.MerchantSfLogisticsConfigSaveReqVO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeMerchantLogisticsConfigDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderSubDO;

import java.util.List;
import java.util.Map;

public interface TradeMerchantLogisticsConfigService {

    Map<Long, String> getDelegateMerchants();

    TradeMerchantLogisticsConfigDO getRequiredDelegateShippingConfig(Long merchantId);

    TradeMerchantLogisticsConfigRespVO get(Long merchantId);

    List<String> getSupportedPaperSpecs();

    MerchantSfLogisticsConfigRespVO getForMerchant(Long merchantId);

    void saveForMerchant(Long merchantId, MerchantSfLogisticsConfigSaveReqVO request);

    TradeMerchantLogisticsConfigDO getRequiredShippingConfig(Long merchantId);

    TradeMerchantLogisticsConfigDO getOriginConfig(TradeOrderSubDO origin, TradeLogisticsAccountDO account);

    TradeMerchantLogisticsConfigDO getRequiredOriginShippingConfig(TradeOrderSubDO origin, TradeLogisticsAccountDO account);

    TradeMerchantLogisticsConfigDO getRequiredOriginReturnConfig(TradeOrderSubDO origin, TradeLogisticsAccountDO account);

    TradeMerchantLogisticsConfigDO getReturnAddressConfig(Long merchantId);

    TradeMerchantLogisticsConfigDO getRequiredReturnConfig(Long merchantId);
}
