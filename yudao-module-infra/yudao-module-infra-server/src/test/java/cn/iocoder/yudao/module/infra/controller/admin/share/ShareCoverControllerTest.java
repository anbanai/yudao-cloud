package cn.iocoder.yudao.module.infra.controller.admin.share;

import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.config.YudaoWebAutoConfiguration;
import cn.iocoder.yudao.module.infra.controller.app.config.AppConfigController;
import cn.iocoder.yudao.module.infra.dal.dataobject.config.ConfigDO;
import cn.iocoder.yudao.module.infra.dal.mysql.config.ConfigMapper;
import cn.iocoder.yudao.module.infra.service.config.ConfigServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Import({ShareCoverController.class, AppConfigController.class, ConfigServiceImpl.class,
        ObjectMapper.class, ValidationAutoConfiguration.class, ShareCoverControllerTest.MethodSecurity.class})
class ShareCoverControllerTest extends BaseDbUnitTest {

    @EnableMethodSecurity
    static class MethodSecurity {
    }

    @MockitoBean(name = "ss")
    private SecurityFrameworkService security;

    @Resource
    private ShareCoverController controller;
    @Resource
    private AppConfigController appConfigController;
    @Resource
    private ObjectMapper objectMapper;
    @Resource
    private ConfigMapper configMapper;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        when(security.hasPermission("infra:share-cover:save")).thenReturn(true);
        var registrations = new YudaoWebAutoConfiguration().webMvcRegistrations(new WebProperties());
        mvc = MockMvcBuilders.standaloneSetup(controller, appConfigController)
                .setCustomHandlerMapping(registrations::getRequestMappingHandlerMapping).build();
    }

    @Test
    void testSaveConfig_createAndUpdateThroughAdminApi() throws Exception {
        String original = """
                {"default":"default.jpg","defaultTitle":"发现一杯好茶","home":"home.jpg","homeTitle":"白茶溯源专场","user":"user.jpg","userTitle":"邀你一起品茶","pages":{"page:123":"page.jpg"},"pageTitles":{"page:123":"茶山直播"}}
                """;
        saveAndReadBack(original);
        saveAndReadBack("""
                {"default":"new.jpg","defaultTitle":"","home":"","homeTitle":"","user":"user.jpg","userTitle":"","pages":{},"pageTitles":{}}
                """);
    }

    @Test
    void testSaveConfig_multipleValidUrlsExceed500CharactersInTotal() throws Exception {
        String url = "https://cdn.example.com/" + "a".repeat(150) + ".jpg";
        saveAndReadBack("""
                {"default":"%s","defaultTitle":"默认宣传语","home":"%s","homeTitle":"首页宣传语","user":"%s","userTitle":"个人中心宣传语","pages":{"page:123":"%s"},"pageTitles":{"page:123":"页面宣传语"}}
                """.formatted(url, url, url, url));
    }

    @ParameterizedTest
    @ValueSource(strings = {"defaultTitle", "homeTitle", "userTitle"})
    void testSaveConfig_rejectsOversizedTitle(String field) throws Exception {
        mvc.perform(put("/admin-api/infra/share-cover/save").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(field, "a".repeat(201)))))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin-api/infra/share-cover/get"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.homeTitle").value(""));
    }

    @Test
    void testGetConfig_legacyCoverOnlyConfiguration() throws Exception {
        configMapper.insert(new ConfigDO().setConfigKey("shopro.share.cover").setCategory("商城基础")
                .setName("小程序分享封面").setType(2).setVisible(true)
                .setValue("{\"default\":\"legacy.jpg\",\"pages\":{\"page:123\":\"page.jpg\"}}"));
        mvc.perform(get("/admin-api/infra/share-cover/get"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.default").value("legacy.jpg"))
                .andExpect(jsonPath("$.data.defaultTitle").value(""))
                .andExpect(jsonPath("$.data.homeTitle").value(""))
                .andExpect(jsonPath("$.data.userTitle").value(""))
                .andExpect(jsonPath("$.data.pageTitles").isEmpty());
    }

    @Test
    void testSaveConfig_rejectsOversizedCustomPageTitle() throws Exception {
        mvc.perform(put("/admin-api/infra/share-cover/save").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("pageTitles", Map.of("page:123", "a".repeat(201))))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testSaveConfig_rejectsTooManyCustomPageTitles() throws Exception {
        Map<String, String> titles = new LinkedHashMap<>();
        for (int i = 0; i < 101; i++) {
            titles.put("page:" + i, "宣传语");
        }
        mvc.perform(put("/admin-api/infra/share-cover/save").contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("pageTitles", titles))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void testSaveConfig_acceptsTitleLengthBoundary() throws Exception {
        String title = "茶".repeat(200);
        String json = objectMapper.writeValueAsString(Map.of(
                "default", "", "defaultTitle", title, "home", "", "homeTitle", title,
                "user", "", "userTitle", title, "pages", Map.of(), "pageTitles", Map.of("page:123", title)));
        saveAndReadBack(json);
    }

    @Test
    void testSaveConfig_requiresSavePermission() throws Exception {
        when(security.hasPermission("infra:share-cover:save")).thenReturn(false);
        assertThatThrownBy(() -> mvc.perform(put("/admin-api/infra/share-cover/save")
                .contentType(MediaType.APPLICATION_JSON).content("{\"home\":\"forbidden.jpg\"}")))
                .isInstanceOf(ServletException.class).hasCauseInstanceOf(AccessDeniedException.class);
        mvc.perform(get("/admin-api/infra/share-cover/get"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.home").value(""));
    }

    @Test
    void testSaveConfig_rejectsOversizedUrl() throws Exception {
        mvc.perform(put("/admin-api/infra/share-cover/save").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"home\":\"" + "a".repeat(501) + "\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/admin-api/infra/share-cover/get"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.home").value(""));
    }

    private void saveAndReadBack(String json) throws Exception {
        mvc.perform(put("/admin-api/infra/share-cover/save").contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(true));
        String response = mvc.perform(get("/admin-api/infra/share-cover/get"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertEquals(objectMapper.readTree(json), objectMapper.readTree(response).get("data"));
        String appResponse = mvc.perform(get("/app-api/infra/config/get-value-by-key").param("key", "shopro.share.cover"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String value = objectMapper.readTree(appResponse).get("data").asText();
        assertEquals(objectMapper.readTree(json), objectMapper.readTree(value));
    }
}
