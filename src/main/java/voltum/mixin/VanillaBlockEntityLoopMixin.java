package voltum.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import voltum.render.SodiumBlockEntities;

import java.util.List;
//#if MC >= 26.2
import net.minecraft.client.renderer.extract.LevelExtractor;
//#else
import net.minecraft.client.renderer.LevelRenderer;
//#endif

//#if MC >= 26.2
@Mixin(LevelExtractor.class)
//#else
@Mixin(LevelRenderer.class)
//#endif
public class VanillaBlockEntityLoopMixin {

    //#if MC >= 1.21.9
    @ModifyExpressionValue(method = "extractVisibleBlockEntities", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/SectionMesh;getRenderableBlockEntities()Ljava/util/List;"))
    //#elif MC >= 1.21.6
    @ModifyExpressionValue(method = "renderBlockEntities", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/SectionMesh;getRenderableBlockEntities()Ljava/util/List;"))
    //#else
    @ModifyExpressionValue(method = "renderBlockEntities", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$CompiledSection;getRenderableBlockEntities()Ljava/util/List;"))
    //#endif
    private List<BlockEntity> voltum$skipBaked(List<BlockEntity> blockEntities) {
        return SodiumBlockEntities.filter(blockEntities);
    }
}
