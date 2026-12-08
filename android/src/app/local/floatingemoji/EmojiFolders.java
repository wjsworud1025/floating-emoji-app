package app.local.floatingemoji;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.*;

/** Logical folders preserve filenames and already-issued content URIs. */
final class EmojiFolders {
    static final String ALL = "전체", DEFAULT = "기본";
    private final SharedPreferences prefs;

    EmojiFolders(Context context) {
        prefs = context.getSharedPreferences("emoji_folders", Context.MODE_PRIVATE);
    }

    List<String> names() {
        List<String> names = new ArrayList<>(prefs.getStringSet("folders", Collections.emptySet()));
        Collections.sort(names);
        names.add(0, DEFAULT);
        return names;
    }

    boolean create(String name) {
        Set<String> custom = new HashSet<>(prefs.getStringSet("folders", Collections.emptySet()));
        if (name.isEmpty() || name.length() > 40 || ALL.equals(name) || DEFAULT.equals(name)
                || !custom.add(name)) return false;
        prefs.edit().putStringSet("folders", custom).apply();
        return true;
    }

    void move(EmojiImage image, String name) {
        prefs.edit().putString("image:" + image.id(), name).apply();
    }

    String folderOf(EmojiImage image) {
        return prefs.getString("image:" + image.id(), DEFAULT);
    }

    void forget(EmojiImage image) {
        prefs.edit().remove("image:" + image.id()).apply();
    }

    List<EmojiImage> in(String name, List<EmojiImage> images) {
        if (ALL.equals(name)) return images;
        List<EmojiImage> selected = new ArrayList<>();
        for (EmojiImage image : images) if (name.equals(folderOf(image))) selected.add(image);
        return selected;
    }
}
