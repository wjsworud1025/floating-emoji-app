package app.local.floatingemoji;

import android.content.*;
import android.database.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

public final class EmojiProvider extends ContentProvider {
    private Library library;
    @Override public boolean onCreate() {
        library = new Library(getContext());
        return true;
    }

    @Override public String getType(Uri uri) { return library.selected(uri).mimeType(); }
    @Override public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        if (!"r".equals(mode)) throw new FileNotFoundException("Read only");
        return library.selected(uri).openReadOnly();
    }
    @Override public Cursor query(Uri uri, String[] projection, String where, String[] args, String sort) {
        EmojiImage image = library.selected(uri);
        String[] columns = projection == null ? new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : projection;
        MatrixCursor cursor = new MatrixCursor(columns);
        MatrixCursor.RowBuilder row = cursor.newRow();
        for (String column : columns) {
            if (OpenableColumns.DISPLAY_NAME.equals(column)) row.add(image.name());
            else if (OpenableColumns.SIZE.equals(column)) row.add(image.size());
            else row.add(null);
        }
        return cursor;
    }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
}
