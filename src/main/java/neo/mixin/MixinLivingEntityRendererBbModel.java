package neo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import neo.entitymodel.BbEntityModels;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 名前を付けた生き物を、リソースパックの Blockbench の模型で描く (neo.entitymodel.BbEntityModels)。
 * 注入先は 26.3 のバイトコードで確認した (P-62): LivingEntityRenderer#submit は、体を
 * submitModel(Model, Object, PoseStack, RenderType, int 明るさ, int 赤い光, int 色, UvMapping, int 縁取り) で 1 回描き、
 * そのあと shouldRenderLayers が真なら重ね描き (鎧・手の品など) をする。extractRenderState(LivingEntity, LivingEntityRenderState, float) は
 * 最初に EntityRenderer#extractRenderState を呼ぶので、TAIL では名前がもう写してある。
 */
@Mixin(LivingEntityRenderer.class)
public abstract class MixinLivingEntityRendererBbModel {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
        at = @At("TAIL"), require = 1)
    private void neo$extractBbModel(LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo ci) {
        BbEntityModels.extract(entity, state, partialTick);
    }

    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"),
        require = 1)
    private void neo$submitBbModel(SubmitNodeCollector collector, Model<?> model, Object modelState, PoseStack pose, RenderType renderType,
                                   int light, int overlay, int tint, UvMapping uvMapping, int outline, Operation<Void> original) {
        if (!(modelState instanceof LivingEntityRenderState state) || !BbEntityModels.submit(state, pose, collector, light, overlay, tint)) {
            original.call(collector, model, modelState, pose, renderType, light, overlay, tint, uvMapping, outline);
        }
    }

    @WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;shouldRenderLayers(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)Z"),
        require = 1)
    private boolean neo$hideLayers(LivingEntityRenderer<?, ?, ?> renderer, LivingEntityRenderState state, Operation<Boolean> original) {
        return !BbEntityModels.hidesLayers(state) && original.call(renderer, state);
    }
}
