package neo.mixin;

import java.util.List;

import neo.cit.CustomItemTextures;
import neo.entitymodel.BbEntityModels;
import neo.entitytex.RandomEntityTextures;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** リソースの再読み込みで、ランダムエンティティの設定の覚え書きと読んだ生き物の模型を捨て、カスタムアイテムテクスチャのパックを足す。 */
@Mixin(ReloadableResourceManager.class)
public abstract class MixinReloadableResourceManager {
    @Inject(method = "createReload", at = @At("HEAD"), require = 1)
    private void neo$clearRandomTextures(CallbackInfoReturnable<?> cir) {
        RandomEntityTextures.clear();
        BbEntityModels.clear();
    }

    @ModifyVariable(method = "createReload", at = @At("HEAD"), argsOnly = true, require = 1)
    private List<PackResources> neo$addCustomItemTextures(List<PackResources> packs) {
        return CustomItemTextures.withGeneratedPack(packs);
    }
}
