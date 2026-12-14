package cn.iocoder.yudao.module.trade.framework.delivery.core.client.impl;

import cn.hutool.core.util.StrUtil;
import cn.iocoder.yudao.module.trade.framework.delivery.config.TradeExpressProperties;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.ExpressClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.ExpressClientFactory;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.impl.kd100.Kd100ExpressClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.impl.kdniao.KdNiaoExpressClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.enums.ExpressClientEnum;
import lombok.AllArgsConstructor;
import org.springframework.web.client.RestTemplate;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 快递客户端工厂实现类
 *
 * @author jason
 */
@AllArgsConstructor
public class ExpressClientFactoryImpl implements ExpressClientFactory {

    private final Map<ExpressClientEnum, ExpressClient> clientMap = new ConcurrentHashMap<>(8);

    private final TradeExpressProperties tradeExpressProperties;
    private final RestTemplate restTemplate;

    @Override
    public ExpressClient getDefaultExpressClient() {
        return getOrCreateExpressClient(tradeExpressProperties.getClient());
    }

    @Override
    public ExpressClient getOrCreateExpressClient(ExpressClientEnum clientEnum) {
        return clientMap.computeIfAbsent(clientEnum, this::createExpressClient);
    }

    private ExpressClient createExpressClient(ExpressClientEnum clientEnum) {
        // 默认客户端在启动时创建，配置不完整时仅在查询轨迹时提示未接入。
        return switch (clientEnum) {
            case NOT_PROVIDE -> new NoProvideExpressClient();
            case KD_NIAO -> {
                TradeExpressProperties.KdNiaoConfig kdNiao = tradeExpressProperties.getKdNiao();
                yield kdNiao == null || StrUtil.hasBlank(kdNiao.getBusinessId(), kdNiao.getApiKey(), kdNiao.getRequestType())
                        ? new NoProvideExpressClient() : new KdNiaoExpressClient(restTemplate, kdNiao);
            }
            case KD_100 -> {
                TradeExpressProperties.Kd100Config kd100 = tradeExpressProperties.getKd100();
                yield kd100 == null || StrUtil.hasBlank(kd100.getCustomer(), kd100.getKey())
                        ? new NoProvideExpressClient() : new Kd100ExpressClient(restTemplate, kd100);
            }
        };
    }
}
