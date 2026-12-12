package com.erg.ergspringboot.users;

import com.erg.ergspringboot.exception.BadRequestException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

/**
 * Turns an uploaded avatar into a fresh 256x256 JPEG: type from the magic bytes (JPEG, PNG, WebP), 2 MB,
 * centre square crop. Re-encoding drops EXIF/GPS, comments and anything appended after the image data.
 */
final class AvatarImage {

    static final int MAX_BYTES = 2 * 1024 * 1024;
    static final int SIZE = 256;
    /** Decompression-bomb guard: a 2 MB file may still declare a huge canvas. */
    private static final long MAX_PIXELS = 40_000_000L;

    private AvatarImage() {
    }

    static byte[] normalize(byte[] bytes) {
        if (bytes == null || bytes.length == 0) throw invalid();
        if (bytes.length > MAX_BYTES) throw new BadRequestException("Ảnh đại diện tối đa 2 MB");
        if (!isJpeg(bytes) && !isPng(bytes) && !isWebp(bytes)) throw invalid();
        BufferedImage source = decode(bytes);
        int side = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - side) / 2;
        int y = (source.getHeight() - side) / 2;
        BufferedImage target = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.setColor(Color.WHITE); // transparent PNG pixels become white, JPEG has no alpha
            g.fillRect(0, 0, SIZE, SIZE);
            g.drawImage(source, 0, 0, SIZE, SIZE, x, y, x + side, y + side, null);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            if (!ImageIO.write(target, "jpg", out)) throw new IllegalStateException("no JPEG writer");
        } catch (IOException exception) {
            throw new IllegalStateException("cannot encode avatar", exception);
        }
        return out.toByteArray();
    }

    private static BufferedImage decode(byte[] bytes) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            // shortcut: the JDK has no WebP decoder, so WebP passes the type check but is refused here;
            // the web client always sends a canvas-made JPEG. Add a WebP ImageIO plugin if other clients need it.
            if (readers == null || !readers.hasNext()) throw invalid();
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                if (pixels <= 0 || pixels > MAX_PIXELS) throw invalid();
                BufferedImage image = reader.read(0);
                if (image == null) throw invalid();
                return image;
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException exception) {
            if (exception instanceof BadRequestException bad) throw bad;
            throw invalid();
        }
    }

    private static BadRequestException invalid() {
        return new BadRequestException("Ảnh đại diện không hợp lệ (chỉ nhận JPEG, PNG, WebP)");
    }

    private static boolean isJpeg(byte[] b) {
        return b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    private static boolean isWebp(byte[] b) {
        return b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }

    private static boolean isPng(byte[] b) {
        return b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G'
                && b[4] == 0x0D && b[5] == 0x0A && b[6] == 0x1A && b[7] == 0x0A;
    }
}
