package voltum.render;

import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

public final class Cameras {

    private Cameras() {
    }

    public static Vec3 position() {
        //#if MC >= 26.2
        return Minecraft.getInstance().gameRenderer.mainCamera().position();
        //#elif MC >= 1.21.11
        return Minecraft.getInstance().gameRenderer.getMainCamera().position();
        //#else
        return Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        //#endif
    }

    public static float yRot() {
        //#if MC >= 26.2
        return Minecraft.getInstance().gameRenderer.mainCamera().yRot();
        //#elif MC >= 1.21.11
        return Minecraft.getInstance().gameRenderer.getMainCamera().yRot();
        //#else
        return Minecraft.getInstance().gameRenderer.getMainCamera().getYRot();
        //#endif
    }

    public static float xRot() {
        //#if MC >= 26.2
        return Minecraft.getInstance().gameRenderer.mainCamera().xRot();
        //#elif MC >= 1.21.11
        return Minecraft.getInstance().gameRenderer.getMainCamera().xRot();
        //#else
        return Minecraft.getInstance().gameRenderer.getMainCamera().getXRot();
        //#endif
    }

}
