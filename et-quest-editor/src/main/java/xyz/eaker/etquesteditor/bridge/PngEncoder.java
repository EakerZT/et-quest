package xyz.eaker.etquesteditor.bridge;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * Lightweight, zero-dependency RGBA PNG encoder and pixel utility.
 * Avoids AWT/ImageIO toolkit initialization so it runs safely on any OS alongside GLFW/LWJGL.
 */
public final class PngEncoder {
    private static final byte[] PNG_SIGNATURE = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private PngEncoder() {
    }

    /**
     * Encodes a top-down array of straight-alpha ARGB pixels ({@code 0xAARRGGBB}) into a standard 8-bit RGBA PNG.
     */
    public static byte[] encodeArgb(int width, int height, int[] argbPixels) throws IOException {
        if (width <= 0 || height <= 0 || argbPixels == null || argbPixels.length < width * height) {
            throw new IllegalArgumentException("Invalid image dimensions or pixel buffer");
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(256, width * height));
        out.write(PNG_SIGNATURE);

        // IHDR: width, height, bitDepth=8, colorType=6 (RGBA), compression=0, filter=0, interlace=0
        ByteArrayOutputStream ihdr = new ByteArrayOutputStream(13);
        try (DataOutputStream dos = new DataOutputStream(ihdr)) {
            dos.writeInt(width);
            dos.writeInt(height);
            dos.writeByte(8);
            dos.writeByte(6);
            dos.writeByte(0);
            dos.writeByte(0);
            dos.writeByte(0);
        }
        writeChunk(out, "IHDR", ihdr.toByteArray());

        // IDAT: zlib-compressed scanlines (filter byte 0 + RGBA bytes per row)
        int stride = 1 + width * 4;
        byte[] raw = new byte[stride * height];
        for (int y = 0; y < height; y++) {
            int rowOff = y * stride;
            raw[rowOff] = 0; // Filter type 0 (None)
            int srcRow = y * width;
            for (int x = 0; x < width; x++) {
                int argb = argbPixels[srcRow + x];
                int dst = rowOff + 1 + (x << 2);
                raw[dst] = (byte) ((argb >>> 16) & 0xFF);     // R
                raw[dst + 1] = (byte) ((argb >>> 8) & 0xFF);  // G
                raw[dst + 2] = (byte) (argb & 0xFF);          // B
                raw[dst + 3] = (byte) ((argb >>> 24) & 0xFF); // A
            }
        }

        ByteArrayOutputStream idat = new ByteArrayOutputStream(Math.max(128, raw.length / 4));
        Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION);
        try (DeflaterOutputStream zos = new DeflaterOutputStream(idat, deflater)) {
            zos.write(raw);
        } finally {
            deflater.end();
        }
        writeChunk(out, "IDAT", idat.toByteArray());

        // IEND
        writeChunk(out, "IEND", new byte[0]);
        return out.toByteArray();
    }

    /**
     * Converts a little-endian OpenGL {@code RGBA8} pixel ({@code 0xAABBGGRR} when read as an int)
     * rendered onto a transparent black target (premultiplied RGB) into straight-alpha {@code 0xAARRGGBB}.
     */
    public static int unpremultiplyAbgrToArgb(int abgr) {
        int a = (abgr >>> 24) & 0xFF;
        if (a == 0) {
            return 0;
        }
        int r = abgr & 0xFF;
        int g = (abgr >>> 8) & 0xFF;
        int b = (abgr >>> 16) & 0xFF;
        if (a < 255) {
            r = Math.min(255, (r * 255 + (a >> 1)) / a);
            g = Math.min(255, (g * 255 + (a >> 1)) / a);
            b = Math.min(255, (b * 255 + (a >> 1)) / a);
        }
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * Multiplies a straight-alpha ARGB pixel by an ARGB tint color.
     */
    public static int multiplyTint(int argb, int tintArgb) {
        int a = (((argb >>> 24) & 0xFF) * ((tintArgb >>> 24) & 0xFF) + 127) / 255;
        int r = (((argb >>> 16) & 0xFF) * ((tintArgb >>> 16) & 0xFF) + 127) / 255;
        int g = (((argb >>> 8) & 0xFF) * ((tintArgb >>> 8) & 0xFF) + 127) / 255;
        int b = ((argb & 0xFF) * (tintArgb & 0xFF) + 127) / 255;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * Nearest-neighbor upscale/resample preserving crisp pixel-art edges.
     */
    public static int[] nearestScale(int[] src, int srcW, int srcH, int dstW, int dstH) {
        if (srcW == dstW && srcH == dstH) {
            return src;
        }
        int[] out = new int[dstW * dstH];
        for (int y = 0; y < dstH; y++) {
            int sy = Math.min(srcH - 1, (y * srcH) / dstH);
            int srcRow = sy * srcW;
            int dstRow = y * dstW;
            for (int x = 0; x < dstW; x++) {
                int sx = Math.min(srcW - 1, (x * srcW) / dstW);
                out[dstRow + x] = src[srcRow + sx];
            }
        }
        return out;
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        byte[] typeBytes = type.getBytes(StandardCharsets.US_ASCII);
        writeIntBE(out, data.length);
        out.write(typeBytes);
        out.write(data);

        CRC32 crc = new CRC32();
        crc.update(typeBytes);
        crc.update(data);
        writeIntBE(out, (int) crc.getValue());
    }

    private static void writeIntBE(ByteArrayOutputStream out, int value) {
        out.write((value >>> 24) & 0xFF);
        out.write((value >>> 16) & 0xFF);
        out.write((value >>> 8) & 0xFF);
        out.write(value & 0xFF);
    }
}
