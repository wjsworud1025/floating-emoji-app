"""Compile the Android app's platform-independent GIF and keyboard code on the host."""
import os
from pathlib import Path
import random
import shutil
import subprocess
from tempfile import TemporaryDirectory
import unittest

from PIL import Image, ImageDraw, ImageChops


ROOT = Path(__file__).resolve().parents[1]
JAVA_SRC = ROOT / "android/src/app/local/floatingemoji"


class MediaAndKeyboardTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp = TemporaryDirectory()
        cls.addClassCleanup(cls.temp.cleanup)
        cls.dir = Path(cls.temp.name)
        jdk = os.environ.get("JAVA_HOME")
        javac = Path(jdk) / "bin/javac" if jdk else shutil.which("javac")
        cls.java = Path(jdk) / "bin/java" if jdk else shutil.which("java")
        harness = cls.dir / "DeviceLogic.java"
        harness.write_text("""
package app.local.floatingemoji;
import java.io.File;
public class DeviceLogic {
    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("rename")) {
            for (String ext : new String[]{".PNG", ".jpeg", ".jpg", ".gif"}) {
                String old = "old.name" + ext;
                if (!ImageName.stem(old).equals("old.name")
                        || !ImageName.withStem(old, "  새 이름  ").equals("새 이름" + ext))
                    throw new AssertionError("extension or stem");
            }
            for (String invalid : new String[]{" ", ".hidden", "../name", "a/b", "x".repeat(81)}) {
                try {
                    ImageName.withStem("old.gif", invalid);
                    throw new AssertionError("invalid name accepted");
                } catch (java.io.IOException expected) {}
            }
            return;
        }
        if (args.length == 1 && args[0].equals("drag")) {
            FloatingIconGesture g = new FloatingIconGesture();
            g.start(20, 30, 100, 200, 8);
            g.move(23, 33);
            if (!g.isTap() || g.isDragging()) throw new AssertionError("tap with jitter");
            g.move(29, 30);
            if (g.activate() || g.isTap() || g.x != 100) throw new AssertionError("early swipe");
            g.start(20, 30, 100, 200, 8);
            if (!g.activate() || g.isTap()) throw new AssertionError("long press");
            g.move(95, 140);
            if (g.x != 175 || g.y != 310) throw new AssertionError("drag offset");
            g.move(93, 150);
            if (g.x != 173 || g.y != 320) throw new AssertionError("release coordinates");
            g.end();
            g.move(300, 300);
            if (g.activate() || g.isTap() || g.isDragging() || g.x != 173)
                throw new AssertionError("cancelled or finished touch");
            if (FloatingIconGesture.fraction(173, 73, 273, 0) != 0.5f
                    || FloatingIconGesture.fraction(10, 10, 10, 0.75f) != 0.75f
                    || FloatingIconGesture.clamp(-3, 10, 40) != 10
                    || FloatingIconGesture.clamp(52, 10, 40) != 40)
                throw new AssertionError("safe area");
            return;
        }
        if (args.length > 0) {
            GifScaler.resize(new File(args[0]), new File(args[1]), Integer.parseInt(args[2]));
            return;
        }
        KeyboardSettling k = new KeyboardSettling();
        if (k.ready(1100, 0) || k.ready(980, 90) || k.ready(720, 190) || k.ready(720, 349)
                || !k.ready(720, 350)) throw new AssertionError("opening sequence");
        if (k.ready(640, 400) || !k.ready(640, 560)) throw new AssertionError("keyboard resizing");
        k.reset();
        if (k.ready(640, 900) || k.ready(640, 1149) || !k.ready(640, 1150))
            throw new AssertionError("close/reopen");
    }
}
""", encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", cls.dir, JAVA_SRC / "GifScaler.java",
                        JAVA_SRC / "KeyboardSettling.java", JAVA_SRC / "FloatingIconGesture.java",
                        JAVA_SRC / "ImageName.java", harness], check=True)

    def run_java(self, *args):
        subprocess.run([self.java, "-cp", self.dir, "app.local.floatingemoji.DeviceLogic", *args], check=True)

    def test_keyboard_stability(self):
        self.run_java()

    def test_floating_icon_drag(self):
        self.run_java("drag")

    def test_edit_image_name(self):
        self.run_java("rename")

    def assert_scaled(self, source, edge):
        result = self.dir / "scaled.gif"
        self.run_java(source, result, str(edge))
        with Image.open(source) as before, Image.open(result) as after:
            self.assertEqual(max(after.size), min(max(before.size), edge))
            self.assertEqual(before.n_frames, after.n_frames)
            self.assertEqual(before.info.get("loop"), after.info.get("loop"))
            for n in range(before.n_frames):
                before.seek(n)
                after.seek(n)
                self.assertEqual(before.info.get("duration"), after.info.get("duration"))
                original = before.convert("RGBA")
                # Use the same specified center-of-pixel mapping, then compare actual composited RGBA.
                sx = [(2*x + 1)*original.width//(2*after.width) for x in range(after.width)]
                sy = [(2*y + 1)*original.height//(2*after.height) for y in range(after.height)]
                pixels = original.load()
                expected = Image.new("RGBA", after.size)
                expected.putdata([pixels[x,y] for y in sy for x in sx])
                for background in ("black", "white"):
                    bg = Image.new("RGBA", after.size, background)
                    a = Image.alpha_composite(bg, expected).convert("RGB")
                    b = Image.alpha_composite(bg, after.convert("RGBA")).convert("RGB")
                    self.assertIsNone(ImageChops.difference(a,b).getbbox(), (n, background))

    def test_fixture_frames(self):
        self.assert_scaled(ROOT / "fixtures/poc-motion.gif", 180)

    def test_interlace_and_large_dictionary(self):
        rng = random.Random(702)
        image = Image.frombytes("P", (764, 513), rng.randbytes(764 * 513))
        image.putpalette([i for i in range(256) for _ in range(3)])
        source = self.dir / "noise.gif"
        image.save(source, interlace=True)
        self.assert_scaled(source, 512)

    def test_transparent_partial_frames(self):
        for disposal in (1, 2, 3):
            frames = []
            for x in (0, 190, 337):
                im = Image.new("P", (800, 300), 0)
                im.putpalette([0, 0, 0, 240, 29, 80, 19, 230, 200] + [0] * 759)
                ImageDraw.Draw(im).rectangle((x, 10, x + 120, 250), fill=1)
                frames.append(im)
            source = self.dir / "transparent.gif"
            frames[0].save(source, save_all=True, append_images=frames[1:], transparency=0,
                           disposal=disposal, duration=[70, 120, 230], loop=2)
            with self.subTest(disposal=disposal):
                self.assert_scaled(source, 391)


if __name__ == "__main__":
    unittest.main(verbosity=2)
