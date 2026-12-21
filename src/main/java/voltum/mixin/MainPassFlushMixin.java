package voltum.mixin;

//#if MC >= 1.21.11 && MC < 26.1
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import voltum.bake.BakedBlocks;

@Mixin(LevelRenderer.class)
public class MainPassFlushMixin {

    @WrapOperation(method = "method_62214", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/MultiBufferSource$BufferSource;endBatch()V"), require = 0)
    private void voltum$flushLate(MultiBufferSource.BufferSource source, Operation<Void> original) {
        if (source == Minecraft.getInstance().renderBuffers().bufferSource()) {
            BakedBlocks.INSTANCE.flushLate();
        }
        original.call(source);
    }
}
//#endif
