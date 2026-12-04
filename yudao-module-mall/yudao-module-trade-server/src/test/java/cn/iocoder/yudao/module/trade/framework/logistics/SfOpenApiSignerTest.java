package cn.iocoder.yudao.module.trade.framework.logistics;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SfOpenApiSignerTest {

    @Test
    void sign_usesSfUrlEncodedMd5Contract() {
        String digest = SfOpenApiSigner.sign("{\"orderId\":\"A001\"}", 1710000000L, "secret");

        assertThat(digest).isEqualTo("1a5QIVwMJRyjJLFwfNibUw==");
    }

    @Test
    void signSimple_usesRawUtf8Md5Contract() {
        String digest = SfOpenApiSigner.signSimple(
                "{\"language\":\"zh-CN\",\"orderId\":\"QIAO-20200618-004\"}",
                12312334453453L, "fjcg5PGKaNpPSHFAZ4QsCOkV71R3zVci");

        assertThat(digest).isEqualTo("OwYXm3XG9fjHK7A+/t7Ckw==");
    }

    @Test
    void sign_usesSimpleModeWhenSelected() {
        String digest = SfOpenApiSigner.sign("{\"orderId\":\"A001\"}", 1710000000L, "secret", "SIMPLE_MD5");

        assertThat(digest).isEqualTo(SfOpenApiSigner.signSimple("{\"orderId\":\"A001\"}", 1710000000L, "secret"));
    }

}
