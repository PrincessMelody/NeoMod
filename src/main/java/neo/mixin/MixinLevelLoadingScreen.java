package neo.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import neo.loading.LoadingScreens;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.progress.ChunkLoadStatusView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 読み込み画面の非表示 (ワールド読み込み画面)。
 * 画面を閉じる処理は tick (LevelLoadTracker#isLevelReady) にあり、描画とは独立している。
 * 背景は描画だけなので取り消し、前面は extractRenderState の中の描画の呼び出しだけを飛ばす
 * (extractRenderState の先頭にある読み上げ (triggerImmediateNarration) は残す)。
 * 画面そのものは残るので、読み込み中の操作は通らない。
 */
@Mixin(LevelLoadingScreen.class)
public abstract class MixinLevelLoadingScreen {
    private static final String RENDER = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V";

    /** 背景 (パノラマ・ぼかし・ネザーポータルの絵)。 */
    @Inject(
        method = "extractBackground(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void neo$skipBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (LoadingScreens.isHidden()) {
            ci.cancel();
        }
    }

    /** チャンクの読み込み状況のマップ。 */
    @WrapOperation(
        method = RENDER,
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/LevelLoadingScreen;extractChunksForRendering(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIILnet/minecraft/server/level/progress/ChunkLoadStatusView;)V"
        ),
        require = 1
    )
    private void neo$skipChunks(
            GuiGraphicsExtractor graphics, int x, int y, int width, int height, ChunkLoadStatusView status, Operation<Void> original) {
        if (!LoadingScreens.isHidden()) {
            original.call(graphics, x, y, width, height, status);
        }
    }

    /** 「地形を読み込み中」などの文字。 */
    @WrapOperation(
        method = RENDER,
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;centeredText(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"
        ),
        require = 1
    )
    private void neo$skipText(
            GuiGraphicsExtractor graphics, Font font, Component text, int x, int y, int color, Operation<Void> original) {
        if (!LoadingScreens.isHidden()) {
            original.call(graphics, font, text, x, y, color);
        }
    }

    /** 進捗バー。 */
    @WrapOperation(
        method = RENDER,
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/LevelLoadingScreen;drawProgressBar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIIF)V"
        ),
        require = 1
    )
    private void neo$skipProgressBar(
            LevelLoadingScreen screen, GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, float progress, Operation<Void> original) {
        if (!LoadingScreens.isHidden()) {
            original.call(screen, graphics, x0, y0, x1, y1, progress);
        }
    }
}
