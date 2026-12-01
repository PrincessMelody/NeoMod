package neo.loading;

import neo.menu.config.ModManagerConfig;

/**
 * 読み込み画面の非表示: 起動時・リソース再読み込み時の赤い読み込み画面 (LoadingOverlay) と、
 * ワールド読み込み画面 (LevelLoadingScreen) の「描画」だけを止める。
 *
 * 描画だけを止める理由 (26.3 の LoadingOverlay をバイトコードで読んで確認):
 *  - 起動時の完了判定 (LoadingOverlay#tick → isReadyToFadeOut) は、extractRenderState の中で設定される fadeInStart を見る。
 *    extractRenderState を丸ごと取り消すと fadeInStart が -1 のままになり、オーバーレイが終わらず起動が止まる。
 *  - 画面を閉じる処理 (Gui#setOverlay(null)) も extractRenderState の末尾にある。
 * そのため、メソッドは取り消さず、中の fill / blit / 進捗バー / 背景色の設定の呼び出しだけを飛ばす。
 *
 * 描かない間の待ち時間 (起動時の最低 1 秒・完了後の 2 秒) も、非表示のときは縮める (MixinLoadingOverlay)。
 *
 * 設定 hide_loading_screen (Mod Menu) が OFF の間は、各フックで設定を 1 回引いて元の処理を呼ぶだけ (バニラと同じ)。
 * Mixin 側 (neo.mixin.MixinLoadingOverlay / MixinLevelLoadingScreen) はここの {@link #isHidden()} を呼ぶだけ。
 */
public final class LoadingScreens {
    private LoadingScreens() {}

    /** 読み込み画面の描画を止めるか。 */
    public static boolean isHidden() {
        return ModManagerConfig.HIDE_LOADING_SCREEN.getValue();
    }
}
