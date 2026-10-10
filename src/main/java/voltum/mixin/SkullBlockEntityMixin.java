package voltum.mixin;

import voltum.bake.BakeableHead;
import voltum.bake.BakedHeads;
//#if MC >= 1.21.9
import net.minecraft.world.level.storage.ValueInput;
//#else
import net.minecraft.world.item.component.ResolvableProfile;
//#endif
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkullBlockEntity.class)
public class SkullBlockEntityMixin implements BakeableHead {

    @Unique
    private BakedHeads.Section fh$section;

    @Unique
    private int fh$retryTick;

    @Override
    public BakedHeads.Section fh$section() {
        return fh$section;
    }

    @Override
    public void fh$setSection(BakedHeads.Section section) {
        fh$section = section;
    }

    @Override
    public int fh$retryTick() {
        return fh$retryTick;
    }

    @Override
    public void fh$setRetryTick(int tick) {
        fh$retryTick = tick;
    }

    //#if MC >= 1.21.9
    @Inject(method = "loadAdditional", at = @At("TAIL"))
    private void fh$ownerChanged(ValueInput input, CallbackInfo ci) {
    //#else
    @Inject(method = "setOwner", at = @At("TAIL"))
    private void fh$ownerChanged(ResolvableProfile profile, CallbackInfo ci) {
    //#endif
        fh$retryTick = 0;
        if (fh$section != null) {
            BakedHeads.INSTANCE.headChanged((SkullBlockEntity) (Object) this);
        }
    }
}
