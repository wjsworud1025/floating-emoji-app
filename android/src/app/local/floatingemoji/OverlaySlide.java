package app.local.floatingemoji;

/** A critically damped vertical slide. New keyboard samples change only the destination. */
final class OverlaySlide {
    private static final double RATE = 40.0;
    private double y, velocity;

    void reset(int displayedY) {
        y = displayedY;
        velocity = 0;
    }

    int advance(int target, double seconds) {
        double offset = y - target;
        double slope = velocity + RATE * offset;
        double decay = Math.exp(-RATE * seconds);
        double next = (offset + slope * seconds) * decay;
        velocity = (velocity - RATE * slope * seconds) * decay;
        // Stop on arrival, including when the keyboard reverses before reaching its old target.
        if (offset * next <= 0 || (Math.abs(next) < 0.5 && Math.abs(velocity) < 8)) {
            reset(target);
        } else {
            y = target + next;
        }
        return (int)Math.round(y);
    }

    boolean settledAt(int target) { return y == target && velocity == 0; }
}
