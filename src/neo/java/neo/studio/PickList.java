package neo.studio;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** 検索で絞り込める一覧 (アイテム・エンティティ・ブロック・ファイルなどを選ぶ)。アイコン付きなら 1 行 18px。 */
final class PickList<T> {
    /** label = 表示名、detail = ID など右に薄く出す文字、color = 名前の色 (0 なら既定)。 */
    record Entry<T>(T value, String label, String detail, ItemStack icon, int color) {
        Entry(T value, String label, String detail, ItemStack icon) {
            this(value, label, detail, icon, 0);
        }
    }

    private List<Entry<T>> all = List.of();
    private final List<Entry<T>> shown = new ArrayList<>();
    private final boolean icons;
    private final Consumer<T> onPick;
    private String query = "";
    private int scroll;
    private T selected;
    private int x, y, w, h;
    /** ダブルクリック時 (null なら選択と同じ)。 */
    Consumer<T> onActivate;

    PickList(boolean icons, Consumer<T> onPick) {
        this.icons = icons;
        this.onPick = onPick;
    }

    void bounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    void setEntries(List<Entry<T>> entries) {
        all = entries;
        filter(query);
    }

    List<Entry<T>> shown() {
        return shown;
    }

    void filter(String q) {
        query = q == null ? "" : q;
        shown.clear();
        String needle = query.strip().toLowerCase(Locale.ROOT);
        for (Entry<T> e : all) {
            if (needle.isEmpty() || e.label().toLowerCase(Locale.ROOT).contains(needle)
                    || (e.detail() != null && e.detail().toLowerCase(Locale.ROOT).contains(needle))) {
                shown.add(e);
            }
        }
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    T selected() {
        return selected;
    }

    void select(T value) {
        selected = value;
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i).value().equals(value)) {
                if (i < scroll || i >= scroll + visibleRows()) {
                    scroll = Mth.clamp(i - visibleRows() / 2, 0, maxScroll());
                }
                break;
            }
        }
    }

    private int rowHeight() {
        return icons ? 18 : 11;
    }

    private int visibleRows() {
        return Math.max(1, (h - 2) / rowHeight());
    }

    private int maxScroll() {
        return Math.max(0, shown.size() - visibleRows());
    }

    void extract(GuiGraphicsExtractor g, Font font, int mouseX, int mouseY) {
        g.fill(x, y, x + w, y + h, 0xFF1B1B1F);
        g.outline(x, y, w, h, 0xFF000000);
        int rh = rowHeight();
        g.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);
        int end = Math.min(shown.size(), scroll + visibleRows());
        for (int i = scroll; i < end; i++) {
            Entry<T> e = shown.get(i);
            int ry = y + 1 + (i - scroll) * rh;
            boolean hovered = mouseX >= x && mouseX < x + w - 5 && mouseY >= ry && mouseY < ry + rh;
            if (e.value().equals(selected)) {
                g.fill(x + 1, ry, x + w - 5, ry + rh, 0xFF264F78);
            } else if (hovered) {
                g.fill(x + 1, ry, x + w - 5, ry + rh, 0x30FFFFFF);
            }
            int tx = x + 3;
            if (icons) {
                if (e.icon() != null && !e.icon().isEmpty()) {
                    g.item(e.icon(), tx, ry + 1);
                }
                tx += 19;
            }
            int ty = ry + (rh - 8) / 2;
            int right = x + w - 7;
            String label = StudioScreen.clip(font, e.label(), right - tx);
            g.text(font, label, tx, ty, e.color() != 0 ? e.color() : 0xFFE0E0E0, false);
            if (e.detail() != null) {
                int lx = tx + font.width(label) + 5;
                if (right - lx > 24) {
                    String d = StudioScreen.clip(font, e.detail(), right - lx);
                    g.text(font, d, right - font.width(d), ty, 0xFF7A7A8A, false);
                }
            }
            if (hovered && font.width(e.label()) > right - tx) {
                g.setTooltipForNextFrame(font, Component.literal(e.label()), mouseX, mouseY);
            }
        }
        g.disableScissor();
        if (maxScroll() > 0) {
            int track = h - 2;
            int barH = Math.max(10, track * visibleRows() / shown.size());
            int barY = y + 1 + (track - barH) * scroll / maxScroll();
            g.fill(x + w - 4, barY, x + w - 1, barY + barH, 0xFF808080);
        }
        if (shown.isEmpty()) {
            g.text(font, Component.translatable("neo.studio.list.empty"), x + 5, y + 5, 0xFF8A8A8A, false);
        }
    }

    boolean isOver(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!isOver(event.x(), event.y())) {
            return false;
        }
        int i = scroll + (int) ((event.y() - y - 1) / rowHeight());
        if (i >= 0 && i < shown.size()) {
            T v = shown.get(i).value();
            selected = v;
            if (doubleClick && onActivate != null) {
                onActivate.accept(v);
            } else {
                onPick.accept(v);
            }
        }
        return true;
    }

    boolean mouseScrolled(double mx, double my, double amount) {
        if (!isOver(mx, my) || amount == 0) {
            return false;
        }
        scroll = Mth.clamp(scroll - (int) Math.signum(amount) * 3, 0, maxScroll());
        return true;
    }
}
