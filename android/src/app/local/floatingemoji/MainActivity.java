package app.local.floatingemoji;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.*;
import android.content.*;
import android.net.Uri;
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
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private Library library;
    private EmojiFolders folders;
    private String activeFolder = EmojiFolders.ALL;
    private boolean busy;
    private String status = "";

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        library = new Library(this);
        folders = new EmojiFolders(this);
        activeFolder = getPreferences(MODE_PRIVATE).getString("folder", EmojiFolders.ALL);
        try { library.ensure(); }
        catch (IOException e) { status = e.getMessage(); }
        SharedPreferences settings = getSharedPreferences("settings", MODE_PRIVATE);
        if (!settings.getBoolean("optimizedV1", false)) IO.execute(() -> {
            int failures = library.optimizeExisting();
            if (failures == 0) settings.edit().putBoolean("optimizedV1", true).apply();
            else runOnUiThread(() -> {
                if (isDestroyed() || isFinishing()) return;
                status = "기존 이미지 " + failures + "개는 원본 크기를 사용합니다.";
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
        root.setBackgroundColor(Widgets.PAPER);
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
        root.addView(Widgets.text(this, "내 이모지 보관함", 28, true));
        List<EmojiImage> files = folders.in(activeFolder, library.images());
        root.addView(Widgets.text(this, activeFolder + " · 이미지 " + files.size() + "개", 15, false));
        LinearLayout actions = new LinearLayout(this);
        Button add = Widgets.button(this, "파일 추가", true);
        Button samples = Widgets.button(this, "시험 파일 추가", false);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, -2, 1);
        half.setMargins(0, Widgets.dp(this, 14), Widgets.dp(this, 4), Widgets.dp(this, 8));
        actions.addView(add, half);
        actions.addView(samples, half);
        add.setEnabled(!busy);
        samples.setEnabled(!busy);
        add.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("image/*")
                    .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/jpeg", "image/gif", "image/png"});
            startActivityForResult(intent, PICK_IMAGES);
        });
        samples.setOnClickListener(v -> importFiles(null));
        root.addView(actions);
        LinearLayout organize = new LinearLayout(this);
        Button create = Widgets.button(this, "새 폴더", false);
        Button position = Widgets.button(this, "플로팅 위치", false);
        organize.addView(create, new LinearLayout.LayoutParams(0, -2, 1));
        organize.addView(position, new LinearLayout.LayoutParams(0, -2, 1));
        create.setOnClickListener(v -> createFolder());
        position.setOnClickListener(v -> choosePosition());
        root.addView(organize);
        root.addView(Widgets.folders(this, folders, activeFolder, this::selectFolder));
        if (!status.isEmpty()) root.addView(Widgets.text(this, status, 14, false));
        if (files.isEmpty()) {
            TextView empty = Widgets.text(this, "사진이나 GIF를 추가해 주세요.", 16, false);
            empty.setGravity(Gravity.CENTER);
            root.addView(empty, new LinearLayout.LayoutParams(-1, 0, 1));
        } else {
            root.addView(Widgets.files(this, files, this::showFile), new LinearLayout.LayoutParams(-1, 0, 1));
        }
        boolean enabled = serviceEnabled() && FloatingService.allowed(this);
        Button setup = Widgets.button(this, enabled ? "카카오톡 핫키 설정 · 켜짐" : "카카오톡 핫키 설정", false);
        setup.setOnClickListener(v -> showSetup());
        root.addView(setup);
        setContentView(root);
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
        final String destination = EmojiFolders.ALL.equals(activeFolder) ? EmojiFolders.DEFAULT : activeFolder;
        busy = true;
        status = "파일을 읽는 중…";
        render();
        IO.execute(() -> {
            int added = 0, failed = 0;
            if (uris == null) {
                for (String name : new String[]{"poc-still.jpg", "poc-still.png", "poc-motion.gif"}) {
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
                }).setNeutralButton("폴더 이동", (d, w) -> chooseFolder(image))
                .setNegativeButton("닫기", null).show();
    }
    private void selectFolder(String name) {
        activeFolder = name;
        getPreferences(MODE_PRIVATE).edit().putString("folder", name).apply();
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
    private void chooseFolder(EmojiImage image) {
        List<String> names = folders.names();
        new AlertDialog.Builder(this).setTitle("이동할 폴더")
                .setSingleChoiceItems(names.toArray(new String[0]), names.indexOf(folders.folderOf(image)),
                        (dialog, index) -> {
                            folders.move(image, names.get(index));
                            dialog.dismiss();
                            status = names.get(index) + " 폴더로 이동했습니다.";
                            render();
                        }).setNegativeButton("취소", null).show();
    }
    private void choosePosition() {
        SharedPreferences prefs = getSharedPreferences("settings", MODE_PRIVATE);
        String[] choices = {"왼쪽 · 키보드 가까이", "가운데 · 키보드 가까이", "오른쪽 · 키보드 가까이",
                "왼쪽 · 중간 높이", "가운데 · 중간 높이", "오른쪽 · 중간 높이",
                "왼쪽 · 높게", "가운데 · 높게", "오른쪽 · 높게"};
        TextView guide = Widgets.text(this, "카카오톡에서 웃는 얼굴을 길게 누르세요. 얼굴 둘레에 테두리가 나타나면 원하는 위치로 끌고 손을 떼세요.", 15, false);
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
