package neo.studio;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * ブロックのページ。ブロックを選び、状態 (向き・段数など、そのブロックが実際に持つ値だけ) とブロックエンティティの NBT
 * (ゲームが作った既定値つき) を編集して、/setblock・/fill・ブロックを置ける /give を作る。
 * 見ているブロックの状態と実際の NBT (要権限) を読み込み、その場所へ置き直すこともできる。
 */
final class BlockPage extends Page {
    enum Output { SETBLOCK, FILL, GIVE }

    private BlockState state = Blocks.CHEST.defaultBlockState();
    private CompoundTag base = new CompoundTag();
    private boolean hasEntity;
    private String pos = "~ ~ ~";
    private String mode = "replace";
    private Output output = Output.SETBLOCK;
    private BlockPos loadedPos;
    private BlockState loadedState;
    private String query = "";
    private Set<Node> marks = Set.of();

    private final PickList<Block> blocks = new PickList<>(true, this::pickBlock);
    private final TreeView tree = new TreeView(false, this::treeEdited);
    private int headX, headY, headW;

    BlockPage() {
        List<PickList.Entry<Block>> entries = new ArrayList<>();
        for (Block b : BuiltInRegistries.BLOCK) {
            entries.add(new PickList.Entry<>(b, b.getName().getString(), BuiltInRegistries.BLOCK.getKey(b).toString(), new ItemStack(b.asItem())));
        }
        blocks.setEntries(entries);
        blocks.select(state.getBlock());
        loadDefault();
    }

    @Override
    void init(int x, int y, int w, int h) {
        int a = Math.max(120, Math.min(180, w * 26 / 100));
        searchBox(x, y, a, "neo.studio.block.search", query, q -> {
            query = q;
            blocks.filter(q);
        });
        blocks.bounds(x, y + 20, a, h - 20);

        int mx = x + a + 4;
        int mw = Math.max(120, Math.min(170, w * 26 / 100));
        headX = mx;
        headY = y + 4;
        headW = mw;
        // 状態の値 (そのブロックが持つ物だけ)。1 行 1 つ
        int py = y + 16;
        for (Property<?> p : state.getProperties()) {
            if (py + 18 > y + h - 84) break;
            screen.widget(propertyButton(p, mx, py, mw));
            py += 20;
        }
        if (state.getProperties().isEmpty()) {
            py += 2;
        }
        int by = y + h - 82;
        screen.widget(CycleButton.<Output>builder(o -> Component.translatable("neo.studio.block.output." + o.name().toLowerCase(java.util.Locale.ROOT)), output)
                .withValues(Output.values())
                .create(mx, by, mw, 18, Component.translatable("neo.studio.block.output"), (b, o) -> {
                    output = o;
                    changed();
                }));
        EditBox posBox = screen.widget(new EditBox(font(), mx + 1, by + 21, mw - 70, 16, Component.translatable("neo.studio.pos")));
        posBox.setValue(pos);
        posBox.setResponder(s -> {
            pos = s.strip().isEmpty() ? "~ ~ ~" : s.strip();
            changed();
        });
        posBox.setTooltip(Tooltip.create(Component.translatable("neo.studio.block.pos.tip")));
        screen.widget(CycleButton.<String>builder(Component::literal, mode)
                .withValues(List.of("replace", "keep", "destroy", "strict"))
                .displayOnlyValue()
                .create(mx + mw - 66, by + 20, 66, 18, Component.translatable("neo.studio.block.mode"), (b, m) -> {
                    mode = m;
                    changed();
                }));
        int half = (mw - 2) / 2;
        Button load = screen.widget(Button.builder(Component.translatable("neo.studio.block.load"), b -> loadLookedAt()).bounds(mx, by + 40, half, 18).build());
        load.setTooltip(Tooltip.create(Component.translatable("neo.studio.block.load.tip")));
        Button apply = screen.widget(Button.builder(Component.translatable("neo.studio.block.apply"), b -> apply()).bounds(mx + half + 2, by + 40, mw - half - 2, 18).build());
        apply.setTooltip(Tooltip.create(Component.translatable("neo.studio.block.apply.tip")));
        apply.active = loadedPos != null;
        Button give = screen.widget(Button.builder(Component.translatable("neo.studio.block.hand"), b -> putInHand()).bounds(mx, by + 60, mw, 18).build());
        give.active = Studio.isCreative();

        int tx = mx + mw + 4;
        tree.init(screen, tx, y + 10, x + w - tx, h - 10);
        tree.changed = n -> marks.contains(n);
    }

    private <T extends Comparable<T>> CycleButton<T> propertyButton(Property<T> p, int x, int y, int w) {
        return CycleButton.<T>builder(v -> Component.literal(p.getName(v)), state.getValue(p))
                .withValues(p.getPossibleValues())
                .create(x, y, w, 18, Component.literal(p.getName()), (b, v) -> {
                    state = state.setValue(p, v);
                    changed();
                });
    }

    private void pickBlock(Block b) {
        state = b.defaultBlockState();
        loadedPos = null;
        loadedState = null;
        loadDefault();
        screen.rebuild();
    }

    /** ブロックエンティティを実際に作って保存データを取る (世界には置かない)。 */
    private void loadDefault() {
        CompoundTag tag = new CompoundTag();
        hasEntity = state.getBlock() instanceof EntityBlock;
        var level = Studio.mc().level;
        if (hasEntity && level != null) {
            try {
                BlockEntity be = ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state);
                if (be != null) {
                    tag = be.saveWithoutMetadata(level.registryAccess());
                }
            } catch (RuntimeException ignored) {
                // 世界が無いと作れない物は空から始める
            }
        }
        setBase(tag);
    }

    private void setBase(CompoundTag tag) {
        base = tag;
        tree.setRoot(Node.fromTag(tag));
        marks = Set.of();
        tree.setStatus(hasEntity ? null : Component.translatable("neo.studio.block.no_entity").getString(), false);
    }

    private void treeEdited() {
        try {
            marks = Diff.changedNodes(tree.root(), base);
            tree.setStatus(null, false);
        } catch (IllegalArgumentException e) {
            tree.setStatus(e.getMessage(), true);
        }
        changed();
    }

    private CompoundTag edited() {
        try {
            return (CompoundTag) tree.root().toTag();
        } catch (IllegalArgumentException | ClassCastException e) {
            return base;
        }
    }

    /** ブロックの引数: id[状態]{NBT}。状態は既定と違う値だけ。 */
    private String blockArgument() {
        String s = stateArgument();
        CompoundTag d = Diff.diff(edited(), base);
        return s + (hasEntity && !d.isEmpty() ? Node.snbt(d) : "");
    }

    /** id[状態]。状態は既定と違う値だけ。 */
    private String stateArgument() {
        BlockState def = state.getBlock().defaultBlockState();
        List<String> parts = new ArrayList<>();
        for (Property<?> p : state.getProperties()) {
            if (!state.getValue(p).equals(def.getValue(p))) {
                parts.add(p.getName() + "=" + valueName(p));
            }
        }
        String id = Studio.shortId(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        return parts.isEmpty() ? id : id + "[" + String.join(",", parts) + "]";
    }

    private <T extends Comparable<T>> String valueName(Property<T> p) {
        return p.getName(state.getValue(p));
    }

    @Override
    String command() {
        return switch (output) {
            case SETBLOCK -> "setblock " + pos + " " + blockArgument() + (mode.equals("replace") ? "" : " " + mode);
            case FILL -> "fill " + pos + " " + pos + " " + blockArgument() + (mode.equals("strict") ? " strict" : mode.equals("replace") ? "" : " " + mode);
            case GIVE -> "give @s " + giveArgument();
        };
    }

    /** ブロックのアイテム: 状態 (block_state) と NBT (block_entity_data。id が要る) を持たせる。 */
    private String giveArgument() {
        String item = Studio.shortId(BuiltInRegistries.ITEM.getKey(state.getBlock().asItem()).toString());
        List<String> comps = new ArrayList<>();
        BlockState def = state.getBlock().defaultBlockState();
        List<String> props = new ArrayList<>();
        for (Property<?> p : state.getProperties()) {
            if (!state.getValue(p).equals(def.getValue(p))) {
                props.add(p.getName() + ":" + net.minecraft.nbt.StringTag.quoteAndEscape(valueName(p)));
            }
        }
        if (!props.isEmpty()) comps.add("block_state={" + String.join(",", props) + "}");
        CompoundTag d = Diff.diff(edited(), base);
        if (hasEntity && !d.isEmpty()) {
            d.putString("id", String.valueOf(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(
                    ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state).getType())));
            comps.add("block_entity_data=" + Node.snbt(d));
        }
        return item + (comps.isEmpty() ? "" : "[" + String.join(",", comps) + "]");
    }

    private void loadLookedAt() {
        HitResult hit = Studio.mc().hitResult;
        var level = Studio.mc().level;
        var connection = Studio.mc().getConnection();
        if (!(hit instanceof BlockHitResult bh) || hit.getType() != HitResult.Type.BLOCK || level == null || connection == null) {
            screen.notice(Component.translatable("neo.studio.block.no_target"));
            return;
        }
        BlockPos p = bh.getBlockPos();
        state = level.getBlockState(p);
        loadedPos = p;
        loadedState = state;
        pos = p.getX() + " " + p.getY() + " " + p.getZ();
        output = Output.SETBLOCK;
        blocks.select(state.getBlock());
        loadDefault();
        if (hasEntity) {
            screen.notice(Component.translatable("neo.studio.query"));
            connection.getDebugQueryHandler().queryBlockEntityTag(p, tag -> {
                if (tag == null) {
                    screen.notice(Component.translatable("neo.studio.query.failed"));
                    return;
                }
                CompoundTag t = tag.copy();
                for (String k : new String[]{"id", "x", "y", "z"}) t.remove(k);
                setBase(t);
                if (Studio.mc().gui.screen() == screen) {
                    screen.rebuild();
                    screen.notice(Component.translatable("neo.studio.query.done"));
                }
            });
        }
        screen.rebuild();
    }

    private void apply() {
        if (loadedPos == null) return;
        String at = loadedPos.getX() + " " + loadedPos.getY() + " " + loadedPos.getZ();
        CompoundTag d = Diff.diff(edited(), base);
        String cmd;
        if (state != loadedState) {
            // 状態を変えるときは置き直す (中身を保つため NBT は全体を書く)
            cmd = "setblock " + at + " " + stateArgument() + (hasEntity ? Node.snbt(edited()) : "");
        } else if (hasEntity && !d.isEmpty()) {
            cmd = "data merge block " + at + " " + Node.snbt(d);
        } else {
            screen.notice(Component.translatable("neo.studio.no_change"));
            return;
        }
        if (Studio.run(cmd)) {
            base = edited();
            loadedState = state;
            marks = Set.of();
            screen.notice(Component.translatable("neo.studio.sent"));
            changed();
        } else {
            screen.openCommand(cmd);
        }
    }

    private void putInHand() {
        CompoundTag item = new CompoundTag();
        item.putString("id", BuiltInRegistries.ITEM.getKey(state.getBlock().asItem()).toString());
        item.putInt("count", 1);
        CompoundTag comps = new CompoundTag();
        BlockState def = state.getBlock().defaultBlockState();
        CompoundTag props = new CompoundTag();
        for (Property<?> p : state.getProperties()) {
            if (!state.getValue(p).equals(def.getValue(p))) props.putString(p.getName(), valueName(p));
        }
        if (!props.isEmpty()) comps.put("minecraft:block_state", props);
        CompoundTag d = Diff.diff(edited(), base);
        if (hasEntity && !d.isEmpty()) {
            d.putString("id", String.valueOf(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(
                    ((EntityBlock) state.getBlock()).newBlockEntity(BlockPos.ZERO, state).getType())));
            comps.put("minecraft:block_entity_data", d);
        }
        if (!comps.isEmpty()) item.put("components", comps);
        var result = Studio.stackFromTag(item);
        String err = Studio.error(result);
        if (err != null) {
            screen.notice(Component.literal(err));
        } else if (Studio.putInHand(result.getOrThrow())) {
            screen.notice(Component.translatable("neo.studio.item.hand.done"));
        }
    }

    @Override
    void extract(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        blocks.extract(g, font(), mouseX, mouseY);
        tree.extract(g, font(), mouseX, mouseY);
        String head = state.getBlock().getName().getString() + (loadedPos != null ? "  " + loadedPos.toShortString() : "");
        g.text(font(), StudioScreen.clip(font(), head, headW), headX, headY, StudioScreen.LABEL, false);
        if (state.getProperties().isEmpty()) {
            g.text(font(), Component.translatable("neo.studio.block.no_state"), headX, headY + 16, 0xFF707070, false);
        }
        g.text(font(), Component.translatable(hasEntity ? "neo.studio.block.entity" : "neo.studio.block.no_entity_short"),
                headX + headW + 4, headY, StudioScreen.LABEL, false);
    }

    @Override
    boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return blocks.mouseClicked(event, doubleClick) || tree.mouseClicked(event, doubleClick);
    }

    @Override
    boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return blocks.mouseScrolled(mouseX, mouseY, amount) || tree.mouseScrolled(mouseX, mouseY, amount);
    }
}
