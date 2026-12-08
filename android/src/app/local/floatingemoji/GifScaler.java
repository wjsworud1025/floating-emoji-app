package app.local.floatingemoji;

import java.io.*;
import java.util.*;

/** Resample GIF palette indices on one shared canvas. Preserve palettes, timing, disposal and looping. */
final class GifScaler {
    private static int u8(InputStream in) throws IOException {
        int value = in.read();
        if (value < 0) throw new EOFException("Incomplete GIF");
        return value;
    }
    private static int u16(InputStream in) throws IOException { return u8(in) | u8(in) << 8; }
    private static void word(OutputStream out, int v) throws IOException { out.write(v); out.write(v >> 8); }
    private static void palette(DataInputStream in, OutputStream out, int flags) throws IOException {
        if ((flags & 128) == 0) return;
        byte[] table = new byte[6 << (flags & 7)];
        in.readFully(table);
        out.write(table);
    }
    private static void copyBlocks(DataInputStream in, OutputStream out) throws IOException {
        byte[] block = new byte[255];
        int length;
        while ((length = u8(in)) != 0) {
            in.readFully(block, 0, length);
            out.write(length);
            out.write(block, 0, length);
        }
        out.write(0);
    }
    private static int sample(int i, int oldSize, int newSize) {
        return (int) ((2L * i + 1) * oldSize / (2L * newSize));
    }
    private static int boundary(int old, int oldSize, int newSize) {
        int i = 0;
        while (i < newSize && sample(i, oldSize, newSize) < old) i++;
        return i;
    }
    static void resize(File source, File output, int edge) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(source)));
             OutputStream out = new BufferedOutputStream(new FileOutputStream(output))) {
            byte[] header = new byte[6];
            in.readFully(header);
            if (!Arrays.equals(header, new byte[]{71,73,70,56,55,97}) &&
                    !Arrays.equals(header, new byte[]{71,73,70,56,57,97})) throw new IOException("Invalid GIF");
            out.write(new byte[]{71,73,70,56,57,97});
            int w = u16(in), h = u16(in);
            if (w == 0 || h == 0) throw new IOException("Empty GIF");
            double scale = Math.min(1.0, (double) edge / Math.max(w, h));
            int nw = Math.max(1, (int)Math.round(w * scale)), nh = Math.max(1, (int)Math.round(h * scale));
            word(out, nw); word(out, nh);
            int flags = u8(in);
            out.write(flags); out.write(u8(in)); out.write(u8(in));
            palette(in, out, flags);
            byte[] control = null;
            boolean sawFrame = false;
            while (true) {
                int tag = u8(in);
                if (tag == 0x3b && sawFrame) { out.write(tag); return; }
                if (tag == 0x21) {
                    int label = u8(in);
                    if (label == 0xf9) {
                        if (u8(in) != 4) throw new IOException("Invalid graphic control");
                        control = new byte[4];
                        in.readFully(control);
                        if (u8(in) != 0) throw new IOException("Invalid graphic terminator");
                    } else {
                        if (label == 1) throw new IOException("GIF 텍스트 프레임은 축소할 수 없습니다.");
                        out.write(tag); out.write(label); copyBlocks(in, out);
                    }
                    continue;
                }
                if (tag != 0x2c) throw new IOException("Invalid GIF block");
                int left = u16(in), top = u16(in), fw = u16(in), fh = u16(in);
                if (fw == 0 || fh == 0 || left + fw > w || top + fh > h)
                    throw new IOException("Invalid frame bounds");
                int x0 = boundary(left, w, nw), x1 = boundary(left + fw, w, nw);
                int y0 = boundary(top, h, nh), y1 = boundary(top + fh, h, nh);
                boolean invisible = x0 == x1 || y0 == y1;
                if (invisible) {
                    if (control == null) control = new byte[4];
                    control[0] = (byte)((control[0] & 2) | 5);
                    control[3] = 0;
                }
                if (control != null) {
                    out.write(new byte[]{0x21, (byte)0xf9, 4}); out.write(control); out.write(0);
                    control = null;
                }
                int width = invisible ? 1 : x1 - x0, height = invisible ? 1 : y1 - y0;
                out.write(tag); word(out, invisible ? 0 : x0); word(out, invisible ? 0 : y0);
                word(out, width); word(out, height);
                int imageFlags = u8(in);
                out.write(imageFlags & ~64);
                palette(in, out, imageFlags);
                int min = u8(in);
                if (min < 2 || min > 8) throw new IOException("Invalid code size");
                // Decode one input row at a time; large source canvases do not require a full-size bitmap.
                Decoder codes = new Decoder(in, min);
                byte[] pixels = new byte[width * height], row = new byte[fw];
                boolean interlaced = (imageFlags & 64) != 0;
                int[] starts = interlaced ? new int[]{0,4,2,1} : new int[]{0};
                int[] steps = interlaced ? new int[]{8,8,4,2} : new int[]{1};
                int[] outputRow = new int[fh];
                Arrays.fill(outputRow, -1);
                if (!invisible) for (int y = 0; y < height; y++)
                    outputRow[sample(y0 + y, h, nh) - top] = y;
                for (int pass = 0; pass < starts.length; pass++) {
                    for (int sy = starts[pass]; sy < fh; sy += steps[pass]) {
                        for (int sx = 0; sx < fw; sx++) row[sx] = codes.pixel();
                        int dy = outputRow[sy];
                        if (dy >= 0) for (int x = 0; x < width; x++)
                            pixels[dy * width + x] = row[sample(x0 + x, w, nw) - left];
                    }
                }
                codes.finish();
                out.write(min);
                encode(out, min, pixels);
                sawFrame = true;
            }
        }
    }

    private static final class Decoder {
        final DataInputStream in;
        final int min, clear, end;
        final int[] prefix = new int[4096];
        final byte[] suffix = new byte[4096], stack = new byte[4097];
        int remaining, bits, data, width, next, previous = -1, first, count;
        Decoder(DataInputStream in, int min) {
            this.in = in; this.min = min; clear = 1 << min; end = clear + 1; reset();
        }
        void reset() { width = min + 1; next = end + 1; previous = -1; }
        int code() throws IOException {
            while (bits < width) {
                if (remaining == 0) {
                    remaining = u8(in);
                    if (remaining == 0) throw new IOException("Missing GIF end code");
                }
                data |= u8(in) << bits; bits += 8; remaining--;
            }
            int value = data & ((1 << width) - 1);
            data >>>= width; bits -= width;
            return value;
        }
        byte pixel() throws IOException {
            while (count == 0) {
                int original = code(), c = original;
                if (c == clear) { reset(); continue; }
                if (c == end || c > next || (previous < 0 && c >= clear)) throw new IOException("Invalid GIF raster");
                if (c == next) { stack[count++] = (byte)first; c = previous; }
                while (c >= clear) { stack[count++] = suffix[c]; c = prefix[c]; }
                first = c; stack[count++] = (byte)c;
                if (previous >= 0 && next < 4096) {
                    prefix[next] = previous; suffix[next++] = (byte)first;
                    if (next == (1 << width) && width < 12) width++;
                }
                previous = original;
            }
            return stack[--count];
        }
        void finish() throws IOException {
            if (count != 0) throw new IOException("Extra GIF pixels");
            int c;
            while ((c = code()) == clear) reset();
            if (c != end) throw new IOException("Extra GIF data");
            while (remaining-- > 0) u8(in);
            int n;
            while ((n = u8(in)) != 0) for (int i = 0; i < n; i++) u8(in);
        }
    }

    private static void encode(OutputStream out, int min, byte[] pixels) throws IOException {
        int clear = 1 << min, end = clear + 1, next = end + 1;
        BitWriter writer = new BitWriter(out, min);
        Map<Integer,Integer> dictionary = new HashMap<>();
        writer.emit(clear);
        int prefix = pixels[0] & 255;
        for (int i = 1; i < pixels.length; i++) {
            int color = pixels[i] & 255, key = (prefix << 8) | color;
            Integer found = dictionary.get(key);
            if (found != null) { prefix = found; continue; }
            writer.emit(prefix);
            if (next < 4096) dictionary.put(key, next++);
            else { writer.emit(clear); dictionary.clear(); next = end + 1; }
            prefix = color;
        }
        writer.emit(prefix); writer.emit(end); writer.finish();
    }

    private static final class BitWriter {
        final OutputStream out;
        final int min, clear;
        final byte[] block = new byte[255];
        int width, next, bits, data, used;
        boolean previous;
        BitWriter(OutputStream out, int min) {
            this.out = out; this.min = min; clear = 1 << min; width = min + 1;
        }
        void emit(int code) throws IOException {
            data |= code << bits; bits += width;
            while (bits >= 8) { writeByte(data); data >>>= 8; bits -= 8; }
            if (code == clear) { width = min + 1; next = clear + 2; previous = false; }
            else {
                if (previous && next < 4096 && ++next == (1 << width) && width < 12) width++;
                previous = true;
            }
        }
        void writeByte(int value) throws IOException {
            block[used++] = (byte)value;
            if (used == 255) flushBlock();
        }
        void flushBlock() throws IOException {
            if (used > 0) { out.write(used); out.write(block, 0, used); used = 0; }
        }
        void finish() throws IOException {
            if (bits > 0) writeByte(data);
            flushBlock(); out.write(0);
        }
    }
}
