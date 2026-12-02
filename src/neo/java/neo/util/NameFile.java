package neo.util;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 名前 (アイテムの名前・生き物の名前) から、リソースパックで探す画像のファイル名を作る。
 * 「§」の色コードを除き、前後の空白を取り、小文字にして、空白を「_」にする。
 * パックのファイル名に使える文字 (a-z 0-9 _ - .) だけで書けない名前 (日本語・記号など) は null。
 * 例: 「§6Fire Sword」→「fire_sword」、「ゴールドキャロット」→ null
 */
public final class NameFile {
    private NameFile() {}

    /** 作ったファイル名の覚え書き (描画のたびに同じ名前から作り直さない。P-45)。使えない名前は空文字。 */
    private static final ConcurrentHashMap<String, String> CACHE = new ConcurrentHashMap<>();
    private static final int CACHE_MAX = 4096;

    public static String key(String name) {
        if (name == null) return null;
        String hit = CACHE.get(name);
        if (hit != null) return hit.isEmpty() ? null : hit;
        String made = make(name);
        if (CACHE.size() >= CACHE_MAX) CACHE.clear();
        CACHE.put(name, made == null ? "" : made);
        return made;
    }

    private static String make(String name) {
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c == '§') { // 色コードは次の 1 文字ごと除く
                i++;
                continue;
            }
            sb.append(c);
        }
        String s = sb.toString().trim().toLowerCase(Locale.ROOT).replace(' ', '_');
        if (s.isEmpty() || s.charAt(0) == '.') return null;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.';
            if (!ok) return null;
        }
        return s;
    }
}
