package app.local.floatingemoji;

import android.content.Context;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;

final class Library {
    private final File folder;

    Library(Context context) {
        folder = new File(context.getFilesDir(), "emoji");
    }

    void ensure() throws IOException {
        if (!folder.isDirectory() && !folder.mkdirs() && !folder.isDirectory())
            throw new IOException("기본 보관함을 열 수 없습니다.");
        // Internal storage is private; the marker also excludes a copied directory from media scans.
        new File(folder, ".nomedia").createNewFile();
    }

    int optimizeExisting() {
        int failures = 0;
        File[] originals = folder.listFiles(f -> f.isFile() && EmojiImage.mimeForName(f.getName()) != null);
        if (originals == null) return 1;
        for (File original : originals) {
            try { ImageOptimizer.prepareExisting(original, EmojiImage.optimizedFile(original)); }
            catch (IOException | RuntimeException e) { failures++; }
        }
        return failures;
    }

    List<EmojiImage> images() {
        File[] files = folder.listFiles(f -> f.isFile() && EmojiImage.mimeForName(f.getName()) != null);
        if (files == null) return Collections.emptyList();
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed().thenComparing(File::getName));
        List<EmojiImage> result = new ArrayList<>(files.length);
        for (File file : files) result.add(new EmojiImage(file));
        return result;
    }

    EmojiImage selected(Uri uri) {
        List<String> parts = uri.getPathSegments();
        if (!EmojiImage.AUTHORITY.equals(uri.getAuthority()) || parts.size() != 2 || !"emoji".equals(parts.get(0)))
            throw new IllegalArgumentException("Unknown image");
        String name = parts.get(1);
        try {
            File file = new File(folder, name).getCanonicalFile();
            if (folder.getCanonicalFile().equals(file.getParentFile()) && file.getName().equals(name)
                    && EmojiImage.mimeForName(name) != null && file.isFile()) return new EmojiImage(file);
        } catch (IOException ignored) { }
        throw new IllegalArgumentException("Image unavailable");
    }

    EmojiImage importSample(Context context, String name) throws IOException {
        synchronized (Library.class) {
            if (new File(folder, name).exists()) return null;
            try (InputStream in = context.getAssets().open(name)) { return store(in, name); }
        }
    }

    EmojiImage importUri(Context context, Uri uri) throws IOException {
        String name = null;
        try (Cursor c = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME},
                null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        }
        try (InputStream in = context.getContentResolver().openInputStream(uri)) {
            return store(in, name);
        }
    }

    private EmojiImage store(InputStream in, String suggested) throws IOException {
        ensure();
        if (in == null) throw new IOException("선택한 파일을 읽을 수 없습니다.");
        File temp = File.createTempFile("import-", ".part", folder);
        try {
            try (OutputStream out = new FileOutputStream(temp)) {
                byte[] buffer = new byte[32768];
                int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            }
            BitmapFactory.Options meta = new BitmapFactory.Options();
            meta.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(temp.toString(), meta);
            String type = meta.outMimeType;
            String ext;
            if ("image/jpeg".equals(type)) ext = ".jpg";
            else if ("image/gif".equals(type)) ext = ".gif";
            else if ("image/png".equals(type)) ext = ".png";
            else throw new IOException("JPEG, GIF, PNG 파일을 선택해 주세요.");
            if (meta.outWidth <= 0 || meta.outHeight <= 0) throw new IOException("이미지를 읽을 수 없습니다.");
            String name = suggested == null ? "이미지" : suggested.replaceAll("[\\p{Cntrl}/\\\\]", "_").trim();
            if (name.isEmpty() || name.length() > 80 || name.startsWith(".")) name = "이미지";
            String declared = EmojiImage.mimeForName(name);
            if (declared != null && !declared.equals(type)) throw new IOException("확장자와 이미지 형식이 다릅니다.");
            if (declared == null) name += ext;
            int dot = name.lastIndexOf('.');
            synchronized (Library.class) {
                File target = new File(folder, name);
                for (int i = 2; target.exists(); i++)
                    target = new File(folder, name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
                File optimized = EmojiImage.optimizedFile(target);
                // A process interruption before the original is published may leave an orphan derivative.
                if (optimized.exists() && !optimized.delete()) throw new IOException("이전 변환 파일을 정리할 수 없습니다.");
                ImageOptimizer.prepare(temp, optimized, type, meta.outWidth, meta.outHeight);
                if (!temp.renameTo(target)) {
                    optimized.delete();
                    throw new IOException("이미지를 저장할 수 없습니다.");
                }
                return new EmojiImage(target);
            }
        } finally { if (temp.exists()) temp.delete(); }
    }

}
