package neo.util;

import java.util.Locale;

/**
 * 名前 (アイテムの名前・生き物の名前) から、リソースパックで探す画像のファイル名を作る。
 * 「§」の色コードを除き、前後の空白を取り、小文字にして、空白を「_」にする。
 * パックのファイル名に使える文字 (a-z 0-9 _ - .) だけで書けない名前 (日本語・記号など) は null。
 * 例: 「§6Fire Sword」→「fire_sword」、「ゴールドキャロット」→ null
 */
public final class NameFile {
    private NameFile() {}

    public static String key(String name) {
        if (name == null) return null;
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
