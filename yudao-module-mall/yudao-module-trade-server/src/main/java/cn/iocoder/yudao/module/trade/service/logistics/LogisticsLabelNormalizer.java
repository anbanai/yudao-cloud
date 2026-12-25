package cn.iocoder.yudao.module.trade.service.logistics;

import cn.iocoder.yudao.module.trade.dal.dataobject.order.TradeOrderItemDO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.springframework.stereotype.Component;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/** 保留承运商面单，在同一个 PDF 中追加同尺寸装箱明细。 */
@Component
public class LogisticsLabelNormalizer {
    private static final float MARGIN = 10;
    private static final float FONT_SIZE = 10;
    private static final float LINE_HEIGHT = 14;

    public byte[] preparePdf(byte[] pdf, int widthMm, int heightMm, String waybillNo,
                             List<TradeOrderItemDO> items, String buyerRemark, String merchantRemark) {
        if (pdf == null || pdf.length == 0 || widthMm <= 0 || heightMm <= 0) {
            throw new IllegalArgumentException("面单内容和纸张尺寸必须有效");
        }
        try (PDDocument document = Loader.loadPDF(pdf)) {
            if (document.getNumberOfPages() == 0) throw new IllegalArgumentException("电子面单缺少页面");
            for (PDPage page : document.getPages()) {
                PDRectangle box = page.getCropBox();
                boolean rotated = Math.floorMod(page.getRotation(), 180) == 90;
                double ratio = rotated ? box.getHeight() / box.getWidth() : box.getWidth() / box.getHeight();
                if (Math.abs(ratio * heightMm / widthMm - 1) > 0.01) {
                    throw new IllegalArgumentException("顺丰面单模板比例与目标纸张比例不一致");
                }
            }
            if (items.isEmpty()) return pdf;
            PDRectangle paper = new PDRectangle(widthMm * 72f / 25.4f, heightMm * 72f / 25.4f);
            PDType0Font font;
            try (InputStream stream = Objects.requireNonNull(getClass().getResourceAsStream("/fonts/wqy-microhei.ttf"))) {
                font = PDType0Font.load(document, stream);
            }
            List<String> lines = new ArrayList<>();
            long quantity = 0;
            long amount = 0;
            for (TradeOrderItemDO item : items) {
                int count = Objects.requireNonNullElse(item.getCount(), 0);
                int unitPrice = Objects.requireNonNullElse(item.getPrice(), 0);
                quantity += count;
                amount += (long) unitPrice * count;
                String specs = item.getProperties() == null ? "" : item.getProperties().stream()
                        .map(TradeOrderItemDO.Property::getValueName).filter(Objects::nonNull)
                        .collect(Collectors.joining(" / "));
                wrap(item.getSpuName() + (specs.isEmpty() ? "" : " " + specs),
                        font, paper.getWidth(), lines);
            }
            wrap("订单 1 笔  商品 " + quantity + " 件  编号:" + amount, font, paper.getWidth(), lines);
            if (buyerRemark != null && !buyerRemark.isBlank()) {
                wrap("买家备注：" + buyerRemark, font, paper.getWidth(), lines);
            }
            if (merchantRemark != null && !merchantRemark.isBlank()) {
                wrap("商家备注：" + merchantRemark, font, paper.getWidth(), lines);
            }
            int capacity = Math.max(1, (int) ((paper.getHeight() - 2 * MARGIN) / LINE_HEIGHT) - 2);
            for (int start = 0; start < lines.size(); start += capacity) {
                PDPage page = new PDPage(paper);
                document.addPage(page);
                try (PDPageContentStream canvas = new PDPageContentStream(document, page)) {
                    canvas.beginText();
                    canvas.setFont(font, FONT_SIZE);
                    canvas.setLeading(LINE_HEIGHT);
                    canvas.newLineAtOffset(MARGIN, paper.getHeight() - MARGIN - FONT_SIZE);
                    canvas.showText("装箱明细  " + (start / capacity + 1) + "/" + ((lines.size() + capacity - 1) / capacity));
                    canvas.newLine();
                    canvas.showText(waybillNo);
                    for (String line : lines.subList(start, Math.min(start + capacity, lines.size()))) {
                        canvas.newLine();
                        canvas.showText(line);
                    }
                    canvas.endText();
                }
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        } catch (IOException e) {
            throw new IllegalArgumentException("电子面单文件处理失败", e);
        }
    }

    private static void wrap(String text, PDType0Font font, float pageWidth, List<String> lines) throws IOException {
        StringBuilder line = new StringBuilder();
        float width = 0;
        for (int offset = 0; offset < text.length();) {
            int code = text.codePointAt(offset);
            offset += Character.charCount(code);
            if (code == '\n') {
                lines.add(line.toString());
                line.setLength(0);
                width = 0;
                continue;
            }
            if (Character.isISOControl(code)) continue;
            String glyph = Character.toString(code);
            float glyphWidth;
            try {
                glyphWidth = font.getStringWidth(glyph) * FONT_SIZE / 1000;
            } catch (IllegalArgumentException unsupported) {
                glyph = "□";
                glyphWidth = font.getStringWidth(glyph) * FONT_SIZE / 1000;
            }
            if (!line.isEmpty() && width + glyphWidth > pageWidth - 2 * MARGIN) {
                lines.add(line.toString());
                line.setLength(0);
                width = 0;
            }
            line.append(glyph);
            width += glyphWidth;
        }
        if (!line.isEmpty()) lines.add(line.toString());
    }
}
