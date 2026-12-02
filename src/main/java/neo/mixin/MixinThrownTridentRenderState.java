package neo.mixin;

import neo.cit.ItemHoldingRenderState;
import net.minecraft.client.renderer.entity.state.ThrownTridentRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** 投げたトライデントの描画用データに、品の見た目の描く準備を持たせる (neo.cit.ThrownItemModels)。 */
@Mixin(ThrownTridentRenderState.class)
public abstract class MixinThrownTridentRenderState implements ItemHoldingRenderState {
    @Unique private final ItemStackRenderState neo$item = new ItemStackRenderState();

    @Unique private String neo$itemKey;

    @Unique @Override public ItemStackRenderState neo$item() { return neo$item; }

    @Unique @Override public String neo$itemKey() { return neo$itemKey; }

    @Unique @Override public void neo$setItemKey(String key) { neo$itemKey = key; }
}
