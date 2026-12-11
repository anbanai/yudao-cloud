package cn.iocoder.yudao.module.trade.dal.redis.no;

import cn.iocoder.yudao.framework.test.core.ut.BaseMockitoUnitTest;
import org.junit.jupiter.api.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class TradeNoRedisDAOTest extends BaseMockitoUnitTest {

    @InjectMocks
    private TradeNoRedisDAO tradeNoRedisDAO;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;

    @Test
    void testGenerate_tradeOrderNumber() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment(anyString())).thenReturn(12L);

        String no = tradeNoRedisDAO.generate(TradeNoRedisDAO.TRADE_ORDER_NO_PREFIX);

        assertThat(no).matches("E[0-9]{14}12");
    }

    @Test
    void testGenerate_afterSaleNumber() {
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.increment(anyString())).thenReturn(12L);

        String no = tradeNoRedisDAO.generate(TradeNoRedisDAO.AFTER_SALE_NO_PREFIX);

        assertThat(no).matches("R[0-9]{14}12");
    }

}
