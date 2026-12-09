package app.local.floatingemoji;

import android.accessibilityservice.AccessibilityService;
import android.animation.ValueAnimator;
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
    private int homeTop, homeBottom;
    private final OverlaySlide slide = new OverlaySlide();
    private final Choreographer.FrameCallback slideFrame = this::moveFrame;
    private int goalY;
    private long lastFrameNanos;
    private boolean sliding;
    private EmojiFolders folders;
    private View overlay;
    private int overlayWindowId = -1;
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
        } else if ("overlayPosition".equals(key) || "overlayX".equals(key) || "overlayY".equals(key)
                || "overlayScreenY".equals(key)) {
            handler.removeCallbacks(refresh);
            handler.post(refresh);
        }
    }
    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (windows == null || !allowed(this)) return;
        int type = event.getEventType();
        // Moving our own window must not trigger another accessibility tree scan each frame.
        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED && overlay != null
                && event.getWindowChanges() == AccessibilityEvent.WINDOWS_CHANGE_BOUNDS) {
            if (overlayWindowId < 0) overlayWindowId = overlay.createAccessibilityNodeInfo().getWindowId();
            if (overlayWindowId >= 0 && event.getWindowId() == overlayWindowId) return;
        }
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
        final Rect field, ime;
        Target(AccessibilityNodeInfo editor, Rect chatBounds, Rect field, Rect ime) {
            this.editor = editor;
            this.chatBounds = chatBounds;
            this.field = field;
            this.ime = ime;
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
            if (!overlapsIme) ime.setEmpty();
            return new Target(editor, chat, field, ime);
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
            if (gesture.isTouching()) return;
            WindowManager.LayoutParams layout = layout(t);
            if (layout == null) {
                if (expanded) show(t, false);
                else hide();
                return;
            }
            goalY = layout.y;
            if (overlay instanceof FloatingSmileButton && ValueAnimator.areAnimatorsEnabled()) {
                layout.y = lastY;
                if (!sliding && goalY != lastY) {
                    slide.reset(lastY);
                    lastFrameNanos = System.nanoTime();
                    sliding = true;
                    Choreographer.getInstance().postFrameCallback(slideFrame);
                }
            } else stopSlide();
            applyLayout(layout);
        }
    }

    private void moveFrame(long frameNanos) {
        if (!sliding) return;
        if (frameNanos > lastFrameNanos) {
            WindowManager.LayoutParams p = (WindowManager.LayoutParams)overlay.getLayoutParams();
            p.y = slide.advance(goalY, (frameNanos - lastFrameNanos) / 1_000_000_000.0);
            lastFrameNanos = frameNanos;
            applyLayout(p);
        }
        sliding = !slide.settledAt(goalY);
        if (sliding) Choreographer.getInstance().postFrameCallback(slideFrame);
    }

    private void stopSlide() {
        if (sliding) Choreographer.getInstance().removeFrameCallback(slideFrame);
        sliding = false;
    }

    private void applyLayout(WindowManager.LayoutParams p) {
        if (p.x == lastX && p.y == lastY && p.height == lastHeight && p.width == lastWidth) return;
        track(p);
        windows.updateViewLayout(overlay, p);
    }
    private int dp(int value) { return Widgets.dp(this, value); }
    private WindowManager.LayoutParams layout(Target target) {
        boolean panel = overlay instanceof FloatingFolderPanel;
        WindowMetrics metrics = windows.getCurrentWindowMetrics();
        Rect bounds = metrics.getBounds();
        android.graphics.Insets safe = metrics.getWindowInsets()
                .getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
        // Leave the chat composer and send control accessible.
        boolean custom = prefs.contains("overlayX") && (prefs.contains("overlayScreenY") || prefs.contains("overlayY"));
        int keyboardTop = target.ime.isEmpty() ? -1 : target.ime.top;
        int limit = custom && !panel ? target.field.top - dp(8) :
                ChatOverlayPosition.bottom(target.field.top, target.field.height(), keyboardTop, dp(8));
        int availableBottom = Math.min(Math.min(limit, target.chatBounds.bottom) - bounds.top,
                bounds.height() - safe.bottom);
        int safeTop = Math.max(safe.top, target.chatBounds.top - bounds.top);
        int position = prefs.getInt("overlayPosition", 0);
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
        if (!panel) {
            homeTop = safe.top;
            homeBottom = bounds.height() - safe.bottom - height;
            iconRange.set(left, safeTop, right, Math.min(homeBottom, target.chatBounds.bottom - bounds.top - height));
        }
        if (custom) {
            p.x = left + Math.round((right - left) * prefs.getFloat("overlayX", 0));
            float fraction = prefs.getFloat("overlayScreenY", -1);
            if (fraction < 0) {
                // Old placements were relative to the area above the composer.
                int restingLimit = keyboardTop < 0 ? availableBottom :
                        bounds.height() - safe.bottom - target.field.height() - dp(8);
                int legacyY = safeTop + Math.round((restingLimit - iconSize - safeTop) * prefs.getFloat("overlayY", 1));
                fraction = FloatingIconGesture.fraction(legacyY, safe.top, bounds.height() - safe.bottom - iconSize, 1);
                if (!panel && keyboardTop < 0)
                    prefs.edit().putFloat("overlayScreenY", fraction).apply();
            }
            int homeY = safe.top + Math.round((bounds.height() - safe.bottom - height - safe.top) * fraction);
            boolean crossesIme = !target.ime.isEmpty() && p.x + bounds.left < target.ime.right
                    && p.x + bounds.left + p.width > target.ime.left;
            p.y = ChatOverlayPosition.avoidKeyboard(homeY, height, availableBottom,
                    crossesIme ? keyboardTop - bounds.top : -1, target.ime.bottom - bounds.top, dp(8), safeTop);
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
            }, folder -> {
                Target current = target();
                if (current != null && current.editor.equals(owner)) FileActionsActivity.openFolder(this, folder);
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
                stopSlide();
                iconRange.bottom = Math.max(iconRange.bottom, lastY);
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
                    if (gesture.movedFromStart(lastX, lastY)) {
                        Target current = target();
                        if (current == null || !current.editor.equals(owner)) { hide(); update(); return true; }
                        float x = FloatingIconGesture.fraction(lastX, iconRange.left, iconRange.right,
                                prefs.getFloat("overlayX", (prefs.getInt("overlayPosition", 0) % 3) / 2f));
                        float y = FloatingIconGesture.fraction(lastY, homeTop, homeBottom,
                                prefs.getFloat("overlayScreenY", 1));
                        prefs.edit().putFloat("overlayX", x).putFloat("overlayScreenY", y).remove("overlayY").apply();
                    }
                    endGesture();
                    if (tap) button.performClick();
                    else update();
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                handler.removeCallbacks(longPress);
                button.setSelected(false);
                button.setStateDescription(null);
                gesture.cancelMovement();
                break;
            case MotionEvent.ACTION_CANCEL:
                endGesture();
                update();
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
        stopSlide();
        endGesture();
        if (overlay != null) windows.removeViewImmediate(overlay);
        overlay = null;
        overlayWindowId = -1;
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
