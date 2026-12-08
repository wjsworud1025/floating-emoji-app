package app.local.floatingemoji;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;
import java.util.List;

public final class FloatingService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String KAKAO = "com.kakao.talk";
    private static final String EDITOR = KAKAO + ":id/message_edit_text";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::update;
    private final KeyboardSettling keyboard = new KeyboardSettling();
    private EmojiFolders folders;
    private String activeFolder;
    private View overlay;
    private AccessibilityNodeInfo owner;
    private boolean expanded;
    private int lastX, lastY, lastHeight, lastWidth;
    private WindowManager windows;
    private SharedPreferences prefs;

    static boolean allowed(Context c) {
        return c.getSharedPreferences("settings", MODE_PRIVATE).getBoolean("enabled", false);
    }
    @Override protected void onServiceConnected() {
        windows = getSystemService(WindowManager.class);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        folders = new EmojiFolders(this);
        activeFolder = prefs.getString("overlayFolder", EmojiFolders.ALL);
        prefs.registerOnSharedPreferenceChangeListener(this);
        if (!allowed(this)) { disableSelf(); return; }
        update();
    }
    @Override public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
        if (!allowed(this)) { hide(); disableSelf(); }
        else if ("overlayPosition".equals(key)) update();
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (windows == null) return;
        // A navigation/focus transition invalidates any selection still on screen.
        if (expanded && KAKAO.contentEquals(event.getPackageName() == null ? "" : event.getPackageName())
                && (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || event.getEventType() == AccessibilityEvent.TYPE_VIEW_FOCUSED)) hide();
        handler.removeCallbacks(refresh);
        handler.post(refresh);
    }
    private static final class Target {
        final AccessibilityNodeInfo editor;
        final int keyboardTop;
        Target(AccessibilityNodeInfo editor, int keyboardTop) {
            this.editor = editor;
            this.keyboardTop = keyboardTop;
        }
    }
    private Target target() {
        if (!allowed(this) || getSystemService(KeyguardManager.class).isKeyguardLocked()) return null;
        AccessibilityNodeInfo editor = findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (editor == null || !editor.isEditable() || !editor.isFocused() || !editor.isVisibleToUser()
                || editor.isPassword() || !KAKAO.equals(editor.getPackageName())
                || !EDITOR.equals(editor.getViewIdResourceName())) return null;
        int keyboardTop = -1;
        boolean focusedApp = false;
        Rect bounds = new Rect();
        for (AccessibilityWindowInfo window : getWindows()) {
            if (window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION
                    && window.getId() == editor.getWindowId() && window.isFocused()) focusedApp = true;
            if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                window.getBoundsInScreen(bounds);
                if (!bounds.isEmpty()) keyboardTop = bounds.top;
            }
        }
        return focusedApp && keyboardTop > 0 ? new Target(editor, keyboardTop) : null;
    }
    private void update() {
        if (windows == null) return;
        Target t = target();
        if (t == null) { keyboard.reset(); hide(); return; }
        if (owner != null && !owner.equals(t.editor)) { keyboard.reset(); hide(); }
        if (!keyboard.ready(t.keyboardTop, SystemClock.uptimeMillis())) {
            hide();
            handler.removeCallbacks(refresh);
            handler.postDelayed(refresh, 40);
            return;
        }
        if (overlay == null) show(t, false);
        else {
            WindowManager.LayoutParams layout = layout(t.keyboardTop, expanded);
            if (layout == null) { hide(); return; }
            if (layout.x != lastX || layout.y != lastY || layout.height != lastHeight || layout.width != lastWidth) {
                track(layout);
                windows.updateViewLayout(overlay, layout);
            }
        }
    }
    private int dp(int value) { return Widgets.dp(this, value); }
    private WindowManager.LayoutParams layout(int keyboardTop, boolean panel) {
        Rect bounds = windows.getCurrentWindowMetrics().getBounds();
        int bottom = keyboardTop - dp(58); // Leave the chat composer and send control accessible.
        android.graphics.Insets safe = windows.getCurrentWindowMetrics().getWindowInsets()
                .getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        int safeTop = safe.top;
        int position = prefs.getInt("overlayPosition", 0);
        int rise = dp(64 * (position / 3));
        bottom -= Math.min(rise, Math.max(0, bottom - safeTop - dp(panel ? 180 : 48) - dp(8)));
        int height = panel ? Math.min(dp(300), bottom - safeTop - dp(8)) : dp(48);
        if (height < dp(panel ? 168 : 48) || bottom - height < safeTop) return null;
        int available = bounds.width() - safe.left - safe.right - dp(16);
        if (available < dp(88)) return null;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                panel ? Math.min(dp(320), available) : dp(88), height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        p.setFitInsetsTypes(0);
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.x = safe.left + dp(8) + (available - p.width) * (position % 3) / 2;
        p.y = bottom - height;
        return p;
    }
    private void track(WindowManager.LayoutParams p) {
        lastX = p.x;
        lastY = p.y;
        lastHeight = p.height;
        lastWidth = p.width;
    }
    private void show(Target t, boolean panel) {
        WindowManager.LayoutParams p = layout(t.keyboardTop, panel);
        if (p == null) { hide(); return; }
        hide();
        owner = t.editor;
        expanded = panel;
        if (panel) {
            LinearLayout body = Widgets.column(this, 8);
            body.setBackground(Widgets.shape(this, Widgets.PAPER, 14));
            Button close = Widgets.button(this, "내 보관함 닫기", false);
            close.setOnClickListener(v -> { hide(); update(); });
            body.addView(close);
            body.addView(Widgets.folders(this, folders, activeFolder, name -> {
                Target current = target();
                if (current == null || !current.editor.equals(owner)) { hide(); return; }
                activeFolder = name;
                prefs.edit().putString("overlayFolder", name).apply();
                show(current, true);
            }));
            List<EmojiImage> files = folders.in(activeFolder, new Library(this).images());
            if (files.isEmpty()) body.addView(Widgets.text(this, "이 폴더에 이미지가 없습니다.", 16, false));
            else body.addView(Widgets.files(this, files, this::paste), new LinearLayout.LayoutParams(-1, 0, 1));
            overlay = body;
        } else {
            Button button = Widgets.button(this, "보관함", true);
            button.setContentDescription("이모지 보관함 열기");
            button.setOnClickListener(v -> {
                Target current = target();
                if (current != null && current.editor.equals(owner)) show(current, true);
                else hide();
            });
            overlay = button;
        }
        track(p);
        windows.addView(overlay, p);
    }
    private void paste(EmojiImage image) {
        Target current = target();
        if (!expanded || current == null || !current.editor.equals(owner) || !image.exists()) {
            hide();
            return;
        }
        expanded = false;
        try {
            image.copyToClipboard(this);
            Target beforePaste = target();
            boolean accepted = beforePaste != null && current.editor.equals(beforePaste.editor)
                    && beforePaste.editor.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            if (!accepted) Toast.makeText(this, "카카오톡 입력칸이 붙여넣기 요청을 받지 않았습니다.", Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            Toast.makeText(this, "이미지 첨부 요청을 완료하지 못했습니다.", Toast.LENGTH_LONG).show();
        } finally {
            hide();
            handler.post(refresh);
        }
    }
    private void hide() {
        if (overlay != null) windows.removeViewImmediate(overlay);
        overlay = null;
        owner = null;
        expanded = false;
    }
    @Override public void onInterrupt() { handler.removeCallbacks(refresh); keyboard.reset(); hide(); }
    @Override public void onDestroy() {
        handler.removeCallbacks(refresh);
        hide();
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        super.onDestroy();
    }
}
