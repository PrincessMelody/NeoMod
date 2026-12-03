package neo.studio;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.nbt.ByteArrayTag;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.IntArrayTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.LongTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NumericTag;
import net.minecraft.nbt.ShortTag;
import net.minecraft.nbt.SnbtPrinterTagVisitor;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;

/**
 * 木の編集画面で扱う値 (NBT と JSON の両方)。NBT のタグ・JSON の要素とは相互に変換する。
 * 値の型は NBT の 12 種と JSON の 4 種 (オブジェクト・配列・文字列は共通)。
 */
final class Node {
    enum Kind {
        OBJECT("{}", true), LIST("[]", true), STRING("\"\"", false),
        BYTE("b", false), SHORT("s", false), INT("i", false), LONG("L", false), FLOAT("f", false), DOUBLE("d", false),
        BYTE_ARRAY("[B;]", true), INT_ARRAY("[I;]", true), LONG_ARRAY("[L;]", true),
        NUMBER("#", false), BOOLEAN("?", false), NULL("null", false);

        final String badge;
        final boolean container;

        Kind(String badge, boolean container) {
            this.badge = badge;
            this.container = container;
        }

        boolean isNumeric() {
            return this == BYTE || this == SHORT || this == INT || this == LONG || this == FLOAT || this == DOUBLE || this == NUMBER;
        }

        /** 型付き配列の要素の型。 */
        Kind element() {
            return switch (this) {
                case BYTE_ARRAY -> BYTE;
                case INT_ARRAY -> INT;
                case LONG_ARRAY -> LONG;
                default -> null;
            };
        }

        static final List<Kind> NBT = List.of(OBJECT, LIST, STRING, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTE_ARRAY, INT_ARRAY, LONG_ARRAY);
        static final List<Kind> JSON = List.of(OBJECT, LIST, STRING, NUMBER, BOOLEAN, NULL);
    }

    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();

    Kind kind;
    /** 親がオブジェクトのときのキー (それ以外は null)。 */
    String key;
    /** 値 (容器以外)。 */
    String value = "";
    final List<Node> children = new ArrayList<>();
    Node parent;
    boolean open;

    Node(Kind kind) {
        this.kind = kind;
    }

    static Node of(Kind kind, String value) {
        Node n = new Node(kind);
        n.value = value;
        return n;
    }

    void add(Node child) {
        add(children.size(), child);
    }

    void add(int index, Node child) {
        child.parent = this;
        if (kind != Kind.OBJECT) {
            child.key = null;
        }
        children.add(index, child);
    }

    Node child(String name) {
        for (Node c : children) {
            if (name.equals(c.key)) {
                return c;
            }
        }
        return null;
    }

    int depth() {
        int d = 0;
        for (Node p = parent; p != null; p = p.parent) {
            d++;
        }
        return d;
    }

    Node copy() {
        Node n = new Node(kind);
        n.key = key;
        n.value = value;
        n.open = open;
        for (Node c : children) {
            Node cc = c.copy();
            cc.parent = n;
            n.children.add(cc);
        }
        return n;
    }

    /** 根からの道筋 (配列の添字は []、型の区別に使う type 等の値は <...>)。値の候補の索引に使う。 */
    String pattern() {
        StringBuilder sb = new StringBuilder();
        List<Node> chain = new ArrayList<>();
        for (Node n = this; n.parent != null; n = n.parent) {
            chain.add(0, n);
        }
        for (Node n : chain) {
            Node p = n.parent;
            String disc = p.discriminator();
            if (disc != null) {
                sb.append('<').append(disc).append('>');
            }
            sb.append(n.key != null ? "/" + n.key : "[]");
        }
        String own = discriminator();
        if (own != null) {
            sb.append('<').append(own).append('>');
        }
        return sb.toString();
    }

    /** 種類を表す欄 (type / function / condition / trigger) の値。オブジェクトの形を見分けるのに使う。 */
    String discriminator() {
        if (kind != Kind.OBJECT) {
            return null;
        }
        for (String k : DISCRIMINATORS) {
            Node c = child(k);
            if (c != null && c.kind == Kind.STRING && !c.value.isEmpty()) {
                return k + "=" + Studio.shortId(c.value);
            }
        }
        return null;
    }

    static final String[] DISCRIMINATORS = {"type", "function", "condition", "trigger"};

    // ---- 値の検査 ----

    /** 値の文字列がこの型として正しいか (正しければ null、誤りなら理由)。 */
    static String check(Kind kind, String text) {
        String t = text.strip();
        try {
            switch (kind) {
                case BYTE -> {
                    if (!t.equalsIgnoreCase("true") && !t.equalsIgnoreCase("false")) Byte.parseByte(t);
                }
                case SHORT -> Short.parseShort(t);
                case INT -> Integer.parseInt(t);
                case LONG -> Long.parseLong(t);
                case FLOAT -> {
                    float f = Float.parseFloat(t);
                    if (!Float.isFinite(f)) return "NaN / Infinity";
                }
                case DOUBLE -> {
                    double d = Double.parseDouble(t);
                    if (!Double.isFinite(d)) return "NaN / Infinity";
                }
                case NUMBER -> new BigDecimal(t);
                case BOOLEAN -> {
                    if (!t.equals("true") && !t.equals("false")) return "true / false";
                }
                default -> {
                }
            }
        } catch (NumberFormatException e) {
            return kind.name().toLowerCase(java.util.Locale.ROOT);
        }
        return null;
    }

    /** 型を変えたときに値をなるべく引き継ぐ。 */
    void convert(Kind to) {
        if (to == kind) {
            return;
        }
        if (to.container && kind.container) {
            Kind el = to.element();
            for (Node c : children) {
                if (el != null && (c.kind.container || check(el, c.value) != null)) {
                    c.kind = el;
                    c.value = "0";
                    c.children.clear();
                } else if (el != null) {
                    c.kind = el;
                }
            }
            if (to == Kind.OBJECT) {
                int i = 0;
                for (Node c : children) {
                    c.key = c.key != null ? c.key : String.valueOf(i);
                    i++;
                }
            } else {
                for (Node c : children) c.key = null;
            }
        } else if (to.container) {
            children.clear();
            value = "";
        } else {
            children.clear();
            if (check(to, value) != null) {
                value = switch (to) {
                    case STRING -> value;
                    case BOOLEAN -> "false";
                    case NULL -> "";
                    case FLOAT, DOUBLE, NUMBER -> "0.0";
                    default -> "0";
                };
            }
        }
        kind = to;
    }

    // ---- NBT ----

    static Node fromTag(Tag tag) {
        Node n;
        switch (tag) {
            case CompoundTag c -> {
                n = new Node(Kind.OBJECT);
                // CompoundTag は順序を持たないので、見やすさのため名前順に並べる
                for (Map.Entry<String, Tag> e : new TreeMap<>(asMap(c)).entrySet()) {
                    Node child = fromTag(e.getValue());
                    child.key = e.getKey();
                    n.add(child);
                }
            }
            case ListTag l -> {
                n = new Node(Kind.LIST);
                for (Tag t : l) n.add(fromTag(t));
            }
            case ByteArrayTag a -> {
                n = new Node(Kind.BYTE_ARRAY);
                for (byte b : a.getAsByteArray()) n.add(of(Kind.BYTE, Byte.toString(b)));
            }
            case IntArrayTag a -> {
                n = new Node(Kind.INT_ARRAY);
                for (int v : a.getAsIntArray()) n.add(of(Kind.INT, Integer.toString(v)));
            }
            case LongArrayTag a -> {
                n = new Node(Kind.LONG_ARRAY);
                for (long v : a.getAsLongArray()) n.add(of(Kind.LONG, Long.toString(v)));
            }
            case StringTag s -> n = of(Kind.STRING, s.value());
            case ByteTag b -> n = of(Kind.BYTE, Byte.toString(b.value()));
            case ShortTag s -> n = of(Kind.SHORT, Short.toString(s.value()));
            case IntTag i -> n = of(Kind.INT, Integer.toString(i.value()));
            case LongTag l -> n = of(Kind.LONG, Long.toString(l.value()));
            case FloatTag f -> n = of(Kind.FLOAT, Float.toString(f.value()));
            case DoubleTag d -> n = of(Kind.DOUBLE, Double.toString(d.value()));
            default -> n = of(Kind.STRING, tag.toString());
        }
        return n;
    }

    private static Map<String, Tag> asMap(CompoundTag c) {
        Map<String, Tag> map = new TreeMap<>();
        for (String k : c.keySet()) map.put(k, c.get(k));
        return map;
    }

    /** NBT のタグにする。値が型に合わない所があれば例外 (IllegalArgumentException、文に場所)。 */
    Tag toTag() {
        String t = value.strip();
        try {
            return switch (kind) {
                case OBJECT -> {
                    CompoundTag c = new CompoundTag();
                    for (Node ch : children) c.put(ch.key, ch.toTag());
                    yield c;
                }
                case LIST -> {
                    ListTag l = new ListTag();
                    for (Node ch : children) l.add(ch.toTag());
                    yield l;
                }
                case BYTE_ARRAY -> {
                    byte[] a = new byte[children.size()];
                    for (int i = 0; i < a.length; i++) a[i] = Byte.parseByte(children.get(i).value.strip());
                    yield new ByteArrayTag(a);
                }
                case INT_ARRAY -> new IntArrayTag(children.stream().mapToInt(c -> Integer.parseInt(c.value.strip())).toArray());
                case LONG_ARRAY -> new LongArrayTag(children.stream().mapToLong(c -> Long.parseLong(c.value.strip())).toArray());
                case STRING -> StringTag.valueOf(value);
                case BYTE -> t.equalsIgnoreCase("true") ? ByteTag.valueOf(true)
                        : t.equalsIgnoreCase("false") ? ByteTag.valueOf(false) : ByteTag.valueOf(Byte.parseByte(t));
                case SHORT -> ShortTag.valueOf(Short.parseShort(t));
                case INT -> IntTag.valueOf(Integer.parseInt(t));
                case LONG -> LongTag.valueOf(Long.parseLong(t));
                case FLOAT -> FloatTag.valueOf(Float.parseFloat(t));
                case DOUBLE -> DoubleTag.valueOf(Double.parseDouble(t));
                case NUMBER -> numberTag(t);
                case BOOLEAN -> ByteTag.valueOf(t.equals("true"));
                case NULL -> StringTag.valueOf("");
            };
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(location() + ": " + kind.name().toLowerCase(java.util.Locale.ROOT) + " \"" + value + "\"");
        }
    }

    private static Tag numberTag(String t) {
        BigDecimal d = new BigDecimal(t);
        if (d.scale() <= 0) {
            try {
                return IntTag.valueOf(d.intValueExact());
            } catch (ArithmeticException e) {
                return LongTag.valueOf(d.longValue());
            }
        }
        return DoubleTag.valueOf(d.doubleValue());
    }

    String location() {
        List<String> parts = new ArrayList<>();
        for (Node n = this; n.parent != null; n = n.parent) {
            parts.add(0, n.key != null ? n.key : "[" + n.parent.children.indexOf(n) + "]");
        }
        return parts.isEmpty() ? "/" : String.join(".", parts).replace(".[", "[");
    }

    static String snbt(Tag tag) {
        return tag.toString();
    }

    static String prettySnbt(Tag tag) {
        return new SnbtPrinterTagVisitor().visit(tag);
    }

    static Tag parseSnbt(String text) throws CommandSyntaxException {
        return TagParser.create(NbtOps.INSTANCE).parseFully(text);
    }

    // ---- JSON ----

    static Node fromJson(JsonElement e) {
        Node n;
        if (e == null || e.isJsonNull()) {
            n = of(Kind.NULL, "");
        } else if (e.isJsonObject()) {
            n = new Node(Kind.OBJECT);
            for (Map.Entry<String, JsonElement> en : e.getAsJsonObject().entrySet()) {
                Node child = fromJson(en.getValue());
                child.key = en.getKey();
                n.add(child);
            }
        } else if (e.isJsonArray()) {
            n = new Node(Kind.LIST);
            for (JsonElement el : e.getAsJsonArray()) n.add(fromJson(el));
        } else {
            JsonPrimitive p = e.getAsJsonPrimitive();
            if (p.isBoolean()) {
                n = of(Kind.BOOLEAN, Boolean.toString(p.getAsBoolean()));
            } else if (p.isNumber()) {
                n = of(Kind.NUMBER, p.getAsBigDecimal().toPlainString());
            } else {
                n = of(Kind.STRING, p.getAsString());
            }
        }
        return n;
    }

    JsonElement toJson() {
        String t = value.strip();
        try {
            return switch (kind) {
                case OBJECT -> {
                    JsonObject o = new JsonObject();
                    for (Node ch : children) o.add(ch.key, ch.toJson());
                    yield o;
                }
                case LIST, BYTE_ARRAY, INT_ARRAY, LONG_ARRAY -> {
                    JsonArray a = new JsonArray();
                    for (Node ch : children) a.add(ch.toJson());
                    yield a;
                }
                case STRING -> new JsonPrimitive(value);
                case BOOLEAN -> new JsonPrimitive(t.equals("true"));
                case NULL -> JsonNull.INSTANCE;
                case NUMBER -> new JsonPrimitive(new BigDecimal(t));
                case BYTE -> t.equalsIgnoreCase("true") || t.equalsIgnoreCase("false") ? new JsonPrimitive(t.equalsIgnoreCase("true"))
                        : new JsonPrimitive(Byte.parseByte(t));
                case SHORT -> new JsonPrimitive(Short.parseShort(t));
                case INT -> new JsonPrimitive(Integer.parseInt(t));
                case LONG -> new JsonPrimitive(Long.parseLong(t));
                case FLOAT -> new JsonPrimitive(Float.parseFloat(t));
                case DOUBLE -> new JsonPrimitive(Double.parseDouble(t));
            };
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(location() + ": " + kind.name().toLowerCase(java.util.Locale.ROOT) + " \"" + value + "\"");
        }
    }

    static String prettyJson(JsonElement e) {
        return PRETTY.toJson(e);
    }

    static String compactJson(JsonElement e) {
        return COMPACT.toJson(e);
    }

    static JsonElement parseJson(String text) {
        return JsonParser.parseString(text);
    }

    /** 一覧の 1 行に出す値の要約。 */
    String summary() {
        return switch (kind) {
            case OBJECT -> "{" + children.size() + "}";
            case LIST -> "[" + children.size() + "]";
            case BYTE_ARRAY -> "[B; " + children.size() + "]";
            case INT_ARRAY -> "[I; " + children.size() + "]";
            case LONG_ARRAY -> "[L; " + children.size() + "]";
            case STRING -> StringTag.quoteAndEscape(value);
            case NULL -> "null";
            case BYTE -> value + "b";
            case SHORT -> value + "s";
            case LONG -> value + "L";
            case FLOAT -> value + "f";
            case DOUBLE -> value + "d";
            default -> value;
        };
    }
}
