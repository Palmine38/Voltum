package voltum.render;

import voltum.Voltum;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
//#if MC < 1.21.9
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;

import java.util.ArrayList;
import java.util.List;
//#endif

public final class IrisCompat {

    private static boolean tried;
    private static boolean available;
    private static Object capturedState;
    private static MethodHandle setCurrentBlockEntity;
    private static Object settings;
    private static MethodHandle blockStateIds;
    private static Field renderingLevel;
    private static MethodHandle beginBlockEntities;
    private static MethodHandle endBlockEntities;
    //#if MC < 1.21.11
    private static MethodHandle wrapExactlyOnce;
    private static Object blockEntityShard;
    //#endif
    //#if MC >= 1.21.9
    private static Field renderingBlockEntities;
    //#else
    private static MethodHandle tagged;
    private static Class<?> groupable;
    private static MethodHandle maybeStartGroup;
    private static MethodHandle endGroup;
    private static Class<?> wrappable;
    private static MethodHandle unwrap;
    private static final Reference2ObjectOpenHashMap<RenderType, List<RenderType>> TAGGED = new Reference2ObjectOpenHashMap<>();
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
                try {
                    Class<?> programs = Class.forName("net.irisshaders.iris.layer.GbufferPrograms");
                    beginBlockEntities = lookup.unreflect(programs.getMethod("beginBlockEntities"));
                    endBlockEntities = lookup.unreflect(programs.getMethod("endBlockEntities"));
                } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                    beginBlockEntities = null;
                }
                //#if MC >= 1.21.9
                renderingBlockEntities = immediate.getField("isRenderingBEs");
                available = true;
                //#if MC < 1.21.11
                try {
                    Class<?> wrapped = Class.forName("net.irisshaders.iris.layer.OuterWrappedRenderType");
                    blockEntityShard = Class.forName("net.irisshaders.iris.layer.BlockEntityRenderStateShard").getField("INSTANCE").get(null);
                    for (java.lang.reflect.Method method : wrapped.getMethods()) {
                        if (method.getName().equals("wrapExactlyOnce") && method.getParameterCount() == 3) {
                            wrapExactlyOnce = lookup.unreflect(method);
                        }
                    }
                } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                    wrapExactlyOnce = null;
                }
                //#endif
                //#else
                Class<?> wrapped = Class.forName("net.irisshaders.iris.layer.OuterWrappedRenderType");
                blockEntityShard = Class.forName("net.irisshaders.iris.layer.BlockEntityRenderStateShard").getField("INSTANCE").get(null);
                for (java.lang.reflect.Method method : wrapped.getMethods()) {
                    if (method.getName().equals("wrapExactlyOnce") && method.getParameterCount() == 3) {
                        wrapExactlyOnce = lookup.unreflect(method);
                    }
                }
                available = wrapExactlyOnce != null;
                try {
                    Class<?> tagging = Class.forName("net.irisshaders.batchedentityrendering.impl.wrappers.TaggingRenderTypeWrapper");
                    tagged = lookup.unreflectConstructor(tagging.getConstructor(String.class, RenderType.class, int.class));
                    groupable = Class.forName("net.irisshaders.batchedentityrendering.impl.Groupable");
                    maybeStartGroup = lookup.unreflect(groupable.getMethod("maybeStartGroup"));
                    endGroup = lookup.unreflect(groupable.getMethod("endGroup"));
                    wrappable = Class.forName("net.irisshaders.batchedentityrendering.impl.WrappableRenderType");
                    unwrap = lookup.unreflect(wrappable.getMethod("unwrap"));
                } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                    tagged = null;
                }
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

    public static boolean blockEntityPhase() {
        return available() && beginBlockEntities != null;
    }

    public static void beginBlockEntities() {
        try {
            beginBlockEntities.invoke();
        } catch (Throwable ignored) {
        }
    }

    public static void endBlockEntities() {
        try {
            endBlockEntities.invoke();
        } catch (Throwable ignored) {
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
    public static boolean tagging() {
        return available() && tagged != null;
    }

    public static RenderType tag(RenderType type, int index) {
        List<RenderType> tags = TAGGED.computeIfAbsent(type, t -> new ArrayList<>());
        while (tags.size() <= index) {
            try {
                tags.add((RenderType) tagged.invoke(type.toString(), type, tags.size()));
            } catch (Throwable e) {
                return type;
            }
        }
        return tags.get(index);
    }

    public static boolean startGroup(Object buffers) {
        try {
            return tagged != null && groupable.isInstance(buffers) && (boolean) maybeStartGroup.invoke(buffers);
        } catch (Throwable e) {
            return false;
        }
    }

    public static void endGroup(Object buffers) {
        try {
            endGroup.invoke(buffers);
        } catch (Throwable ignored) {
        }
    }

    //#endif

    //#if MC < 1.21.11
    public static boolean wrapping() {
        return available() && wrapExactlyOnce != null;
    }

    public static RenderType wrap(RenderType type) {
        try {
            return (RenderType) wrapExactlyOnce.invoke("iris:block_entity", type, blockEntityShard);
        } catch (Throwable e) {
            return type;
        }
    }
    //#endif

    //#if MC < 1.21.9
    public static RenderType unwrap(RenderType type) {
        try {
            while (wrappable != null && wrappable.isInstance(type)) {
                type = (RenderType) unwrap.invoke(type);
            }
        } catch (Throwable ignored) {
        }
        return type;
    }

    //#endif
}
