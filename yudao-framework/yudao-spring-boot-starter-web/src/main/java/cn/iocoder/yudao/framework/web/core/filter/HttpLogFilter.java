package cn.iocoder.yudao.framework.web.core.filter;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.framework.web.config.HttpLogProperties;
import cn.iocoder.yudao.framework.web.config.WebProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.util.WebUtils;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static cn.iocoder.yudao.framework.apilog.core.interceptor.ApiAccessLogInterceptor.ATTRIBUTE_HANDLER_METHOD;

/** 单条 HTTP 诊断日志，文件和流式接口在包装响应之前放行。 */
@Slf4j
public class HttpLogFilter extends ApiRequestFilter {

    static final int MAX_BODY_BYTES = 64 * 1024;
    private static final String TOO_LARGE = "[omitted: over 64 KiB]";
    private static final String REDACTED = "******";
    private static final Set<String> SENSITIVE_KEYS = Set.of("authorization", "proxyauthorization", "cookie",
            "setcookie", "apikey", "xapikey", "loginuser", "secret", "privatekey");

    private final List<String> excludedPaths;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public HttpLogFilter(WebProperties properties, HttpLogProperties httpLogProperties) {
        super(properties);
        this.excludedPaths = httpLogProperties.getExcludePaths();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (super.shouldNotFilter(request) || isFileType(request.getContentType())
                || "websocket".equalsIgnoreCase(request.getHeader("Upgrade"))) {
            return true;
        }
        for (String accept : Collections.list(request.getHeaders("Accept"))) {
            if (accept.toLowerCase(Locale.ROOT).contains(MediaType.TEXT_EVENT_STREAM_VALUE) || isFileType(accept)) {
                return true;
            }
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return excludedPaths.stream().anyMatch(pattern -> pathMatcher.match(pattern, path));
    }

    private static boolean isFileType(String type) {
        if (type == null) {
            return false;
        }
        String value = type.toLowerCase(Locale.ROOT);
        return value.startsWith("multipart/") || value.startsWith("image/") || value.startsWith("audio/")
                || value.startsWith("video/") || value.startsWith("application/octet-stream")
                || value.startsWith("application/pdf") || value.startsWith("application/zip")
                || value.startsWith("application/vnd.openxmlformats") || value.startsWith("application/vnd.ms-");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        HttpLogResponseWrapper wrapper = new HttpLogResponseWrapper(response, MAX_BODY_BYTES);
        boolean completed = false;
        try {
            chain.doFilter(request, wrapper);
            completed = true;
        } finally {
            try {
                if (!request.isAsyncStarted() && !isFileType(response.getContentType())
                        && response.getHeader("Content-Disposition") == null) {
                    writeLog(request, wrapper, start, completed);
                }
            } catch (RuntimeException | IOException ignored) {
                log.warn("[httpLog] 无法生成 HTTP 诊断日志");
            }
        }
    }

    private void writeLog(HttpServletRequest request, HttpLogResponseWrapper response, long start, boolean completed)
            throws IOException {
        HandlerMethod handler = (HandlerMethod) request.getAttribute(ATTRIBUTE_HANDLER_METHOD);
        ApiAccessLog policy = handler == null ? null : handler.getMethodAnnotation(ApiAccessLog.class);
        if (policy != null && !policy.enable()) {
            return;
        }
        List<String> extraKeys = policy == null ? List.of() : Arrays.asList(policy.sanitizeKeys());
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("method", request.getMethod());
        record.put("url", request.getRequestURL().toString());
        Map<String, Object> headers = new LinkedHashMap<>();
        for (String name : Collections.list(request.getHeaderNames())) {
            headers.put(name, sensitive(name, extraKeys) ? REDACTED : Collections.list(request.getHeaders(name)));
        }
        record.put("requestHeaders", headers);
        if (policy == null || policy.requestEnable()) {
            Map<String, Object> params = new LinkedHashMap<>();
            request.getParameterMap().forEach((key, value) -> params.put(key, sensitive(key, extraKeys) ? REDACTED : value));
            record.put("requestParams", params);
            CacheRequestBodyWrapper cached = WebUtils.getNativeRequest(request, CacheRequestBodyWrapper.class);
            if (cached != null) {
                record.put("requestBody", cached.getContentLength() > MAX_BODY_BYTES ? TOO_LARGE
                        : sanitizedJson(cached.getInputStream().readAllBytes(), extraKeys));
            } else if (request.getContentType() != null && request.getContentType().startsWith(MediaType.APPLICATION_FORM_URLENCODED_VALUE)) {
                record.put("requestBody", params);
            }
        }
        if (completed || response.isCommitted()) {
            record.put("status", response.getStatus());
        } else {
            record.put("outcome", "exception");
        }
        Map<String, Object> responseHeaders = new LinkedHashMap<>();
        response.getHeaderNames().forEach(name -> responseHeaders.put(name,
                sensitive(name, extraKeys) ? REDACTED : response.getHeaders(name)));
        record.put("responseHeaders", responseHeaders);
        if (policy == null || policy.responseEnable()) {
            record.put("responseBody", response.isTruncated() ? TOO_LARGE
                    : bodyForLog(response.bodyBytes(), response.getContentType(), extraKeys));
        }
        record.put("durationMs", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        log.info("[httpLog] {}", JsonUtils.toJsonString(record));
    }

    private static Object sanitizedJson(byte[] bytes, List<String> extraKeys) {
        if (bytes.length > MAX_BODY_BYTES) {
            return TOO_LARGE;
        }
        if (bytes.length == 0) {
            return null;
        }
        try {
            JsonNode node = JsonUtils.getObjectMapper().readTree(bytes);
            sanitize(node, extraKeys);
            return node;
        } catch (IOException ignored) {
            return "[omitted: non-JSON body]";
        }
    }

    private static Object bodyForLog(byte[] bytes, String contentType, List<String> extraKeys) {
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).contains("json")) {
            return sanitizedJson(bytes, extraKeys);
        }
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("text/")) {
            return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        }
        return null;
    }

    private static void sanitize(JsonNode node, List<String> extraKeys) {
        if (node instanceof ObjectNode object) {
            object.properties().forEach(entry -> {
                if (sensitive(entry.getKey(), extraKeys)) {
                    object.put(entry.getKey(), REDACTED);
                } else {
                    sanitize(entry.getValue(), extraKeys);
                }
            });
        } else if (node != null && node.isArray()) {
            node.forEach(child -> sanitize(child, extraKeys));
        }
    }

    private static boolean sensitive(String name, List<String> extraKeys) {
        String key = name.toLowerCase(Locale.ROOT).replace("-", "").replace("_", "");
        return SENSITIVE_KEYS.contains(key) || key.endsWith("token") || key.contains("password")
                || key.endsWith("secret") || extraKeys.stream().anyMatch(name::equalsIgnoreCase);
    }

}
