package app.local.floatingemoji;

final class ChatOverlayPosition {
    // IME and editor bounds can arrive in either order during a keyboard transition.
    static int bottom(int editorTop, int editorHeight, int imeTop, int gap) {
        int top = imeTop < 0 ? editorTop : Math.min(editorTop, imeTop - editorHeight);
        return top - gap;
    }
}
