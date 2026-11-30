package neo.fabric;

import neo.interpolation.InterpolationMode;
import neo.interpolation.SwitchableInterpolationHandler;
import neo.menu.config.ModManagerConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

public final class InterpolationRuntime {

    private static boolean initialized = false;

    private InterpolationRuntime() {
    }

    public static void init() {
        if (initialized) {
            return;
        }

        initialized = true;

        ModManagerConfig.ENTITY_INTERPOLATION.onChange(
            InterpolationRuntime::apply
        );
    }

    private static void apply(InterpolationMode mode) {
        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null) {
            return;
        }

        for (Entity entity :
                minecraft.level.entitiesForRendering()) {

            if (entity.getInterpolation()
                    instanceof SwitchableInterpolationHandler handler) {

                handler.setInterpolationMode(mode);
            }
        }
    }
}
