package voltum.mixin;

import voltum.atlas.HeadAtlas;
import voltum.bake.BakedBlocks;
import voltum.bake.BakedEntities;
import voltum.render.EntityBatching;
import voltum.render.HeadCulling;
import voltum.render.Occlusion;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.mojang.blaze3d.vertex.PoseStack;
//#if MC >= 26.1
import net.minecraft.client.renderer.state.level.LevelRenderState;
//#elif MC >= 1.21.9
import net.minecraft.client.renderer.state.LevelRenderState;
//#endif
//#if MC >= 1.21.9
import net.minecraft.client.renderer.SubmitNodeCollector;
//#endif
//#if MC < 1.21.9
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;

import java.util.List;
//#endif

@Mixin(LevelRenderer.class)
public class LevelRendererMixin {

    //#if MC < 26.2
    //#if MC >= 26.1
    @Inject(method = "extractLevel", at = @At("HEAD"))
    //#else
    @Inject(method = "renderLevel", at = @At("HEAD"))
    //#endif
    private void fh$beginFrame(CallbackInfo ci) {
        HeadAtlas.INSTANCE.beginFrame();
        BakedBlocks.INSTANCE.beginFrame();
        BakedEntities.INSTANCE.beginFrame();
        Occlusion.beginFrame();
        HeadCulling.beginLevel();
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void fh$endFrame(CallbackInfo ci) {
        HeadCulling.endLevel();
    }

    @Inject(method = "setSectionDirty(IIIZ)V", at = @At("HEAD"))
    private void fh$sectionDirty(int x, int y, int z, boolean important, CallbackInfo ci) {
        BakedBlocks.INSTANCE.sectionDirty(x, y, z);
    }

    @Inject(method = "setBlockDirty(Lnet/minecraft/core/BlockPos;Z)V", at = @At("HEAD"))
    private void voltum$blockDirty(BlockPos pos, boolean important, CallbackInfo ci) {
        BakedBlocks.INSTANCE.blocksDirty(pos.getX() - 1, pos.getY() - 1, pos.getZ() - 1, pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1);
    }

    @Inject(method = "setBlocksDirty(IIIIII)V", at = @At("HEAD"))
    private void voltum$blocksDirty(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, CallbackInfo ci) {
        BakedBlocks.INSTANCE.blocksDirty(minX, minY, minZ, maxX, maxY, maxZ);
    }

    @Inject(method = "setSectionDirtyWithNeighbors(III)V", at = @At("HEAD"))
    private void voltum$sectionDirtyWithNeighbors(int x, int y, int z, CallbackInfo ci) {
        BakedBlocks.INSTANCE.blocksDirty((x - 1) << 4, (y - 1) << 4, (z - 1) << 4, (x + 2 << 4) - 1, (y + 2 << 4) - 1, (z + 2 << 4) - 1);
    }

    @Inject(method = "allChanged", at = @At("HEAD"))
    private void fh$allChanged(CallbackInfo ci) {
        BakedBlocks.INSTANCE.clear();
        BakedEntities.INSTANCE.clear();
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
    @Inject(method = "renderEntities", at = @At("HEAD"))
    private void voltum$beginEntities(PoseStack poseStack, MultiBufferSource.BufferSource buffers, Camera camera, DeltaTracker deltaTracker, List<Entity> entities,
                                      CallbackInfo ci) {
        EntityBatching.begin(buffers);
    }

    @Inject(method = "renderEntities", at = @At("TAIL"))
    private void voltum$endEntities(PoseStack poseStack, MultiBufferSource.BufferSource buffers, Camera camera, DeltaTracker deltaTracker, List<Entity> entities,
                                    CallbackInfo ci) {
        BakedEntities.INSTANCE.draw(poseStack, buffers);
        EntityBatching.end();
    }

    @Inject(method = "renderBlockEntities", at = @At("TAIL"))
    private void fh$flushHeads(PoseStack poseStack, MultiBufferSource.BufferSource buffers, MultiBufferSource.BufferSource crumbling, Camera camera, float partialTick, CallbackInfo ci) {
        BakedBlocks.INSTANCE.flush(false);
        HeadAtlas.INSTANCE.flush(buffers);
    }

    //#endif

    //#if MC >= 1.21.9
    @Inject(method = "submitEntities", at = @At("TAIL"))
    private void voltum$submitBakedEntities(PoseStack poseStack, LevelRenderState state, SubmitNodeCollector collector, CallbackInfo ci) {
        BakedEntities.INSTANCE.draw(poseStack, collector);
    }

    @Inject(method = "submitBlockEntities", at = @At("HEAD"))
    private void voltum$beginSubmit(CallbackInfo ci) {
        BakedBlocks.INSTANCE.beginSubmit();
    }

    @Inject(method = "submitBlockEntities", at = @At("TAIL"))
    private void voltum$endSubmit(CallbackInfo ci) {
        BakedBlocks.INSTANCE.endSubmit();
    }
    //#endif

    //#if MC >= 26.3
    @Inject(method = "prepareTranslucents", at = @At("HEAD"))
    private void voltum$prepareGpu(CallbackInfo ci) {
        BakedBlocks.INSTANCE.prepareGpu();
    }
    //#endif

    //#if MC < 26.1
    @Inject(method = "renderBlockDestroyAnimation", at = @At("HEAD"))
    private void voltum$flushSorted(CallbackInfo ci) {
        BakedBlocks.INSTANCE.flush(true);
    }
    //#endif
}
