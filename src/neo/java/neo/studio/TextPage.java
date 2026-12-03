package neo.studio;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;

/**
 * テキストのページ (tellraw / title / actionbar)。部分 (セグメント) ごとに種類・色・装飾・クリック・ホバーを決め、
 * ゲームのテキストのコーデックで検査して、実際の描き方で見本を出す。SNBT を直接書くこともできる。
 */
final class TextPage extends Page {
    enum Output { TELLRAW, TITLE, SUBTITLE, ACTIONBAR }

    static final List<String> TYPES = List.of("text", "translate", "keybind", "score", "selector");
    static final List<String> CLICKS = List.of("none", "open_url", "run_command", "suggest_command", "copy_to_clipboard", "change_page");
    static final List<String> STYLES = List.of("bold", "italic", "underlined", "strikethrough", "obfuscated");
    static final List<String> COLORS;

    static {
        List<String> c = new ArrayList<>();
        c.add("");
        c.addAll(List.of("black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray",
                "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"));
        c.add("#");
        COLORS = List.copyOf(c);
    }

    /** 1 つの部分。toTag で 26.3 のテキストの形 (click_event / hover_event など) の複合タグにする。 */
    static final class Seg {
        String type = "text";
        String value = "";
        String extra = "";
        String color = "";
        String hex = "#FFAA00";
        final boolean[] styles = new boolean[STYLES.size()];
        String click = "none";
        String clickValue = "";
        String hover = "";
        String insertion = "";

        Seg copy() {
            Seg s = new Seg();
            s.type = type;
            s.value = value;
            s.extra = extra;
            s.color = color;
            s.hex = hex;
            System.arraycopy(styles, 0, s.styles, 0, styles.length);
            s.click = click;
            s.clickValue = clickValue;
            s.hover = hover;
            s.insertion = insertion;
            return s;
        }

        CompoundTag toTag() {
            CompoundTag t = new CompoundTag();
            switch (type) {
                case "translate" -> {
                    t.putString("translate", value);
                    if (!extra.isEmpty()) t.putString("fallback", extra);
                }
                case "keybind" -> t.putString("keybind", value);
                case "score" -> {
                    CompoundTag sc = new CompoundTag();
                    sc.putString("name", value);
                    sc.putString("objective", extra);
                    t.put("score", sc);
                }
                case "selector" -> t.putString("selector", value);
                default -> t.putString("text", value);
            }
            if (color.equals("#")) {
                t.putString("color", hex);
            } else if (!color.isEmpty()) {
                t.putString("color", color);
            }
            for (int i = 0; i < STYLES.size(); i++) {
                if (styles[i]) t.putBoolean(STYLES.get(i), true);
            }
            if (!click.equals("none")) {
                CompoundTag ce = new CompoundTag();
                ce.putString("action", click);
                switch (click) {
                    case "open_url" -> ce.putString("url", clickValue);
                    case "change_page" -> {
                        try {
                            ce.putInt("page", Integer.parseInt(clickValue.strip()));
                        } catch (NumberFormatException e) {
                            ce.putString("page", clickValue);
                        }
                    }
                    case "copy_to_clipboard" -> ce.putString("value", clickValue);
                    default -> ce.putString("command", clickValue);
                }
                t.put("click_event", ce);
            }
            if (!hover.isEmpty()) {
                CompoundTag he = new CompoundTag();
                he.putString("action", "show_text");
                he.putString("value", hover);
                t.put("hover_event", he);
            }
            if (!insertion.isEmpty()) t.putString("insertion", insertion);
            return t;
        }

        String label() {
            return switch (type) {
                case "text" -> value.isEmpty() ? "\"\"" : value;
                case "score" -> "score " + value + " " + extra;
                default -> type + " " + value;
            };
        }
    }

    private final List<Seg> segs = new ArrayList<>();
    private Seg current;
    private Output output = Output.TELLRAW;
    private String target = "@a";
    private boolean raw;
    private String rawText = "";
    private Component preview = Component.empty();
    private String error;
    private Tag result;

    private final PickList<Seg> list = new PickList<>(false, this::pick);
    private int previewX, previewY, previewW, previewH, listLabelY, listX, bodyBottom;

    TextPage() {
        Seg s = new Seg();
        s.value = "Hello";
        s.color = "gold";
        segs.add(s);
        current = s;
        rebuildPreview();
    }

    @Override
    void init(int x, int y, int w, int h) {
        int a = Math.max(110, Math.min(150, w * 22 / 100));
        int b = Math.max(170, Math.min(240, w * 36 / 100));
        int c = w - a - b - 8;

        screen.widget(CycleButton.<Output>builder(o -> Component.translatable("neo.studio.text.output." + o.name().toLowerCase(java.util.Locale.ROOT)), output)
                .withValues(Output.values())
                .displayOnlyValue()
                .create(x, y, a, 18, Component.translatable("neo.studio.text.output"), (btn, o) -> {
                    output = o;
                    changed();
                }));
        EditBox targetBox = screen.widget(new EditBox(font(), x + 1, y + 21, a - 2, 16, Component.translatable("neo.studio.target")));
        targetBox.setValue(target);
        targetBox.setResponder(s -> {
            target = s.strip().isEmpty() ? "@a" : s.strip();
            changed();
        });
        targetBox.setTooltip(Tooltip.create(Component.translatable("neo.studio.target")));
        screen.widget(Button.builder(Component.translatable(raw ? "neo.studio.text.build" : "neo.studio.text.raw"), btn -> toggleRaw())
                .bounds(x, y + 40, a, 18).build()).setTooltip(Tooltip.create(Component.translatable("neo.studio.text.raw.tip")));
        screen.widget(Button.builder(Component.translatable("neo.studio.text.json"), btn -> copyJson()).bounds(x, y + 60, a, 18).build())
                .setTooltip(Tooltip.create(Component.translatable("neo.studio.text.json.tip")));

        previewX = x + a + b + 8;
        previewY = y + 12;
        previewW = c;
        previewH = Math.max(40, h / 2 - 12);
        bodyBottom = y + h;
        listX = x;
        listLabelY = y + 82;

        if (raw) {
            MultiLineEditBox box = screen.widget(MultiLineEditBox.builder().setX(x + a + 4).setY(y).setShowBackground(true)
                    .setPlaceholder(StudioScreen.hint("neo.studio.text.raw.placeholder"))
                    .build(font(), b, h, Component.translatable("neo.studio.text.raw")));
            box.setCharacterLimit(Studio.COMMAND_BLOCK_LIMIT);
            box.setValue(rawText);
            box.setValueListener(v -> {
                rawText = v;
                rebuildPreview();
                changed();
            });
            list.bounds(x, y + 94, a, 0);
        } else {
            list.bounds(x, y + 94, a, h - 94 - 42);
            int bw = (a - 4) / 3;
            int by = y + h - 40;
            screen.widget(Button.builder(Component.translatable("neo.studio.tree.add"), btn -> addSeg()).bounds(x, by, bw, 18).build());
            screen.widget(Button.builder(Component.translatable("neo.studio.tree.duplicate"), btn -> duplicate()).bounds(x + bw + 2, by, bw, 18).build());
            screen.widget(Button.builder(Component.translatable("neo.studio.tree.delete"), btn -> delete()).bounds(x + (bw + 2) * 2, by, a - (bw + 2) * 2, 18).build());
            int half = (a - 2) / 2;
            screen.widget(Button.builder(Component.translatable("neo.studio.tree.up"), btn -> move(-1)).bounds(x, by + 20, half, 18).build());
            screen.widget(Button.builder(Component.translatable("neo.studio.tree.down"), btn -> move(1)).bounds(x + half + 2, by + 20, a - half - 2, 18).build());
            initEditor(x + a + 4, y, b);
        }
        refreshList();
    }

    private void initEditor(int x, int y, int w) {
        Seg s = current;
        int yy = y;
        screen.widget(CycleButton.<String>builder(t -> Component.translatable("neo.studio.text.type." + t), s.type)
                .withValues(TYPES)
                .create(x, yy, w, 18, Component.translatable("neo.studio.text.type"), (btn, t) -> {
                    s.type = t;
                    edited();
                    screen.rebuild();
                }));
        yy += 20;
        field(x, yy, w, "neo.studio.text.value." + s.type, s.value, v -> s.value = v);
        yy += 20;
        if (s.type.equals("score") || s.type.equals("translate")) {
            field(x, yy, w, "neo.studio.text.extra." + s.type, s.extra, v -> s.extra = v);
            yy += 20;
        }
        int cw = s.color.equals("#") ? w - 64 : w;
        screen.widget(CycleButton.<String>builder(TextPage::colorLabel, s.color)
                .withValues(COLORS)
                .create(x, yy, cw, 18, Component.translatable("neo.studio.text.color"), (btn, c) -> {
                    s.color = c;
                    edited();
                    screen.rebuild();
                }));
        if (s.color.equals("#")) {
            EditBox hex = screen.widget(new EditBox(font(), x + w - 62, yy + 1, 61, 16, Component.literal("#RRGGBB")));
            hex.setMaxLength(7);
            hex.setValue(s.hex);
            hex.setResponder(v -> {
                s.hex = v.strip();
                edited();
            });
        }
        yy += 20;
        int n = STYLES.size();
        int sw = (w - (n - 1) * 2) / n;
        for (int i = 0; i < n; i++) {
            int index = i;
            int bx = x + i * (sw + 2);
            Button b = screen.widget(Button.builder(styleLabel(index, s.styles[index]), btn -> {
                s.styles[index] = !s.styles[index];
                btn.setMessage(styleLabel(index, s.styles[index]));
                edited();
            }).bounds(bx, yy, i == n - 1 ? x + w - bx : sw, 18).build());
            b.setTooltip(Tooltip.create(Component.translatable("neo.studio.text.style." + STYLES.get(i))));
        }
        yy += 22;
        screen.widget(CycleButton.<String>builder(c -> Component.translatable("neo.studio.text.click." + c), s.click)
                .withValues(CLICKS)
                .create(x, yy, w, 18, Component.translatable("neo.studio.text.click"), (btn, c) -> {
                    s.click = c;
                    edited();
                    screen.rebuild();
                }));
        yy += 20;
        if (!s.click.equals("none")) {
            field(x, yy, w, "neo.studio.text.click_value." + s.click, s.clickValue, v -> s.clickValue = v);
            yy += 20;
        }
        field(x, yy, w, "neo.studio.text.hover", s.hover, v -> s.hover = v);
        yy += 20;
        field(x, yy, w, "neo.studio.text.insertion", s.insertion, v -> s.insertion = v);
    }

    private static Component colorLabel(String c) {
        if (c.isEmpty()) return Component.translatable("neo.studio.text.color.none");
        if (c.equals("#")) return Component.translatable("neo.studio.text.color.hex");
        MutableComponent label = Component.translatable("neo.studio.text.color." + c);
        return TextColor.parseColor(c).result().map(color -> (Component) label.withStyle(st -> st.withColor(color))).orElse(label);
    }

    private void field(int x, int y, int w, String hintKey, String value, Consumer<String> sink) {
        EditBox box = screen.widget(new EditBox(font(), x + 1, y + 1, w - 2, 16, Component.translatable(hintKey)));
        box.setMaxLength(Studio.COMMAND_BLOCK_LIMIT);
        box.setHint(StudioScreen.hint(hintKey));
        box.setValue(value);
        box.setResponder(v -> {
            sink.accept(v);
            edited();
        });
        box.setTooltip(Tooltip.create(Component.translatable(hintKey)));
    }

    private static Component styleLabel(int index, boolean on) {
        MutableComponent c = Component.literal("BIUSO".substring(index, index + 1));
        return on ? c.withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD) : c.withStyle(ChatFormatting.GRAY);
    }

    // ---- 部分の一覧 ----

    private void pick(Seg s) {
        current = s;
        screen.rebuild();
    }

    private void refreshList() {
        List<PickList.Entry<Seg>> entries = new ArrayList<>();
        for (Seg s : segs) entries.add(new PickList.Entry<>(s, s.label(), null, null));
        list.setEntries(entries);
        list.select(current);
    }

    private void addSeg() {
        Seg s = new Seg();
        segs.add(segs.indexOf(current) + 1, s);
        current = s;
        edited();
        screen.rebuild();
    }

    private void duplicate() {
        Seg s = current.copy();
        segs.add(segs.indexOf(current) + 1, s);
        current = s;
        edited();
        screen.rebuild();
    }

    private void delete() {
        if (segs.size() <= 1) return;
        int i = segs.indexOf(current);
        segs.remove(i);
        current = segs.get(Math.min(i, segs.size() - 1));
        edited();
        screen.rebuild();
    }

    private void move(int dir) {
        int i = segs.indexOf(current), j = i + dir;
        if (j < 0 || j >= segs.size()) return;
        segs.set(i, segs.get(j));
        segs.set(j, current);
        edited();
    }

    private void toggleRaw() {
        if (!raw && result != null) {
            rawText = Node.prettySnbt(result);
        }
        raw = !raw;
        rebuildPreview();
        changed();
        screen.rebuild();
    }

    private void edited() {
        refreshList();
        rebuildPreview();
        changed();
    }

    // ---- 組み立てと検査 ----

    /** 部分が 1 つならその複合タグ、複数なら ["", 部分...] (先頭の空文字が親になり、各部分の装飾が隣に漏れない)。 */
    private Tag buildTag() throws Exception {
        if (raw) {
            return Node.parseSnbt(rawText.strip().isEmpty() ? "\"\"" : rawText);
        }
        if (segs.size() == 1) {
            return segs.get(0).toTag();
        }
        ListTag l = new ListTag();
        l.add(StringTag.valueOf(""));
        for (Seg s : segs) l.add(s.toTag());
        return l;
    }

    private void rebuildPreview() {
        try {
            Tag tag = buildTag();
            DataResult<Component> r = ComponentSerialization.CODEC.parse(Studio.nbtOps(), tag);
            error = Studio.error(r);
            preview = r.result().orElse(Component.empty());
            result = error == null ? tag : null;
        } catch (Exception e) {
            error = e.getMessage();
            result = null;
            preview = Component.empty();
        }
    }

    @Override
    String command() {
        String text = result != null ? Node.snbt(result) : raw ? rawText.strip().replace('\n', ' ') : "\"\"";
        return switch (output) {
            case TELLRAW -> "tellraw " + target + " " + text;
            case TITLE -> "title " + target + " title " + text;
            case SUBTITLE -> "title " + target + " subtitle " + text;
            case ACTIONBAR -> "title " + target + " actionbar " + text;
        };
    }

    private void copyJson() {
        if (result == null) {
            screen.notice(Component.literal(String.valueOf(error)));
            return;
        }
        ComponentSerialization.CODEC.parse(Studio.nbtOps(), result)
                .flatMap(c -> ComponentSerialization.CODEC.encodeStart(Studio.ops(JsonOps.INSTANCE), c))
                .result().ifPresent(json -> {
                    Studio.copy(Node.compactJson(json));
                    screen.notice(Component.translatable("neo.studio.copied"));
                });
    }

    // ---- 描画・入力 ----

    @Override
    void extract(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (!raw) {
            screen.label(g, Component.translatable("neo.studio.text.parts"), listX, listLabelY);
            list.extract(g, font(), mouseX, mouseY);
        }
        screen.label(g, Component.translatable("neo.studio.text.preview"), previewX, previewY - 11);
        // チャット欄と同じ暗い背景に、実際の描き方で出す (難読化・色・装飾もそのまま)
        g.fill(previewX, previewY, previewX + previewW, previewY + previewH, 0xC0000000);
        int yy = previewY + 4;
        for (FormattedCharSequence line : font().split(preview, previewW - 8)) {
            if (yy + 9 > previewY + previewH) break;
            g.text(font(), line, previewX + 4, yy, 0xFFFFFFFF, true);
            yy += 10;
        }
        List<String> lines = new ArrayList<>();
        lines.add(error != null ? "✖ " + error : "✔ " + Component.translatable("neo.studio.valid").getString());
        if (!raw && !current.hover.isEmpty()) {
            lines.add(Component.translatable("neo.studio.text.hover_preview", current.hover).getString());
        }
        if (!raw && !current.click.equals("none")) {
            lines.add(Component.translatable("neo.studio.text.click_preview",
                    Component.translatable("neo.studio.text.click." + current.click), current.clickValue).getString());
        }
        screen.paragraph(g, lines, previewX, previewY + previewH + 4, previewW, error != null ? 0xFFB02020 : 0xFF206020, bodyBottom);
    }

    @Override
    boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return !raw && list.mouseClicked(event, doubleClick);
    }

    @Override
    boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return !raw && list.mouseScrolled(mouseX, mouseY, amount);
    }
}
