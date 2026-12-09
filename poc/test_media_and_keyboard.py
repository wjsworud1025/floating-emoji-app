"""Compile the Android app's platform-independent GIF and keyboard code on the host."""
import os
from pathlib import Path
import random
import shutil
import subprocess
import sys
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
        if (args.length == 1 && args[0].equals("permission")) {
            if (FloatingAccess.from(false, false) != FloatingAccess.NEEDS_CONSENT
                    || FloatingAccess.from(false, true) != FloatingAccess.NEEDS_CONSENT
                    || FloatingAccess.from(true, false) != FloatingAccess.NEEDS_ANDROID_APPROVAL
                    || FloatingAccess.from(true, true) != FloatingAccess.ENABLED)
                throw new AssertionError("local consent and Android approval must both be present");
            return;
        }
        if (args.length == 1 && args[0].equals("rename")) {
            for (String ext : new String[]{".PNG", ".jpeg", ".jpg", ".gif", ".WEBP"}) {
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
            if (g.activate() || g.isTap() || !g.isTouching() || g.x != 100) throw new AssertionError("early swipe");
            g.start(20, 30, 100, 200, 8);
            if (!g.activate() || g.isTap() || g.movedFromStart(100, 200)) throw new AssertionError("long press");
            g.move(95, 140);
            if (g.x != 175 || g.y != 310) throw new AssertionError("drag offset");
            g.move(93, 150);
            if (g.x != 173 || g.y != 320 || !g.movedFromStart(g.x, g.y)) throw new AssertionError("release coordinates");
            g.cancelMovement();
            if (!g.isTouching() || g.isDragging() || g.isTap()) throw new AssertionError("multi-touch pause");
            g.end();
            g.move(300, 300);
            if (g.activate() || g.isTap() || g.isDragging() || g.isTouching() || g.x != 173)
                throw new AssertionError("cancelled or finished touch");
            if (FloatingIconGesture.fraction(173, 73, 273, 0) != 0.5f
                    || FloatingIconGesture.fraction(10, 10, 10, 0.75f) != 0.75f
                    || FloatingIconGesture.clamp(-3, 10, 40) != 10
                    || FloatingIconGesture.clamp(52, 10, 40) != 40)
                throw new AssertionError("safe area");
            return;
        }
        if (args.length == 1 && args[0].equals("slide")) {
            OverlaySlide slide = new OverlaySlide();
            for (int hz : new int[]{60, 120}) {
                slide.reset(900);
                int y = 900;
                for (int frame = 0; frame < hz; frame++) {
                    int next = slide.advance(400, 1.0/hz);
                    if (next > y || next < 400 || (frame == 0 && next == 400)) throw new AssertionError("open");
                    y = next;
                    if (y < 650) break;
                }
                for (int frame = 0; frame < hz; frame++) {
                    if (slide.advance(900, 1.0/hz) > 900) throw new AssertionError("overshoot on reversal");
                }
                if (!slide.settledAt(900)) throw new AssertionError("return to original position");
            }
            if (ChatOverlayPosition.avoidKeyboard(300, 48, 610, 670, 1000, 8, 24) != 300
                    || ChatOverlayPosition.avoidKeyboard(900, 48, 610, 670, 1000, 8, 24) != 562
                    || ChatOverlayPosition.avoidKeyboard(900, 48, 1012, -1, 0, 8, 24) != 900
                    || ChatOverlayPosition.avoidKeyboard(660, 48, 1012, 690, 830, 8, 24) != 634
                    || ChatOverlayPosition.avoidKeyboard(900, 48, 1012, 690, 830, 8, 24) != 900)
                throw new AssertionError("custom placement, keyboard avoidance or restoration");
            return;
        }
        if (args.length > 0 && args[0].equals("webp")) {
            boolean animated = WebpAnimation.resizeIfAnimated(new File(args[1]), new File(args[2]), 180,
                    (frame, w, h) -> {
                        Process process = new ProcessBuilder(args[3], args[4],
                                frame == null ? "" : frame.getPath(), String.valueOf(w), String.valueOf(h))
                                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
                        try (java.io.InputStream pixels = process.getInputStream()) {
                            byte[] encoded = pixels.readAllBytes();
                            if (process.waitFor() != 0) throw new java.io.IOException("WebP test codec failed");
                            return encoded;
                        } catch (InterruptedException e) { throw new java.io.IOException(e); }
                    });
            if (animated != Boolean.parseBoolean(args[5])) throw new AssertionError("animation detection");
            return;
        }
        if (args.length > 0) {
            GifScaler.resize(new File(args[0]), new File(args[1]), Integer.parseInt(args[2]));
            return;
        }
        if (ChatOverlayPosition.bottom(1020, 48, -1, 8) != 1012
                || ChatOverlayPosition.bottom(1020, 48, 720, 8) != 664
                || ChatOverlayPosition.bottom(660, 48, 720, 8) != 652
                || ChatOverlayPosition.bottom(610, 98, 720, 8) != 602
                || ChatOverlayPosition.bottom(660, 48, -1, 8) != 652
                || ChatOverlayPosition.bottom(1020, 48, -1, 8) != 1012)
            throw new AssertionError("overlay must follow the composer as the IME opens or closes");
    }
}
""", encoding="utf-8")
        subprocess.run([javac, "-encoding", "UTF-8", "-d", cls.dir, JAVA_SRC / "GifScaler.java",
                        JAVA_SRC / "ChatOverlayPosition.java", JAVA_SRC / "OverlaySlide.java",
                        JAVA_SRC / "FloatingIconGesture.java",
                        JAVA_SRC / "ImageName.java", JAVA_SRC / "WebpAnimation.java",
                        JAVA_SRC / "FloatingAccess.java", harness], check=True)

    def run_java(self, *args):
        subprocess.run([self.java, "-cp", self.dir, "app.local.floatingemoji.DeviceLogic", *args], check=True)

    def test_overlay_position_with_and_without_keyboard(self):
        self.run_java()

    def test_floating_icon_drag(self):
        self.run_java("drag")

    def test_slide_reversal_and_custom_placement(self):
        self.run_java("slide")

    def test_floating_permission_states(self):
        self.run_java("permission")

    def test_edit_image_name(self):
        self.run_java("rename")

    def test_webp_resize(self):
        # Pillow supplies the Android bitmap codec callback on the host.
        codec = self.dir / "frame_codec.py"
        codec.write_text("""from PIL import Image
import sys
path, w, h = sys.argv[1:]
im = Image.open(path) if path else Image.new("RGBA", (1, 1))
im.resize((int(w), int(h))).save(sys.stdout.buffer, format="WEBP", lossless=True)
""", encoding="utf-8")
        result = self.dir / "scaled.webp"
        self.run_java("webp", ROOT / "fixtures/poc-still.webp", result, sys.executable, codec, "false")
        self.assertFalse(result.exists())
        for lossless in (True, False):
            source = self.dir / "animation.webp"
            with Image.open(ROOT / "fixtures/poc-motion.webp") as original:
                frames = []
                for n in range(original.n_frames):
                    original.seek(n)
                    frames.append(original.convert("RGBA"))
                frames[0].save(source, save_all=True, append_images=frames[1:], lossless=lossless,
                               duration=[160, 240, 320], loop=2)
            before = source.read_bytes()
            self.run_java("webp", source, result, sys.executable, codec, "true")
            self.assertEqual(source.read_bytes(), before)
            with Image.open(result) as scaled:
                self.assertEqual((scaled.format, scaled.size, scaled.n_frames, scaled.info["loop"]),
                                 ("WEBP", (180, 120), 3, 2))
                for n, duration in enumerate((160, 240, 320)):
                    scaled.seek(n)
                    rgb = scaled.convert("RGBA")
                    self.assertEqual(scaled.info["duration"], duration)
                    expected = frames[n].resize(scaled.size)
                    # A partial frame may snap to the nearest even WebP offset.
                    for observed, wanted in zip(rgb.getchannel("A").getbbox(), expected.getchannel("A").getbbox()):
                        self.assertLessEqual(abs(observed - wanted), 2)
                    center = (int((36 + 60*n + 23) * 0.75), 40)
                    self.assertLessEqual(max(abs(a-b) for a, b in zip(rgb.getpixel(center),
                                                                      expected.getpixel(center))), 18)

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
