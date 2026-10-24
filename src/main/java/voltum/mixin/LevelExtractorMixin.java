package voltum.mixin;

//#if MC >= 26.2
import voltum.atlas.HeadAtlas;
import voltum.bake.BakedBlocks;
import voltum.bake.BakedEntities;
import voltum.render.Occlusion;
import net.minecraft.client.renderer.extract.LevelExtractor;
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

    @Inject(method = "allChanged", at = @At("HEAD"))
    private void fh$allChanged(CallbackInfo ci) {
        BakedBlocks.INSTANCE.clear();
        BakedEntities.INSTANCE.clear();
    }
}
//#endif
