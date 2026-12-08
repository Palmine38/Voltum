package voltum.render;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.world.phys.AABB;
import voltum.VoltumConfig;

public final class ParticleCulling {

    private static final double MAX_SIZE = 0.5;

    private static int hidden;

    private ParticleCulling() {
    }

    public static boolean hidden(Particle particle, double x, double y, double z) {
        if (!VoltumConfig.particleOcclusionActive() || !Occlusion.active() || Shaders.shadowPass()) {
            return false;
        }
        AABB box = particle.getBoundingBox();
        if (box.getXsize() > MAX_SIZE * 2 || box.getYsize() > MAX_SIZE * 2 || box.getZsize() > MAX_SIZE * 2) {
            return false;
        }
        if (particle instanceof SingleQuadParticle quad && quad.getQuadSize(0.0F) > MAX_SIZE) {
            return false;
        }
        if (Occlusion.particleHidden(x, y, z)) {
            hidden++;
            return true;
        }
        return false;
    }

    public static boolean hidden(Particle particle) {
        AABB box = particle.getBoundingBox();
        return hidden(particle, (box.minX + box.maxX) * 0.5, (box.minY + box.maxY) * 0.5, (box.minZ + box.maxZ) * 0.5);
    }

    public static int hiddenCount() {
        return hidden;
    }

}
