package app.local.floatingemoji;

import android.content.SharedPreferences;

enum FloatingIcon {
    SMILE("기본 스마일", R.drawable.floating_smile),
    PEEL("접힌 스마일", R.drawable.floating_peel),
    POCKET("이모지 포켓", R.drawable.floating_pocket),
    FLOWER("꽃잎 얼굴", R.drawable.floating_flower),
    STACK("별 카드", R.drawable.floating_stack),
    PEBBLE("조약돌", R.drawable.floating_pebble),
    TICKET("윙크 티켓", R.drawable.floating_ticket),
    CLIP("사진 클립", R.drawable.floating_clip),
    WHALE("종이 고래", R.drawable.floating_whale),
    PIXEL_CHAT("픽셀 말풍선", R.drawable.floating_pixel_chat),
    ALBUM("미니 앨범", R.drawable.floating_album);

    static final String KEY = "floatingIcon";
    final String label;
    final int drawable;

    FloatingIcon(String label, int drawable) {
        this.label = label;
        this.drawable = drawable;
    }

    static FloatingIcon selected(SharedPreferences prefs) {
        String saved = prefs.getString(KEY, SMILE.name());
        for (FloatingIcon icon : values()) {
            if (icon.name().equals(saved)) return icon;
        }
        return SMILE;
    }

    void select(SharedPreferences prefs) {
        prefs.edit().putString(KEY, name()).apply();
    }

    @Override public String toString() {
        return label;
    }
}
