package neo.studio;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** 既定の NBT との差 (コマンドには変えた所だけを書く)。 */
final class Diff {
    private Diff() {}

    /** now のうち base と違う所だけ (複合タグは中まで比べる。リスト・配列は丸ごと)。 */
    static CompoundTag diff(CompoundTag now, CompoundTag base) {
        CompoundTag out = new CompoundTag();
        for (String k : now.keySet()) {
            Tag a = now.get(k);
            Tag b = base == null ? null : base.get(k);
            if (b != null && a.equals(b)) {
                continue;
            }
            if (a instanceof CompoundTag ca && b instanceof CompoundTag cb) {
                CompoundTag d = diff(ca, cb);
                if (!d.isEmpty()) {
                    out.put(k, d);
                }
            } else {
                out.put(k, a.copy());
            }
        }
        return out;
    }

    /** 木の中で既定と違う要素 (印を付ける)。 */
    static Set<Node> changedNodes(Node root, Tag base) {
        Set<Node> out = Collections.newSetFromMap(new IdentityHashMap<>());
        mark(root, base, out);
        return out;
    }

    private static boolean mark(Node n, Tag base, Set<Node> out) {
        boolean changed;
        if (base == null) {
            markAll(n, out);
            return true;
        }
        if (n.kind == Node.Kind.OBJECT && base instanceof CompoundTag cb) {
            changed = false;
            for (Node c : n.children) {
                changed |= mark(c, cb.get(c.key), out);
            }
        } else {
            try {
                changed = !n.toTag().equals(base);
            } catch (IllegalArgumentException e) {
                changed = true;
            }
            if (changed) {
                markAll(n, out);
            }
        }
        if (changed) {
            out.add(n);
        }
        return changed;
    }

    private static void markAll(Node n, Set<Node> out) {
        out.add(n);
        for (Node c : n.children) {
            markAll(c, out);
        }
    }
}
