package voltum.mixin;

//#if MC >= 26.3
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import voltum.bake.BakedBlocks;

@Mixin(SubmitNodeCollection.class)
public class SubmitNodeCollectionMixin {

    @ModifyExpressionValue(method = "submitCustomGeometry", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/rendertype/RenderType;hasBlending()Z"))
    private boolean voltum$solidPhase(boolean blending, @Local(argsOnly = true) RenderType type) {
        return blending && BakedBlocks.translucentPhase(type);
    }
}
//#endif
