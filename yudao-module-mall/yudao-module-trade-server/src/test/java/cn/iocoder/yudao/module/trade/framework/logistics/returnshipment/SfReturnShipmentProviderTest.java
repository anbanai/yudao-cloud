package cn.iocoder.yudao.module.trade.framework.logistics.returnshipment;

import cn.iocoder.yudao.module.trade.dal.dataobject.aftersale.AfterSaleReturnShipmentDO;
import cn.iocoder.yudao.module.trade.dal.dataobject.logistics.TradeLogisticsAccountDO;
import cn.iocoder.yudao.module.trade.dal.mysql.logistics.TradeLogisticsAccountMapper;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfLogisticsClient;
import cn.iocoder.yudao.module.trade.framework.logistics.sf.SfOpenApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SfReturnShipmentProviderTest {

    @Test
    void createRequestsCourierPickupAtTheSelectedTime() {
        var provider = new SfReturnShipmentProvider();
        var accounts = mock(TradeLogisticsAccountMapper.class);
        var api = mock(SfOpenApiClient.class);
        ReflectionTestUtils.setField(provider, "accountMapper", accounts);
        ReflectionTestUtils.setField(provider, "openApiClient", api);
        ReflectionTestUtils.setField(provider, "apiServiceCode", SfLogisticsClient.CREATE_ORDER);
        var account = new TradeLogisticsAccountDO().setStatus(0);
        when(accounts.selectById(1L)).thenReturn(account);
        var request = ArgumentCaptor.forClass(JsonNode.class);
        when(api.invoke(eq(account), eq(SfLogisticsClient.CREATE_ORDER), request.capture()))
                .thenReturn(JsonNodeFactory.instance.objectNode().put("waybillNo", "SF001"));

        var result = provider.create(new AfterSaleReturnShipmentDO().setAccountId(1L)
                .setProviderOrderNo("RET-1").setMonthlyCard("CARD-1").setServiceCode("2")
                .setPackageWeight(BigDecimal.ONE).setAppointmentTime(LocalDateTime.of(2027, 1, 3, 16, 25)));

        assertThat(request.getValue().path("sendStartTm").asText()).isEqualTo("2027-01-03 16:25:00");
        assertThat(request.getValue().path("isDocall").intValue()).isOne();
        assertThat(request.getValue().path("monthlyCard").asText()).isEqualTo("CARD-1");
        assertThat(request.getValue().path("payMethod").intValue()).isOne();
        assertThat(request.getValue().path("remark").asText()).isEqualTo("退换货");
        assertThat(request.getValue().path("remark").asText()).doesNotContain("CARD-1");
        assertThat(result.status()).isEqualTo("PICKUP_PENDING");
    }
}
