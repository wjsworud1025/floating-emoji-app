package app.local.floatingemoji;

import android.accessibilityservice.AccessibilityService;
import android.app.KeyguardManager;
import android.content.*;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.*;
import android.view.accessibility.*;
import android.widget.*;

public final class FloatingService extends AccessibilityService
        implements SharedPreferences.OnSharedPreferenceChangeListener {
    private static final String KAKAO = "com.kakao.talk";
    private static final String EDITOR = KAKAO + ":id/message_edit_text";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::update;
    private final Runnable afterWindowTransition = this::update;
    private final FloatingIconGesture gesture = new FloatingIconGesture();
    private final Rect iconRange = new Rect();
    private EmojiFolders folders;
    private View overlay;
    private AccessibilityNodeInfo owner;
    private AccessibilityNodeInfo chatEditor;
    private boolean entranceShown;
    private boolean expanded;
    private int lastX, lastY, lastHeight, lastWidth;
    private WindowManager windows;
    private SharedPreferences prefs;
    private final Runnable longPress = () -> {
        if (overlay instanceof FloatingSmileButton && gesture.activate()) {
            overlay.setSelected(true);
            overlay.setStateDescription("이동 중");
            overlay.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        }
    };

    static boolean allowed(Context c) {
        return c.getSharedPreferences("settings", MODE_PRIVATE).getBoolean("enabled", false);
    }
    @Override protected void onServiceConnected() {
        windows = getSystemService(WindowManager.class);
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        folders = new EmojiFolders(this);
        prefs.registerOnSharedPreferenceChangeListener(this);
        if (allowed(this)) update();
    }
    @Override public void onSharedPreferenceChanged(SharedPreferences preferences, String key) {
        if ("enabled".equals(key)) {
            if (allowed(this)) update();
            else { hide(); disableSelf(); }
        } else if (FloatingIcon.KEY.equals(key)) {
            FloatingIcon icon = FloatingIcon.selected(preferences);
            if (overlay instanceof FloatingSmileButton) ((FloatingSmileButton) overlay).setImageResource(icon.drawable);
            else if (overlay instanceof FloatingFolderPanel) ((FloatingFolderPanel) overlay).setIcon(icon);
        } else if ("overlayPosition".equals(key) || "overlayX".equals(key) || "overlayY".equals(key)) {
            handler.removeCallbacks(refresh);
            handler.post(refresh);
        }
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (windows == null || !allowed(this)) return;
        int type = event.getEventType();
        boolean kakao = KAKAO.contentEquals(event.getPackageName() == null ? "" : event.getPackageName());
        if (type == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && !kakao) return;
        if (expanded && kakao && type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) hide();
        if (!handler.hasCallbacks(refresh)) handler.post(refresh);
        if (type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            // Some IMEs report a window change before the chat's final layout is available.
            handler.removeCallbacks(afterWindowTransition);
            handler.postDelayed(afterWindowTransition, 350);
        }
    }
    private static final class Target {
        final AccessibilityNodeInfo editor;
        final Rect chatBounds;
        final int bottom;
        Target(AccessibilityNodeInfo editor, Rect chatBounds, int bottom) {
            this.editor = editor;
            this.chatBounds = chatBounds;
            this.bottom = bottom;
        }
    }
    private Target target() {
        if (!allowed(this) || getSystemService(KeyguardManager.class).isKeyguardLocked()) return null;
        AccessibilityWindowInfo app = null;
        Rect ime = new Rect();
        for (AccessibilityWindowInfo window : getWindows()) {
            if (window.isFocused() && window.getType() == AccessibilityWindowInfo.TYPE_APPLICATION) app = window;
            if (window.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) window.getBoundsInScreen(ime);
        }
        if (app == null) return null;
        AccessibilityNodeInfo root = app.getRoot();
        if (root == null || !KAKAO.equals(root.getPackageName())) return null;
        AccessibilityNodeInfo focus = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (focus != null && focus.isEditable() && !EDITOR.equals(focus.getViewIdResourceName())) return null;
        Rect chat = new Rect(), field = new Rect();
        app.getBoundsInScreen(chat);
        for (AccessibilityNodeInfo editor : root.findAccessibilityNodeInfosByViewId(EDITOR)) {
            if (!editor.isEditable() || !editor.isEnabled() || !editor.isVisibleToUser() || editor.isPassword()
                    || !KAKAO.equals(editor.getPackageName()) || editor.getWindowId() != app.getId()) continue;
            editor.getBoundsInScreen(field);
            if (!Rect.intersects(chat, field)) continue;
            boolean overlapsIme = !ime.isEmpty() && ime.left < chat.right && ime.right > chat.left
                    && ime.bottom > chat.top;
            int bottom = ChatOverlayPosition.bottom(field.top, field.height(), overlapsIme ? ime.top : -1,
                    dp(8));
            return new Target(editor, chat, bottom);
        }
        return null;
    }
    private void update() {
        if (windows == null) return;
        Target t = target();
        if (t == null || !t.editor.equals(chatEditor)) {
            hide();
            entranceShown = false;
            chatEditor = t == null ? null : t.editor;
            if (t == null) return;
        }
        if (overlay == null) show(t, false);
        else {
            WindowManager.LayoutParams layout = layout(t);
            if (layout == null) {
                if (expanded) show(t, false);
                else hide();
                return;
            }
            if (layout.x != lastX || layout.y != lastY || layout.height != lastHeight || layout.width != lastWidth) {
                track(layout);
                windows.updateViewLayout(overlay, layout);
            }
        }
    }
    private int dp(int value) { return Widgets.dp(this, value); }
    private WindowManager.LayoutParams layout(Target target) {
        boolean panel = overlay instanceof FloatingFolderPanel;
        WindowMetrics metrics = windows.getCurrentWindowMetrics();
        Rect bounds = metrics.getBounds();
        android.graphics.Insets safe = metrics.getWindowInsets()
                .getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        // Leave the chat composer and send control accessible.
        int availableBottom = Math.min(Math.min(target.bottom, target.chatBounds.bottom) - bounds.top,
                bounds.height() - safe.bottom);
        int safeTop = Math.max(safe.top, target.chatBounds.top - bounds.top);
        int position = prefs.getInt("overlayPosition", 0);
        boolean custom = prefs.contains("overlayX") && prefs.contains("overlayY");
        int rise = custom ? 0 : dp(64 * (position / 3));
        int iconSize = dp(FloatingSmileButton.TOUCH_SIZE_DP);
        int bottom = availableBottom - Math.min(rise, Math.max(0, availableBottom - safeTop - (panel ? dp(180) : iconSize) - dp(8)));
        int height = panel ? Math.min(dp(((FloatingFolderPanel) overlay).preferredHeightDp()),
                bottom - safeTop - dp(8)) : iconSize;
        if (height < (panel ? dp(168) : iconSize) || bottom - height < safeTop) return null;
        int left = Math.max(safe.left, target.chatBounds.left - bounds.left) + dp(8);
        int available = Math.min(bounds.width() - safe.right, target.chatBounds.right - bounds.left) - dp(8) - left;
        if (available < (panel ? dp(88) : iconSize)) return null;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                panel ? Math.min(dp(288), available) : iconSize, height,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        p.setFitInsetsTypes(0);
        p.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING;
        p.gravity = Gravity.TOP | Gravity.LEFT;
        int right = left + available - p.width;
        int lowest = availableBottom - height;
        if (!panel) iconRange.set(left, safeTop, right, lowest);
        if (gesture.isDragging() && !panel) {
            p.x = FloatingIconGesture.clamp(gesture.x, left, right);
            p.y = FloatingIconGesture.clamp(gesture.y, safeTop, lowest);
        } else if (custom) {
            p.x = left + Math.round((right - left) * prefs.getFloat("overlayX", 0));
            p.y = safeTop + Math.round((lowest - safeTop) * prefs.getFloat("overlayY", 1));
        } else {
            p.x = left + (right - left) * (position % 3) / 2;
            p.y = bottom - height;
        }
        return p;
    }
    private void track(WindowManager.LayoutParams p) {
        lastX = p.x;
        lastY = p.y;
        lastHeight = p.height;
        lastWidth = p.width;
    }
    private void show(Target t, boolean panel) {
        hide();
        owner = t.editor;
        expanded = panel;
        if (panel) {
            overlay = new FloatingFolderPanel(this, FloatingIcon.selected(prefs), folders, new Library(this).images(), this::paste, image -> {
                Target current = target();
                if (current != null && current.editor.equals(owner)) FileActionsActivity.open(this, image, false);
                hide();
            }, () -> { hide(); update(); }, this::update);
        } else {
            FloatingSmileButton button = new FloatingSmileButton(this, FloatingIcon.selected(prefs));
            button.setOnTouchListener(this::touchIcon);
            button.setOnClickListener(v -> {
                Target current = target();
                if (current != null && current.editor.equals(owner)) show(current, true);
                else hide();
            });
            overlay = button;
        }
        WindowManager.LayoutParams p = layout(t);
        if (p == null) {
            overlay = null; // The new view hasn't been attached.
            owner = null;
            expanded = false;
            if (panel) show(t, false);
            return;
        }
        track(p);
        windows.addView(overlay, p);
        if (!panel && !entranceShown) {
            entranceShown = true;
            ((FloatingSmileButton) overlay).playEntrance();
        }
    }
    private boolean touchIcon(View button, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                ((FloatingSmileButton) button).settle();
                gesture.start(event.getRawX(), event.getRawY(), lastX, lastY,
                        ViewConfiguration.get(this).getScaledTouchSlop());
                handler.postAtTime(longPress, event.getDownTime() + ViewConfiguration.getLongPressTimeout());
                break;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                gesture.move(event.getRawX(), event.getRawY());
                if (gesture.isDragging()) {
                    WindowManager.LayoutParams p = (WindowManager.LayoutParams) button.getLayoutParams();
                    p.x = FloatingIconGesture.clamp(gesture.x, iconRange.left, iconRange.right);
                    p.y = FloatingIconGesture.clamp(gesture.y, iconRange.top, iconRange.bottom);
                    if (p.x != lastX || p.y != lastY) {
                        track(p);
                        windows.updateViewLayout(button, p);
                    }
                }
                if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    boolean tap = gesture.isTap();
                    if (gesture.isDragging()) {
                        update(); // Discard the drop if focus or keyboard geometry changed.
                        if (button != overlay) return true;
                        float x = FloatingIconGesture.fraction(lastX, iconRange.left, iconRange.right,
                                prefs.getFloat("overlayX", (prefs.getInt("overlayPosition", 0) % 3) / 2f));
                        float y = FloatingIconGesture.fraction(lastY, iconRange.top, iconRange.bottom,
                                prefs.getFloat("overlayY", 1));
                        prefs.edit().putFloat("overlayX", x).putFloat("overlayY", y).apply();
                    }
                    endGesture();
                    if (tap) button.performClick();
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
            case MotionEvent.ACTION_CANCEL:
                boolean restore = gesture.isDragging();
                endGesture();
                if (restore) update();
                break;
        }
        return true;
    }
    private void endGesture() {
        handler.removeCallbacks(longPress);
        if (gesture.isDragging() && overlay != null) {
            overlay.setSelected(false);
            overlay.setStateDescription(null);
        }
        gesture.end();
    }
    private void paste(EmojiImage image) {
        Target current = target();
        if (!expanded || current == null || !current.editor.equals(owner) || !image.exists()) {
            hide();
            return;
        }
        expanded = false;
        try {
            if (!current.editor.isFocused()) current.editor.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            Target beforePaste = target();
            if (beforePaste == null || !current.editor.equals(beforePaste.editor)) return;
            image.copyToClipboard(this);
            Target recipient = target();
            boolean accepted = recipient != null && current.editor.equals(recipient.editor)
                    && recipient.editor.performAction(AccessibilityNodeInfo.ACTION_PASTE);
            if (!accepted) Toast.makeText(this, "카카오톡 입력칸이 붙여넣기 요청을 받지 않았습니다.", Toast.LENGTH_LONG).show();
        } catch (RuntimeException e) {
            Toast.makeText(this, "이미지 첨부 요청을 완료하지 못했습니다.", Toast.LENGTH_LONG).show();
        } finally {
            hide();
            handler.post(refresh);
        }
    }
    private void hide() {
        endGesture();
        if (overlay != null) windows.removeViewImmediate(overlay);
        overlay = null;
        owner = null;
        expanded = false;
    }
    @Override public void onInterrupt() {
        handler.removeCallbacks(refresh);
        handler.removeCallbacks(afterWindowTransition);
        chatEditor = null;
        hide();
    }
    @Override public void onDestroy() {
        handler.removeCallbacks(refresh);
        handler.removeCallbacks(afterWindowTransition);
        hide();
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(this);
        super.onDestroy();
    }
}
