package app.local.floatingemoji;

enum FloatingAccess {
    NEEDS_CONSENT("카카오톡 플로팅 켜기"),
    NEEDS_ANDROID_APPROVAL("플로팅 승인 대기 · 접근성 설정 열기"),
    ENABLED("카카오톡 플로팅 · 켜짐");

    final String label;
    FloatingAccess(String label) { this.label = label; }

    static FloatingAccess from(boolean consented, boolean systemEnabled) {
        if (!consented) return NEEDS_CONSENT;
        return systemEnabled ? ENABLED : NEEDS_ANDROID_APPROVAL;
    }
}
