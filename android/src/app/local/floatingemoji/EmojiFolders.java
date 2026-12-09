package app.local.floatingemoji;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.IOException;
import java.util.*;

/** Logical folders preserve filenames and already-issued content URIs. */
final class EmojiFolders {
    static final String ALL = "전체", DEFAULT = "기본";
    private final SharedPreferences prefs;

    EmojiFolders(Context context) {
        prefs = context.getSharedPreferences("emoji_folders", Context.MODE_PRIVATE);
    }

    List<String> names() {
        synchronized (Library.class) {
            List<String> names = new ArrayList<>(prefs.getStringSet("folders", Collections.emptySet()));
            names.add(DEFAULT);
            names.sort(Comparator.<String>comparingInt(name -> prefs.getInt("rank:" + name,
                    DEFAULT.equals(name) ? -1 : Integer.MAX_VALUE)).thenComparing(Comparator.naturalOrder()));
            return names;
        }
    }

    static boolean custom(String name) {
        return name != null && !name.isEmpty() && !ALL.equals(name) && !DEFAULT.equals(name);
    }

    private SharedPreferences.Editor writeFolders(List<String> order) {
        Set<String> custom = new HashSet<>(order);
        custom.remove(DEFAULT);
        SharedPreferences.Editor edit = prefs.edit().putStringSet("folders", custom);
        for (int i = 0; i < order.size(); i++) edit.putInt("rank:" + order.get(i), i);
        return edit;
    }

    boolean create(String name) {
        synchronized (Library.class) {
            List<String> order = names();
            if (!custom(name) || name.trim().isEmpty() || name.length() > 40 || order.contains(name)) return false;
            order.add(name);
            writeFolders(order).apply();
            return true;
        }
    }

    boolean reorder(List<String> previous, List<String> next) {
        synchronized (Library.class) {
            List<String> current = names();
            if (!current.equals(previous) || next.size() != current.size()
                    || !new HashSet<>(next).equals(new HashSet<>(current))) return false;
            writeFolders(next).apply();
            return true;
        }
    }

    private List<String> requireCustom(String name) throws IOException {
        List<String> order = names();
        if (!custom(name) || !order.contains(name)) throw new IOException("변경할 수 없는 폴더입니다.");
        return order;
    }

    private void updateMembers(SharedPreferences.Editor edit, String old, String replacement) {
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (!entry.getKey().startsWith("image:") || !old.equals(entry.getValue())) continue;
            if (DEFAULT.equals(replacement)) edit.remove(entry.getKey());
            else edit.putString(entry.getKey(), replacement);
        }
    }

    void rename(String old, String draft) throws IOException {
        synchronized (Library.class) {
            List<String> order = requireCustom(old);
            String name = draft.trim();
            if (old.equals(name)) return;
            if (!custom(name) || name.length() > 40 || order.contains(name))
                throw new IOException("중복되지 않는 폴더 이름을 1~40자로 입력하세요.");
            order.set(order.indexOf(old), name);
            SharedPreferences.Editor edit = writeFolders(order).remove("rank:" + old);
            updateMembers(edit, old, name);
            if (!edit.commit()) throw new IOException("폴더 이름을 저장할 수 없습니다.");
        }
    }

    Set<String> memberIds(String name) {
        Set<String> ids = new HashSet<>();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet())
            if (entry.getKey().startsWith("image:") && name.equals(entry.getValue()))
                ids.add(entry.getKey().substring("image:".length()));
        return ids;
    }

    void delete(String name, Set<String> filesToDelete, Library library) throws IOException {
        synchronized (Library.class) {
            List<String> order = requireCustom(name);
            if (filesToDelete != null) {
                if (!memberIds(name).equals(filesToDelete)) throw new IOException("폴더 내용이 바뀌었습니다. 파일 수를 다시 확인하세요.");
                for (EmojiImage item : in(name, library.readImages())) library.delete(item, this);
            }
            order.remove(name);
            SharedPreferences.Editor edit = writeFolders(order).remove("rank:" + name);
            updateMembers(edit, name, DEFAULT);
            if (!edit.commit()) throw new IOException("폴더 변경을 저장할 수 없습니다.");
        }
    }

    void move(EmojiImage image, String name) throws IOException {
        synchronized (Library.class) {
            if (!names().contains(name)) throw new IOException("대상 폴더가 변경되었습니다.");
            prefs.edit().putString("image:" + image.id(), name).apply();
        }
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
