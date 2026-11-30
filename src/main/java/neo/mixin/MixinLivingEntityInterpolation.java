package neo.mixin;

import neo.interpolation.SwitchableInterpolationHandler;
import neo.menu.config.ModManagerConfig;

import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
public abstract class MixinLivingEntityInterpolation {

    @Inject(
        method = "createInterpolationHandler",
        at = @At("RETURN"),
        cancellable = true,
        require = 1
    )
    private void neo$createInterpolationHandler(
            CallbackInfoReturnable<InterpolationHandler> cir
    ) {
        LivingEntity entity =
            (LivingEntity) (Object) this;

        if (entity.level().isClientSide()) {
            cir.setReturnValue(
                new SwitchableInterpolationHandler(
                    entity,
                    cir.getReturnValue(),
                    ModManagerConfig.ENTITY_INTERPOLATION.getValue()
                )
            );
        }
    }
}
