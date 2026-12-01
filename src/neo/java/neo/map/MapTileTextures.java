package neo.map;

import com.mojang.blaze3d.platform.NativeImage;
import neo.util.NeoAssets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.MapColor;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * ワールドマップ: 保存してある地図 (MapStore の 1 枚 = 128x128) ごとに 1 枚のテクスチャを持ち、地図の中身が変わった時だけ送り直す
 * (バニラの MapTextureManager と同じ考え方。FTB Chunks も区画ごとのテクスチャ)。地図を動かしても送り直さず、貼る位置をずらすだけ。
 * 描画のスレッドだけが触る。
 */
final class MapTileTextures {
    /** 持っておくテクスチャの枚数の目安 (1 枚 64KB)。超えたら、このフレームで使わなかった物から捨てる。 */
    private static final int KEEP = 96;
    /** 地図の色 (packed id 0〜255) → ABGR。 */
    private static final int[] PALETTE = new int[256];
    private static final Map<MapStore.MapRef, Entry> ENTRIES = new IdentityHashMap<>();
    private static int nextId;
    private static long frame;

    static {
        for (int i = 0; i < PALETTE.length; i++) {
            PALETTE[i] = MapColor.getColorFromPackedId((byte) i);
        }
    }

    private static final class Entry {
        final DynamicTexture texture;
        final Identifier id;
        int revision = -1;
        long lastUsed;

        Entry(DynamicTexture texture, Identifier id) {
            this.texture = texture;
            this.id = id;
        }
    }

    private MapTileTextures() {}

    /** フレームの始めに呼ぶ (使ったかの印の基準)。 */
    static void beginFrame() {
        frame++;
    }

    /** その地図のテクスチャ。無ければ作り、地図の中身が変わっていれば送り直す。 */
    static Identifier textureOf(MapStore.MapRef tile) {
        Entry entry = ENTRIES.get(tile);
        if (entry == null) {
            Identifier id = Identifier.fromNamespaceAndPath(NeoAssets.NAMESPACE, "map/tile/" + nextId++);
            entry = new Entry(new DynamicTexture(() -> "NeoMod map tile", MapStore.SIZE, MapStore.SIZE, true), id);
            Minecraft.getInstance().getTextureManager().register(id, entry.texture);
            ENTRIES.put(tile, entry);
        }

        entry.lastUsed = frame;
        if (entry.revision != tile.revision) {
            entry.revision = tile.revision;
            NativeImage pixels = entry.texture.getPixels();
            byte[] colors = tile.data.colors;
            for (int z = 0; z < MapStore.SIZE; z++) {
                int row = z * MapStore.SIZE;
                for (int x = 0; x < MapStore.SIZE; x++) {
                    pixels.setPixel(x, z, PALETTE[colors[row + x] & 0xFF]);
                }
            }

            entry.texture.upload();
        }

        return entry.id;
    }

    /** フレームの終わりに呼ぶ: 枚数が多すぎれば、このフレームで使わなかった物を捨てる。 */
    static void trim() {
        if (ENTRIES.size() <= KEEP) {
            return;
        }

        Iterator<Entry> it = ENTRIES.values().iterator();
        while (it.hasNext()) {
            Entry entry = it.next();
            if (entry.lastUsed != frame) {
                Minecraft.getInstance().getTextureManager().release(entry.id);
                it.remove();
            }
        }
    }

    /** 全部捨てる (地図を閉じた・ディメンションが変わった)。 */
    static void clear() {
        for (Entry entry : ENTRIES.values()) {
            Minecraft.getInstance().getTextureManager().release(entry.id);
        }

        ENTRIES.clear();
    }
}
