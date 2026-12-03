package neo.entitymodel;

/** 描画用データに、Blockbench の模型の形 (BbEntityModels.Pose) を持たせる (neo.mixin.MixinEntityRenderState が実装する)。 */
public interface ModelRenderState {
    BbEntityModels.Pose neo$bbPose();

    void neo$setBbPose(BbEntityModels.Pose pose);
}
