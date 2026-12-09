package app.local.floatingemoji;

/** Coordinates are screen pixels so moving the overlay does not move the touch origin. */
final class FloatingIconGesture {
    private boolean touching, pending, dragging;
    private float downX, downY;
    private int startX, startY, slop;
    int x, y;

    void start(float rawX, float rawY, int iconX, int iconY, int touchSlop) {
        downX = rawX;
        downY = rawY;
        startX = x = iconX;
        startY = y = iconY;
        slop = touchSlop;
        touching = true;
        pending = true;
        dragging = false;
    }

    boolean activate() {
        if (!pending) return false;
        pending = false;
        dragging = true;
        return true;
    }

    void move(float rawX, float rawY) {
        float dx = rawX - downX, dy = rawY - downY;
        if (dx * dx + dy * dy > (float) slop * slop) pending = false;
        if (dragging) {
            x = startX + Math.round(dx);
            y = startY + Math.round(dy);
        }
    }

    boolean isTap() { return pending; }
    boolean isDragging() { return dragging; }
    boolean isTouching() { return touching; }
    void cancelMovement() { pending = dragging = false; }
    boolean movedFromStart(int placedX, int placedY) {
        return dragging && Math.hypot(placedX - startX, placedY - startY) > slop;
    }

    void end() { touching = pending = dragging = false; }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, max));
    }

    static float fraction(int value, int min, int max, float fallback) {
        return max == min ? fallback : (float) (clamp(value, min, max) - min) / (max - min);
    }
}
