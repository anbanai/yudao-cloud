package cn.iocoder.yudao.module.pay.controller.admin.notify;

import cn.iocoder.yudao.module.pay.dal.dataobject.channel.PayChannelDO;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.yeepay.YeepayPayClient;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.yeepay.YeepayPayClientConfig;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import cn.iocoder.yudao.module.pay.service.payfund.PayFundService;
import com.yeepay.yop.sdk.auth.credentials.PKICredentialsItem;
import com.yeepay.yop.sdk.auth.credentials.YopPlatformCredentialsHolder;
import com.yeepay.yop.sdk.auth.credentials.YopSymmetricCredentials;
import com.yeepay.yop.sdk.base.auth.signer.process.YopSignProcessorFactory;
import com.yeepay.yop.sdk.base.security.encrypt.YopEncryptorFactory;
import com.yeepay.yop.sdk.security.CertTypeEnum;
import com.yeepay.yop.sdk.security.encrypt.EncryptOptions;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Security;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class PayNotifyControllerSm2Test {

    private static final String APP_KEY = "app-sm2-callback-test";
    private static final String AUTH = "yop-auth-v3/" + APP_KEY + "/2026-12-07T17:44:45Z/43200";
    private static final String BODY = "{\"orderId\":\"P-1\",\"refundRequestId\":\"R-1\",\"status\":\"SUCCESS\"}";
    private KeyPair merchant;
    private KeyPair platform;
    private PayNotifyController controller;
    private PayFundService funds;
    private ThreadPoolTaskExecutor executor;

    @BeforeEach
    void setUp() throws Exception {
        Security.addProvider(new BouncyCastleProvider());
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC", "BC");
        generator.initialize(new ECGenParameterSpec("sm2p256v1"));
        merchant = generator.generateKeyPair();
        platform = generator.generateKeyPair();
        YeepayPayClientConfig config = new YeepayPayClientConfig();
        config.setAppKey(APP_KEY);
        config.setSigningCertType("SM2");
        config.setPlatformCertSerialNo("4632476314");
        config.setPrivateKey(Base64.getEncoder().encodeToString(merchant.getPrivate().getEncoded()));
        config.setPublicKey(Base64.getEncoder().encodeToString(platform.getPublic().getEncoded()));
        PayChannelService channels = mock(PayChannelService.class);
        when(channels.getPayClient(52L)).thenReturn(new YeepayPayClient(52L, config));
        PayChannelDO channel = new PayChannelDO().setId(52L).setAppId(1L);
        channel.setTenantId(42L);
        when(channels.validExistingPayChannel(52L)).thenReturn(channel);
        controller = new PayNotifyController();
        funds = mock(PayFundService.class);
        executor = mock(ThreadPoolTaskExecutor.class);
        ReflectionTestUtils.setField(controller, "channelService", channels);
        ReflectionTestUtils.setField(controller, "payFundService", funds);
        ReflectionTestUtils.setField(controller, "yeepayEventExecutor", executor);
        when(funds.acceptYeepayEvent(anyString(), anyMap(), anyString())).thenReturn(true);
    }

    @ParameterizedTest
    @CsvSource({"/yeepay/payment,payment", "/yeepay/clearing,clearing", "/yeepay/divide,divide",
            "/yeepay/refund,refund", "/yeepay/divide-back,divide-back", "/yeepay/merchant,merchant",
            "/order/52,payment", "/refund/52,refund"})
    void signedEncryptedCallback_usesActualHttpPathAndReturnsSignedAck(String route, String eventType) throws Exception {
        String path = "/admin-api/pay/notify" + route;
        var response = mvc("/admin-api").perform(callback(path, path, "52")).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        String ackSignature = response.getHeader("x-yop-sign");
        assertThat(ackSignature).isNotBlank();
        assertThat(YopSignProcessorFactory.getSignProcessor("SM2").verify(
                response.getContentAsString().replaceAll("[ \\t\\n]", ""), ackSignature,
                new PKICredentialsItem(merchant.getPublic(), CertTypeEnum.SM2))).isTrue();
        verify(funds).acceptYeepayEvent(eq(eventType), argThat(event ->
                "P-1".equals(event.get("orderId")) && "R-1".equals(event.get("refundRequestId"))), anyString());
        verify(executor).execute(any(Runnable.class));
    }

    @ParameterizedTest
    @CsvSource({"/yeepay/payment,payment", "/yeepay/clearing,clearing", "/yeepay/divide,divide",
            "/yeepay/refund,refund", "/yeepay/divide-back,divide-back", "/yeepay/merchant,merchant",
            "/order/52,payment", "/refund/52,refund"})
    void signedEncryptedCallback_acceptsUnsignedRoutingChannelId(String route, String eventType) throws Exception {
        String path = "/admin-api/pay/notify" + route;
        var response = mvc("/admin-api").perform(callback(path, path, null)).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(YopSignProcessorFactory.getSignProcessor("SM2").verify(
                response.getContentAsString().replaceAll("[ \\t\\n]", ""), response.getHeader("x-yop-sign"),
                new PKICredentialsItem(merchant.getPublic(), CertTypeEnum.SM2))).isTrue();
        verify(funds).acceptYeepayEvent(eq(eventType), argThat(event ->
                "P-1".equals(event.get("orderId")) && "R-1".equals(event.get("refundRequestId"))), anyString());
        verify(executor).execute(any(Runnable.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"path", "header", "extraQuery"})
    void unsignedRoutingChannelId_doesNotBypassSignatureOrIgnoreOtherQueryParameters(String changed) throws Exception {
        String path = "/admin-api/pay/notify/yeepay/refund";
        var request = callback(path, "path".equals(changed) ? "/wrong-path" : path, null);
        if ("header".equals(changed)) {
            request.with(http -> {
                http.removeHeader("x-yop-content-sm3");
                http.addHeader("x-yop-content-sm3", "altered-digest");
                return http;
            });
        } else if ("extraQuery".equals(changed)) {
            request.queryParam("unexpected", "value");
        }
        MockMvc mvc = mvc("/admin-api");

        assertThatThrownBy(() -> mvc.perform(request)).hasRootCauseInstanceOf(IllegalArgumentException.class)
                .hasStackTraceContaining("易宝官方 SDK 回调签名校验失败");
        verifyNoInteractions(funds, executor);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/gateway/admin-api", "/callback-api"})
    void signedEncryptedCallback_preservesConfiguredPrefixAndContextPath(String prefix) throws Exception {
        String path = prefix + "/pay/notify/yeepay/refund";
        String contextPath = prefix.startsWith("/gateway/") ? "/gateway" : "";
        var response = mvc(prefix.substring(contextPath.length()))
                .perform(callback(path, path, "52").contextPath(contextPath)).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(200);
        verify(funds).acceptYeepayEvent(eq("refund"), anyMap(), anyString());
    }

    @ParameterizedTest
    @ValueSource(strings = {"path", "query", "header"})
    void mismatchedSignature_rejectsCallbackBeforePersistence(String changed) throws Exception {
        String path = "/admin-api/pay/notify/yeepay/refund";
        var request = callback(path, "path".equals(changed) ? "/pay/notify/yeepay/refund" : path,
                "query".equals(changed) ? "53" : "52");
        if ("header".equals(changed)) {
            request.with(http -> {
                http.removeHeader("x-yop-content-sm3");
                http.addHeader("x-yop-content-sm3", "altered-digest");
                return http;
            });
        }
        MockMvc mvc = mvc("/admin-api");

        assertThatThrownBy(() -> mvc.perform(request)).hasRootCauseInstanceOf(IllegalArgumentException.class)
                .hasStackTraceContaining("易宝官方 SDK 回调签名校验失败");
        verifyNoInteractions(funds, executor);
    }

    private MockMvc mvc(String prefix) {
        return MockMvcBuilders.standaloneSetup(controller).setCustomHandlerMapping(() -> {
            RequestMappingHandlerMapping mapping = new RequestMappingHandlerMapping();
            mapping.setPathPrefixes(Map.of(prefix, type -> true));
            return mapping;
        }).build();
    }

    private MockHttpServletRequestBuilder callback(String path, String signedPath, String signedChannelId) {
        byte[] workKey = "0123456789abcdef".getBytes(StandardCharsets.UTF_8);
        String iv = Base64.getUrlEncoder().withoutPadding().encodeToString(workKey);
        EncryptOptions options = new EncryptOptions(new YopSymmetricCredentials(APP_KEY, iv),
                "SM4/CBC/PKCS5Padding");
        options.setIv(iv);
        String body = YopEncryptorFactory.getEncryptor("SM4/CBC/PKCS5Padding").encryptToBase64(BODY, options);
        EncryptOptions keyOptions = new EncryptOptions(new YopPlatformCredentialsHolder().withAppKey(APP_KEY)
                .withSerialNo("6356078004")
                .withCredentials(new PKICredentialsItem(merchant.getPublic(), CertTypeEnum.SM2)));
        String encryptedKey = YopEncryptorFactory.getEncryptor("SM2").encryptToBase64(workKey, keyOptions);
        Map<String, String> signedHeaders = new LinkedHashMap<>();
        signedHeaders.put("content-length", Integer.toString(body.getBytes(StandardCharsets.UTF_8).length));
        signedHeaders.put("content-type", "application/json");
        signedHeaders.put("x-yop-content-sm3", cn.hutool.crypto.SmUtil.sm3(body));
        signedHeaders.put("x-yop-encrypt", "yop-encrypt-v1/6356078004/SM4_CBC_PKCS5Padding/"
                + encryptedKey + "/" + iv + "/stream//");
        signedHeaders.put("x-yop-request-id", "sm2-callback-test-request");
        String canonicalHeaders = signedHeaders.entrySet().stream()
                .map(entry -> normalize(entry.getKey()) + ":" + normalize(entry.getValue()))
                .sorted().collect(Collectors.joining("\n"));
        String query = signedChannelId == null ? "" : "channelId=" + signedChannelId;
        String plain = AUTH + "\nPOST\n" + signedPath + "\n" + query + "\n" + canonicalHeaders;
        String signature = YopSignProcessorFactory.getSignProcessor("SM2").sign(plain,
                new PKICredentialsItem(platform.getPrivate(), CertTypeEnum.SM2));
        var request = post(path).queryParam("channelId", "52").content(body);
        signedHeaders.forEach(request::header);
        request.header("x-yop-sign-serial-no", "4632476314");
        request.header("authorization", "YOP-SM2-SM3 " + AUTH + "/"
                + String.join(";", signedHeaders.keySet()) + "/" + signature + "$SM3");
        return request;
    }

    private static String normalize(String value) {
        return java.net.URLEncoder.encode(value, StandardCharsets.UTF_8)
                .replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
    }
}
