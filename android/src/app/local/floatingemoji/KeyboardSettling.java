package app.local.floatingemoji;

/** Monotonic-clock gate for a keyboard whose reported bounds change during animation. */
final class KeyboardSettling {
    private int lastTop = -1;
    private long firstSeen, lastChange;

    void reset() { lastTop = -1; }

    boolean ready(int top, long now) {
        if (lastTop < 0) firstSeen = now;
        if (top != lastTop) {
            lastTop = top;
            lastChange = now;
        }
        return now - firstSeen >= 250 && now - lastChange >= 160;
    }
}
