package cn.iocoder.yudao.module.infra.controller.admin.share;

import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.framework.test.core.ut.BaseDbUnitTest;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import cn.iocoder.yudao.framework.web.config.YudaoWebAutoConfiguration;
import cn.iocoder.yudao.module.infra.controller.app.config.AppConfigController;
import cn.iocoder.yudao.module.infra.service.config.ConfigServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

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
                {"default":"default.jpg","home":"home.jpg","user":"user.jpg","pages":{"page:123":"page.jpg"}}
                """;
        saveAndReadBack(original);
        saveAndReadBack("""
                {"default":"new.jpg","home":"","user":"user.jpg","pages":{}}
                """);
    }

    @Test
    void testSaveConfig_multipleValidUrlsExceed500CharactersInTotal() throws Exception {
        String url = "https://cdn.example.com/" + "a".repeat(150) + ".jpg";
        saveAndReadBack("""
                {"default":"%s","home":"%s","user":"%s","pages":{"page:123":"%s"}}
                """.formatted(url, url, url, url));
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
