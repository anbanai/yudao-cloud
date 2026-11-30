package cn.iocoder.yudao.module.product.service.youzan;

import cn.iocoder.yudao.module.infra.enums.FileUploadSceneEnum;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.IIOImage;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

final class YouzanImageEncoder {

    record Image(byte[] bytes, String extension, String type) {}

    private static final long MAX_BYTES = FileUploadSceneEnum.PRODUCT.getMaxBytes();

    private YouzanImageEncoder() {}

    static List<Image> encode(byte[] bytes, boolean detail) throws IOException {
        BufferedImage source;
        int originalWidth;
        int originalHeight;
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("无法识别来源图片格式");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                originalWidth = reader.getWidth(0);
                originalHeight = reader.getHeight(0);
                int longest = Math.max(originalWidth, originalHeight);
                if (originalWidth <= 0 || originalHeight <= 0 || (long) originalWidth * originalHeight > 150_000_000
                        || longest > 65_535) throw new IOException("来源图片像素超限");
                // Read only enough pixels for the target resolution; check before allocating the decoded raster.
                int sample = Math.max(1, (detail ? originalWidth : longest) / 1600);
                int decodedWidth = (originalWidth + sample - 1) / sample;
                int decodedHeight = (originalHeight + sample - 1) / sample;
                if ((long) decodedWidth * decodedHeight > 25_000_000) throw new IOException("来源图片解码像素超限");
                ImageReadParam options = reader.getDefaultReadParam();
                options.setSourceSubsampling(sample, sample, 0, 0);
                source = reader.read(0, options);
            } finally {
                reader.dispose();
            }
        }
        boolean alpha = hasTransparency(source);
        if (detail) {
            List<Image> slices = new ArrayList<>();
            // Limit width independently so tall detail images retain readable text.
            if (originalWidth > 1600) {
                int height = Math.max(1, Math.round((float) originalHeight * 1600 / originalWidth));
                source = render(source, 0, source.getHeight(), 1600, height, alpha);
            }
            addSlices(source, 0, source.getHeight(), alpha, slices);
            return slices;
        }
        int longest = Math.max(originalWidth, originalHeight);
        int limit = Math.min(1600, longest);
        while (true) {
            int width = Math.max(1, Math.round((float) originalWidth * limit / longest));
            int height = Math.max(1, Math.round((float) originalHeight * limit / longest));
            Image image = encodeRegion(source, 0, source.getHeight(), width, height, alpha);
            if (image.bytes.length <= MAX_BYTES) return List.of(image);
            limit = Math.max(1, limit * 4 / 5);
        }
    }

    private static boolean hasTransparency(BufferedImage image) {
        if (!image.getColorModel().hasAlpha()) return false;
        int[] row = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, row.length, 1, row, 0, row.length);
            for (int argb : row) if ((argb >>> 24) < 255) return true;
        }
        return false;
    }

    private static void addSlices(BufferedImage source, int top, int rows, boolean alpha, List<Image> slices)
            throws IOException {
        Image image = encodeRegion(source, top, rows, source.getWidth(), rows, alpha);
        if (image.bytes.length <= MAX_BYTES) {
            slices.add(image);
            return;
        }
        int half = rows / 2;
        if (half == 0) throw new IOException("详情图片单行超过大小限制");
        addSlices(source, top, half, alpha, slices);
        addSlices(source, top + half, rows - half, alpha, slices);
    }

    private static BufferedImage render(BufferedImage source, int top, int rows, int width, int height, boolean alpha) {
        BufferedImage target = new BufferedImage(width, height, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setComposite(java.awt.AlphaComposite.Src);
            graphics.drawImage(source, 0, 0, width, height, 0, top, source.getWidth(), top + rows, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static Image encodeRegion(BufferedImage source, int top, int rows, int width, int height, boolean alpha)
            throws IOException {
        BufferedImage target = render(source, top, rows, width, height, alpha);
        String format = alpha ? "png" : "jpg";
        ImageWriter writer = ImageIO.getImageWritersByFormatName(format).next();
        try (var bytes = new ByteArrayOutputStream(); var output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            ImageWriteParam options = writer.getDefaultWriteParam();
            if (!alpha) {
                options.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                options.setCompressionQuality(0.85f);
            }
            writer.write(null, new IIOImage(target, null, null), options);
            output.flush();
            return new Image(bytes.toByteArray(), format, alpha ? "image/png" : "image/jpeg");
        } finally {
            writer.dispose();
        }
    }
}
