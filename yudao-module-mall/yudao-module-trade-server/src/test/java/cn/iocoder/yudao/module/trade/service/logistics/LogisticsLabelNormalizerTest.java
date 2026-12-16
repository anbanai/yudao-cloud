package cn.iocoder.yudao.module.trade.service.logistics;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;

import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import java.util.List;
import java.util.stream.IntStream;
import java.io.ByteArrayOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LogisticsLabelNormalizerTest {

    @Test
    void retainsCarrierPagesAndPaginatesAllItemsAndNotes() throws Exception {
        var items = IntStream.rangeClosed(1, 50).mapToObj(i -> new TradeOrderItemDO()
                .setSpuName("商品" + i).setCount(2).setPrice(250)).toList();
        byte[] pdf = new LogisticsLabelNormalizer().preparePdf(createPdf(76, 130), 76, 130, "SF123", items, "轻放");
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            assertThat(doc.getNumberOfPages()).isGreaterThan(3);
            assertThat(doc.getPage(0).hasContents()).isFalse();
            String text = new PDFTextStripper().getText(doc);
            assertThat(text).contains("商品50", "订单 1 笔  商品 100 件  编号:25000", "轻放", "SF123");
            assertThat(text).doesNotContain("单价", "商品总价", "250.00");
        }
    }

    @Test
    void preservesOriginalMultiPagePdfWhenNoItemsAreAvailable() throws Exception {
        byte[] pdf = createPdf(100, 150);
        assertThat(new LogisticsLabelNormalizer().preparePdf(pdf, 100, 150, "SF1", List.of(), null)).isEqualTo(pdf);
    }

    @Test
    void rejectsTemplateWithDifferentAspectRatio() throws Exception {
        byte[] pdf = createPdf(210, 297);
        assertThatThrownBy(() -> new LogisticsLabelNormalizer().preparePdf(pdf, 100, 150, "SF1", List.of(), null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("比例");
    }

    private static byte[] createPdf(float widthMm, float heightMm) throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage(new PDRectangle(widthMm / 25.4f * 72, heightMm / 25.4f * 72)));
            document.addPage(new PDPage(new PDRectangle(widthMm / 25.4f * 72, heightMm / 25.4f * 72)));
            document.save(output);
            return output.toByteArray();
        }
    }

}
