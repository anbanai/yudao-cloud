package cn.iocoder.yudao.module.product.service.youzan;

import cn.iocoder.yudao.module.infra.api.file.FileApi;
import cn.iocoder.yudao.module.infra.enums.FileUploadSceneEnum;
import cn.iocoder.yudao.module.infra.framework.file.core.utils.FileUploadPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class YouzanMediaServiceTest {
    private static final URI PAGE = URI.create("https://shop17.m.youzan.com/v2/goods/demo");
    private static final String COVER = "https://img01.yzcdn.cn/upload_files/cover.jpg";
    private static final String DETAIL = "https://img01.yzcdn.cn/upload_files/detail.png";
    private static final String GLOBAL = """
            <script>window._global = {"h5_goodsdetail_showcase_inject_whitelist":true,"goodsData":{
            "goods":{"id":923,"alias":"demo","pictures":[{"url":"%s"}]},
            "skuInfo":{"props":[{"k_s":"s2","v":[{"id":1,"imgUrl":"%s"},{"id":2}]}],
            "skus":[{"skuId":71,"s2":"1"},{"skuId":72,"s2":"2"}]}}}; ignored();</script>
            """.formatted(COVER, COVER);

    @Test
    void testRoutes_andProductIdentity() throws Exception {
        assertEquals("demo", YouzanMediaSource.alias(PAGE));
        assertEquals("demo", YouzanMediaSource.alias(URI.create("https://shop17.m.youzan.com/wscgoods/detail/demo")));
        assertEquals("demo", YouzanMediaSource.alias(URI.create("https://tuicashier.youzan.com/pay/wscgoods_order?alias=demo")));
        for (String url : List.of("https://shop17.m.youzan.com/v2/goods/demo?alias=other",
                "https://tuicashier.youzan.com/pay/wscgoods_order?alias=a&alias=b",
                "https://tuicashier.youzan.com/pay/other?alias=demo", "https://127.0.0.1/v2/goods/demo",
                "https://shop17.m.youzan.com@other.test/v2/goods/demo", "http://h5.youzan.com/v2/goods/demo",
                "https://shop17.m.youzan.com:8888/v2/goods/demo", "https://shop17.m.youzan.com.test/v2/goods/demo")) {
            assertNull(YouzanMediaSource.alias(URI.create(url)), url);
        }
        assertFalse(YouzanMediaSource.isImage(URI.create("https://img01.yzcdn.cn/not-product/a.png")));
        assertFalse(YouzanMediaSource.isImage(URI.create("https://other.test/upload_files/a.png")));
        byte[] html = GLOBAL.getBytes(StandardCharsets.UTF_8);
        assertThrows(IOException.class, () -> YouzanMediaSource.parsePage("924", PAGE, "demo", html));
        assertThrows(IOException.class, () -> YouzanMediaSource.parsePage("923", PAGE, "other", html));
        assertEquals("/wscshop/biz-component/list.json", YouzanMediaSource.parsePage("923", PAGE, "demo", html).detailUrl().getPath());
    }

    @Test
    void testGalleryAndSkuReuse_detailOrderAndSanitization() throws Exception {
        String components = """
                [{"type":"rich_text","content":"<p>A<img src='%s' onload='bad()'>B</p><script>bad()</script>"},
                {"type":"image_ad","list":[{"image_url":"%s"}]},
                {"type":"title_text","title":"C"}]
                """.formatted(DETAIL, DETAIL);
        Fixture fixture = new Fixture(GLOBAL + "<img src='https://other.test/logo.jpg'>", components);
        var assets = fixture.fetch(Set.of("71", "72"));
        assertEquals(List.of("/files/1"), assets.gallery());
        assertEquals("/files/1", assets.skuImages().get("71"));
        assertFalse(assets.skuImages().containsKey("72"));
        assertEquals(List.of(COVER, DETAIL), fixture.downloads);
        assertEquals(2, assets.imageCount());
        assertEquals(List.of(), assets.issues());
        assertEquals("<p>A<img src=\"/files/2\">B</p><p><img src=\"/files/2\"></p><h2>C</h2>", assets.description());
    }

    @Test
    void testMissingSku_failedDetailAndPartialGallery() throws Exception {
        String missing = "https://img01.yzcdn.cn/upload_files/missing.jpg";
        String html = GLOBAL.replace("{\"url\":\"" + COVER + "\"}", "{\"url\":\"" + COVER + "\"},{\"url\":\"" + missing + "\"}")
                + "<div id='js-nav-detail'><div class='showcase-components-container'><img src='" + missing + "'></div>"
                + "<div>商品说明（价格说明）</div></div>";
        Fixture fixture = new Fixture(html, "[]");
        var assets = fixture.fetch(Set.of("99"));
        assertEquals(List.of("/files/1"), assets.gallery());
        assertTrue(assets.issues().stream().anyMatch(s -> s.contains("轮播图第 2 张")));
        assertTrue(assets.issues().stream().anyMatch(s -> s.contains("详情图第 1 张")));
        assertTrue(assets.issues().stream().anyMatch(s -> s.contains("SKU 99")));
        assertTrue(assets.description().isEmpty());
    }

    @Test
    void testMissingDescriptionIsAllowed() throws Exception {
        var assets = new Fixture(GLOBAL, "[]").fetch(Set.of("71", "72"));

        assertTrue(assets.description().isEmpty());
        assertTrue(assets.issues().isEmpty());
    }

    @Test
    void testStorageFailureIdentifiesReferencedSkuAndRetainsOtherImages() throws Exception {
        Fixture fixture = new Fixture(GLOBAL.replace("\"imgUrl\":\"" + COVER, "\"imgUrl\":\"" + DETAIL),
                "[{\"type\":\"rich_text\",\"content\":\"详情文字\"}]");
        doReturn("/files/cover").doThrow(new IllegalStateException("storage unavailable")).when(fixture.files)
                .createFile(any(byte[].class), anyString(), eq("product"), anyString(), eq(FileUploadSceneEnum.PRODUCT));
        var assets = fixture.fetch(Set.of("71"));
        assertEquals(List.of("/files/cover"), assets.gallery());
        assertEquals("/files/cover", assets.cover());
        assertTrue(assets.skuImages().isEmpty());
        assertEquals(1, assets.imageCount());
        assertEquals("详情文字", assets.description());
        assertTrue(assets.issues().stream().anyMatch(issue -> issue.contains("SKU 71 规格图")));
    }

    @Test
    void testMissingCoverKeepsLaterSliderButLeavesCoverEmpty() throws Exception {
        String html = GLOBAL.replace("{\"url\":\"" + COVER + "\"}",
                "{\"url\":\"https://img01.yzcdn.cn/upload_files/missing.png\"},{\"url\":\"" + COVER + "\"}");
        var assets = new Fixture(html, "[]").fetch(Set.of("71"));
        assertNull(assets.cover());
        assertEquals(List.of("/files/1"), assets.gallery());
        assertTrue(assets.issues().stream().anyMatch(issue -> issue.contains("封面（轮播图第 1 张）")));
    }

    @Test
    void testTallCompressibleImageKeepsOnePartAndScalesByWidth() throws Exception {
        BufferedImage image = new BufferedImage(2000, 5000, BufferedImage.TYPE_INT_RGB);
        var encoded = YouzanImageEncoder.encode(png(image), true);
        assertEquals(1, encoded.size());
        BufferedImage detail = ImageIO.read(new ByteArrayInputStream(encoded.get(0).bytes()));
        assertEquals(1600, detail.getWidth());
        assertEquals(4000, detail.getHeight());
    }

    @Test
    void testDefaultSkuRequiresMatchingStockAndPriceIds() throws Exception {
        String sku = "{\"skus\":[],\"spuPrice\":{\"skuId\":71},\"spuStock\":{\"skuId\":71}}";
        assertTrue(YouzanMediaSource.skuImages(YouzanMediaSource.JSON.readTree(sku)).containsKey("71"));
        assertTrue(YouzanMediaSource.skuImages(YouzanMediaSource.JSON.readTree(sku.replace("71}", "72}").replaceFirst("72", "71"))).isEmpty());
    }

    @Test
    void testOpaqueInputWithAlphaChannelResizesToJpeg() throws Exception {
        BufferedImage input = new BufferedImage(1800, 750, BufferedImage.TYPE_INT_ARGB);
        int[] row = new int[input.getWidth()];
        java.util.Arrays.fill(row, 0xffaa7711);
        for (int y = 0; y < input.getHeight(); y++) input.setRGB(0, y, row.length, 1, row, 0, row.length);
        var result = YouzanImageEncoder.encode(png(input), false).get(0);
        assertEquals("jpg", result.extension());
        BufferedImage actual = ImageIO.read(new ByteArrayInputStream(result.bytes()));
        assertEquals(1600, actual.getWidth());
        assertEquals(667, actual.getHeight());
        assertThrows(IOException.class, () -> YouzanImageEncoder.encode("<html/>".getBytes(StandardCharsets.UTF_8), false));
    }

    @Test
    void testLargeProductPhotoUsesSubsamplingBeforeResizing() throws Exception {
        BufferedImage original = new BufferedImage(4912, 6833, BufferedImage.TYPE_BYTE_BINARY);
        var encoded = YouzanImageEncoder.encode(png(original), false);
        assertEquals(1, encoded.size());
        BufferedImage normalized = ImageIO.read(new ByteArrayInputStream(encoded.get(0).bytes()));
        assertEquals(1150, normalized.getWidth());
        assertEquals(1600, normalized.getHeight());
    }

    @Test
    void testExtremeSourceDimensionsAreRejectedBeforeDecoding() throws Exception {
        // Rewrite only the synthetic IHDR dimensions and CRC; no oversized raster is constructed.
        byte[] bytes = png(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB));
        java.nio.ByteBuffer header = java.nio.ByteBuffer.wrap(bytes);
        header.putInt(16, 16000);
        header.putInt(20, 16000);
        var crc = new java.util.zip.CRC32();
        crc.update(bytes, 12, 17);
        header.putInt(29, (int) crc.getValue());
        assertTrue(assertThrows(IOException.class, () -> YouzanImageEncoder.encode(bytes, false))
                .getMessage().contains("像素超限"));
    }

    @Test
    void testTransparentTallImageSlicesRetainAllRowsInOrder() throws Exception {
        // 随机透明 PNG 必须超过商品上传限制，才能真正覆盖详情图切片。
        int width = 1280;
        int height = Math.toIntExact(FileUploadSceneEnum.PRODUCT.getMaxBytes() / (4L * width)) + 512;
        BufferedImage input = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var random = new Random(12);
        int[] row = new int[input.getWidth()];
        for (int y = 0; y < input.getHeight(); y++) {
            for (int x = 0; x < row.length; x++) row[x] = random.nextInt() | 0x40000000;
            input.setRGB(0, y, row.length, 1, row, 0, row.length);
        }
        var encoded = YouzanImageEncoder.encode(png(input), true);
        assertTrue(encoded.size() > 1);
        int top = 0;
        for (var slice : encoded) {
            FileUploadPolicy.validateImage(FileUploadSceneEnum.PRODUCT, "slice.png", slice.bytes(), "image/png");
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(slice.bytes()));
            assertEquals(input.getWidth(), image.getWidth());
            assertEquals(input.getRGB(30, top), image.getRGB(30, 0));
            top += image.getHeight();
            assertEquals(input.getRGB(20, top - 1), image.getRGB(20, image.getHeight() - 1));
        }
        assertEquals(input.getHeight(), top);
    }

    private static byte[] png(BufferedImage input) throws IOException {
        var result = new ByteArrayOutputStream();
        ImageIO.write(input, "png", result);
        return result.toByteArray();
    }

    private static final class Fixture extends YouzanMediaSource {
        final List<String> downloads = new ArrayList<>();
        final Page page;
        final JsonNode components;
        final FileApi files = mock(FileApi.class);
        final AtomicInteger uploaded = new AtomicInteger();

        Fixture(String html, String components) throws Exception {
            this.page = parsePage("923", PAGE, "demo", html.getBytes(StandardCharsets.UTF_8));
            this.components = JSON.readTree(components);
            when(files.createFile(any(byte[].class), anyString(), eq("product"), anyString(), eq(FileUploadSceneEnum.PRODUCT)))
                    .thenAnswer(invocation -> {
                        FileUploadPolicy.validateImage(FileUploadSceneEnum.PRODUCT, invocation.getArgument(1),
                                invocation.getArgument(0), invocation.getArgument(3));
                        return "/files/" + uploaded.incrementAndGet();
                    });
        }

        YouzanMediaService.Assets fetch(Set<String> skus) {
            return new YouzanMediaService(files).fetch("923", PAGE.toString(), skus, this);
        }

        @Override Page page(String id, String url) {
            return page;
        }

        @Override JsonNode components(Page page) {
            return components;
        }

        @Override byte[] image(URI uri) throws IOException {
            downloads.add(uri.toString());
            if (uri.getPath().contains("missing")) throw new IOException("来源图片缺失");
            return png(new BufferedImage(8, 4, BufferedImage.TYPE_INT_RGB));
        }
    }
}
