package neo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import neo.cit.ItemHoldingRenderState;
import neo.cit.ThrownItemModels;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownTridentRenderer;
import net.minecraft.client.renderer.entity.state.ThrownTridentRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 投げたトライデントを、名前で指定した品の見た目で描く (neo.cit.ThrownItemModels)。
 * 注入先は 26.3 のバイトコードで確認した: submit の中で、光る時は submitModel(Model, Object, PoseStack, RenderType, int, int, int)、
 * 光らない時は submitModel(Model, Object, PoseStack, Identifier, int, int, int) を 1 回ずつ呼ぶ (P-62)。
 */
@Mixin(ThrownTridentRenderer.class)
public abstract class MixinThrownTridentRenderer {
    @Unique private ItemModelResolver neo$resolver;

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void neo$init(EntityRendererProvider.Context context, CallbackInfo ci) {
        neo$resolver = context.getItemModelResolver();
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/projectile/arrow/ThrownTrident;Lnet/minecraft/client/renderer/entity/state/ThrownTridentRenderState;F)V",
        at = @At("TAIL"), require = 1)
    private void neo$extract(ThrownTrident entity, ThrownTridentRenderState state, float partialTick, CallbackInfo ci) {
        ThrownItemModels.extract(entity, ((ItemHoldingRenderState) state).neo$item(), neo$resolver);
    }

    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/ThrownTridentRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;III)V"),
        require = 1)
    private void neo$submitFoil(SubmitNodeCollector collector, Model<?> model, Object modelState, PoseStack pose, RenderType renderType,
                                int light, int overlay, int outline, Operation<Void> original, @Local(argsOnly = true) ThrownTridentRenderState state) {
        if (!ThrownItemModels.submit(((ItemHoldingRenderState) state).neo$item(), pose, collector, light, outline)) {
            original.call(collector, model, modelState, pose, renderType, light, overlay, outline);
        }
    }

    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/ThrownTridentRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/resources/Identifier;III)V"),
        require = 1)
    private void neo$submit(SubmitNodeCollector collector, Model<?> model, Object modelState, PoseStack pose, Identifier texture,
                            int light, int overlay, int outline, Operation<Void> original, @Local(argsOnly = true) ThrownTridentRenderState state) {
        if (!ThrownItemModels.submit(((ItemHoldingRenderState) state).neo$item(), pose, collector, light, outline)) {
            original.call(collector, model, modelState, pose, texture, light, overlay, outline);
        }
    }
}
