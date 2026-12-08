package app.local.floatingemoji;

import java.io.IOException;

final class ImageName {
    static String stem(String name) { return name.substring(0, name.lastIndexOf('.')); }

    static String withStem(String currentName, String input) throws IOException {
        String stem = input.trim();
        if (stem.isEmpty() || stem.startsWith(".") || stem.length() > 80
                || stem.indexOf('/') >= 0 || stem.indexOf('\\') >= 0
                || stem.chars().anyMatch(Character::isISOControl))
            throw new IOException("경로 문자 없이 1~80자의 이름을 입력하세요.");
        return stem + currentName.substring(currentName.lastIndexOf('.'));
    }
}
