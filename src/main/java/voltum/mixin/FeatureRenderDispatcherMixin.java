package voltum.mixin;

//#if MC >= 1.21.9 && MC < 26.1
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import voltum.bake.BakedBlocks;
import voltum.render.Shaders;

@Mixin(FeatureRenderDispatcher.class)
public class FeatureRenderDispatcherMixin {

    @Inject(method = "renderAllFeatures", at = @At("HEAD"))
    private void voltum$flushShadow(CallbackInfo ci) {
        if (Shaders.shadowPass()) {
            BakedBlocks.INSTANCE.flush(false);
            BakedBlocks.INSTANCE.flush(true);
        }
    }
}
//#elif MC >= 26.1
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
//#if MC >= 26.3
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.renderer.oit.OitStage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import voltum.bake.BakedBlocks;

@Mixin(FeatureRenderDispatcher.PreparedFrame.class)
public class FeatureRenderDispatcherMixin {

    @Inject(method = "executeSolid", at = @At("HEAD"))
    private void voltum$drawOpaque(RenderPass pass, CallbackInfo ci) {
        BakedBlocks.INSTANCE.draw(pass, false, null, true);
    }

    @Inject(method = "executeTranslucent", at = @At("HEAD"))
    private void voltum$drawSorted(RenderPass pass, CallbackInfo ci) {
        BakedBlocks.INSTANCE.draw(pass, true, null, true);
    }

    @Inject(method = "executeOit", at = @At("HEAD"))
    private void voltum$drawOit(OitStage stage, RenderPass pass, CallbackInfo ci) {
        BakedBlocks.INSTANCE.draw(pass, true, stage, stage == OitStage.ACCUMULATE);
    }
}
//#elif MC >= 26.2
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import voltum.bake.BakedBlocks;

@Mixin(FeatureRenderDispatcher.PreparedFrame.class)
public class FeatureRenderDispatcherMixin {

    @Inject(method = "executeSolid", at = @At("HEAD"))
    private void voltum$flushOpaque(CallbackInfo ci) {
        BakedBlocks.INSTANCE.flush(false);
    }

    @Inject(method = "executeTranslucent", at = @At("HEAD"))
    private void voltum$flushSorted(CallbackInfo ci) {
        BakedBlocks.INSTANCE.flush(true);
    }
}
//#else
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import voltum.bake.BakedBlocks;
import voltum.render.Shaders;

@Mixin(FeatureRenderDispatcher.class)
public class FeatureRenderDispatcherMixin {

    @Inject(method = "renderTranslucentFeatures", at = @At("HEAD"))
    private void voltum$flushSorted(CallbackInfo ci) {
        BakedBlocks.INSTANCE.flush(true);
    }

    @Inject(method = "renderAllFeatures", at = @At("HEAD"))
    private void voltum$flushShadow(CallbackInfo ci) {
        if (Shaders.shadowPass()) {
            BakedBlocks.INSTANCE.flush(false);
            BakedBlocks.INSTANCE.flush(true);
        }
    }
}
//#endif
//#endif
