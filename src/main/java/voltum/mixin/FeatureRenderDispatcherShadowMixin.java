package voltum.mixin;

//#if MC >= 26.2
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import voltum.bake.BakedBlocks;
import voltum.render.Shaders;
//#if MC >= 26.3
import com.mojang.renderpearl.api.commands.RenderPass;
//#endif

@Mixin(FeatureRenderDispatcher.class)
public class FeatureRenderDispatcherShadowMixin {

    //#if MC >= 26.3
    @Inject(method = "prepareFrame", at = @At("RETURN"))
    private void voltum$prepareShadow(CallbackInfoReturnable<FeatureRenderDispatcher.PreparedFrame> cir) {
        if (Shaders.shadowPass()) {
            BakedBlocks.INSTANCE.prepareGpu();
        }
    }

    @Inject(method = "renderAllFeatures", at = @At("HEAD"))
    private static void voltum$drawShadow(RenderPass pass, FeatureRenderDispatcher.PreparedFrame frame, CallbackInfo ci) {
        if (Shaders.shadowPass()) {
            BakedBlocks.INSTANCE.draw(pass, false, null, false);
            BakedBlocks.INSTANCE.draw(pass, true, null, true);
        }
    }
    //#else
    @Inject(method = "renderAllFeatures", at = @At("HEAD"))
    private void voltum$flushShadow(CallbackInfo ci) {
        if (Shaders.shadowPass()) {
            BakedBlocks.INSTANCE.flush(false);
            BakedBlocks.INSTANCE.flush(true);
        }
    }
    //#endif
}
//#endif
