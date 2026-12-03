package neo.mixin;

import java.util.UUID;

import neo.entitymodel.BbEntityModels;
import neo.entitymodel.ModelRenderState;
import neo.entitytex.NamedRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** 描画用データに、エンティティの名前と個体の ID (neo.entitytex.RandomEntityTextures が絵を選ぶのに使う) と、Blockbench の模型の形 (neo.entitymodel.BbEntityModels) を持たせる。 */
@Mixin(EntityRenderState.class)
public abstract class MixinEntityRenderState implements NamedRenderState, ModelRenderState {
    @Unique private BbEntityModels.Pose neo$bbPose;
    @Unique private String neo$customName;
    @Unique private UUID neo$entityId;

    @Unique @Override public String neo$customName() { return neo$customName; }

    @Unique @Override public UUID neo$entityId() { return neo$entityId; }

    @Unique @Override public void neo$setEntity(String customName, UUID entityId) {
        this.neo$customName = customName;
        this.neo$entityId = entityId;
    }

    @Unique @Override public BbEntityModels.Pose neo$bbPose() { return neo$bbPose; }

    @Unique @Override public void neo$setBbPose(BbEntityModels.Pose pose) { this.neo$bbPose = pose; }
}
