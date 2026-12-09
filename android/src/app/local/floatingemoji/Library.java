package app.local.floatingemoji;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;

final class Library {
    static final String MIGRATED_180 = "optimized180V2";
    private final File folder;
    private final SharedPreferences labels;

    Library(Context context) {
        folder = new File(context.getFilesDir(), "emoji");
        labels = context.getSharedPreferences("image_names", Context.MODE_PRIVATE);
    }

    private EmojiImage image(File file) {
        return new EmojiImage(file, labels.getString(file.getName(), file.getName()));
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
            synchronized (Library.class) {
                if (!original.isFile()) continue;
                try { ImageOptimizer.prepareExisting(original, EmojiImage.optimizedFile(original)); }
                catch (IOException | RuntimeException e) { failures++; }
            }
        }
        return failures;
    }

    List<EmojiImage> images() {
        try { return readImages(); }
        catch (IOException e) { return Collections.emptyList(); }
    }

    List<EmojiImage> readImages() throws IOException {
        File[] files = folder.listFiles(f -> f.isFile() && EmojiImage.mimeForName(f.getName()) != null);
        if (files == null) throw new IOException("보관함 파일 목록을 읽을 수 없습니다.");
        Arrays.sort(files, Comparator.comparingLong(File::lastModified).reversed().thenComparing(File::getName));
        List<EmojiImage> result = new ArrayList<>(files.length);
        for (File file : files) result.add(image(file));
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
                    && EmojiImage.mimeForName(name) != null && file.isFile()) return image(file);
        } catch (IOException ignored) { }
        throw new IllegalArgumentException("Image unavailable");
    }

    EmojiImage importSample(Context context, String name) throws IOException {
        synchronized (Library.class) {
            if (usedNames(null).contains(name)) return null;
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
            else if ("image/webp".equals(type)) ext = ".webp";
            else throw new IOException("JPEG, GIF, PNG, WebP 파일을 선택해 주세요.");
            if (meta.outWidth <= 0 || meta.outHeight <= 0) throw new IOException("이미지를 읽을 수 없습니다.");
            String name = suggested == null ? "이미지" : suggested.replaceAll("[\\p{Cntrl}/\\\\]", "_").trim();
            if (name.isEmpty() || name.length() > 80 || name.startsWith(".")) name = "이미지";
            String declared = EmojiImage.mimeForName(name);
            if (declared != null && !declared.equals(type)) throw new IOException("확장자와 이미지 형식이 다릅니다.");
            if (declared == null) name += ext;
            int dot = name.lastIndexOf('.');
            synchronized (Library.class) {
                Set<String> used = usedNames(null);
                String label = name;
                for (int i = 2; used.contains(label); i++)
                    label = name.substring(0, dot) + " (" + i + ")" + name.substring(dot);
                File target = new File(folder, UUID.randomUUID() + name.substring(dot));
                File optimized = EmojiImage.optimizedFile(target);
                // A process interruption before the original is published may leave an orphan derivative.
                if (optimized.exists() && !optimized.delete()) throw new IOException("이전 변환 파일을 정리할 수 없습니다.");
                ImageOptimizer.prepare(temp, optimized, type, meta.outWidth, meta.outHeight);
                if (!labels.edit().putString(target.getName(), label).commit()) {
                    optimized.delete();
                    throw new IOException("파일 이름을 저장할 수 없습니다.");
                }
                if (!temp.renameTo(target)) {
                    labels.edit().remove(target.getName()).apply();
                    optimized.delete();
                    throw new IOException("이미지를 저장할 수 없습니다.");
                }
                return image(target);
            }
        } finally { if (temp.exists()) temp.delete(); }
    }

    private Set<String> usedNames(String exceptId) {
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (EmojiImage item : images())
            if (!item.id().equals(exceptId)) names.add(item.name());
        return names;
    }

    void rename(EmojiImage item, String stem) throws IOException {
        synchronized (Library.class) {
            EmojiImage current = selected(item.uri());
            String label = ImageName.withStem(current.name(), stem);
            if (usedNames(item.id()).contains(label)) throw new IOException("이미 사용 중인 이름입니다.");
            if (!labels.edit().putString(item.id(), label).commit())
                throw new IOException("파일 이름을 저장할 수 없습니다.");
        }
    }

    void delete(EmojiImage item, EmojiFolders folders) throws IOException {
        synchronized (Library.class) {
            selected(item.uri());
            File original = new File(folder, item.id());
            File optimized = EmojiImage.optimizedFile(original);
            if (optimized.exists() && !optimized.delete())
                throw new IOException("변환본을 삭제할 수 없습니다.");
            if (!original.delete()) throw new IOException("보관함 사본을 삭제할 수 없습니다.");
            labels.edit().remove(item.id()).apply();
            folders.forget(item);
        }
    }
}
