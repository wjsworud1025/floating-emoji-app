package app.local.floatingemoji;

final class ChatOverlayPosition {
    // IME and editor bounds can arrive in either order during a keyboard transition.
    static int bottom(int editorTop, int editorHeight, int imeTop, int gap) {
        int top = imeTop < 0 ? editorTop : Math.min(editorTop, imeTop - editorHeight);
        return top - gap;
    }

    static int avoidKeyboard(int homeY, int height, int editorLimit, int keyboardTop,
                             int keyboardBottom, int gap, int safeTop) {
        int y = Math.min(homeY, editorLimit - height);
        if (keyboardTop >= 0 && y < keyboardBottom && y + height > keyboardTop - gap)
            y = keyboardTop - gap - height;
        return Math.max(y, safeTop);
    }
}
