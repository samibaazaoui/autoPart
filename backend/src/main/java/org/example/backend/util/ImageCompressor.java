
package org.example.backend.util;

import javax.imageio.*;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.util.Iterator;

public final class ImageCompressor {

    private ImageCompressor() {}

    private static final int MAX_SIDE = 1600;
    private static final int MIN_SIDE = 480;
    private static final float INITIAL_QUALITY = 0.85f;
    private static final float MIN_QUALITY = 0.60f;

    public static byte[] toJpegUnder(byte[] src, int maxBytes) throws IOException {

        if (src == null || src.length == 0) {
            throw new IllegalArgumentException("Image is empty");
        }
        if (maxBytes <= 0) {
            throw new IllegalArgumentException("Invalid maxBytes");
        }

        BufferedImage img;

        try (var input = new javax.imageio.stream.MemoryCacheImageInputStream(
                new ByteArrayInputStream(src))) {

            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("Unsupported or invalid image format");
            }

            ImageReader reader = readers.next();
            try {
                reader.setInput(input);

                if (src.length <= maxBytes) {
                    return src;
                }

                int side = Math.max(reader.getWidth(0), reader.getHeight(0));
                int step = Math.max(1, side / MAX_SIDE);
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                img = reader.read(0, param);
            } finally {
                reader.dispose();
            }
        }

        int maxSide = MAX_SIDE;
        float quality = INITIAL_QUALITY;

        while (true) {
            byte[] out = writeJpeg(scale(img, maxSide), quality);

            if (out.length <= maxBytes) {
                return out;
            }
            if (quality > MIN_QUALITY) {
                quality = Math.max(MIN_QUALITY, quality - 0.05f);
            } else if (maxSide > MIN_SIDE) {
                maxSide = Math.max(MIN_SIDE, (int) (maxSide * 0.85));
            } else {
                throw new IOException("Cannot compress image below maxBytes");
            }
        }
    }

    private static BufferedImage scale(
            BufferedImage src,
            int maxSide
    ) {

        double ratio = Math.min(
                1.0,
                (double) maxSide /
                        Math.max(src.getWidth(), src.getHeight())
        );

        int w = Math.max(
                1,
                (int) Math.round(src.getWidth() * ratio)
        );

        int h = Math.max(
                1,
                (int) Math.round(src.getHeight() * ratio)
        );

        BufferedImage out = new BufferedImage(
                w,
                h,
                BufferedImage.TYPE_INT_RGB
        );

        Graphics2D g = out.createGraphics();

        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, w, h);

            g.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC
            );

            g.setRenderingHint(
                    RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY
            );

            g.drawImage(src, 0, 0, w, h, null);

        } finally {
            g.dispose();
        }

        return out;
    }

    private static byte[] writeJpeg(
            BufferedImage img,
            float quality
    ) throws IOException {

        Iterator<ImageWriter> writers =
                ImageIO.getImageWritersByFormatName("jpeg");

        if (!writers.hasNext()) {
            throw new IOException("JPEG writer unavailable");
        }

        ImageWriter writer = writers.next();

        ByteArrayOutputStream bos =
                new ByteArrayOutputStream();

        try {
            ImageWriteParam p =
                    writer.getDefaultWriteParam();

            p.setCompressionMode(
                    ImageWriteParam.MODE_EXPLICIT
            );

            p.setCompressionQuality(quality);

            try (MemoryCacheImageOutputStream ios =
                         new MemoryCacheImageOutputStream(bos)) {

                writer.setOutput(ios);

                writer.write(
                        null,
                        new IIOImage(img, null, null),
                        p
                );

                ios.flush();
            }

            return bos.toByteArray();

        } finally {
            writer.dispose();
        }
    }
    public static byte[] toThumbnail(byte[] src) throws IOException {
        try (var input = new javax.imageio.stream.MemoryCacheImageInputStream(
                new ByteArrayInputStream(src))) {

            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) return src; // format non lisible (ex. WEBP)

            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                int side = Math.max(reader.getWidth(0), reader.getHeight(0));
                int step = Math.max(1, side / 600);
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                return writeJpeg(scale(reader.read(0, param), 600), 0.75f);
            } finally {
                reader.dispose();
            }
        }
    }
}
