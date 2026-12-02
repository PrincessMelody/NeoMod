package neo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import neo.entitytex.RandomEntityTextures;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * 矢 (ふつうの矢・効果付きの矢・光の矢) の絵を、ランダムエンティティのルールで差し替える (neo.entitytex.RandomEntityTextures)。
 * 矢は生き物ではないので {@link MixinLivingEntityRendererRandomTexture} が効かない。名前と個体の ID は
 * {@link MixinEntityRendererRandomTexture} が全部のエンティティで写している。
 * 注入先は 26.3 のバイトコードで確認した: ArrowRenderer#submit(ArrowRenderState, …) の中で getTextureLocation を 1 回呼ぶ (P-62)。
 */
@Mixin(ArrowRenderer.class)
public abstract class MixinArrowRendererRandomTexture {
    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/ArrowRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/ArrowRenderer;getTextureLocation(Lnet/minecraft/client/renderer/entity/state/ArrowRenderState;)Lnet/minecraft/resources/Identifier;"),
        require = 1)
    private Identifier neo$randomTexture(ArrowRenderer<?, ?> renderer, ArrowRenderState state, Operation<Identifier> original) {
        return RandomEntityTextures.choose(original.call(renderer, state), state);
    }
}
