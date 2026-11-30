package cn.iocoder.yudao.module.product.service.youzan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads only the public product routes and product images used by the storefront. */
class YouzanMediaSource {

    static final int MIB = 1024 * 1024;
    static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern PAGE = Pattern.compile("/(?:v2/goods|wscgoods/detail)/([a-zA-Z0-9_-]{1,80})/?");
    private static final Pattern GLOBAL = Pattern.compile("\\bwindow\\._global\\s*=\\s*(?=\\{)");
    private static final Set<String> CDNS = Set.of("img.yzcdn.cn", "img01.yzcdn.cn",
            "img02.yzcdn.cn", "img03.yzcdn.cn", "img04.yzcdn.cn");

    record Page(String alias, URI detailUrl, JsonNode goodsData, Element detail) {}

    private final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
    private int remainingBytes = 64 * MIB;
    private int remainingRequests = 96;

    Page page(String productId, String productUrl) throws IOException {
        URI uri = uri(productUrl);
        String alias = alias(uri);
        if (alias == null) throw new IOException("商品链接无效");
        byte[] html = get(uri, 2 * MIB, next -> alias.equals(alias(next)));
        return parsePage(productId, uri, alias, html);
    }

    static Page parsePage(String productId, URI uri, String alias, byte[] html) throws IOException {
        Document doc = Jsoup.parse(new String(html, StandardCharsets.UTF_8));
        for (Element script : doc.select("script:not([src])")) {
            String code = script.data();
            Matcher start = GLOBAL.matcher(code);
            if (!start.find()) continue;
            // Parse one JSON value; the remaining script is never evaluated.
            JsonNode global = JSON.readTree(code.substring(start.end()));
            JsonNode data = global.path("goodsData");
            JsonNode goods = data.path("goods");
            if (!alias.equals(goods.path("alias").asText()) || !productId.equals(goods.path("id").asText())) {
                throw new IOException("来源商品编号或链接标识不一致");
            }
            String detailPath = global.path("h5_goodsdetail_showcase_inject_whitelist").asBoolean()
                    ? "/wscshop/biz-component/list.json" : "/wscdeco/biz-component/list.json";
            String host = uri.getHost().replace(".m.youzan.com", ".youzan.com");
            URI detailUrl = URI.create("https://" + host + detailPath + "?alias=" + alias
                    + "&isFastBuy=&platform=unknown&danger=0&bizName=itemDetail&queryKeys=alias%2Cplatform&stage=100&teeEnv=web");
            return new Page(alias, detailUrl, data,
                    doc.selectFirst("#js-nav-detail .showcase-components-container"));
        }
        throw new IOException("公开商品页缺少可核验的商品数据");
    }

    JsonNode components(Page page) throws IOException {
        JsonNode result = JSON.readTree(get(page.detailUrl, 2 * MIB, page.detailUrl::equals));
        if (result == null || result.path("code").asInt(-1) != 0 || !result.path("data").path("components").isArray()) {
            throw new IOException("公开详情接口未返回商品组件");
        }
        return result.path("data").path("components");
    }

    byte[] image(URI uri) throws IOException {
        return get(uri, 12 * MIB, YouzanMediaSource::isImage);
    }

    static URI uri(String url) throws IOException {
        try {
            if (url == null || url.isBlank()) throw new IllegalArgumentException();
            return URI.create(url.startsWith("//") ? "https:" + url : url);
        } catch (IllegalArgumentException ex) {
            throw new IOException("来源链接无效");
        }
    }

    static String alias(URI uri) {
        if (!validHttps(uri)) return null;
        String host = uri.getHost();
        boolean shop = host.matches("shop[0-9]{1,18}(?:\\.m)?\\.youzan\\.com") || "h5.youzan.com".equals(host);
        Matcher match = PAGE.matcher(uri.getRawPath());
        String queryAlias = null;
        for (String param : (uri.getRawQuery() == null ? "" : uri.getRawQuery()).split("&")) {
            String[] pair = param.split("=", 2);
            if (pair[0].contains("%")) return null;
            if (!pair[0].equals("alias")) continue;
            if (queryAlias != null || pair.length != 2 || !pair[1].matches("[a-zA-Z0-9_-]{1,80}")) return null;
            queryAlias = pair[1];
        }
        if (shop && match.matches() && (queryAlias == null || queryAlias.equals(match.group(1)))) return match.group(1);
        return "tuicashier.youzan.com".equals(host) && "/pay/wscgoods_order".equals(uri.getRawPath()) ? queryAlias : null;
    }

    static boolean isImage(URI uri) {
        return validHttps(uri) && CDNS.contains(uri.getHost())
                && uri.getRawPath().matches("/(?:upload_files|public_files)/[A-Za-z0-9_./!@-]+")
                && !uri.getRawPath().contains("..");
    }

    private static boolean validHttps(URI uri) {
        return uri != null && "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null
                && uri.getRawUserInfo() == null && (uri.getPort() == -1 || uri.getPort() == 443)
                && uri.getRawFragment() == null;
    }

    private byte[] get(URI uri, int limit, Predicate<URI> allowed) throws IOException {
        for (int hop = 0; hop <= 4; hop++) {
            if (!allowed.test(uri)) throw new IOException("来源地址或跳转不符合商品链接");
            if (--remainingRequests < 0 || remainingBytes <= 0) throw new IOException("超过单商品抓取上限");
            HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            try {
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(timeoutMillis());
                connection.setReadTimeout(timeoutMillis());
                int status = connection.getResponseCode();
                if (Set.of(301, 302, 303, 307, 308).contains(status)) {
                    uri = uri.resolve(uri(connection.getHeaderField("Location")));
                    continue;
                }
                if (status != 200) throw new IOException("公开来源返回 HTTP " + status);
                if (connection.getContentLengthLong() > Math.min(limit, remainingBytes)) throw new IOException("来源文件过大");
                try (var input = connection.getInputStream(); var bytes = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        timeoutMillis();
                        remainingBytes -= read;
                        if (bytes.size() + read > limit || remainingBytes < 0) throw new IOException("来源文件过大");
                        bytes.write(buffer, 0, read);
                    }
                    return bytes.toByteArray();
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("商品链接跳转次数过多");
    }

    private int timeoutMillis() throws IOException {
        long millis = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
        if (millis <= 0) throw new IOException("单商品抓取超时");
        return (int) Math.min(6000, millis);
    }

    static Map<String, String> skuImages(JsonNode skuInfo) {
        Map<String, Map<String, String>> properties = new HashMap<>();
        for (JsonNode prop : skuInfo.path("props")) {
            String key = prop.path("k_s").asText();
            if (!key.matches("s[1-5]")) continue;
            var pictures = new HashMap<String, String>();
            for (JsonNode value : prop.path("v")) {
                String source = value.path("imgUrl").asText("");
                if (!source.isBlank() && !value.path("defaultSkuImg").asBoolean()) {
                    pictures.put(value.path("id").asText(), source);
                }
            }
            properties.put(key, pictures);
        }
        Map<String, String> images = new HashMap<>();
        for (JsonNode sku : skuInfo.path("skus")) {
            String source = sku.path("imgUrl").asText("");
            for (int i = 1; source.isBlank() && i <= 5; i++) {
                String key = "s" + i;
                source = properties.getOrDefault(key, Map.of()).getOrDefault(sku.path(key).asText(), "");
            }
            images.put(sku.path("skuId").asText(), source);
        }
        if (skuInfo.path("skus").isArray() && skuInfo.path("skus").isEmpty()) {
            String id = skuInfo.path("spuStock").path("skuId").asText();
            if (!id.isBlank() && id.equals(skuInfo.path("spuPrice").path("skuId").asText())) images.put(id, "");
        }
        return images;
    }
}
