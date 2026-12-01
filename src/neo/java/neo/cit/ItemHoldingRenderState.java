package neo.cit;

import net.minecraft.client.renderer.item.ItemStackRenderState;

/** 描画用データに持たせる、品の見た目の描く準備 (neo.mixin.MixinThrownTridentRenderState。ThrownItemModels が使う)。 */
public interface ItemHoldingRenderState {
    ItemStackRenderState neo$item();
}
