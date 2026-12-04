package cn.iocoder.yudao.module.infra.controller.app.config;

import cn.iocoder.yudao.framework.common.exception.ServiceException;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.config.YudaoWebAutoConfiguration;
import cn.iocoder.yudao.module.infra.dal.dataobject.config.ConfigDO;
import cn.iocoder.yudao.module.infra.service.config.ConfigService;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import static cn.iocoder.yudao.module.infra.enums.ErrorCodeConstants.CONFIG_GET_VALUE_ERROR_IF_VISIBLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AppConfigControllerTest {

    private final ConfigService configService = mock(ConfigService.class);
    private final AppConfigController controller = new AppConfigController();

    AppConfigControllerTest() {
        ReflectionTestUtils.setField(controller, "configService", configService);
    }

    @Test
    void getConfigValue_registersAppApiPath() {
        WebProperties properties = new WebProperties();
        RequestMappingHandlerMapping handlerMapping = new YudaoWebAutoConfiguration()
                .webMvcRegistrations(properties).getRequestMappingHandlerMapping();

        try (GenericApplicationContext context = new GenericApplicationContext()) {
            context.registerBean(AppConfigController.class);
            context.registerBean(ConfigService.class, () -> configService);
            context.refresh();
            handlerMapping.setApplicationContext(context);
            handlerMapping.afterPropertiesSet();

            assertThat(handlerMapping.getHandlerMethods().keySet())
                    .anySatisfy(mapping -> assertThat(mapping.getPatternValues())
                            .contains("/app-api/infra/config/get-value-by-key"));
        }
    }

    @Test
    void getConfigValue_returnsVisibleValue() {
        when(configService.getConfigByKey("shopro.share.cover"))
                .thenReturn(new ConfigDO().setValue("cover-url").setVisible(true));

        assertThat(controller.getConfigValue("shopro.share.cover").getCheckedData()).isEqualTo("cover-url");
    }

    @Test
    void getConfigValue_returnsNullWhenConfigDoesNotExist() {
        when(configService.getConfigByKey("missing.key")).thenReturn(null);

        assertThat(controller.getConfigValue("missing.key").getCheckedData()).isNull();
    }

    @Test
    void getConfigValue_rejectsInvisibleConfig() {
        when(configService.getConfigByKey("secret.key"))
                .thenReturn(new ConfigDO().setValue("secret").setVisible(false));

        assertThatThrownBy(() -> controller.getConfigValue("secret.key"))
                .isInstanceOfSatisfying(ServiceException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(CONFIG_GET_VALUE_ERROR_IF_VISIBLE.getCode()));
    }

}
