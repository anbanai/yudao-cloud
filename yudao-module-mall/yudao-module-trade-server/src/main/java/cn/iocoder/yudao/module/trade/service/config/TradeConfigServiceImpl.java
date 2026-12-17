package cn.iocoder.yudao.module.trade.service.config;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.framework.common.util.collection.CollectionUtils;
import cn.iocoder.yudao.module.trade.controller.admin.config.vo.TradeConfigSaveReqVO;
import cn.iocoder.yudao.module.trade.convert.config.TradeConfigConvert;
import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.dal.mysql.config.TradeConfigMapper;
import cn.iocoder.yudao.module.trade.enums.kefu.TradeKefuTypeEnum;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * 交易中心配置 Service 实现类
 *
 * @author owen
 */
@Service
@Validated
public class TradeConfigServiceImpl implements TradeConfigService {

    @Resource
    private TradeConfigMapper tradeConfigMapper;

    @Override
    public void saveTradeConfig(TradeConfigSaveReqVO saveReqVO) {
        // 存在，则进行更新
        TradeConfigDO dbConfig = getTradeConfig();
        TradeConfigDO config = TradeConfigConvert.INSTANCE.convert(saveReqVO);
        if (config.getAfterSaleFastRefundEnabled() == null) {
            config.setAfterSaleFastRefundEnabled(false);
        }
        if (config.getKefuType() == null) {
            Integer kefuType = dbConfig != null ? dbConfig.getKefuType() : null;
            if (kefuType == null) {
                kefuType = StrUtil.isNotBlank(config.getKefuWechatQrCodeUrl())
                        ? TradeKefuTypeEnum.IMAGE.getType() : TradeKefuTypeEnum.CHAT.getType();
            }
            config.setKefuType(kefuType);
        }
        if (dbConfig != null) {
            tradeConfigMapper.updateById(config.setId(dbConfig.getId()));
            return;
        }
        // 不存在，则进行插入
        tradeConfigMapper.insert(config);
    }

    @Override
    public TradeConfigDO getTradeConfig() {
        List<TradeConfigDO> list = tradeConfigMapper.selectList();
        TradeConfigDO config = CollectionUtils.getFirst(list);
        // Legacy rows predate fast refund; always expose the safe default.
        if (config != null && config.getAfterSaleFastRefundEnabled() == null) {
            config.setAfterSaleFastRefundEnabled(false);
        }
        return config;
    }

}
