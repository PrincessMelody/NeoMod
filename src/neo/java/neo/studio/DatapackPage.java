package neo.studio;

import com.google.gson.JsonElement;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/**
 * データパックのページ (misode のデータパック生成のゲーム内版)。
 * 左で種類 (ルートテーブル・進捗・レシピ・ワールド生成・タグ・関数など、この版のゲームが読む全種類) とファイルを選び、
 * 中央で JSON を木で編集する (関数は文字で)。右に、ゲームのコーデックでの検査結果と、バニラ・読み込み中のパックで
 * 実際に使われている欄・値の候補を出す。シングルではワールドの datapacks へ保存し、/reload ですぐ試せる。
 */
final class DatapackPage extends Page {
    /** 候補の一覧の 1 行。 */
    record Hint(String label, String detail, Runnable action) {}

    private static String packName = "neo_studio";

    private PackFiles.Kind kind;
    private String kindQuery = "", fileQuery = "";
    private String fileId = "mypack:example";
    private String functionText = "";
    private String validation;
    private boolean valid;
    private Path confirm;
    private CompletableFuture<PackFiles.Index> index;
    private Node hintFor;
    private String hintPattern;
    private int hintChildren = -1;

    private final PickList<PackFiles.Kind> kinds = new PickList<>(false, this::pickKind);
    private final PickList<PackFiles.Entry> files = new PickList<>(false, this::openFile);
    private final PickList<Hint> hints = new PickList<>(false, h -> h.action().run());
    private final TreeView tree = new TreeView(true, this::edited);
    private int kindsLabelY, filesLabelY, listX, infoX, infoY, infoW, hintsY;

    DatapackPage() {
        kind = PackFiles.kinds().stream().filter(k -> k.dir().equals("loot_table")).findFirst().orElse(PackFiles.kinds().get(0));
        loadTemplate();
    }

    @Override
    void init(int x, int y, int w, int h) {
        int a = Math.max(120, Math.min(170, w * 25 / 100));
        int c = Math.max(140, Math.min(200, w * 28 / 100));
        int b = w - a - c - 8;
        listX = x;

        // 左: 種類とファイル
        int half = (h - 24) / 2;
        kindsLabelY = y;
        searchBox(x, y + 10, a, "neo.studio.pack.kind_search", kindQuery, q -> {
            kindQuery = q;
            refreshKinds();
        });
        kinds.bounds(x, y + 29, a, half - 29);
        filesLabelY = y + half + 2;
        searchBox(x, y + half + 12, a, "neo.studio.pack.file_search", fileQuery, q -> {
            fileQuery = q;
            files.filter(q);
        });
        files.bounds(x, y + half + 31, a, h - half - 31);
        refreshKinds();
        refreshFiles();

        // 中央: ファイルの ID と編集
        int bx = x + a + 4;
        EditBox idBox = screen.widget(new EditBox(font(), bx + 1, y + 1, b - 64, 16, Component.translatable("neo.studio.pack.id")));
        idBox.setMaxLength(256);
        idBox.setValue(fileId);
        idBox.setHint(StudioScreen.hint("neo.studio.pack.id"));
        idBox.setResponder(v -> {
            fileId = v.strip();
            confirm = null;
            changed();
        });
        idBox.setTooltip(Tooltip.create(Component.translatable("neo.studio.pack.id.tip")));
        screen.widget(Button.builder(Component.translatable("neo.studio.pack.new"), btn -> {
            loadTemplate();
            screen.rebuild();
        }).bounds(bx + b - 60, y, 60, 18).build()).setTooltip(Tooltip.create(Component.translatable("neo.studio.pack.new.tip")));
        if (kind.format() == PackFiles.Format.FUNCTION) {
            MultiLineEditBox box = screen.widget(MultiLineEditBox.builder().setX(bx).setY(y + 20).setShowBackground(true)
                    .build(font(), b, h - 20, Component.translatable("neo.studio.pack.function")));
            box.setCharacterLimit(4_000_000);
            box.setValue(functionText);
            box.setValueListener(v -> {
                functionText = v;
                edited();
            });
        } else {
            tree.init(screen, bx, y + 20, b, h - 20);
        }

        // 右: パック・保存・検査・候補
        int cx = bx + b + 4;
        EditBox packBox = screen.widget(new EditBox(font(), cx + 1, y + 11, c - 2, 16, Component.translatable("neo.studio.pack.name")));
        packBox.setMaxLength(64);
        packBox.setValue(packName);
        packBox.setResponder(v -> {
            packName = v.strip().toLowerCase(Locale.ROOT);
            confirm = null;
        });
        packBox.setTooltip(Tooltip.create(Component.translatable("neo.studio.pack.name.tip")));
        int third = (c - 4) / 3;
        Button save = screen.widget(Button.builder(Component.translatable("neo.studio.pack.save"), btn -> save()).bounds(cx, y + 30, third, 18).build());
        save.active = PackFiles.datapacks() != null;
        save.setTooltip(Tooltip.create(Component.translatable(save.active ? "neo.studio.pack.save.tip" : "neo.studio.pack.save.mp")));
        Button reload = screen.widget(Button.builder(Component.literal("/reload"), btn -> {
            if (Studio.run("reload")) {
                PackFiles.forgetLists();
                screen.notice(Component.translatable("neo.studio.sent"));
            }
        }).bounds(cx + third + 2, y + 30, third, 18).build());
        reload.setTooltip(Tooltip.create(Component.translatable("neo.studio.pack.reload.tip")));
        screen.widget(Button.builder(Component.translatable("neo.studio.copy"), btn -> {
            Studio.copy(text());
            screen.notice(Component.translatable("neo.studio.copied"));
        }).bounds(cx + (third + 2) * 2, y + 30, c - (third + 2) * 2, 18).build());
        infoX = cx;
        infoY = y + 52;
        infoW = c;
        hintsY = y + Math.max(110, h * 2 / 5);
        hints.bounds(cx, hintsY + 10, c, y + h - hintsY - 10);
        hintFor = null;
        hintChildren = -1;
        validate();
    }

    // ---- 種類・ファイル ----

    private void refreshKinds() {
        List<PickList.Entry<PackFiles.Kind>> entries = new ArrayList<>();
        PackFiles.search(kindQuery).forEach(k -> entries.add(new PickList.Entry<>(k, k.label(),
                Component.translatable("neo.studio.pack.group." + k.group()).getString(), null, groupColor(k.group()))));
        kinds.setEntries(entries);
        kinds.select(kind);
    }

    private static int groupColor(String group) {
        return switch (group) {
            case "data" -> 0xFFFFD080;
            case "worldgen" -> 0xFF90D090;
            case "tags" -> 0xFF90B0FF;
            case "function" -> 0xFFE0A0FF;
            default -> 0xFFE0E0E0;
        };
    }

    private void refreshFiles() {
        List<PickList.Entry<PackFiles.Entry>> entries = new ArrayList<>();
        try {
            for (PackFiles.Entry e : PackFiles.list(kind)) {
                entries.add(new PickList.Entry<>(e, e.id().toString(), e.source(), null, e.source().equals("vanilla") ? 0 : 0xFF90D0FF));
            }
        } catch (RuntimeException ex) {
            validation = ex.getMessage();
        }
        files.setEntries(entries);
        files.filter(fileQuery);
    }

    private void pickKind(PackFiles.Kind k) {
        if (k == kind) return;
        kind = k;
        fileQuery = "";
        loadTemplate();
        screen.rebuild();
    }

    private void loadTemplate() {
        confirm = null;
        index = PackFiles.index(kind);
        String t = PackFiles.template(kind);
        if (kind.format() == PackFiles.Format.FUNCTION) {
            functionText = t;
        } else {
            tree.setRoot(Node.fromJson(Node.parseJson(t)));
        }
        validate();
        if (screen != null) changed();
    }

    private void openFile(PackFiles.Entry e) {
        try {
            String text = PackFiles.read(e);
            fileId = e.id().toString();
            confirm = null;
            if (kind.format() == PackFiles.Format.FUNCTION) {
                functionText = text;
            } else {
                Node root = Node.fromJson(Node.parseJson(text));
                TreeView.openAll(root, 2);
                tree.setRoot(root);
            }
            validate();
            changed();
            screen.rebuild();
        } catch (Exception ex) {
            screen.notice(Component.literal(String.valueOf(ex.getMessage())));
        }
    }

    // ---- 検査 ----

    private void edited() {
        confirm = null;
        validate();
        hintFor = null;
        hintChildren = -1;
        changed();
    }

    private String text() {
        return kind.format() == PackFiles.Format.FUNCTION ? functionText : tree.text();
    }

    private void validate() {
        if (kind.format() == PackFiles.Format.FUNCTION) {
            validateFunction();
            return;
        }
        try {
            JsonElement json = tree.root().toJson();
            String err = PackFiles.validate(kind, json);
            valid = err == null;
            validation = valid ? Component.translatable("neo.studio.pack.valid", kind.dir()).getString() : err;
            if (!valid && !Studio.hasFullRegistries()) {
                validation += "\n" + Component.translatable("neo.studio.pack.mp_note").getString();
            }
        } catch (IllegalArgumentException e) {
            valid = false;
            validation = e.getMessage();
        }
    }

    /** 関数は 1 行ずつ、接続中のサーバーのコマンドの木で検査する (# の行・空行・$ のマクロ行は除く)。 */
    private void validateFunction() {
        List<String> errors = new ArrayList<>();
        String[] lines = functionText.split("\n", -1);
        int checked = 0;
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("$")) continue;
            checked++;
            CommandCheck.Result r = CommandCheck.check(line);
            if (r.state() == CommandCheck.State.ERROR || r.state() == CommandCheck.State.INCOMPLETE) {
                errors.add(Component.translatable("neo.studio.pack.line", i + 1, r.message()).getString());
            }
        }
        valid = errors.isEmpty();
        validation = valid ? Component.translatable("neo.studio.pack.function_ok", checked).getString() : String.join("\n", errors);
    }

    // ---- 候補 ----

    @Override
    void tick() {
        if (kind.format() == PackFiles.Format.FUNCTION) {
            if (hintChildren != -2) {
                hints.setEntries(List.of());
                hintChildren = -2;
            }
            return;
        }
        Node target = tree.selected() != null ? tree.selected() : tree.root();
        String pattern = target.pattern();
        if (target == hintFor && pattern.equals(hintPattern) && target.children.size() == hintChildren) return;
        if (index == null || !index.isDone()) return;
        hintFor = target;
        hintPattern = pattern;
        hintChildren = target.children.size();
        hints.setEntries(buildHints(target, pattern, index.join()));
    }

    private List<PickList.Entry<Hint>> buildHints(Node target, String pattern, PackFiles.Index idx) {
        List<PickList.Entry<Hint>> out = new ArrayList<>();
        switch (target.kind) {
            case OBJECT -> {
                Map<String, PackFiles.KeyInfo> keys = idx.keys.get(pattern);
                if (keys == null) break;
                List<Map.Entry<String, PackFiles.KeyInfo>> sorted = new ArrayList<>(keys.entrySet());
                sorted.sort(Comparator.comparingInt((Map.Entry<String, PackFiles.KeyInfo> e) -> -e.getValue().count));
                for (Map.Entry<String, PackFiles.KeyInfo> e : sorted) {
                    if (target.child(e.getKey()) != null) continue;
                    String key = e.getKey();
                    JsonElement example = e.getValue().example;
                    out.add(entry("+ " + key, e.getValue().count + "  " + Node.compactJson(example), 0xFF9CDCFE,
                            () -> tree.put(target, key, Node.fromJson(example))));
                }
            }
            case LIST -> {
                Map<String, JsonElement> els = idx.elements.get(pattern);
                if (els == null) break;
                for (Map.Entry<String, JsonElement> e : els.entrySet()) {
                    JsonElement example = e.getValue();
                    out.add(entry("+ " + e.getKey(), Node.compactJson(example), 0xFFB5CEA8, () -> tree.append(target, Node.fromJson(example))));
                }
            }
            case STRING -> {
                String now = target.value.toLowerCase(Locale.ROOT);
                Map<String, Integer> values = idx.values.get(pattern);
                List<String> seen = new ArrayList<>();
                if (values != null) {
                    List<Map.Entry<String, Integer>> sorted = new ArrayList<>(values.entrySet());
                    sorted.sort(Comparator.comparingInt((Map.Entry<String, Integer> e) -> -e.getValue()));
                    for (Map.Entry<String, Integer> e : sorted) {
                        if (seen.size() >= 200) break;
                        if (!now.isEmpty() && !e.getKey().toLowerCase(Locale.ROOT).contains(now)) continue;
                        String v = e.getKey();
                        seen.add(v);
                        out.add(entry(v, String.valueOf(e.getValue()), 0xFFCE9178, () -> tree.setSelectedValue(v)));
                    }
                }
                ResourceKey<? extends Registry<?>> reg = PackFiles.registryFor(target.key != null ? target.key
                        : target.parent != null ? target.parent.key : null);
                if (reg != null) {
                    int n = 0;
                    for (String id : PackFiles.registryIds(reg)) {
                        if (seen.contains(id) || (!now.isEmpty() && !id.contains(now))) continue;
                        if (n++ >= 400) break;
                        out.add(entry(id, reg.identifier().getPath(), 0xFFD0D0D0, () -> tree.setSelectedValue(id)));
                    }
                }
            }
            default -> {
            }
        }
        return out;
    }

    private static PickList.Entry<Hint> entry(String label, String detail, int color, Runnable action) {
        return new PickList.Entry<>(new Hint(label, detail, action), label, detail, null, color);
    }

    // ---- 保存 ----

    private void save() {
        Identifier id = Identifier.tryParse(fileId);
        if (id == null || !fileId.contains(":")) {
            screen.notice(Component.translatable("neo.studio.pack.bad_id"));
            return;
        }
        if (!PackFiles.PACK_NAME.matcher(packName).matches()) {
            screen.notice(Component.translatable("neo.studio.pack.bad_name"));
            return;
        }
        Path file = PackFiles.filePath(packName, kind, id);
        if (file == null) {
            screen.notice(Component.translatable("neo.studio.pack.save.mp"));
            return;
        }
        // 上書きと、検査で誤りのある保存は、もう一度押して確かめる
        if (!file.equals(confirm) && (Files.exists(file) || !valid)) {
            confirm = file;
            screen.notice(Component.translatable(Files.exists(file) ? "neo.studio.pack.confirm_overwrite" : "neo.studio.pack.confirm_invalid"));
            return;
        }
        try {
            PackFiles.save(packName, file, text());
            confirm = null;
            index = PackFiles.index(kind);
            refreshFiles();
            screen.notice(Component.translatable("neo.studio.pack.saved", packName + "/data/" + id.getNamespace() + "/" + kind.dir() + "/" + id.getPath() + kind.ext()));
        } catch (Exception e) {
            screen.notice(Component.literal(String.valueOf(e.getMessage())));
        }
    }

    @Override
    String command() {
        Identifier id = Identifier.tryParse(fileId);
        String c = id == null ? null : PackFiles.tryCommand(kind, id);
        return c == null ? "" : c;
    }

    // ---- 描画・入力 ----

    @Override
    void extract(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        screen.label(g, Component.translatable("neo.studio.pack.kinds", kinds.shown().size()), listX, kindsLabelY);
        kinds.extract(g, font(), mouseX, mouseY);
        screen.label(g, Component.translatable("neo.studio.pack.files", files.shown().size()), listX, filesLabelY);
        files.extract(g, font(), mouseX, mouseY);
        if (kind.format() != PackFiles.Format.FUNCTION) {
            tree.extract(g, font(), mouseX, mouseY);
        }
        screen.label(g, Component.translatable("neo.studio.pack.name"), infoX, infoY - 52);
        List<String> lines = new ArrayList<>(List.of((valid ? "✔ " : "✖ ") + (validation == null ? "" : validation)));
        screen.paragraph(g, lines, infoX, infoY, infoW, valid ? 0xFF206020 : 0xFFB02020, hintsY - 1);
        String head;
        if (kind.format() == PackFiles.Format.FUNCTION) {
            head = Component.translatable("neo.studio.pack.hints_function").getString();
        } else if (index != null && !index.isDone()) {
            head = Component.translatable("neo.studio.pack.indexing").getString();
        } else {
            head = Component.translatable("neo.studio.pack.hints", hints.shown().size()).getString();
        }
        g.text(font(), StudioScreen.clip(font(), head, infoW), infoX, hintsY, StudioScreen.LABEL, false);
        hints.extract(g, font(), mouseX, mouseY);
    }

    @Override
    boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return kinds.mouseClicked(event, doubleClick) || files.mouseClicked(event, doubleClick)
                || hints.mouseClicked(event, doubleClick) || (kind.format() != PackFiles.Format.FUNCTION && tree.mouseClicked(event, doubleClick));
    }

    @Override
    boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return kinds.mouseScrolled(mouseX, mouseY, amount) || files.mouseScrolled(mouseX, mouseY, amount)
                || hints.mouseScrolled(mouseX, mouseY, amount) || (kind.format() != PackFiles.Format.FUNCTION && tree.mouseScrolled(mouseX, mouseY, amount));
    }
}
