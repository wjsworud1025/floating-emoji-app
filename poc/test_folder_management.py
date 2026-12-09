"""Exercise the app's EmojiFolders against in-memory Android preferences on the host."""
import os
from pathlib import Path
import shutil
import subprocess
from tempfile import TemporaryDirectory
import unittest


SOURCE = Path(__file__).resolve().parents[1] / "android/src/app/local/floatingemoji/EmojiFolders.java"


class FolderManagementTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        temp = TemporaryDirectory()
        cls.addClassCleanup(temp.cleanup)
        cls.work = Path(temp.name)
        jdk = os.environ.get("JAVA_HOME")
        javac = Path(jdk) / "bin/javac" if jdk else shutil.which("javac")
        cls.java = Path(jdk) / "bin/java" if jdk else shutil.which("java")
        (cls.work / "Context.java").write_text("""
package android.content;
public class Context {
    public static final int MODE_PRIVATE = 0;
    private final SharedPreferences prefs = new SharedPreferences();
    public SharedPreferences getSharedPreferences(String name, int mode) { return prefs; }
}
""", encoding="utf-8")
        (cls.work / "SharedPreferences.java").write_text("""
package android.content;
import java.util.*;
public class SharedPreferences {
    private final Map<String,Object> data = new HashMap<>();
    public Map<String,?> getAll() { return new HashMap<>(data); }
    public String getString(String k, String fallback) { return (String)data.getOrDefault(k, fallback); }
    public int getInt(String k, int fallback) { return (int)data.getOrDefault(k, fallback); }
    @SuppressWarnings("unchecked")
    public Set<String> getStringSet(String k, Set<String> fallback) { return (Set<String>)data.getOrDefault(k, fallback); }
    public Editor edit() { return new Editor(); }
    public class Editor {
        final Map<String,Object> changes = new HashMap<>();
        public Editor remove(String k) { changes.put(k, null); return this; }
        public Editor putString(String k, String v) { changes.put(k, v); return this; }
        public Editor putInt(String k, int v) { changes.put(k, v); return this; }
        public Editor putStringSet(String k, Set<String> v) { changes.put(k, new HashSet<>(v)); return this; }
        public void apply() { changes.forEach((k,v) -> { if (v == null) data.remove(k); else data.put(k,v); }); }
        public boolean commit() { apply(); return true; }
    }
}
""", encoding="utf-8")
        (cls.work / "FolderCases.java").write_text("""
package app.local.floatingemoji;
import android.content.Context;
import java.util.*;
import java.io.IOException;
record EmojiImage(String id) {}
class Library {
    final List<EmojiImage> files = new ArrayList<>();
    EmojiImage failing;
    List<EmojiImage> readImages() { return new ArrayList<>(files); }
    void delete(EmojiImage file, EmojiFolders folders) throws IOException {
        if (file.equals(failing)) throw new IOException("injected delete failure");
        files.remove(file);
        folders.forget(file);
    }
}
public class FolderCases {
    public static void main(String[] args) throws Exception {
        Context c = new Context();
        c.getSharedPreferences("emoji_folders",0).edit().putStringSet("folders", Set.of("B","A")).apply();
        EmojiFolders folders = new EmojiFolders(c);
        Library lib = new Library();
        String d = EmojiFolders.DEFAULT;
        EmojiImage a = new EmojiImage("a.gif"), b = new EmojiImage("b.webp"), other = new EmojiImage("other.png");
        lib.files.addAll(List.of(a,b,other));
        folders.move(a,"A"); folders.move(b,"A"); folders.move(other,"B");
        if (args[0].equals("ordering")) {
            assert folders.names().equals(List.of(d,"A","B"));
            assert folders.reorder(folders.names(), List.of("B","A",d));
            assert folders.create("C");
            assert !folders.reorder(List.of("B","A",d), List.of("A","B",d));
            folders.rename("A"," New ");
            assert new EmojiFolders(c).names().equals(List.of("B","New",d,"C"));
            assert folders.memberIds("New").equals(Set.of(a.id(),b.id()));
            for (String invalid : List.of(" ", "B", d, EmojiFolders.ALL)) {
                try { folders.rename("New",invalid); throw new AssertionError(invalid); }
                catch (IOException expected) { }
            }
        } else if (args[0].equals("move")) {
            folders.delete("A",null,lib);
            assert lib.files.size() == 3 && folders.folderOf(a).equals(d) && folders.folderOf(b).equals(d);
            assert folders.folderOf(other).equals("B") && !folders.names().contains("A");
            assert folders.create("A") && folders.memberIds("A").isEmpty();
            for (String fixed : List.of(d, EmojiFolders.ALL)) {
                try { folders.delete(fixed,null,lib); throw new AssertionError(fixed); } catch (IOException expected) {}
            }
        } else {
            Set<String> approved = folders.memberIds("A");
            folders.move(b,"B");
            try { folders.delete("A",approved,lib); throw new AssertionError(); } catch (IOException expected) {}
            assert lib.files.size() == 3 && folders.names().contains("A");
            folders.move(b,"A");
            lib.failing = b;
            try { folders.delete("A",approved,lib); throw new AssertionError(); } catch (IOException expected) {}
            assert folders.names().contains("A") && folders.memberIds("A").equals(Set.of(b.id()));
            lib.failing = null;
            folders.delete("A",folders.memberIds("A"),lib);
            assert !folders.names().contains("A") && lib.files.equals(List.of(other));
        }
    }
}
""", encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", cls.work, SOURCE, *cls.work.glob("*.java")], check=True)

    def run_case(self, name):
        subprocess.run([self.java, "-ea", "-cp", self.work, "app.local.floatingemoji.FolderCases", name], check=True)

    def test_legacy_order_reorder_and_rename(self):
        self.run_case("ordering")

    def test_move_to_default_and_protect_system_folders(self):
        self.run_case("move")

    def test_stale_confirmation_partial_failure_and_retry(self):
        self.run_case("delete")
