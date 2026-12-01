package neo.cit;

import com.mojang.blaze3d.vertex.PoseStack;
import neo.menu.config.ModManagerConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.MissingItemModel;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 投げたトライデントを、名前で指定した品の見た目 (item_model) で描く。
 * <p>
 * 投げたトライデントの品 (pickupItemStack) はクライアントへ送られないので、どの品かは名前で伝える:
 * データパックなどが、投げたトライデントの名前 (CustomName) を品の見た目の名前 (例 {@code tw:f1_copper_spear}) にする。
 * 生き物でないエンティティは名前を見せる設定が無ければ名札を描かないので、名前は見えない。
 * <p>
 * 名前が無い・見た目の名前でない・その見た目が無い時は、今までどおりトライデントで描く (バニラと同じ)。
 * 機能のスイッチは「カスタムアイテムテクスチャ互換」(custom_item_textures) と共通。
 * <p>
 * 位置合わせ (26.3 のバイトコードで確認): ThrownTridentRenderer は向きを回したあと TridentModel をそのまま (1/16 ブロック) 描く。
 * 品の見た目は、表示の場所 NONE (向きの設定なし) だと ItemTransform.apply が中心へ -0.5 ずらし、そのあと定義の transformation
 * (トライデントの定義は scale 1,-1,-1) を掛ける。そこで先に scale(1,-1,-1)・translate(0.5,0.5,0.5) を掛けて打ち消し、
 * 品の見た目のモデルを、TridentModel と同じ座標 (柄は y 2〜27、穂先は y の小さい側) で描けるようにする。
 */
public final class ThrownItemModels {
    private ThrownItemModels() {}

    /** 描く前の準備 (neo.mixin.MixinThrownTridentRenderer)。使わない時は out を空にする。 */
    public static void extract(Entity entity, ItemStackRenderState out, ItemModelResolver resolver) {
        out.clear();
        if (resolver == null || !ModManagerConfig.CUSTOM_ITEM_TEXTURES.getValue()) return;
        Component name = entity.getCustomName();
        if (name == null) return;
        Identifier id = Identifier.tryParse(name.getString());
        if (id == null) return;
        if (Minecraft.getInstance().getModelManager().getItemModel(id) instanceof MissingItemModel) return;
        ItemStack stack = new ItemStack(Items.TRIDENT);
        stack.set(DataComponents.ITEM_MODEL, id);
        resolver.updateForNonLiving(out, stack, ItemDisplayContext.NONE, entity);
    }

    /** トライデントの形の代わりに品の見た目を描く。描いたら true (元のトライデントは描かない)。 */
    public static boolean submit(ItemStackRenderState item, PoseStack pose, SubmitNodeCollector collector, int light, int outline) {
        if (item.isEmpty()) return false;
        pose.pushPose();
        pose.scale(1.0F, -1.0F, -1.0F);
        pose.translate(0.5F, 0.5F, 0.5F);
        item.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, outline);
        pose.popPose();
        return true;
    }
}
