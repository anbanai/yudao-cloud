package cn.iocoder.yudao.module.trade.framework.delivery.config;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.ExpressClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.dto.ExpressTrackQueryReqDTO;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.impl.kd100.Kd100ExpressClient;
import cn.iocoder.yudao.module.trade.framework.delivery.core.client.impl.kdniao.KdNiaoExpressClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestTemplate;

import static cn.iocoder.yudao.module.trade.enums.ErrorCodeConstants.EXPRESS_CLIENT_NOT_PROVIDE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class ExpressClientConfigTest {

    private final RestTemplate restTemplate = mock(RestTemplate.class);
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(ConfigurationPropertiesAutoConfiguration.class,
                    TradeExpressProperties.class, ExpressClientConfig.class)
            .withBean(RestTemplate.class, () -> restTemplate);

    @ParameterizedTest
    @ValueSource(strings = {"kd_100", "kd_niao", "not_provide"})
    void testDefaultExpressClient_emptyCredentials(String client) {
        assertNotProvided("yudao.trade.express.client=" + client,
                "yudao.trade.express.kd-niao.business-id=", "yudao.trade.express.kd-niao.api-key=",
                "yudao.trade.express.kd100.customer=", "yudao.trade.express.kd100.key=");
    }

    @ParameterizedTest
    @ValueSource(strings = {"kd_100", "kd_niao"})
    void testDefaultExpressClient_missingProviderConfig(String client) {
        assertNotProvided("yudao.trade.express.client=" + client);
    }

    @ParameterizedTest
    @ValueSource(strings = {"kd100.customer", "kd100.key", "kd-niao.business-id", "kd-niao.api-key"})
    void testDefaultExpressClient_onlyOneCredential(String property) {
        String client = property.startsWith("kd100.") ? "kd_100" : "kd_niao";
        assertNotProvided("yudao.trade.express.client=" + client, "yudao.trade.express." + property + "=test");
    }

    @Test
    void testDefaultExpressClient_emptyRequestType() {
        assertNotProvided("yudao.trade.express.client=kd_niao", "yudao.trade.express.kd-niao.business-id=test",
                "yudao.trade.express.kd-niao.api-key=test", "yudao.trade.express.kd-niao.request-type=");
    }

    private void assertNotProvided(String... properties) {
        runner.withPropertyValues(properties).run(context -> {
            assertThat(context).hasNotFailed();
            ExpressClient expressClient = context.getBean(ExpressClient.class);
            ServiceException error = assertThrows(ServiceException.class,
                    () -> expressClient.getExpressTrackList(new ExpressTrackQueryReqDTO()));
            assertThat(error.getCode()).isEqualTo(EXPRESS_CLIENT_NOT_PROVIDE.getCode());
            verifyNoInteractions(restTemplate);
        });
    }

    @Test
    void testDefaultExpressClient_onlyKd100Configured() {
        runner.withPropertyValues("yudao.trade.express.client=kd_100",
                "yudao.trade.express.kd100.customer=test", "yudao.trade.express.kd100.key=test",
                "yudao.trade.express.kd-niao.api-key=")
                .run(context -> assertThat(context.getBean(ExpressClient.class)).isInstanceOf(Kd100ExpressClient.class));
    }

    @Test
    void testDefaultExpressClient_onlyKdNiaoConfigured() {
        runner.withPropertyValues("yudao.trade.express.client=kd_niao",
                "yudao.trade.express.kd-niao.business-id=test", "yudao.trade.express.kd-niao.api-key=test",
                "yudao.trade.express.kd100.key=")
                .run(context -> assertThat(context.getBean(ExpressClient.class)).isInstanceOf(KdNiaoExpressClient.class));
    }

}
