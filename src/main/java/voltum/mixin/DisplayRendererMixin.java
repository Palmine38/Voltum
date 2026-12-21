package voltum.mixin;

import net.minecraft.client.renderer.entity.DisplayRenderer;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import voltum.bake.BakedEntities;

@Mixin(DisplayRenderer.class)
public class DisplayRendererMixin {

    @Inject(method = "calculateOrientation", at = @At("HEAD"), cancellable = true)
    private void voltum$unrotated(CallbackInfoReturnable<Quaternionf> cir) {
        if (BakedEntities.unrotated) {
            cir.setReturnValue(new Quaternionf());
        }
    }
}
