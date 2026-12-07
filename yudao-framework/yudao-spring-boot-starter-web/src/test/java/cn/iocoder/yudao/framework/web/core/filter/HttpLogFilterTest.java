package cn.iocoder.yudao.framework.web.core.filter;

import cn.iocoder.yudao.framework.web.config.HttpLogProperties;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class HttpLogFilterTest {

    @Test
    void shouldNotFilter_configuredFileDownload_returnsTrue() {
        HttpLogProperties properties = new HttpLogProperties();
        properties.getExcludePaths().add("/admin-api/report/{type}/export");
        TestHttpLogFilter filter = new TestHttpLogFilter(properties);
        MockHttpServletRequest request = request("/admin-api/report/sales/export");

        assertThat(filter.shouldSkip(request)).isTrue();
    }

    @Test
    void shouldNotFilter_multipartRequest_returnsTrue() {
        MockHttpServletRequest request = request("/admin-api/file/upload");
        request.setContentType("multipart/form-data; boundary=abc");

        assertThat(new TestHttpLogFilter(new HttpLogProperties()).shouldSkip(request)).isTrue();
    }

    @Test
    void shouldNotFilter_sseAndWebSocketRequests_returnsTrue() {
        TestHttpLogFilter filter = new TestHttpLogFilter(new HttpLogProperties());
        MockHttpServletRequest sse = request("/admin-api/stream");
        sse.addHeader("Accept", "text/event-stream");
        MockHttpServletRequest webSocket = request("/admin-api/socket");
        webSocket.addHeader("Upgrade", "websocket");

        assertThat(filter.shouldSkip(sse)).isTrue();
        assertThat(filter.shouldSkip(webSocket)).isTrue();
    }

    @Test
    void responseWrapper_capturesPrefixAndPassesFullResponseThrough() throws Exception {
        MockHttpServletResponse original = new MockHttpServletResponse();
        HttpLogResponseWrapper response = new HttpLogResponseWrapper(original, 4);

        response.getOutputStream().write("abcdef".getBytes());

        assertThat(original.getContentAsString()).isEqualTo("abcdef");
        assertThat(response.bodyBytes()).isEqualTo("abcd".getBytes());
        assertThat(response.isTruncated()).isTrue();
    }

    private static MockHttpServletRequest request(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(path);
        return request;
    }

    private static class TestHttpLogFilter extends HttpLogFilter {

        private TestHttpLogFilter(HttpLogProperties properties) {
            super(new WebProperties(), properties);
        }

        private boolean shouldSkip(MockHttpServletRequest request) {
            return shouldNotFilter(request);
        }
    }

}
