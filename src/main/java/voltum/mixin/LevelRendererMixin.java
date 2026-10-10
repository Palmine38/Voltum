package voltum.mixin;

import voltum.atlas.HeadAtlas;
import voltum.bake.BakedHeads;
import voltum.render.HeadCulling;
import voltum.render.HeadOcclusion;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#if MC < 1.21.9
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.MultiBufferSource;
//#endif

@Mixin(LevelRenderer.class)
public class LevelRendererMixin {

    //#if MC < 26.2
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void fh$beginFrame(CallbackInfo ci) {
        HeadAtlas.INSTANCE.beginFrame();
        BakedHeads.INSTANCE.beginFrame();
        HeadOcclusion.beginFrame();
        HeadCulling.beginLevel();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void fh$endFrame(CallbackInfo ci) {
        HeadCulling.endLevel();
    }

    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
    private void fh$sectionDirty(int x, int y, int z, boolean important, CallbackInfo ci) {
        BakedHeads.INSTANCE.sectionDirty(x, y, z);
    }
    //#else
    @Inject(method = "render", at = @At("HEAD"))
    private void fh$beginLevel(CallbackInfo ci) {
        HeadCulling.beginLevel();
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void fh$endLevel(CallbackInfo ci) {
        HeadCulling.endLevel();
    }
    //#endif

    //#if MC < 1.21.9
    @Inject(method = "renderBlockEntities", at = @At("TAIL"))
    private void fh$flushHeads(PoseStack poseStack, MultiBufferSource.BufferSource buffers, MultiBufferSource.BufferSource crumbling, Camera camera, float partialTick, CallbackInfo ci) {
        HeadAtlas.INSTANCE.flush(buffers);
    }
    //#endif
}
