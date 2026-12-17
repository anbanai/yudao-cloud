package cn.iocoder.yudao.module.trade.service.config;

import cn.iocoder.yudao.module.trade.dal.dataobject.config.TradeConfigDO;
import cn.iocoder.yudao.module.trade.dal.mysql.config.TradeConfigMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TradeConfigServiceImplTest {

    @Test
    void getTradeConfig_legacyNullFastRefundFlagDefaultsToDisabled() {
        TradeConfigMapper mapper = mock(TradeConfigMapper.class);
        when(mapper.selectList()).thenReturn(List.of(new TradeConfigDO().setAfterSaleFastRefundEnabled(null)));
        TradeConfigServiceImpl service = new TradeConfigServiceImpl();
        ReflectionTestUtils.setField(service, "tradeConfigMapper", mapper);

        assertThat(service.getTradeConfig().getAfterSaleFastRefundEnabled()).isFalse();
    }
}
