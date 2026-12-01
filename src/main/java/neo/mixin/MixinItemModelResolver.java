package neo.mixin;

import neo.cit.CustomItemTextures;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** アイテムを描く時のモデルの名前を、カスタムアイテムテクスチャの条件で差し替える。 */
@Mixin(ItemModelResolver.class)
public abstract class MixinItemModelResolver {
    @ModifyVariable(method = "appendItemLayers", at = @At("STORE"), ordinal = 0, require = 1)
    private Identifier neo$customItemModel(Identifier model, ItemStackRenderState state, ItemStack stack, ItemDisplayContext context, Level level, ItemOwner owner, int seed) {
        return CustomItemTextures.modelFor(stack, model);
    }
}
