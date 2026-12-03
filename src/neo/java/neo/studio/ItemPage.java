package neo.studio;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * アイテムのページ。アイテムを選び、データコンポーネント (ゲームの実際の既定値つき) を木で編集して、
 * /give・/item replace・/summon item のコマンドや、データパック用の JSON を作る。値はゲームのコーデックで検査する。
 */
final class ItemPage extends Page {
    enum Output { GIVE, ITEM_REPLACE, SUMMON }

    private Item item = Items.DIAMOND_SWORD;
    private int count = 1;
    private String target = "@s";
    private Output output = Output.GIVE;
    /** 明示した値 (既定値と同じなら持たない)。 */
    private final Map<DataComponentType<?>, Tag> set = new LinkedHashMap<>();
    private final Set<DataComponentType<?>> removed = new LinkedHashSet<>();
    private final Map<DataComponentType<?>, String> errors = new HashMap<>();
    private DataComponentType<?> editing;
    private boolean choosing;
    private String itemQuery = "", componentQuery = "";

    private final PickList<Item> items = new PickList<>(true, this::pickItem);
    private final PickList<DataComponentType<?>> components = new PickList<>(false, this::pickComponent);
    private final TreeView tree = new TreeView(false, this::treeEdited);
    private ItemStack preview = ItemStack.EMPTY;
    private int previewX, previewY, compX, compW, compTop;
    private EditBox componentSearch;

    ItemPage() {
        List<PickList.Entry<Item>> entries = new ArrayList<>();
        for (Item it : BuiltInRegistries.ITEM) {
            if (it == Items.AIR) continue;
            entries.add(new PickList.Entry<>(it, Component.translatable(it.getDescriptionId()).getString(), BuiltInRegistries.ITEM.getKey(it).toString(), new ItemStack(it)));
        }
        items.setEntries(entries);
        items.select(item);
        rebuildComponents();
    }

    @Override
    void init(int x, int y, int w, int h) {
        int a = Math.max(110, Math.min(170, w * 26 / 100));
        int b = Math.max(140, Math.min(210, w * 30 / 100));
        int c = w - a - b - 8;
        searchBox(x, y, a, "neo.studio.item.search", itemQuery, q -> {
            itemQuery = q;
            items.filter(q);
        });
        items.bounds(x, y + 20, a, h - 20);

        compX = x + a + 4;
        compW = b;
        previewX = compX + 2;
        previewY = y + 2;
        EditBox countBox = screen.widget(new EditBox(font(), compX + compW - 36, y + 1, 35, 16, Component.translatable("neo.studio.item.count")));
        countBox.setValue(Integer.toString(count));
        countBox.setResponder(s -> {
            try {
                count = Math.max(1, Math.min(99, Integer.parseInt(s.strip())));
                changed();
            } catch (NumberFormatException ignored) {
            }
        });
        countBox.setTooltip(Tooltip.create(Component.translatable("neo.studio.item.count")));
        int half = (compW - 2) / 2;
        Button load = screen.widget(Button.builder(Component.translatable("neo.studio.item.load"), btn -> loadFromHand()).bounds(compX, y + 20, half, 18).build());
        load.setTooltip(Tooltip.create(Component.translatable("neo.studio.item.load.tip")));
        Button hand = screen.widget(Button.builder(Component.translatable("neo.studio.item.hand"), btn -> putInHand()).bounds(compX + half + 2, y + 20, compW - half - 2, 18).build());
        hand.setTooltip(Tooltip.create(Component.translatable("neo.studio.item.hand.tip")));
        hand.active = Studio.isCreative();
        screen.widget(CycleButton.<Output>builder(o -> Component.translatable("neo.studio.item.output." + o.name().toLowerCase(java.util.Locale.ROOT)), output)
                .withValues(Output.values())
                .create(compX, y + 40, compW - 52, 18, Component.translatable("neo.studio.item.output"), (btn, o) -> {
                    output = o;
                    changed();
                }));
        EditBox targetBox = screen.widget(new EditBox(font(), compX + compW - 49, y + 41, 48, 16, Component.translatable("neo.studio.target")));
        targetBox.setValue(target);
        targetBox.setResponder(s -> {
            target = s.strip().isEmpty() ? "@s" : s.strip();
            changed();
        });
        targetBox.setTooltip(Tooltip.create(Component.translatable("neo.studio.target")));

        compTop = y + 62;
        componentSearch = searchBox(compX, compTop, compW, choosing ? "neo.studio.item.component_search" : "neo.studio.item.filter", componentQuery, q -> {
            componentQuery = q;
            components.filter(q);
        });
        components.bounds(compX, compTop + 20, compW, h - (compTop - y) - 20 - 42);
        int by = y + h - 40;
        int third = (compW - 4) / 3;
        screen.widget(Button.builder(Component.translatable(choosing ? "neo.studio.item.back" : "neo.studio.item.add"), btn -> toggleChoosing())
                .bounds(compX, by, third, 18).build());
        Button reset = screen.widget(Button.builder(Component.translatable("neo.studio.item.reset"), btn -> resetComponent()).bounds(compX + third + 2, by, third, 18).build());
        reset.setTooltip(Tooltip.create(Component.translatable("neo.studio.item.reset.tip")));
        Button remove = screen.widget(Button.builder(Component.translatable("neo.studio.item.remove"), btn -> removeComponent()).bounds(compX + (third + 2) * 2, by, compW - (third + 2) * 2, 18).build());
        remove.setTooltip(Tooltip.create(Component.translatable("neo.studio.item.remove.tip")));
        Button json = screen.widget(Button.builder(Component.translatable("neo.studio.item.json"), btn -> copyJson()).bounds(compX, by + 20, compW, 18).build());
        json.setTooltip(Tooltip.create(Component.translatable("neo.studio.item.json.tip")));

        tree.init(screen, compX + compW + 4, y + 10, c, h - 10);
        components.filter(componentQuery);
        updatePreview();
    }

    // ---- 選択 ----

    private void pickItem(Item it) {
        if (it == item) return;
        item = it;
        set.clear();
        removed.clear();
        errors.clear();
        editing = null;
        choosing = false;
        tree.setRoot(new Node(Node.Kind.OBJECT));
        rebuildComponents();
        screen.rebuild();
    }

    private void pickComponent(DataComponentType<?> type) {
        if (choosing) {
            // 追加: 既定値が無ければ、それを持つ別のアイテムの値か、空の値から始める
            choosing = false;
            componentQuery = "";
            removed.remove(type);
            if (!set.containsKey(type)) {
                Tag template = template(type);
                if (template != null) set.put(type, template);
            }
            editing = type;
            loadTree();
            rebuildComponents();
            screen.rebuild();
            return;
        }
        editing = type;
        loadTree();
    }

    private void loadTree() {
        if (editing == null) {
            tree.setRoot(new Node(Node.Kind.OBJECT));
            return;
        }
        Tag value = currentValue(editing);
        Node root = value != null ? Node.fromTag(value) : new Node(Node.Kind.OBJECT);
        TreeView.openAll(root, 2);
        tree.setRoot(root);
        String err = errors.get(editing);
        tree.setStatus(err != null ? err : removed.contains(editing) ? Component.translatable("neo.studio.item.removed").getString() : null, err != null || removed.contains(editing));
    }

    private Tag currentValue(DataComponentType<?> type) {
        Tag t = set.get(type);
        return t != null ? t : defaultValue(type);
    }

    private Tag defaultValue(DataComponentType<?> type) {
        Object v = item.components().get(type);
        return v == null ? null : encode(type, v);
    }

    private static Tag encode(DataComponentType<?> type, Object value) {
        Codec<?> codec = type.codec();
        if (codec == null) return null;
        return encodeUnchecked(codec, value).result().orElse(null);
    }

    @SuppressWarnings("unchecked")
    private static <T> DataResult<Tag> encodeUnchecked(Codec<T> codec, Object value) {
        return codec.encodeStart(Studio.nbtOps(), (T) value);
    }

    private static String decodeError(DataComponentType<?> type, Tag tag) {
        Codec<?> codec = type.codec();
        if (codec == null) return "transient";
        return Studio.error(codec.parse(Studio.nbtOps(), tag));
    }

    /** 新しく足すコンポーネントの最初の値。既定でそれを持つアイテムがあればその値、無ければ空の値のうち読める物。 */
    private Tag template(DataComponentType<?> type) {
        for (Item it : BuiltInRegistries.ITEM) {
            Object v = it.components().get(type);
            if (v != null) {
                Tag t = encode(type, v);
                if (t != null) return t;
            }
        }
        Tag[] tries = {new CompoundTag(), new ListTag(), StringTag.valueOf(""), IntTag.valueOf(1), ByteTag.valueOf(true)};
        for (Tag t : tries) {
            if (decodeError(type, t) == null) return t;
        }
        return new CompoundTag();
    }

    private void treeEdited() {
        if (editing == null) {
            return;
        }
        Tag tag;
        try {
            tag = tree.root().toTag();
        } catch (IllegalArgumentException e) {
            errors.put(editing, e.getMessage());
            tree.setStatus(e.getMessage(), true);
            return;
        }
        String err = decodeError(editing, tag);
        if (err != null) {
            errors.put(editing, err);
            tree.setStatus(err, true);
        } else {
            errors.remove(editing);
            tree.setStatus(Component.translatable("neo.studio.valid").getString(), false);
        }
        removed.remove(editing);
        Tag def = defaultValue(editing);
        if (def != null && def.equals(tag)) {
            set.remove(editing);
        } else {
            set.put(editing, tag);
        }
        rebuildComponents();
        updatePreview();
        changed();
    }

    private void toggleChoosing() {
        choosing = !choosing;
        componentQuery = "";
        rebuildComponents();
        screen.rebuild();
    }

    private void resetComponent() {
        if (editing == null) return;
        set.remove(editing);
        removed.remove(editing);
        errors.remove(editing);
        loadTree();
        rebuildComponents();
        updatePreview();
        changed();
    }

    private void removeComponent() {
        if (editing == null) return;
        set.remove(editing);
        errors.remove(editing);
        if (item.components().has(editing)) {
            removed.add(editing);
        } else {
            editing = null;
        }
        loadTree();
        rebuildComponents();
        updatePreview();
        changed();
    }

    private void rebuildComponents() {
        List<PickList.Entry<DataComponentType<?>>> entries = new ArrayList<>();
        DataComponentMap proto = item.components();
        if (choosing) {
            for (DataComponentType<?> type : BuiltInRegistries.DATA_COMPONENT_TYPE) {
                if (type.isTransient() || proto.has(type) || set.containsKey(type)) continue;
                entries.add(new PickList.Entry<>(type, id(type), null, null));
            }
        } else {
            for (TypedDataComponent<?> tc : proto) {
                DataComponentType<?> type = tc.type();
                if (type.isTransient()) continue;
                int color = errors.containsKey(type) ? 0xFFFF6060 : removed.contains(type) ? 0xFFB05050 : set.containsKey(type) ? 0xFFFFB040 : 0xFFB0B0B0;
                String state = removed.contains(type) ? "neo.studio.item.state.removed" : set.containsKey(type) ? "neo.studio.item.state.changed" : "neo.studio.item.state.default";
                entries.add(new PickList.Entry<>(type, id(type), Component.translatable(state).getString(), null, color));
            }
            for (DataComponentType<?> type : set.keySet()) {
                if (proto.has(type)) continue;
                int color = errors.containsKey(type) ? 0xFFFF6060 : 0xFF60D060;
                entries.add(new PickList.Entry<>(type, id(type), Component.translatable("neo.studio.item.state.added").getString(), null, color));
            }
            entries.sort((p, q) -> p.label().compareTo(q.label()));
        }
        components.setEntries(entries);
        components.filter(componentQuery);
        if (editing != null) components.select(editing);
    }

    private static String id(DataComponentType<?> type) {
        return Studio.shortId(String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type)));
    }

    // ---- 出力 ----

    /** { id, count, components } の形 (ItemStack.CODEC)。 */
    private CompoundTag stackTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("id", BuiltInRegistries.ITEM.getKey(item).toString());
        tag.putInt("count", count);
        CompoundTag comps = new CompoundTag();
        for (Map.Entry<DataComponentType<?>, Tag> e : set.entrySet()) {
            comps.put(String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(e.getKey())), e.getValue());
        }
        for (DataComponentType<?> type : removed) {
            comps.put("!" + BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type), new CompoundTag());
        }
        if (!comps.isEmpty()) tag.put("components", comps);
        return tag;
    }

    /** アイテムの引数の形: id[名前=値,!名前]。 */
    private String itemArgument() {
        StringBuilder sb = new StringBuilder(Studio.shortId(BuiltInRegistries.ITEM.getKey(item).toString()));
        List<String> parts = new ArrayList<>();
        for (Map.Entry<DataComponentType<?>, Tag> e : set.entrySet()) {
            parts.add(id(e.getKey()) + "=" + Node.snbt(e.getValue()));
        }
        for (DataComponentType<?> type : removed) {
            parts.add("!" + id(type));
        }
        if (!parts.isEmpty()) sb.append('[').append(String.join(",", parts)).append(']');
        return sb.toString();
    }

    @Override
    String command() {
        return switch (output) {
            case GIVE -> "give " + target + " " + itemArgument() + (count != 1 ? " " + count : "");
            case ITEM_REPLACE -> "item replace entity " + target + " weapon.mainhand with " + itemArgument() + (count != 1 ? " " + count : "");
            case SUMMON -> "summon item ~ ~ ~ {Item:" + Node.snbt(stackTag()) + "}";
        };
    }

    private void updatePreview() {
        preview = Studio.stackFromTag(stackTag()).result().orElse(new ItemStack(item, count));
    }

    private void loadFromHand() {
        var player = Studio.mc().player;
        if (player == null) return;
        ItemStack stack = player.getMainHandItem();
        if (stack.isEmpty()) {
            screen.notice(Component.translatable("neo.studio.item.empty_hand"));
            return;
        }
        item = stack.getItem();
        count = stack.getCount();
        set.clear();
        removed.clear();
        errors.clear();
        DataComponentPatch.SplitResult split = stack.getComponentsPatch().split();
        for (TypedDataComponent<?> tc : split.added()) {
            Tag t = encode(tc.type(), tc.value());
            if (t != null) set.put(tc.type(), t);
        }
        removed.addAll(split.removed());
        editing = null;
        choosing = false;
        items.select(item);
        tree.setRoot(new Node(Node.Kind.OBJECT));
        rebuildComponents();
        screen.rebuild();
    }

    private void putInHand() {
        DataResult<ItemStack> result = Studio.stackFromTag(stackTag());
        String err = Studio.error(result);
        if (err != null) {
            screen.notice(Component.literal(err));
            return;
        }
        if (Studio.putInHand(result.getOrThrow())) {
            screen.notice(Component.translatable("neo.studio.item.hand.done"));
        }
    }

    private void copyJson() {
        DataResult<ItemStack> stack = Studio.stackFromTag(stackTag());
        stack.flatMap(s -> ItemStack.CODEC.encodeStart(Studio.ops(JsonOps.INSTANCE), s)).result().ifPresentOrElse(json -> {
            Studio.copy(Node.prettyJson(json));
            screen.notice(Component.translatable("neo.studio.copied"));
        }, () -> screen.notice(Component.literal(String.valueOf(Studio.error(stack)))));
    }

    // ---- 描画・入力 ----

    @Override
    void extract(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        items.extract(g, font(), mouseX, mouseY);
        components.extract(g, font(), mouseX, mouseY);
        tree.extract(g, font(), mouseX, mouseY);
        g.item(preview, previewX, previewY);
        g.itemDecorations(font(), preview, previewX, previewY);
        String name = StudioScreen.clip(font(), preview.getHoverName().getString(), compW - 60);
        g.text(font(), name, previewX + 20, previewY + 4, StudioScreen.LABEL, false);
        if (mouseX >= previewX && mouseX < previewX + 16 && mouseY >= previewY && mouseY < previewY + 16) {
            g.setTooltipForNextFrame(font(), preview, mouseX, mouseY);
        }
        String head = editing == null ? Component.translatable(choosing ? "neo.studio.item.choose" : "neo.studio.item.select").getString()
                : id(editing) + (item.components().has(editing) ? "" : "  +");
        g.text(font(), StudioScreen.clip(font(), head, 400), compX + compW + 4, previewY, StudioScreen.LABEL, false);
    }

    @Override
    boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return items.mouseClicked(event, doubleClick) || components.mouseClicked(event, doubleClick) || tree.mouseClicked(event, doubleClick);
    }

    @Override
    boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return items.mouseScrolled(mouseX, mouseY, amount) || components.mouseScrolled(mouseX, mouseY, amount) || tree.mouseScrolled(mouseX, mouseY, amount);
    }
}
