package app.local.floatingemoji;

import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.PersistableBundle;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Locale;

/** Stable identity for a private original and its optional optimized, read-only attachment. */
final class EmojiImage {
    static final String AUTHORITY = "app.local.floatingemoji.files";
    private final File file;
    private File payload() {
        File optimized = optimizedFile(file);
        return optimized.isFile() ? optimized : file;
    }
    static File optimizedFile(File original) {
        return new File(new File(original.getParentFile(), ".optimized-v1"), original.getName());
    }

    private final String displayName;
    EmojiImage(File file, String displayName) {
        this.file = file;
        this.displayName = displayName;
    }

    String name() { return displayName; }
    String id() { return file.getName(); }
    long size() { return payload().length(); }
    void prepareForRead(Context context) throws IOException {
        // The floating library can be opened before the home screen finishes upgrading.
        if (!context.getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getBoolean(Library.MIGRATED_180, false)) {
            synchronized (Library.class) {
                ImageOptimizer.prepareExisting(file, optimizedFile(file));
            }
        }
    }
    boolean exists() { return file.isFile(); }
    String mimeType() { return mimeForName(id()); }

    static String mimeForName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".webp")) return "image/webp";
        return null;
    }

    Bitmap thumbnail(int side) {
        File display = payload();
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(display.getPath(), options);
        int longest = Math.max(options.outWidth, options.outHeight);
        options.inSampleSize = 1;
        while (longest / options.inSampleSize > 2 * side) options.inSampleSize *= 2;
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(display.getPath(), options);
    }

    ParcelFileDescriptor openReadOnly() throws FileNotFoundException {
        return ParcelFileDescriptor.open(payload(), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    Uri uri() {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
                .appendPath("emoji").appendPath(id()).build();
    }

    void copyToClipboard(Context context) {
        ClipData clip = ClipData.newUri(context.getContentResolver(), name(), uri());
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
        clip.getDescription().setExtras(extras);
        context.getSystemService(ClipboardManager.class).setPrimaryClip(clip);
    }
}
