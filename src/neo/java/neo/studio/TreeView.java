package neo.studio;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * NBT / JSON の木の編集部品。上が木の一覧、下が選択中の要素の編集欄 (キー・値・型) と操作ボタン。
 * 「テキスト」で SNBT / JSON の文字として直接編集もできる (反映で木に戻す)。
 * 画面の部品 (EditBox など) は init のたびに作り直し、木の中身と選択・開閉はこのオブジェクトが持ち続ける。
 */
final class TreeView {
    static final int ROW = 11;
    private static final int BG = 0xFF1B1B1F, KEY = 0xFF9CDCFE, STR = 0xFFCE9178, NUM = 0xFFB5CEA8, BOOL = 0xFF569CD6,
            DIM = 0xFF8A8A8A, ARROW = 0xFFC0C0C0, CHANGED = 0xFFFFB040, ERROR = 0xFFFF6060;

    final boolean json;
    private final Runnable onChange;
    private Node root;
    private Node selected;
    private final List<Node> rows = new ArrayList<>();
    private int scroll;
    private boolean raw;
    private String status;
    private boolean statusError;
    /** 既定値から変わった要素の印 (無ければ null)。 */
    Predicate<Node> changed;

    private int x, y, w, h, listBottom;
    private EditBox keyBox, valueBox;
    private CycleButton<Node.Kind> typeButton;
    private MultiLineEditBox rawBox;
    private final List<Button> treeButtons = new ArrayList<>();
    private Button applyButton, cancelButton;
    private boolean loading;

    TreeView(boolean json, Runnable onChange) {
        this.json = json;
        this.onChange = onChange;
        this.root = new Node(Node.Kind.OBJECT);
        root.open = true;
    }

    Node root() {
        return root;
    }

    Node selected() {
        return selected;
    }

    void setRoot(Node node) {
        root = node;
        root.parent = null;
        root.key = null;
        root.open = true;
        selected = null;
        scroll = 0;
        raw = false;
        status = null;
        refresh();
        updateEditors();
    }

    void setTag(Tag tag) {
        setRoot(Node.fromTag(tag));
    }

    boolean isRaw() {
        return raw;
    }

    // ---- 配置 ----

    void init(StudioScreen screen, int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        Font font = screen.font();
        listBottom = y + h - 46;
        int rowY = y + h - 44;
        int typeW = Math.min(76, w / 4);
        int keyW = (w - typeW - 4) * 2 / 5;
        keyBox = screen.widget(new EditBox(font, x + 1, rowY + 1, keyW - 2, 18, Component.translatable("neo.studio.tree.key")));
        keyBox.setMaxLength(256);
        keyBox.setHint(Component.translatable("neo.studio.tree.key").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        keyBox.setResponder(this::renameSelected);
        valueBox = screen.widget(new EditBox(font, x + keyW + 3, rowY + 1, w - keyW - typeW - 8, 18, Component.translatable("neo.studio.tree.value")));
        valueBox.setMaxLength(Studio.COMMAND_BLOCK_LIMIT);
        valueBox.setHint(Component.translatable("neo.studio.tree.value").withStyle(net.minecraft.ChatFormatting.DARK_GRAY));
        valueBox.setResponder(this::editValue);
        typeButton = screen.widget(CycleButton.<Node.Kind>builder(k -> Component.translatable("neo.studio.kind." + k.name().toLowerCase(java.util.Locale.ROOT)), Node.Kind.STRING)
                .withValues(json ? Node.Kind.JSON : Node.Kind.NBT)
                .displayOnlyValue()
                .create(x + w - typeW, rowY, typeW, 20, Component.translatable("neo.studio.tree.type"), (b, k) -> changeType(k)));

        treeButtons.clear();
        String[] keys = {"add", "duplicate", "delete", "up", "down", "text"};
        Runnable[] actions = {this::addNode, this::duplicate, this::delete, () -> move(-1), () -> move(1), this::enterRaw};
        int bw = (w - (keys.length - 1) * 2) / keys.length;
        for (int i = 0; i < keys.length; i++) {
            int bx = x + i * (bw + 2);
            int width = i == keys.length - 1 ? x + w - bx : bw;
            Runnable action = actions[i];
            Button b = screen.widget(Button.builder(Component.translatable("neo.studio.tree." + keys[i]), btn -> action.run())
                    .bounds(bx, y + h - 22, width, 20).build());
            b.setTooltip(Tooltip.create(Component.translatable("neo.studio.tree." + keys[i] + ".tip")));
            treeButtons.add(b);
        }
        rawBox = screen.widget(MultiLineEditBox.builder().setX(x).setY(y).setShowBackground(true)
                .build(font, w, listBottom - y, Component.translatable("neo.studio.tree.text")));
        rawBox.setCharacterLimit(4_000_000);
        int half = (w - 2) / 2;
        applyButton = screen.widget(Button.builder(Component.translatable("neo.studio.tree.apply"), b -> applyRaw()).bounds(x, y + h - 22, half, 20).build());
        cancelButton = screen.widget(Button.builder(Component.translatable("neo.studio.tree.cancel"), b -> leaveRaw()).bounds(x + half + 2, y + h - 22, w - half - 2, 20).build());
        if (raw) {
            rawBox.setValue(text());
        }
        refresh();
        updateEditors();
    }

    // ---- 木の操作 ----

    private void refresh() {
        rows.clear();
        flatten(root, true);
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private void flatten(Node n, boolean isRoot) {
        if (!isRoot) {
            rows.add(n);
        }
        if (n.kind.container && (n.open || isRoot)) {
            for (Node c : n.children) {
                flatten(c, false);
            }
        }
    }

    void select(Node n) {
        selected = n;
        updateEditors();
    }

    private void updateEditors() {
        if (keyBox == null) {
            return;
        }
        loading = true;
        boolean has = selected != null;
        keyBox.setVisible(!raw);
        valueBox.setVisible(!raw);
        typeButton.visible = !raw;
        keyBox.setEditable(has && selected.parent != null && selected.parent.kind == Node.Kind.OBJECT);
        keyBox.setValue(has && selected.key != null ? selected.key : "");
        boolean primitive = has && !selected.kind.container && selected.kind != Node.Kind.NULL;
        valueBox.setEditable(primitive);
        valueBox.setValue(primitive ? selected.value : has ? selected.summary() : "");
        valueBox.setTextColor(0xFFE0E0E0);
        typeButton.active = has && (selected.parent == null || selected.parent.kind.element() == null);
        typeButton.setValue(has ? selected.kind : Node.Kind.STRING);
        for (int i = 0; i < treeButtons.size(); i++) {
            Button b = treeButtons.get(i);
            b.visible = !raw;
            b.active = i == 0 || i == 5 || has;
        }
        rawBox.visible = raw;
        applyButton.visible = raw;
        cancelButton.visible = raw;
        loading = false;
    }

    private void changed() {
        refresh();
        onChange.run();
    }

    private void renameSelected(String name) {
        if (loading || selected == null || selected.parent == null || selected.parent.kind != Node.Kind.OBJECT) {
            return;
        }
        Node other = selected.parent.child(name);
        if (other != null && other != selected) {
            keyBox.setTextColor(ERROR);
            return;
        }
        keyBox.setTextColor(0xFFE0E0E0);
        selected.key = name;
        changed();
    }

    private void editValue(String text) {
        if (loading || selected == null || selected.kind.container) {
            return;
        }
        String error = Node.check(selected.kind, text);
        valueBox.setTextColor(error == null ? 0xFFE0E0E0 : ERROR);
        if (error == null) {
            selected.value = text;
            changed();
        }
    }

    private void changeType(Node.Kind kind) {
        if (loading || selected == null) {
            return;
        }
        selected.convert(kind);
        updateEditors();
        changed();
    }

    /** 選択中が開いた容器なら子として、そうでなければ次の兄弟として足す。 */
    void addNode() {
        Node target;
        int index;
        if (selected == null) {
            target = root;
            index = root.children.size();
        } else if (selected.kind.container) {
            target = selected;
            index = selected.children.size();
            selected.open = true;
        } else {
            target = selected.parent;
            index = target.children.indexOf(selected) + 1;
        }
        Node.Kind el = target.kind.element();
        Node n;
        if (el != null) {
            n = Node.of(el, "0");
        } else if (target.kind == Node.Kind.LIST && !target.children.isEmpty()) {
            // リストの要素は同じ型にそろえる (NBT のリストは型が混ざってもよいが、ほとんどの値は同じ型を期待する)
            n = target.children.get(target.children.size() - 1).copy();
        } else {
            n = Node.of(Node.Kind.STRING, "");
        }
        if (target.kind == Node.Kind.OBJECT) {
            n.key = uniqueKey(target, "key");
        }
        target.add(index, n);
        selected = n;
        changed();
        updateEditors();
        ensureVisible(n);
    }

    /** 名前と値を指定して足す (候補の一覧から使う)。同じキーがあれば値を置き換える。 */
    void put(Node parent, String key, Node value) {
        Node old = parent.child(key);
        value.key = key;
        if (old != null) {
            int i = parent.children.indexOf(old);
            parent.children.remove(i);
            parent.add(i, value);
        } else {
            parent.add(value);
        }
        parent.open = true;
        selected = value;
        changed();
        updateEditors();
        ensureVisible(value);
    }

    /** リストの末尾へ足す (候補の一覧から使う)。 */
    void append(Node parent, Node child) {
        parent.add(child);
        parent.open = true;
        selected = child;
        changed();
        updateEditors();
        ensureVisible(child);
    }

    /** 選択中の値を書き換える (候補の一覧から使う)。 */
    void setSelectedValue(String text) {
        if (selected != null && !selected.kind.container) {
            selected.value = text;
            changed();
            updateEditors();
        }
    }

    private static String uniqueKey(Node obj, String base) {
        String k = base;
        int i = 2;
        while (obj.child(k) != null) {
            k = base + i++;
        }
        return k;
    }

    private void duplicate() {
        if (selected == null || selected.parent == null) {
            return;
        }
        Node parent = selected.parent;
        Node n = selected.copy();
        if (parent.kind == Node.Kind.OBJECT) {
            n.key = uniqueKey(parent, selected.key);
        }
        parent.add(parent.children.indexOf(selected) + 1, n);
        selected = n;
        changed();
        updateEditors();
    }

    private void delete() {
        if (selected == null || selected.parent == null) {
            return;
        }
        Node parent = selected.parent;
        int i = parent.children.indexOf(selected);
        parent.children.remove(i);
        selected = parent.children.isEmpty() ? (parent.parent == null ? null : parent)
                : parent.children.get(Math.min(i, parent.children.size() - 1));
        changed();
        updateEditors();
    }

    private void move(int dir) {
        if (selected == null || selected.parent == null) {
            return;
        }
        List<Node> list = selected.parent.children;
        int i = list.indexOf(selected);
        int j = i + dir;
        if (j < 0 || j >= list.size()) {
            return;
        }
        list.set(i, list.get(j));
        list.set(j, selected);
        changed();
    }

    // ---- テキストでの編集 ----

    String text() {
        try {
            return json ? Node.prettyJson(root.toJson()) : Node.prettySnbt(root.toTag());
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    private void enterRaw() {
        raw = true;
        rawBox.setValue(text());
        status = null;
        updateEditors();
    }

    private void leaveRaw() {
        raw = false;
        status = null;
        updateEditors();
    }

    private void applyRaw() {
        try {
            Node n = json ? Node.fromJson(Node.parseJson(rawBox.getValue())) : Node.fromTag(Node.parseSnbt(rawBox.getValue()));
            if (n.kind != Node.Kind.OBJECT && root.kind == Node.Kind.OBJECT && !json) {
                throw new IllegalArgumentException(Component.translatable("neo.studio.tree.need_compound").getString());
            }
            setRoot(n);
            openAll(root, 2);
            refresh();
            onChange.run();
        } catch (Exception e) {
            status = e.getMessage();
            statusError = true;
        }
    }

    static void openAll(Node n, int depth) {
        if (depth <= 0) {
            return;
        }
        n.open = true;
        for (Node c : n.children) {
            if (c.kind.container) {
                openAll(c, depth - 1);
            }
        }
    }

    void setStatus(String text, boolean error) {
        status = text;
        statusError = error;
    }

    // ---- 描画 ----

    private int visibleRows() {
        return Math.max(1, (listBottom - y - 2) / ROW);
    }

    private int maxScroll() {
        return Math.max(0, rows.size() - visibleRows());
    }

    private void ensureVisible(Node n) {
        int i = rows.indexOf(n);
        if (i < scroll) {
            scroll = i;
        } else if (i >= scroll + visibleRows()) {
            scroll = i - visibleRows() + 1;
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    void extract(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        if (raw) {
            if (status != null) {
                g.text(font, StudioScreen.clip(font, status, w), x, listBottom - 9, statusError ? ERROR : 0xFF40A040, false);
            }
            return;
        }
        g.fill(x, y, x + w, listBottom, BG);
        g.outline(x, y, w, listBottom - y, 0xFF000000);
        int x0 = x + 2, x1 = x + w - 6;
        g.enableScissor(x + 1, y + 1, x + w - 1, listBottom - 1);
        int end = Math.min(rows.size(), scroll + visibleRows());
        for (int i = scroll; i < end; i++) {
            Node n = rows.get(i);
            int ry = y + 1 + (i - scroll) * ROW;
            boolean hovered = mouseX >= x0 && mouseX < x1 && mouseY >= ry && mouseY < ry + ROW;
            if (n == selected) {
                g.fill(x + 1, ry, x + w - 5, ry + ROW, 0xFF264F78);
            } else if (hovered) {
                g.fill(x + 1, ry, x + w - 5, ry + ROW, 0x30FFFFFF);
            }
            int tx = x0 + 2 + (n.depth() - 1) * 8;
            if (changed != null && changed.test(n)) {
                g.fill(x0, ry + 3, x0 + 3, ry + 8, CHANGED);
            }
            if (n.kind.container) {
                g.text(font, n.open ? "▼" : "▶", tx, ry + 2, ARROW, false);
            }
            tx += 9;
            String label = n.key != null ? n.key : "[" + n.parent.children.indexOf(n) + "]";
            g.text(font, label, tx, ry + 2, n.key != null ? KEY : DIM, false);
            tx += font.width(label);
            g.text(font, ": ", tx, ry + 2, DIM, false);
            tx += font.width(": ");
            String summary = n.summary();
            String disc = n.discriminator();
            if (disc != null && !n.open) {
                summary += "  " + disc;
            }
            g.text(font, StudioScreen.clip(font, summary, x1 - tx), tx, ry + 2, color(n), false);
        }
        g.disableScissor();
        // スクロールバー
        if (maxScroll() > 0) {
            int track = listBottom - y - 2;
            int barH = Math.max(10, track * visibleRows() / rows.size());
            int barY = y + 1 + (track - barH) * scroll / maxScroll();
            g.fill(x + w - 4, barY, x + w - 1, barY + barH, 0xFF808080);
        }
        if (rows.isEmpty()) {
            g.text(font, Component.translatable("neo.studio.tree.empty"), x + 6, y + 6, DIM, false);
        }
        if (status != null) {
            g.text(font, StudioScreen.clip(font, status, w), x, listBottom + 1 - 10 - 1, statusError ? ERROR : 0xFF40A040, false);
        }
    }

    private static int color(Node n) {
        return switch (n.kind) {
            case STRING -> STR;
            case BOOLEAN, NULL -> BOOL;
            case OBJECT, LIST, BYTE_ARRAY, INT_ARRAY, LONG_ARRAY -> DIM;
            default -> NUM;
        };
    }

    // ---- 入力 ----

    boolean isInList(double mx, double my) {
        return !raw && mx >= x && mx < x + w && my >= y && my < listBottom;
    }

    boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x(), my = event.y();
        if (!isInList(mx, my)) {
            return false;
        }
        int i = scroll + (int) ((my - y - 1) / ROW);
        if (i < 0 || i >= rows.size()) {
            select(null);
            return true;
        }
        Node n = rows.get(i);
        int arrowX = x + 4 + (n.depth() - 1) * 8;
        if (n.kind.container && (doubleClick || (mx >= arrowX - 2 && mx < arrowX + 9))) {
            n.open = !n.open;
            refresh();
        }
        select(n);
        return true;
    }

    boolean mouseScrolled(double mx, double my, double amount) {
        if (!isInList(mx, my) || amount == 0) {
            return false;
        }
        scroll = Mth.clamp(scroll - (int) Math.signum(amount) * 3, 0, maxScroll());
        return true;
    }
}
