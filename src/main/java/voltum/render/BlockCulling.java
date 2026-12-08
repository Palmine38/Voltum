package voltum.render;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import voltum.bake.BakedBlocks;
import voltum.bake.Kind;

public final class BlockCulling {

    private BlockCulling() {
    }

    public static boolean cull(BlockEntity blockEntity) {
        Kind kind = Kind.of(blockEntity);
        if (kind == null) {
            return false;
        }
        if (BakedBlocks.INSTANCE.isBaked(blockEntity)) {
            return false;
        }
        if (kind.distanceCulling()) {
            Vec3 camera = Cameras.position();
            double distance = kind.distance();
            if (blockEntity.getBlockPos().distToCenterSqr(camera) >= distance * distance) {
                return true;
            }
        }
        return Occlusion.active() && kind.occlusion() && !Shaders.shadowPass() && kind.occluded(blockEntity);
    }
}
