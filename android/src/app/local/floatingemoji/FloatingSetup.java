package app.local.floatingemoji;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Toast;

/** Consent belongs to the app. Only Android can enable the accessibility service. */
final class FloatingSetup {
    private final Activity activity;
    private final SharedPreferences prefs;
    private final AccessibilityManager manager;
    private final ComponentName service;
    private final AccessibilityManager.AccessibilityServicesStateChangeListener listener = m -> refresh();
    private LinearLayout banner;

    FloatingSetup(Activity activity) {
        this.activity = activity;
        manager = activity.getSystemService(AccessibilityManager.class);
        service = new ComponentName(activity, FloatingService.class);
        prefs = activity.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    void start() { manager.addAccessibilityServicesStateChangeListener(activity.getMainExecutor(), listener); }
    void stop() { manager.removeAccessibilityServicesStateChangeListener(listener); }

    private boolean systemEnabled() {
        for (AccessibilityServiceInfo info : manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if (service.equals(ComponentName.unflattenFromString(info.getId()))) return true;
        }
        return false;
    }

    private boolean consented() { return FloatingService.allowed(activity); }

    void firstVisit() {
        if (!prefs.getBoolean("permissionIntroSeen", false)) {
            prefs.edit().putBoolean("permissionIntroSeen", true).apply();
            if (!consented()) show();
        }
    }

    void bindHome(LinearLayout root) {
        if (root == null) { banner = null; return; }
        banner = new LinearLayout(activity);
        banner.setOrientation(LinearLayout.VERTICAL);
        root.addView(banner);
        refresh();
    }

    void refresh() {
        if (banner == null) return;
        banner.removeAllViews();
        FloatingAccess access = FloatingAccess.from(consented(), systemEnabled());
        Button action = LibraryViews.action(activity, access.label, LibraryViews.BLUE);
        action.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        action.setOnClickListener(v -> {
            if (access == FloatingAccess.NEEDS_ANDROID_APPROVAL) openAccessibility();
            else show();
        });
        banner.addView(action);
        if (access == FloatingAccess.NEEDS_ANDROID_APPROVAL) {
            Button help = LibraryViews.action(activity, "‘제한된 설정’이 표시되나요?", LibraryViews.GRAY);
            help.setOnClickListener(v -> restrictedHelp());
            banner.addView(help);
        }
    }

    void show() {
        if (consented()) {
            boolean enabled = systemEnabled();
            AlertDialog.Builder manage = new AlertDialog.Builder(activity).setTitle("카카오톡 플로팅")
                    .setMessage(enabled ? "켜져 있습니다. 카카오톡 일반채팅에서 키보드를 열면 보관함 버튼이 나타납니다."
                            : "Android 접근성 설정의 설치된 앱에서 ‘플로팅 이모지 · 카카오톡 핫키’를 선택하고 사용을 켜 주세요.")
                    .setNegativeButton("닫기", null)
                    .setNeutralButton("플로팅 끄기", (d, w) -> {
                        prefs.edit().putBoolean("enabled", false).apply();
                        refresh();
                    });
            if (!enabled) manage.setPositiveButton("접근성 설정 열기", (d, w) -> openAccessibility());
            manage.show();
            return;
        }
        new AlertDialog.Builder(activity).setTitle("카카오톡에 보관함 버튼 표시")
                .setMessage("플로팅 이모지는 접근성 서비스를 사용해 활성 앱, 메시지 입력칸과 키보드 위치를 확인합니다. 대화 내용이나 상대방 이름은 저장하거나 전송하지 않습니다.\n\n이미지를 고르면 클립보드 내용을 바꾸고 입력칸에 붙여넣기를 요청합니다. 최종 전송은 직접 합니다.\n\n다음 화면의 접근성 → 설치된 앱(또는 다운로드한 앱)에서 ‘플로팅 이모지 · 카카오톡 핫키’를 선택하고 사용을 켜 주세요.")
                .setNegativeButton("나중에", null)
                .setPositiveButton("동의하고 계속", (d, w) -> {
                    prefs.edit().putBoolean("enabled", true).apply();
                    refresh();
                    if (!systemEnabled()) openAccessibility();
                }).show();
    }

    private void restrictedHelp() {
        new AlertDialog.Builder(activity).setTitle("접근성 스위치가 잠겨 있나요?")
                .setMessage("Android가 ‘제한된 설정’이라고 표시한 경우, 이 앱과 설치 출처를 신뢰한다면 앱 정보의 ⋮ 메뉴에서 ‘제한된 설정 허용’을 선택할 수 있습니다. 돌아와 ‘접근성 설정 열기’를 누르고 핫키를 켜 주세요. 기기 정책에 따라 이 메뉴가 없을 수 있습니다.")
                .setNegativeButton("닫기", null)
                .setPositiveButton("이 앱 정보 열기", (d, w) -> open(new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.getPackageName(), null)),
                        "설정 → 애플리케이션 → 플로팅 이모지에서 앱 정보를 열어 주세요.")).show();
    }

    private void openAccessibility() {
        open(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
                "설정 → 접근성 → 설치된 앱에서 플로팅 이모지를 선택해 주세요.");
    }

    private void open(Intent intent, String fallback) {
        try { activity.startActivity(intent); }
        catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(activity, fallback, Toast.LENGTH_LONG).show();
        }
    }
}
