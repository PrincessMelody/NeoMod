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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * エンティティのページ。種類を選ぶと、ゲームが実際に作ったエンティティの保存データ (全項目と既定値) を木で出す。
 * 変えた所だけを /summon の NBT に書く。見ているエンティティの実際のデータを読み込み (要権限。バニラの F3+I と同じ問い合わせ)、
 * /data merge で反映することもできる。
 */
final class EntityPage extends Page {
    enum Output { SUMMON, SUMMON_FULL, DATA_MERGE }

    /** /summon に書かない項目 (位置は引数で決まり、UUID は重複すると召喚に失敗する)。 */
    private static final Set<String> VOLATILE = Set.of("UUID", "Pos");

    private EntityType<?> type = net.minecraft.world.entity.EntityTypes.ZOMBIE;
    private CompoundTag base = new CompoundTag();
    private String pos = "~ ~ ~";
    private Output output = Output.SUMMON;
    /** 世界から読み込んだエンティティ (/data merge の対象)。 */
    private String loadedUuid;
    private String query = "";
    private Set<Node> marks = Set.of();

    private final PickList<EntityType<?>> types = new PickList<>(true, this::pickType);
    private final TreeView tree = new TreeView(false, this::treeEdited);
    private int headX, headY, headW;

    EntityPage() {
        List<PickList.Entry<EntityType<?>>> entries = new ArrayList<>();
        for (EntityType<?> t : BuiltInRegistries.ENTITY_TYPE) {
            if (!t.canSummon()) continue;
            ItemStack icon = SpawnEggItem.byId(t).map(h -> new ItemStack(h)).orElse(new ItemStack(Items.BARRIER));
            entries.add(new PickList.Entry<>(t, Component.translatable(t.getDescriptionId()).getString(),
                    BuiltInRegistries.ENTITY_TYPE.getKey(t).toString(), icon));
        }
        types.setEntries(entries);
        types.select(type);
        loadDefault();
    }

    @Override
    void init(int x, int y, int w, int h) {
        int a = Math.max(120, Math.min(180, w * 28 / 100));
        searchBox(x, y, a, "neo.studio.entity.search", query, q -> {
            query = q;
            types.filter(q);
        });
        types.bounds(x, y + 20, a, h - 20);

        int rx = x + a + 4, rw = w - a - 4;
        headX = rx;
        headY = y + 4;
        int bx = rx + rw;
        // 右から: 反映 / 読み込み / 出力の形 / 位置
        int bw = Math.min(96, rw / 5);
        Button apply = screen.widget(Button.builder(Component.translatable("neo.studio.entity.apply"), b -> apply()).bounds(bx - bw, y, bw, 18).build());
        apply.setTooltip(Tooltip.create(Component.translatable("neo.studio.entity.apply.tip")));
        apply.active = loadedUuid != null;
        Button load = screen.widget(Button.builder(Component.translatable("neo.studio.entity.load"), b -> loadLookedAt()).bounds(bx - bw * 2 - 2, y, bw, 18).build());
        load.setTooltip(Tooltip.create(Component.translatable("neo.studio.entity.load.tip")));
        int cw = Math.min(110, rw / 4);
        screen.widget(CycleButton.<Output>builder(o -> Component.translatable("neo.studio.entity.output." + o.name().toLowerCase(java.util.Locale.ROOT)), output)
                .withValues(Output.values())
                .displayOnlyValue()
                .create(bx - bw * 2 - cw - 4, y, cw, 18, Component.translatable("neo.studio.entity.output"), (b, o) -> {
                    output = o;
                    changed();
                }));
        EditBox posBox = screen.widget(new EditBox(font(), bx - bw * 2 - cw - 72, y + 1, 64, 16, Component.translatable("neo.studio.pos")));
        posBox.setValue(pos);
        posBox.setResponder(s -> {
            pos = s.strip().isEmpty() ? "~ ~ ~" : s.strip();
            changed();
        });
        posBox.setTooltip(Tooltip.create(Component.translatable("neo.studio.pos")));
        headW = rw - (bw * 2 + cw + 76);
        tree.init(screen, rx, y + 22, rw, h - 22);
        tree.changed = n -> marks.contains(n);
    }

    private void pickType(EntityType<?> t) {
        type = t;
        loadedUuid = null;
        loadDefault();
        screen.rebuild();
    }

    /** ゲームでその種類を実際に作り (世界には足さない)、保存データを取る。 */
    private void loadDefault() {
        CompoundTag tag = new CompoundTag();
        var level = Studio.mc().level;
        if (level != null) {
            try {
                Entity e = type.create(level, EntitySpawnReason.COMMAND);
                if (e != null) {
                    TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
                    e.saveWithoutId(out);
                    tag = out.buildResult();
                    e.discard();
                }
            } catch (RuntimeException ignored) {
                // クライアント側では作れない種類 (サーバー専用の処理を持つもの) は空から始める
            }
        }
        setBase(tag);
    }

    private void setBase(CompoundTag tag) {
        base = tag;
        Node root = Node.fromTag(tag);
        tree.setRoot(root);
        marks = Set.of();
        tree.setStatus(tag.isEmpty() ? Component.translatable("neo.studio.entity.no_default").getString() : null, false);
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

    @Override
    String command() {
        CompoundTag now = edited();
        String id = Studio.shortId(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
        return switch (output) {
            case SUMMON -> {
                CompoundTag d = Diff.diff(now, base);
                VOLATILE.forEach(d::remove);
                yield "summon " + id + " " + pos + (d.isEmpty() ? "" : " " + Node.snbt(d));
            }
            case SUMMON_FULL -> {
                CompoundTag full = now.copy();
                VOLATILE.forEach(full::remove);
                yield "summon " + id + " " + pos + " " + Node.snbt(full);
            }
            case DATA_MERGE -> {
                CompoundTag d = Diff.diff(now, base);
                VOLATILE.forEach(d::remove);
                String target = loadedUuid != null ? loadedUuid : "@e[type=" + id + ",limit=1,sort=nearest]";
                yield "data merge entity " + target + " " + Node.snbt(d);
            }
        };
    }

    private void loadLookedAt() {
        HitResult hit = Studio.mc().hitResult;
        var connection = Studio.mc().getConnection();
        if (!(hit instanceof EntityHitResult eh) || connection == null) {
            screen.notice(Component.translatable("neo.studio.entity.no_target"));
            return;
        }
        Entity e = eh.getEntity();
        screen.notice(Component.translatable("neo.studio.query"));
        connection.getDebugQueryHandler().queryEntityTag(e.getId(), tag -> {
            if (tag == null) {
                screen.notice(Component.translatable("neo.studio.query.failed"));
                return;
            }
            type = e.getType();
            loadedUuid = e.getStringUUID();
            output = Output.DATA_MERGE;
            types.select(type);
            setBase(tag);
            if (Studio.mc().gui.screen() == screen) {
                screen.rebuild();
                screen.notice(Component.translatable("neo.studio.query.done"));
            }
        });
    }

    private void apply() {
        if (loadedUuid == null) return;
        CompoundTag d = Diff.diff(edited(), base);
        VOLATILE.forEach(d::remove);
        if (d.isEmpty()) {
            screen.notice(Component.translatable("neo.studio.no_change"));
            return;
        }
        String cmd = "data merge entity " + loadedUuid + " " + Node.snbt(d);
        if (Studio.run(cmd)) {
            base = edited();
            marks = Set.of();
            screen.notice(Component.translatable("neo.studio.sent"));
            changed();
        } else {
            screen.openCommand(cmd);
        }
    }

    @Override
    void extract(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        types.extract(g, font(), mouseX, mouseY);
        tree.extract(g, font(), mouseX, mouseY);
        String head = Component.translatable(type.getDescriptionId()).getString() + (loadedUuid != null ? "  " + loadedUuid : "");
        g.text(font(), StudioScreen.clip(font(), head, headW), headX, headY, StudioScreen.LABEL, false);
    }

    @Override
    boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return types.mouseClicked(event, doubleClick) || tree.mouseClicked(event, doubleClick);
    }

    @Override
    boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        return types.mouseScrolled(mouseX, mouseY, amount) || tree.mouseScrolled(mouseX, mouseY, amount);
    }
}
