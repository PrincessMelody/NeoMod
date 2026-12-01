package neo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import neo.map.HeldMapView;
import net.minecraft.client.renderer.MapRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.MapRenderState;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * ワールドマップ: 手持ちの地図の「中身の画像」だけを差し替える。バニラは 1 枚のテクスチャを 0〜128 の四角に貼るが、
 * この地図はその四角を描かず、窓に重なる保存済みの地図 (1 枚ずつのテクスチャ) を並べて貼る (HeldMapView.submitTiles)。
 * 装飾・紙の枠・両腕はバニラのまま。
 */
@Mixin(MapRenderer.class)
public abstract class MixinMapRenderer {
    private static final String RENDER =
        "render(Lnet/minecraft/client/renderer/state/MapRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ZI)V";

    @Inject(method = "extractRenderState(Lnet/minecraft/world/level/saveddata/maps/MapId;Lnet/minecraft/world/level/saveddata/maps/MapItemSavedData;Lnet/minecraft/client/renderer/state/MapRenderState;)V",
        at = @At("TAIL"), require = 1)
    private void neo$heldMapTexture(MapId mapId, MapItemSavedData mapData, MapRenderState state, CallbackInfo ci) {
        HeldMapView.overrideTexture(mapId, state);
    }

    @Inject(method = RENDER, at = @At("HEAD"), require = 1)
    private void neo$tiles(MapRenderState state, PoseStack poseStack, SubmitNodeCollector collector, boolean frame, int light, CallbackInfo ci) {
        if (HeldMapView.isOurs(state)) {
            HeldMapView.submitTiles(poseStack, collector, light);
        }
    }

    /** この地図では、バニラの 1 枚の四角 (render の最初の submitCustomGeometry) を描かない。 */
    @WrapOperation(method = RENDER, at = @At(value = "INVOKE", ordinal = 0,
        target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitCustomGeometry(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;Lnet/minecraft/client/renderer/SubmitNodeCollector$CustomGeometryRenderer;)V"),
        require = 1)
    private void neo$skipBackground(SubmitNodeCollector collector, PoseStack poseStack, RenderType type,
                                    SubmitNodeCollector.CustomGeometryRenderer renderer, Operation<Void> original, MapRenderState state) {
        if (!HeldMapView.isOurs(state)) {
            original.call(collector, poseStack, type, renderer);
        }
    }
}
