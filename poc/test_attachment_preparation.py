"""PC-only feasibility test. Window events are synthetic. Files are real."""

from dataclasses import dataclass
from io import BytesIO
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from PIL import Image, UnidentifiedImageError


FIXTURES = Path(__file__).resolve().parents[1] / "fixtures"
EXTENSIONS = {".jpg": "JPEG", ".jpeg": "JPEG", ".png": "PNG", ".gif": "GIF", ".webp": "WEBP"}
KAKAO = "com.kakao.talk"


@dataclass(frozen=True)
class InputState:
    package: str
    editor_session: int  # Supplied by the test, never read from KakaoTalk.
    chat_focused: bool
    keyboard_top: int | None
    editor_top: int = 1020

    def hotkey_top(self, button_height: int) -> int | None:
        if self.package != KAKAO or not self.chat_focused:
            return None
        bottom = self.editor_top if self.keyboard_top is None else min(self.editor_top, self.keyboard_top - 48)
        top = bottom - 8 - button_height
        return top if top >= 0 else None


def default_folder(files_dir: Path) -> Path:
    """files_dir represents the private files directory supplied by Android."""
    folder = files_dir / "emoji"
    folder.mkdir(exist_ok=True)
    return folder


def list_images(files_dir: Path) -> list[Path]:
    folder = default_folder(files_dir)
    return sorted(
        entry for entry in folder.iterdir()
        if entry.is_file() and entry.suffix.lower() in EXTENSIONS
        and entry.resolve().parent == folder.resolve()
    )


@dataclass(frozen=True)
class PreparedImage:
    name: str
    mime: str
    frame_count: int
    content: bytes


def prepare(files_dir: Path, name: str, opened: InputState, current: InputState) -> PreparedImage:
    if opened.editor_session != current.editor_session or opened.hotkey_top(48) is None or current.hotkey_top(48) is None:
        raise ValueError("Chat editor unavailable or changed")
    files = {item.name: item for item in list_images(files_dir)}
    if name not in files:
        raise ValueError("Selection no longer available in the designated folder")
    path = files[name]
    content = path.read_bytes()
    with Image.open(BytesIO(content)) as image:
        if image.format != EXTENSIONS[path.suffix.lower()]:
            raise ValueError("File format does not match its extension")
        frames = getattr(image, "n_frames", 1)
        for index in range(frames):
            image.seek(index)
            image.load()
        return PreparedImage(name, Image.MIME[image.format], frames, content)


class PreparationTests(unittest.TestCase):
    open_chat = InputState(KAKAO, 1, True, 720)

    def setUp(self):
        private_files = TemporaryDirectory()
        self.addCleanup(private_files.cleanup)
        self.files_dir = Path(private_files.name)

    def test_default_folder_is_created_and_reused(self):
        expected = self.files_dir / "emoji"
        self.assertFalse(expected.exists())
        self.assertEqual(list_images(self.files_dir), [])
        image = expected / "saved.jpg"
        image.write_bytes((FIXTURES / "poc-still.jpg").read_bytes())
        self.assertEqual(default_folder(self.files_dir), expected)
        self.assertEqual(list_images(self.files_dir), [image])
        self.assertEqual(prepare(self.files_dir, image.name, self.open_chat, self.open_chat).content,
                         image.read_bytes())

    def test_folder_conflict_preserves_existing_file(self):
        conflict = self.files_dir / "emoji"
        conflict.write_bytes(b"existing file")
        with self.assertRaises(FileExistsError):
            list_images(self.files_dir)
        self.assertEqual(conflict.read_bytes(), b"existing file")

    def test_button_follows_keyboard_top(self):
        for top in (720, 530):
            with self.subTest(top=top):
                self.assertEqual(InputState(KAKAO, 1, True, top).hotkey_top(48), top - 48 - 8 - 48)

    def test_no_button_outside_chat_or_without_room_to_display(self):
        for state in (InputState("other.app", 1, True, 720), InputState(KAKAO, 1, False, 720),
                      InputState(KAKAO, 1, True, 20)):
            with self.subTest(state=state):
                self.assertIsNone(state.hotkey_top(48))

    def test_attach_with_keyboard_closed_or_toggled_in_same_chat(self):
        closed = InputState(KAKAO, 1, True, None)
        self.assertEqual(closed.hotkey_top(48), 964)
        file = default_folder(self.files_dir) / "reaction.webp"
        file.write_bytes((FIXTURES / "poc-still.webp").read_bytes())
        for opened, current in ((closed, closed), (closed, self.open_chat), (self.open_chat, closed)):
            self.assertEqual(prepare(self.files_dir, file.name, opened, current).mime, "image/webp")

    def test_original_formats(self):
        for name, mime, frames in (("poc-still.jpg", "image/jpeg", 1),
                                   ("poc-still.png", "image/png", 1),
                                   ("poc-motion.gif", "image/gif", 2),
                                   ("poc-still.webp", "image/webp", 1),
                                   ("poc-motion.webp", "image/webp", 3)):
            with self.subTest(name=name):
                (default_folder(self.files_dir) / name).write_bytes((FIXTURES / name).read_bytes())
                result = prepare(self.files_dir, name, self.open_chat, self.open_chat)
                self.assertEqual(result, PreparedImage(name, mime, frames, (FIXTURES / name).read_bytes()))

    def test_directory_changes_and_jpeg_alias(self):
        folder = default_folder(self.files_dir)
        self.assertEqual(list_images(self.files_dir), [])
        (folder / "ignore.svg").write_text("<svg/>")
        alias = folder / "반응.JPEG"
        alias.write_bytes((FIXTURES / "poc-still.jpg").read_bytes())
        self.assertEqual(list_images(self.files_dir), [alias])
        self.assertEqual(prepare(self.files_dir, alias.name, self.open_chat, self.open_chat).mime, "image/jpeg")
        alias.unlink()
        with self.assertRaises(ValueError):
            prepare(self.files_dir, alias.name, self.open_chat, self.open_chat)

    def test_stale_selection_is_rejected(self):
        for current in (InputState(KAKAO, 2, True, 720), InputState(KAKAO, 2, True, None),
                        InputState("other.app", 1, True, 720)):
            with self.subTest(current=current), self.assertRaises(ValueError):
                prepare(self.files_dir, "poc-still.jpg", self.open_chat, current)

    def test_bad_file_is_rejected(self):
        file = default_folder(self.files_dir) / "wrong.gif"
        file.write_bytes((FIXTURES / "poc-still.png").read_bytes())
        with self.assertRaises(ValueError):
            prepare(self.files_dir, file.name, self.open_chat, self.open_chat)
        file.write_bytes(b"invalid")
        with self.assertRaises(UnidentifiedImageError):
            prepare(self.files_dir, file.name, self.open_chat, self.open_chat)


if __name__ == "__main__":
    unittest.main(verbosity=2)
