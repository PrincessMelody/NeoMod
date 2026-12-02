package neo.cit;

import net.minecraft.client.renderer.item.ItemStackRenderState;

/** 描画用データに持たせる、品の見た目の描く準備 (neo.mixin.MixinThrownTridentRenderState。ThrownItemModels が使う)。 */
public interface ItemHoldingRenderState {
    ItemStackRenderState neo$item();

    /** neo$item を作った時の「個体の ID と見た目の名前」。同じなら作り直さない (ThrownItemModels)。 */
    String neo$itemKey();

    void neo$setItemKey(String key);
}
