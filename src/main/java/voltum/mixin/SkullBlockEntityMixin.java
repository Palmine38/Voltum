package voltum.mixin;

//#if MC < 1.21.9
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import voltum.bake.BakedBlocks;

@Mixin(SkullBlockEntity.class)
public class SkullBlockEntityMixin {

    @Inject(method = "setOwner", at = @At("TAIL"))
    private void fh$ownerChanged(ResolvableProfile profile, CallbackInfo ci) {
        BakedBlocks.INSTANCE.changed((SkullBlockEntity) (Object) this);
    }
}
//#endif
