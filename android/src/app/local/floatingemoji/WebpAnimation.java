package app.local.floatingemoji;

import java.io.*;
import java.nio.charset.StandardCharsets;

/** Scale ANMF rectangles on a shared grid. The platform WebP codec handles the pixels. */
final class WebpAnimation {
    interface FrameEncoder {
        // A null frame requests a transparent pixel for a rectangle lost in downsampling.
        byte[] encode(File frame, int width, int height) throws IOException;
    }

    static boolean resizeIfAnimated(File source, File output, int edge, FrameEncoder encoder) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(source, "r")) {
            if (!"RIFF".equals(tag(in))) throw invalid();
            long end = 8 + readLE(in, 4);
            if (end > in.length() || end < 20 || !"WEBP".equals(tag(in))) throw invalid();
            if (!"VP8X".equals(tag(in))) return false; // Simple lossy or lossless still.
            long headerSize = readLE(in, 4);
            if (headerSize < 10 || 20 + headerSize + (headerSize & 1) > end) throw invalid();
            if ((in.readUnsignedByte() & 2) == 0) return false;
            in.skipBytes(3);
            int width = 1 + (int)readLE(in, 3), height = 1 + (int)readLE(in, 3);
            double scale = Math.min(1.0, (double)edge / Math.max(width, height));
            int scaledW = Math.max(1, (int)Math.round(width * scale));
            int scaledH = Math.max(1, (int)Math.round(height * scale));
            in.seek(20 + headerSize + (headerSize & 1));

            // Spool only one compressed frame. Large downloaded animations are never loaded whole.
            File frame = File.createTempFile("webp-frame-", ".part", output.getParentFile());
            try (RandomAccessFile out = new RandomAccessFile(output, "rw")) {
                out.setLength(0);
                header(out, 0);
                extendedHeader(out, 0x12, scaledW, scaledH); // Animation and possible alpha.
                boolean hasAnimation = false, hasFrame = false;
                while (in.getFilePointer() < end) {
                    String kind = tag(in);
                    long size = readLE(in, 4);
                    long next = in.getFilePointer() + size + (size & 1);
                    if (next > end) throw invalid();
                    if ("ANIM".equals(kind)) {
                        if (hasAnimation || size != 6) throw invalid();
                        chunk(out, kind, size);
                        copy(in, out, size); // Background color and loop count.
                        hasAnimation = true;
                    } else if ("ANMF".equals(kind)) {
                        if (!hasAnimation || size < 24) throw invalid();
                        resizeFrame(in, out, size, frame, width, height, scaledW, scaledH, encoder);
                        hasFrame = true;
                    }
                    in.seek(next);
                }
                if (!hasFrame) throw invalid();
                out.seek(4);
                writeLE(out, out.length() - 8, 4);
            } finally { frame.delete(); }
            return true;
        }
    }

    private static void resizeFrame(RandomAccessFile in, RandomAccessFile out, long size, File frame,
                                    int width, int height, int scaledW, int scaledH, FrameEncoder encoder)
            throws IOException {
        int x = 2 * (int)readLE(in, 3), y = 2 * (int)readLE(in, 3);
        int w = 1 + (int)readLE(in, 3), h = 1 + (int)readLE(in, 3);
        int duration = (int)readLE(in, 3), flags = in.readUnsignedByte() & 3;
        if (x + w > width || y + h > height) throw invalid();
        int left = boundary(x, width, scaledW), top = boundary(y, height, scaledH);
        int newW = boundary(x + w, width, scaledW) - left;
        int newH = boundary(y + h, height, scaledH) - top;
        boolean visible = newW > 0 && newH > 0;
        if (visible) {
            // Wrap the frame subchunks as a still WebP, including VP8X for lossy alpha.
            long start = in.getFilePointer();
            boolean alphaChunk = "ALPH".equals(tag(in));
            in.seek(start);
            long payload = size - 16;
            try (RandomAccessFile single = new RandomAccessFile(frame, "rw")) {
                single.setLength(0);
                header(single, 4 + payload + (alphaChunk ? 18 : 0));
                if (alphaChunk) extendedHeader(single, 0x10, w, h);
                copy(in, single, payload);
            }
        } else {
            left = 0; top = 0; newW = 1; newH = 1;
            flags = 0; // Blend a transparent pixel and leave the previous canvas intact.
        }

        byte[] encoded = encoder.encode(visible ? frame : null, newW, newH);
        try (DataInputStream still = new DataInputStream(new ByteArrayInputStream(encoded))) {
            if (!"RIFF".equals(tag(still)) || readLE(still, 4) != encoded.length - 8
                    || !"WEBP".equals(tag(still))) throw invalid();
            while (still.available() >= 8) {
                String kind = tag(still);
                long length = readLE(still, 4);
                int offset = encoded.length - still.available();
                long padded = length + (length & 1);
                if (padded > still.available()) throw invalid();
                if ("VP8L".equals(kind)) {
                    chunk(out, "ANMF", 24 + padded);
                    writeLE(out, left / 2, 3); writeLE(out, top / 2, 3);
                    writeLE(out, newW - 1, 3); writeLE(out, newH - 1, 3);
                    writeLE(out, duration, 3); out.writeByte(flags);
                    chunk(out, kind, length);
                    out.write(encoded, offset, (int)padded);
                    return;
                }
                still.skipBytes((int)padded);
            }
            throw invalid();
        }
    }

    // WebP stores frame offsets in pairs of pixels. Adjacent rectangles share a boundary.
    private static int boundary(int pos, int original, int scaled) {
        if (pos == original) return scaled;
        return Math.min(scaled, 2 * (int)Math.round((double)pos * scaled / (2 * original)));
    }

    private static void header(DataOutput out, long size) throws IOException {
        chunk(out, "RIFF", size);
        out.writeBytes("WEBP");
    }
    private static void extendedHeader(DataOutput out, int flags, int width, int height) throws IOException {
        chunk(out, "VP8X", 10);
        writeLE(out, flags, 4);
        writeLE(out, width - 1, 3); writeLE(out, height - 1, 3);
    }
    private static void chunk(DataOutput out, String id, long size) throws IOException {
        out.writeBytes(id);
        writeLE(out, size, 4);
    }
    private static String tag(DataInput input) throws IOException {
        byte[] tag = new byte[4];
        input.readFully(tag);
        return new String(tag, StandardCharsets.US_ASCII);
    }
    private static long readLE(DataInput input, int bytes) throws IOException {
        long value = 0;
        for (int i = 0; i < bytes; i++) value |= (long)input.readUnsignedByte() << (8 * i);
        return value;
    }
    private static void writeLE(DataOutput out, long value, int bytes) throws IOException {
        if (value < 0 || value >= (1L << (bytes * 8))) throw invalid();
        for (int i = 0; i < bytes; i++) out.writeByte((int)(value >> (8 * i)));
    }
    private static void copy(DataInput in, DataOutput out, long size) throws IOException {
        byte[] block = new byte[(int)Math.min(32768, size)];
        while (size > 0) {
            int n = (int)Math.min(block.length, size);
            in.readFully(block, 0, n);
            out.write(block, 0, n);
            size -= n;
        }
    }
    private static IOException invalid() { return new IOException("WebP 파일을 읽을 수 없습니다."); }
}
