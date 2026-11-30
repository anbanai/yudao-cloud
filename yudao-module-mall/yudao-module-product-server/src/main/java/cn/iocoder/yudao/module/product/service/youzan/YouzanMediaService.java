package cn.iocoder.yudao.module.product.service.youzan;

import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.infra.enums.FileUploadSceneEnum;
import com.fasterxml.jackson.databind.JsonNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.util.UUID;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class YouzanMediaService {
    private final FileApi files;

    public YouzanMediaService(FileApi files) {
        this.files = files;
    }

    public record Assets(List<String> gallery, Map<String, String> skuImages, String description,
                         int imageCount, List<String> issues, String cover) {
        public Assets(List<String> gallery, Map<String, String> skuImages, String description, int imageCount,
                      List<String> issues) {
            this(gallery, skuImages, description, imageCount, issues, gallery.isEmpty() ? null : gallery.get(0));
        }
    }

    public Assets fetch(String productId, String productUrl, Set<String> skuIds) {
        return fetch(productId, productUrl, skuIds, new YouzanMediaSource());
    }

    Assets fetch(String productId, String productUrl, Set<String> skuIds, YouzanMediaSource source) {
        List<String> gallery = new ArrayList<>();
        Map<String, String> skuImages = new LinkedHashMap<>();
        String description = "";
        String cover = null;
        Transfer transfer = new Transfer(source);
        try {
            YouzanMediaSource.Page page = source.page(productId, productUrl);
            JsonNode pictures = page.goodsData().path("goods").path("pictures");
            if (!pictures.isArray() || pictures.isEmpty()) transfer.issues.add("封面和轮播图：公开商品无图片");
            for (int i = 0; i < pictures.size(); i++) {
                if (i >= 80) {
                    transfer.issues.add("轮播图第 " + (i + 1) + " 张起超过处理上限");
                    break;
                }
                String label = i == 0 ? "封面（轮播图第 1 张）" : "轮播图第 " + (i + 1) + " 张";
                List<String> image = transfer.image(pictures.path(i).path("url").asText(""), false, label);
                if (i == 0 && !image.isEmpty()) cover = image.get(0);
                gallery.addAll(image);
            }
            Map<String, String> sources = YouzanMediaSource.skuImages(page.goodsData().path("skuInfo"));
            for (String skuId : skuIds) {
                String url = sources.get(skuId);
                if (url == null) transfer.issues.add("SKU " + skuId + "：公开商品未找到此规格");
                else if (!url.isBlank()) {
                    List<String> local = transfer.image(url, false, "SKU " + skuId + " 规格图");
                    if (!local.isEmpty()) skuImages.put(skuId, local.get(0));
                }
            }
            description = description(page, transfer);
        } catch (IOException | RuntimeException ex) {
            transfer.issues.add("商品 " + productId + " 公开资料：" + failure(ex));
        }
        return new Assets(List.copyOf(gallery), Map.copyOf(skuImages), description,
                transfer.uploads, List.copyOf(transfer.issues), cover);
    }

    private String description(YouzanMediaSource.Page page, Transfer transfer) {
        Document fragment = Document.createShell("");
        Element body = fragment.body();
        if (page.detail() != null && (!page.detail().text().isBlank() || page.detail().selectFirst("img") != null)) {
            body.append(page.detail().html());
        } else {
            try {
                JsonNode components = transfer.source.components(page);
                for (int index = 0; index < components.size(); index++) {
                    if (index >= 128) {
                        transfer.issues.add("详情第 " + (index + 1) + " 个组件起超过处理上限");
                        break;
                    }
                    appendComponent(body, components.get(index), index + 1, transfer.issues);
                }
            } catch (IOException | RuntimeException ex) {
                transfer.issues.add("商品详情：" + failure(ex));
            }
        }
        body.select("script,style,noscript,template,iframe,svg").remove();
        int position = 0;
        for (Element image : body.select("img")) {
            if (++position > 100) {
                if (position == 101) transfer.issues.add("详情图第 101 张起超过处理上限");
            } else {
                String url = image.hasAttr("data-src") ? image.attr("data-src") : image.attr("src");
                for (String local : transfer.image(url, true, "详情图第 " + position + " 张")) {
                    image.before(new Element("img").attr("src", local));
                }
            }
            image.remove();
        }
        Document clean = new Cleaner(new Safelist().addTags("p", "br", "div", "span", "h1", "h2", "h3", "h4",
                "strong", "em", "b", "i", "u", "ol", "ul", "li", "table", "tbody", "tr", "td", "th", "img")
                .addAttributes("img", "src")).clean(fragment);
        clean.outputSettings().prettyPrint(false);
        if (clean.body().text().isBlank() && clean.selectFirst("img") == null) {
            transfer.issues.add("商品详情：公开商品缺少可迁移的图文详情");
            return "";
        }
        return clean.body().html();
    }

    private void appendComponent(Element body, JsonNode component, int position, List<String> issues) {
        int before = body.childNodeSize();
        switch (component.path("type").asText()) {
            case "rich_text" -> body.append(component.path("content").asText(""));
            case "image_ad" -> {
                for (JsonNode image : component.path("list")) {
                    body.appendElement("p").appendElement("img").attr("src", image.path("image_url").asText(""));
                }
            }
            case "title_text" -> {
                if (!component.path("title").asText("").isBlank()) body.appendElement("h2").text(component.get("title").asText());
                if (!component.path("desc").asText("").isBlank()) body.appendElement("p").text(component.get("desc").asText());
            }
            default -> { }
        }
        if (body.childNodeSize() == before) issues.add("详情第 " + position + " 个组件缺少可识别的图文");
    }

    private static String failure(Exception ex) {
        return ex instanceof IOException && ex.getClass() == IOException.class
                ? ex.getMessage() : "来源读取、图片处理或产品文件上传失败";
    }

    private final class Transfer {
        private final YouzanMediaSource source;
        private final List<String> issues = new ArrayList<>();
        private final Map<URI, List<String>> productImages = new HashMap<>();
        private final Map<URI, List<String>> detailImages = new HashMap<>();
        private int uploads;

        private Transfer(YouzanMediaSource source) {
            this.source = source;
        }

        private List<String> image(String url, boolean detail, String label) {
            try {
                URI uri = YouzanMediaSource.uri(url);
                if (!YouzanMediaSource.isImage(uri)) throw new IOException("图片来源地址无效");
                var cache = detail ? detailImages : productImages;
                if (cache.containsKey(uri)) return cache.get(uri);
                List<YouzanImageEncoder.Image> encoded = YouzanImageEncoder.encode(source.image(uri), detail);
                List<String> local = new ArrayList<>();
                for (var image : encoded) {
                    if (uploads >= 160) throw new IOException("超过单商品图片上传上限");
                    String path = files.createFile(image.bytes(), UUID.randomUUID() + "." + image.extension(), "product",
                            image.type(), FileUploadSceneEnum.PRODUCT);
                    if (path == null || path.isBlank()) throw new IOException("产品文件上传失败");
                    uploads++;
                    local.add(path);
                }
                cache.put(uri, List.copyOf(local));
                return local;
            } catch (IOException | RuntimeException ex) {
                issues.add(label + "：" + failure(ex));
                return List.of();
            }
        }
    }
}
