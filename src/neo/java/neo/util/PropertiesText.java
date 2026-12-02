package neo.util;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * リソースパックの .properties (OptiFine 形式) を読む。
 * UTF-8 として読めればそのまま (日本語を {@code \\uXXXX} にせず書ける)、
 * UTF-8 として壊れていれば OptiFine と同じ ISO-8859-1 で読み直す。
 * {@code \\uXXXX} の書き方はどちらでも解ける。先頭の BOM は飛ばす。
 */
public final class PropertiesText {
    private PropertiesText() {}

    public static Properties load(InputStream in) throws IOException {
        Properties p = new Properties();
        p.load(new StringReader(decode(in.readAllBytes())));
        return p;
    }

    static String decode(byte[] bytes) {
        int start = bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF ? 3 : 0;
        ByteBuffer buf = ByteBuffer.wrap(bytes, start, bytes.length - start);
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(buf).toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, start, bytes.length - start, StandardCharsets.ISO_8859_1);
        }
    }
}
