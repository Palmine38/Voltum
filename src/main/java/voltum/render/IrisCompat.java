package voltum.render;

import voltum.Voltum;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;

public final class IrisCompat {

    private static boolean tried;
    private static boolean available;
    private static Object capturedState;
    private static MethodHandle setCurrentBlockEntity;
    private static Object settings;
    private static MethodHandle blockStateIds;
    private static Field renderingLevel;
    //#if MC >= 1.21.9
    private static Field renderingBlockEntities;
    //#else
    private static MethodHandle wrapExactlyOnce;
    private static Object blockEntityShard;
    //#endif

    private IrisCompat() {
    }

    public static boolean available() {
        if (!tried) {
            tried = true;
            try {
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Class<?> captured = Class.forName("net.irisshaders.iris.uniforms.CapturedRenderingState");
                capturedState = captured.getField("INSTANCE").get(null);
                setCurrentBlockEntity = lookup.unreflect(captured.getMethod("setCurrentBlockEntity", int.class));
                Class<?> worldSettings = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
                settings = worldSettings.getField("INSTANCE").get(null);
                blockStateIds = lookup.unreflect(worldSettings.getMethod("getBlockStateIds"));
                Class<?> immediate = Class.forName("net.irisshaders.iris.vertices.ImmediateState");
                renderingLevel = immediate.getField("isRenderingLevel");
                //#if MC >= 1.21.9
                renderingBlockEntities = immediate.getField("isRenderingBEs");
                available = true;
                //#else
                Class<?> wrapped = Class.forName("net.irisshaders.iris.layer.OuterWrappedRenderType");
                blockEntityShard = Class.forName("net.irisshaders.iris.layer.BlockEntityRenderStateShard").getField("INSTANCE").get(null);
                for (java.lang.reflect.Method method : wrapped.getMethods()) {
                    if (method.getName().equals("wrapExactlyOnce") && method.getParameterCount() == 3) {
                        wrapExactlyOnce = lookup.unreflect(method);
                    }
                }
                available = wrapExactlyOnce != null;
                //#endif
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                available = false;
            }
            if (!available) {
                Voltum.LOGGER.info("Iris hooks for block entities not found, baked heads stay off with shaders");
            }
        }
        return available;
    }

    @SuppressWarnings("unchecked")
    public static Object2IntMap<BlockState> blockStateIds() {
        try {
            return (Object2IntMap<BlockState>) blockStateIds.invoke(settings);
        } catch (Throwable e) {
            return null;
        }
    }

    public static boolean renderingLevel() {
        try {
            return renderingLevel.getBoolean(null);
        } catch (IllegalAccessException e) {
            return false;
        }
    }

    public static void setBlockEntity(int id) {
        try {
            setCurrentBlockEntity.invoke(capturedState, id);
        } catch (Throwable ignored) {
        }
    }

    //#if MC >= 1.21.9
    public static void setRenderingBlockEntities(boolean value) {
        try {
            renderingBlockEntities.setBoolean(null, value);
        } catch (IllegalAccessException ignored) {
        }
    }
    //#else
    public static RenderType wrap(RenderType type) {
        try {
            return (RenderType) wrapExactlyOnce.invoke("iris:block_entity", type, blockEntityShard);
        } catch (Throwable e) {
            return type;
        }
    }
    //#endif
}
