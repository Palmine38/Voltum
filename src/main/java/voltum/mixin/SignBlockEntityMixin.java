package voltum.mixin;

import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import voltum.bake.BakedBlocks;
//#if MC >= 26.3
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
//#else
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//#endif

@Mixin(SignBlockEntity.class)
public class SignBlockEntityMixin {

    @Inject(method = "setText", at = @At("HEAD"))
    //#if MC >= 26.3
    private void voltum$textChanged(CallbackInfo ci) {
    //#else
    private void voltum$textChanged(CallbackInfoReturnable<Boolean> cir) {
    //#endif
        BakedBlocks.INSTANCE.changed((SignBlockEntity) (Object) this);
    }
}
