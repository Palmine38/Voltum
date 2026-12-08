package voltum.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import voltum.render.SodiumBlockEntities;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer", remap = false)
public class SodiumWorldRendererMixin {

    @ModifyExpressionValue(method = {"renderBlockEntities*", "extractBlockEntities*"}, require = 0,
            at = @At(value = "INVOKE", target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;getCulledBlockEntities", remap = false))
    private BlockEntity[] voltum$skipBaked(BlockEntity[] blockEntities) {
        return SodiumBlockEntities.filter(blockEntities);
    }

}
