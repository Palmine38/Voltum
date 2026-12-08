package voltum.mixin;

//#if MC >= 26.2
import voltum.atlas.HeadAtlas;
import voltum.bake.BakedBlocks;
import voltum.bake.BakedEntities;
import voltum.render.Occlusion;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
public class LevelExtractorMixin {

    @Inject(method = "extract", at = @At("HEAD"))
    private void fh$beginFrame(CallbackInfo ci) {
        HeadAtlas.INSTANCE.beginFrame();
        BakedBlocks.INSTANCE.beginFrame();
        BakedEntities.INSTANCE.beginFrame();
        Occlusion.beginFrame();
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
}
//#endif
