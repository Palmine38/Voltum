package voltum.render;

import voltum.render.Cameras;
import voltum.render.Shaders;
import com.mojang.blaze3d.vertex.PoseStack;
import voltum.VoltumConfig;
import voltum.bake.BakedHeads;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.minecraft.world.phys.Vec3;
//#if MC >= 1.21.11
import net.minecraft.client.model.object.skull.DragonHeadModel;
import net.minecraft.client.model.object.skull.PiglinHeadModel;
import net.minecraft.client.model.object.skull.SkullModel;
import net.minecraft.client.model.object.skull.SkullModelBase;
//#else
import net.minecraft.client.model.PiglinHeadModel;
import net.minecraft.client.model.SkullModel;
import net.minecraft.client.model.SkullModelBase;
import net.minecraft.client.model.dragon.DragonHeadModel;
//#endif
//#if MC < 26.1
import net.minecraft.core.Direction;
//#endif
import net.minecraft.world.level.block.AbstractSkullBlock;
import net.minecraft.world.level.block.SkullBlock;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class HeadCulling {

    private static boolean level;

    private HeadCulling() {
    }

    public static void beginLevel() {
        level = true;
    }

    public static void endLevel() {
        level = false;
    }

    public static double limit(double vanilla) {
        return VoltumConfig.headCullingActive() ? Math.min(vanilla, VoltumConfig.headDistance) : vanilla;
    }

    public static boolean cull(BlockEntity blockEntity) {
        if (!(blockEntity instanceof SkullBlockEntity)) {
            return false;
        }
        if (VoltumConfig.headCullingActive()) {
            Vec3 camera = Cameras.position();
            double distance = VoltumConfig.headDistance;
            if (blockEntity.getBlockPos().distToCenterSqr(camera) >= distance * distance) {
                return true;
            }
        }
        return HeadOcclusion.active() && !BakedHeads.INSTANCE.isBaked(blockEntity) && !Shaders.shadowPass() && occluded(blockEntity);
    }

    public static boolean occluded(BlockEntity blockEntity) {
        if (blockEntity.getBlockState().getBlock() instanceof AbstractSkullBlock skull) {
            SkullBlock.Type type = skull.getType();
            double margin = type == SkullBlock.Types.DRAGON ? 1.0 : type == SkullBlock.Types.PIGLIN ? 0.5 : 0.0;
            return HeadOcclusion.blockHidden(blockEntity.getBlockPos(), margin);
        }
        return false;
    }

    //#if MC >= 26.1
    public static boolean cull(PoseStack poseStack, SkullModelBase model) {
    //#else
    public static boolean cull(PoseStack poseStack, Direction direction, SkullModelBase model) {
    //#endif
        if (!level || BakedHeads.INSTANCE.isRecording()) {
            return false;
        }
        Matrix4f pose = poseStack.last().pose();
        if (VoltumConfig.headCullingActive()) {
            double distance = VoltumConfig.headDistance;
            float x = pose.m30();
            float y = pose.m31();
            float z = pose.m32();
            if (x * x + y * y + z * z >= distance * distance) {
                return true;
            }
        }
        if (HeadOcclusion.active() && model != null && !Shaders.shadowPass()) {
            float half;
            float bottom;
            float top;
            if (model.getClass() == SkullModel.class) {
                half = 0.38F;
                bottom = -0.52F;
                top = 0.02F;
            } else if (model instanceof DragonHeadModel || model instanceof PiglinHeadModel) {
                half = 1.5F;
                bottom = -2.0F;
                top = 1.0F;
            } else {
                return false;
            }
            Matrix4f box = new Matrix4f(pose);
            //#if MC < 26.1
            if (direction == null) {
                box.translate(0.5F, 0.0F, 0.5F);
            } else {
                box.translate(0.5F - direction.getStepX() * 0.25F, 0.25F, 0.5F - direction.getStepZ() * 0.25F);
            }
            box.scale(-1.0F, -1.0F, 1.0F);
            //#endif
            Vector3f corner = new Vector3f();
            float minX = Float.MAX_VALUE;
            float minY = Float.MAX_VALUE;
            float minZ = Float.MAX_VALUE;
            float maxX = -Float.MAX_VALUE;
            float maxY = -Float.MAX_VALUE;
            float maxZ = -Float.MAX_VALUE;
            for (int i = 0; i < 8; i++) {
                box.transformPosition((i & 1) == 0 ? -half : half, (i & 2) == 0 ? bottom : top, (i & 4) == 0 ? -half : half, corner);
                minX = Math.min(minX, corner.x);
                minY = Math.min(minY, corner.y);
                minZ = Math.min(minZ, corner.z);
                maxX = Math.max(maxX, corner.x);
                maxY = Math.max(maxY, corner.y);
                maxZ = Math.max(maxZ, corner.z);
            }
            Vec3 camera = Cameras.position();
            return HeadOcclusion.boxHidden(camera.x + minX, camera.y + minY, camera.z + minZ, camera.x + maxX, camera.y + maxY, camera.z + maxZ);
        }
        return false;
    }
}
