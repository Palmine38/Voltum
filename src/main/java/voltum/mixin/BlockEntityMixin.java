package voltum.mixin;

import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import voltum.bake.Bakeable;
import voltum.bake.BakedBlocks;

@Mixin(BlockEntity.class)
public class BlockEntityMixin implements Bakeable {

    @Unique
    private BakedBlocks.Section voltum$section;

    @Unique
    private int voltum$retryTick;

    @Unique
    private Object voltum$sodiumCache;

    @Override
    public BakedBlocks.Section voltum$section() {
        return voltum$section;
    }

    @Override
    public void voltum$setSection(BakedBlocks.Section section) {
        voltum$section = section;
    }

    @Override
    public int voltum$retryTick() {
        return voltum$retryTick;
    }

    @Override
    public void voltum$setRetryTick(int tick) {
        voltum$retryTick = tick;
    }

    @Override
    public Object voltum$sodiumCache() {
        return voltum$sodiumCache;
    }

    @Override
    public void voltum$setSodiumCache(Object cache) {
        voltum$sodiumCache = cache;
    }

    @Inject(method = "loadWithComponents", at = @At("TAIL"))
    private void voltum$loaded(CallbackInfo ci) {
        voltum$retryTick = 0;
        if (voltum$section != null) {
            BakedBlocks.INSTANCE.changed((BlockEntity) (Object) this);
        }
    }

    @Inject(method = "setRemoved", at = @At("TAIL"))
    private void voltum$removed(CallbackInfo ci) {
        if (voltum$section != null) {
            BakedBlocks.INSTANCE.changed((BlockEntity) (Object) this);
        }
    }
}
