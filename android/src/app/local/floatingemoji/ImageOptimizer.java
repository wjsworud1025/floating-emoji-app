package app.local.floatingemoji;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import java.io.*;
import java.nio.file.*;

/** Create a private send copy only when the source exceeds the sticker profile. */
final class ImageOptimizer {
    static final int EDGE = 180;
    static final long STILL_BYTES = 256 * 1024, GIF_BYTES = 2 * 1024 * 1024;

    static void prepare(File source, File destination, String type, int width, int height) throws IOException {
        boolean gif = "image/gif".equals(type);
        long budget = gif ? GIF_BYTES : STILL_BYTES;
        int longest = Math.max(width, height);
        if (longest <= EDGE && source.length() <= budget) return;
        File dir = destination.getParentFile();
        if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("변환 폴더를 열 수 없습니다.");
        File temp = File.createTempFile("resize-", ".part", dir);
        try {
            int edge = Math.min(EDGE, longest);
            if (gif) GifScaler.resize(source, temp, edge);
            else if ("image/webp".equals(type)) {
                if (!WebpAnimation.resizeIfAnimated(source, temp, edge, ImageOptimizer::encodeWebpFrame))
                    writeStill(source, temp, type, edge);
            }
            else writeStill(source, temp, type, edge);
            if (longest <= EDGE && temp.length() >= source.length()) return;
            Files.move(temp.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } finally { temp.delete(); }
    }

    static void prepareExisting(File source, File destination) throws IOException {
        BitmapFactory.Options meta = new BitmapFactory.Options();
        meta.inJustDecodeBounds = true;
        if (destination.isFile()) {
            // Older installs can have a 512px copy at the same path.
            BitmapFactory.decodeFile(destination.getPath(), meta);
            if (meta.outWidth > 0 && meta.outHeight > 0 && Math.max(meta.outWidth, meta.outHeight) <= EDGE) return;
        }
        BitmapFactory.decodeFile(source.getPath(), meta);
        if (meta.outWidth <= 0 || meta.outHeight <= 0) throw new IOException("이미지를 읽을 수 없습니다.");
        prepare(source, destination, meta.outMimeType, meta.outWidth, meta.outHeight);
    }

    private static void writeStill(File source, File output, String type, int edge) throws IOException {
        Bitmap bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(source), (decoder, info, src) -> {
            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
            double ratio = Math.min(1, (double)edge / Math.max(w, h));
            decoder.setTargetSize(Math.max(1, (int)Math.round(w * ratio)), Math.max(1, (int)Math.round(h * ratio)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
        try (FileOutputStream out = new FileOutputStream(output)) {
            Bitmap.CompressFormat format = "image/png".equals(type) ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG;
            if ("image/webp".equals(type)) format = Bitmap.CompressFormat.WEBP_LOSSLESS;
            if (!bitmap.compress(format, 85, out)) throw new IOException("이미지 변환에 실패했습니다.");
        } finally { bitmap.recycle(); }
    }

    private static byte[] encodeWebpFrame(File frame, int width, int height) throws IOException {
        Bitmap bitmap = frame == null ? Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                : ImageDecoder.decodeBitmap(ImageDecoder.createSource(frame), (decoder, info, src) -> {
                    decoder.setTargetSize(width, height);
                    decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                });
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            if (!bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 85, bytes))
                throw new IOException("WebP 프레임을 저장할 수 없습니다.");
            return bytes.toByteArray();
        } finally { bitmap.recycle(); }
    }
}
