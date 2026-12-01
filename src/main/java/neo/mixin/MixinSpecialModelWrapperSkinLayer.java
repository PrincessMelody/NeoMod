package neo.mixin;

import neo.skinlayers.SkinLayers;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.SpecialModelWrapper;
import net.minecraft.client.renderer.special.PlayerHeadSpecialRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 3D スキンレイヤー (頭アイテム): インベントリの絵は、見た目の識別 (model identity) が同じなら描き直されずに使い回される (GuiItemAtlas)。
 * 設定の ON・OFF を頭アイテムの識別に入れ、切り替えたらすぐ描き直されるようにする (入れないと再起動まで前の見た目のまま)。
 */
@Mixin(SpecialModelWrapper.class)
public abstract class MixinSpecialModelWrapperSkinLayer {
    @Shadow @Final private SpecialModelRenderer<?> specialRenderer;

    @Inject(method = "update", at = @At("HEAD"), require = 1)
    private void neo$identity(ItemStackRenderState state, ItemStack stack, ItemModelResolver resolver, ItemDisplayContext context,
            ClientLevel level, ItemOwner owner, int seed, CallbackInfo ci) {
        if (specialRenderer instanceof PlayerHeadSpecialRenderer) {
            state.appendModelIdentityElement(SkinLayers.enabled() ? Boolean.TRUE : Boolean.FALSE);
        }
    }
}
