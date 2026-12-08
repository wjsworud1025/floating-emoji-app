package app.local.floatingemoji;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.graphics.drawable.Drawable;
import android.graphics.Color;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.view.accessibility.AccessibilityManager;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public final class MainActivity extends Activity {
    private static final int PICK_IMAGES = 10;
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private Library library;
    private EmojiFolders folders;
    private String activeFolder;
    private final OnBackInvokedCallback backToHome = () -> selectFolder(null);
    private boolean handlesBack;
    private AbsListView collection;
    private int homeRow, homeOffset, folderRow, folderOffset;
    private boolean busy;
    private String status = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        library = new Library(this);
        folders = new EmojiFolders(this);
        if (state != null) {
            activeFolder = state.getString("activeFolder");
            homeRow = state.getInt("homeRow");
            homeOffset = state.getInt("homeOffset");
            folderRow = state.getInt("folderRow");
            folderOffset = state.getInt("folderOffset");
        }
        try { library.ensure(); }
        catch (IOException e) { status = e.getMessage(); }
        SharedPreferences settings = getSharedPreferences("settings", MODE_PRIVATE);
        if (!settings.getBoolean(Library.MIGRATED_180, false)) IO.execute(() -> {
            int failures = library.optimizeExisting();
            if (failures == 0) settings.edit().putBoolean(Library.MIGRATED_180, true).apply();
            else runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                status = "기존 이미지 " + failures + "개의 180px 변환을 다음 실행 때 다시 시도합니다.";
                render();
            });
        });
    }
    @Override public void onResume() {
        super.onResume();
        render();
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        if (!prefs.getBoolean("permissionIntroSeen", false)) {
            prefs.edit().putBoolean("permissionIntroSeen", true).apply();
            if (!serviceEnabled()) showSetup();
        }
    }
    private boolean serviceEnabled() {
        AccessibilityManager manager = getSystemService(AccessibilityManager.class);
        for (AccessibilityServiceInfo info : manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (getPackageName().equals(info.getResolveInfo().serviceInfo.packageName)) return true;
        }
        return false;
    }
    private void render() {
        LinearLayout root = Widgets.column(this, 0);
        rememberScroll();
        root.setBackgroundColor(Color.WHITE);
        int pad = Widgets.dp(this, 18);
        WindowInsetsController controller = getWindow().getInsetsController();
        if (controller != null) controller.setSystemBarsAppearance(
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad);
            return insets;
        });
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        if (activeFolder != null) {
            Button back = LibraryViews.action(this, "‹", LibraryViews.INK);
            back.setTextSize(28);
            back.setContentDescription("폴더 목록으로 돌아가기");
            back.setOnClickListener(v -> selectFolder(null));
            header.addView(back);
        }
        TextView title = LibraryViews.label(this, activeFolder == null ? "내 이모지" : activeFolder, 25, true);
        title.setAccessibilityHeading(true);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button add = LibraryViews.action(this, "+ 파일 추가", LibraryViews.BLUE);
        add.setEnabled(!busy);
        add.setOnClickListener(v -> pickImages());
        header.addView(add);
        Button more = LibraryViews.action(this, "⋮", LibraryViews.INK);
        more.setContentDescription("보관함 메뉴");
        more.setOnClickListener(this::showMenu);
        header.addView(more);
        root.addView(header);

        List<String> names = folders.names();
        names.add(0, EmojiFolders.ALL);
        List<EmojiImage> images = new ArrayList<>(library.images());
        images.sort(Comparator.comparing(EmojiImage::name, String.CASE_INSENSITIVE_ORDER));
        if (activeFolder == null) {
            LinearLayout toolbar = new LinearLayout(this);
            toolbar.setGravity(Gravity.CENTER_VERTICAL);
            TextView caption = LibraryViews.label(this, "폴더 및 파일", 15, true);
            toolbar.addView(caption, new LinearLayout.LayoutParams(0, -2, 1));
            Button create = LibraryViews.action(this, "+ 새 폴더", LibraryViews.GRAY);
            create.setOnClickListener(v -> createFolder());
            toolbar.addView(create);
            root.addView(toolbar);
            collection = LibraryViews.home(this, folders, names, images, this::selectFolder,
                    this::showFile, this::manageFile);
        } else {
            root.addView(LibraryViews.tabs(this, names, activeFolder, this::selectFolder));
            List<EmojiImage> files = folders.in(activeFolder, images);
            collection = files.isEmpty() ? null : LibraryViews.grid(this, files, this::showFile, this::manageFile);
        }
        root.addView(LibraryViews.divider(this), -1, Widgets.dp(this, 1));
        if (!status.isEmpty()) {
            TextView feedback = LibraryViews.label(this, status, 14, false);
            feedback.setSingleLine(false);
            feedback.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            root.addView(feedback);
        }
        if (collection != null) {
            root.addView(collection, new LinearLayout.LayoutParams(-1, 0, 1));
            collection.setSelectionFromTop(activeFolder == null ? homeRow : folderRow,
                    activeFolder == null ? homeOffset : folderOffset);
        } else {
            TextView empty = LibraryViews.label(this, "이 폴더에 이미지가 없습니다.", 15, false);
            empty.setGravity(Gravity.CENTER);
            root.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
        }
        setContentView(root);
        if (activeFolder != null && !handlesBack) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, backToHome);
            handlesBack = true;
        } else if (activeFolder == null && handlesBack) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backToHome);
            handlesBack = false;
        }
    }

    private void pickImages() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/jpeg", "image/gif", "image/png", "image/webp"});
        startActivityForResult(intent, PICK_IMAGES);
    }

    private void manageFile(EmojiImage image) {
        FileActionsActivity.open(this, image, false);
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add("플로팅 아이콘 선택").setOnMenuItemClickListener(item -> { chooseIcon(); return true; });
        menu.getMenu().add("플로팅 위치").setOnMenuItemClickListener(item -> { choosePosition(); return true; });
        boolean enabled = serviceEnabled() && FloatingService.allowed(this);
        menu.getMenu().add(enabled ? "카카오톡 핫키 설정 · 켜짐" : "카카오톡 핫키 설정")
                .setOnMenuItemClickListener(item -> { showSetup(); return true; });
        menu.getMenu().add("시험 파일 추가").setEnabled(!busy)
                .setOnMenuItemClickListener(item -> { importFiles(null); return true; });
        menu.show();
    }

    private void rememberScroll() {
        if (collection == null || collection.getChildCount() == 0) return;
        int row = collection.getFirstVisiblePosition();
        int offset = collection.getChildAt(0).getTop() - collection.getListPaddingTop();
        if (activeFolder == null) {
            homeRow = row;
            homeOffset = offset;
        } else {
            folderRow = row;
            folderOffset = offset;
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        rememberScroll();
        state.putString("activeFolder", activeFolder);
        state.putInt("homeRow", homeRow);
        state.putInt("homeOffset", homeOffset);
        state.putInt("folderRow", folderRow);
        state.putInt("folderOffset", folderOffset);
    }

    @Override public void onBackPressed() {
        if (activeFolder != null) selectFolder(null);
        else super.onBackPressed();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_IMAGES || result != RESULT_OK || data == null) return;
        Set<Uri> uris = new LinkedHashSet<>();
        if (data.getData() != null) uris.add(data.getData());
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                Uri uri = data.getClipData().getItemAt(i).getUri();
                if (uri != null) uris.add(uri);
            }
        }
        if (!uris.isEmpty()) importFiles(uris);
    }
    private void importFiles(Set<Uri> uris) {
        final String destination = activeFolder == null || EmojiFolders.ALL.equals(activeFolder) ? EmojiFolders.DEFAULT : activeFolder;
        busy = true;
        status = "파일을 읽는 중…";
        render();
        IO.execute(() -> {
            int added = 0, failed = 0;
            if (uris == null) {
                for (String name : new String[]{"poc-still.jpg", "poc-still.png", "poc-motion.gif",
                        "poc-still.webp", "poc-motion.webp"}) {
                    try {
                        EmojiImage image = library.importSample(this, name);
                        if (image != null) {
                            folders.move(image, destination);
                            added++;
                        }
                    } catch (IOException | RuntimeException e) { failed++; }
                }
            } else {
                for (Uri uri : uris) {
                    try {
                        EmojiImage image = library.importUri(this, uri);
                        folders.move(image, destination);
                        added++;
                    }
                    catch (IOException | RuntimeException e) { failed++; }
                }
            }
            final String message = added == 0 && failed == 0 ? "시험 파일이 이미 있습니다."
                    : added + "개 추가" + (failed == 0 ? "" : " · " + failed + "개 실패 (형식과 저장 공간을 확인하세요)");
            runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                busy = false;
                status = message;
                render();
            });
        });
    }
    private void showFile(EmojiImage image) {
        ImageView preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        preview.setMaxHeight(Widgets.dp(this, 220));
        preview.setImageBitmap(image.thumbnail(420));
        new AlertDialog.Builder(this).setTitle(image.name()).setView(preview)
                .setMessage("이미지를 복사한 뒤 카카오톡 시험방에 직접 붙여넣어 미리보기를 확인하세요. 기존 클립보드 항목이 교체됩니다.")
                .setPositiveButton("이미지 복사", (d, w) -> {
                    try { image.copyToClipboard(this); status = "이미지를 클립보드에 복사했습니다."; }
                    catch (RuntimeException e) { status = "복사할 수 없습니다. 파일을 다시 선택해 주세요."; }
                    render();
                }).setNeutralButton("폴더 이동", (d, w) -> FileActionsActivity.open(this, image, true))
                .setNegativeButton("닫기", null).show();
    }
    private void selectFolder(String name) {
        if (Objects.equals(activeFolder, name)) return;
        rememberScroll();
        collection = null;
        activeFolder = name;
        folderRow = folderOffset = 0;
        status = "";
        render();
    }
    private void createFolder() {
        EditText input = new EditText(this);
        input.setSingleLine();
        input.setHint("폴더 이름");
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("새 폴더")
                .setView(input).setNegativeButton("취소", null).setPositiveButton("만들기", null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (!folders.create(name)) {
                input.setError("중복되지 않는 이름을 1~40자로 입력하세요.");
                return;
            }
            dialog.dismiss();
            selectFolder(name);
        });
    }
    private void chooseIcon() {
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        AlertDialog.Builder dialog = new AlertDialog.Builder(this);
        ArrayAdapter<FloatingIcon> choices = new ArrayAdapter<FloatingIcon>(dialog.getContext(),
                android.R.layout.simple_list_item_single_choice, FloatingIcon.values()) {
            @Override public View getView(int position, View recycled, ViewGroup parent) {
                CheckedTextView row = (CheckedTextView) super.getView(position, recycled, parent);
                Drawable icon = getContext().getDrawable(getItem(position).drawable).mutate();
                int size = Widgets.dp(getContext(), 34);
                icon.setBounds(0, 0, size, size);
                row.setCompoundDrawablesRelative(icon, null, null, null);
                row.setCompoundDrawablePadding(Widgets.dp(getContext(), 16));
                return row;
            }
        };
        dialog.setTitle("플로팅 아이콘 선택")
                .setSingleChoiceItems(choices, choices.getPosition(FloatingIcon.selected(prefs)), (picker, index) -> {
                    FloatingIcon selected = choices.getItem(index);
                    selected.select(prefs);
                    picker.dismiss();
                    status = "플로팅 아이콘 · " + selected.label;
                    render();
                }).setNegativeButton("취소", null).show();
    }

    private void choosePosition() {
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        String[] choices = {"왼쪽 · 키보드 가까이", "가운데 · 키보드 가까이", "오른쪽 · 키보드 가까이",
                "왼쪽 · 중간 높이", "가운데 · 중간 높이", "오른쪽 · 중간 높이",
                "왼쪽 · 높게", "가운데 · 높게", "오른쪽 · 높게"};
        TextView guide = Widgets.text(this, "카카오톡에서 플로팅 아이콘을 길게 누르세요. 아이콘 둘레에 테두리가 나타나면 원하는 위치로 끌고 손을 떼세요.", 15, false);
        int padding = Widgets.dp(this, 16);
        guide.setPadding(padding, padding, padding, 0);
        new AlertDialog.Builder(this).setTitle("플로팅 버튼 위치").setView(guide)
                .setSingleChoiceItems(choices, prefs.contains("overlayX") ? -1 : prefs.getInt("overlayPosition", 0), (dialog, index) -> {
                    prefs.edit().remove("overlayX").remove("overlayY").putInt("overlayPosition", index).apply();
                    dialog.dismiss();
                    status = "플로팅 위치 · " + choices[index];
                    render();
                }).setNegativeButton("취소", null).show();
    }
    private void showSetup() {
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle("카카오톡에 보관함 버튼 표시")
                .setMessage("키보드 위에 버튼을 표시하려면 Android 접근성 설정에서 ‘플로팅 이모지 · 카카오톡 핫키’를 켜 주세요.\n\n앱은 활성 앱, 입력칸 식별자와 키보드 위치를 확인합니다. 대화 내용이나 상대방 이름은 저장하거나 전송하지 않습니다.\n\n이미지를 누르면 기존 클립보드를 교체하고 붙여넣기를 요청합니다. 최종 전송은 직접 누릅니다. 나중에 앱 홈에서 설정할 수 있습니다.")
                .setNegativeButton("나중에", null)
                .setPositiveButton("동의하고 설정 열기", (d, w) -> {
                    getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("enabled", true).apply();
                    startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
                });
        if (FloatingService.allowed(this)) dialog.setNeutralButton("핫키 끄기", (d, w) -> {
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("enabled", false).apply();
            render();
        });
        dialog.show();
    }
}
