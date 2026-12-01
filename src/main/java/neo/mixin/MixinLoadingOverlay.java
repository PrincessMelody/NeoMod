package neo.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import neo.loading.LoadingScreens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 読み込み画面の非表示 (起動・リソース再読み込みの LoadingOverlay)。
 * extractRenderState は取り消さない (完了判定に使う fadeInStart と Gui#setOverlay(null) がこの中にある)。
 * 描画の呼び出し (背景の fill 2 か所・ロゴの blit 2 か所・進捗バー・背景色の設定) だけを飛ばす。
 * 描かない間の待ち時間も縮める: 起動時の最低 1 秒の待ち (isReadyToFadeOut) と、読み込み完了後の 2 秒 (不透明 1 秒 + フェード 1 秒) は、
 * 非表示のときは何も見えない待ちになるので、読み込みが終わったらすぐオーバーレイを外す。
 */
@Mixin(LoadingOverlay.class)
public abstract class MixinLoadingOverlay {
    private static final String RENDER = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V";

    @Shadow
    @Final
    private Minecraft minecraft;
    @Shadow
    private long fadeOutStart;

    /** 起動時の「読み込みが終わっていても最低 1 秒待つ」(fadeInStart から 1000ms) を、非表示のときは待たない。 */
    @ModifyReturnValue(method = "isReadyToFadeOut()Z", at = @At("RETURN"), require = 1)
    private boolean neo$noMinimumWait(boolean ready) {
        return ready || LoadingScreens.isHidden();
    }

    /**
     * 読み込みが終わった (tick が onFinish を呼んで fadeOutStart を設定した) ら、フェードアウトを待たずにオーバーレイを外す。
     * 外すのはバニラが extractRenderState の末尾でやる Gui#setOverlay(null) と同じ呼び出し (フィールドを null にするだけ)。
     * 完了処理 (onFinish・画面の init) は tick の中で済んでいる。
     */
    @Inject(method = "tick()V", at = @At("RETURN"), require = 1)
    private void neo$removeAfterFinish(CallbackInfo ci) {
        if (this.fadeOutStart > -1L && LoadingScreens.isHidden()) {
            this.minecraft.gui.setOverlay(null);
        }
    }

    /** 背景の塗りつぶし (フェードの 2 か所)。 */
    @WrapOperation(
        method = RENDER,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V"),
        require = 2
    )
    private void neo$skipFill(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, int color, Operation<Void> original) {
        if (!LoadingScreens.isHidden()) {
            original.call(graphics, x0, y0, x1, y1, color);
        }
    }

    /** Mojang ロゴ (2 枚)。 */
    @WrapOperation(
        method = RENDER,
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIFFIIIIIII)V"
        ),
        require = 2
    )
    private void neo$skipLogo(
            GuiGraphicsExtractor graphics, RenderPipeline pipeline, Identifier texture, int x, int y, float u, float v,
            int width, int height, int regionWidth, int regionHeight, int textureWidth, int textureHeight, int color,
            Operation<Void> original) {
        if (!LoadingScreens.isHidden()) {
            original.call(graphics, pipeline, texture, x, y, u, v, width, height, regionWidth, regionHeight, textureWidth, textureHeight, color);
        }
    }

    /** 進捗バー。 */
    @WrapOperation(
        method = RENDER,
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/LoadingOverlay;extractProgressBar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIIF)V"
        ),
        require = 1
    )
    private void neo$skipProgressBar(
            LoadingOverlay overlay, GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1, float fade, Operation<Void> original) {
        if (!LoadingScreens.isHidden()) {
            original.call(overlay, graphics, x0, y0, x1, y1, fade);
        }
    }

    /** 画面全体の背景色 (赤)。飛ばすと、バニラが毎フレーム 0 に戻す値 (黒) のままになる。 */
    @WrapOperation(
        method = RENDER,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/util/ARGB;setVector4fFromARGB32(Lorg/joml/Vector4f;I)Lorg/joml/Vector4f;"),
        require = 1
    )
    private Vector4f neo$skipClearColor(Vector4f vector, int color, Operation<Vector4f> original) {
        return LoadingScreens.isHidden() ? vector : original.call(vector, color);
    }
}
