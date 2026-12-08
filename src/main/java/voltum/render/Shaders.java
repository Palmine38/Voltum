package voltum.render;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;

public final class Shaders {

    private static Method shaderPackInUse;
    private static Object irisApi;
    private static boolean checked;
    private static boolean active;

    private Shaders() {
    }

    private static final class ShadowFlag {

        static final MethodHandle ACTIVE = find();

        private static MethodHandle find() {
            try {
                return MethodHandles.publicLookup().findStaticGetter(Class.forName("net.irisshaders.iris.shadows.ShadowRenderer"), "ACTIVE", boolean.class);
            } catch (ReflectiveOperationException | LinkageError e) {
                return MethodHandles.constant(boolean.class, false);
            }
        }
    }

    public static boolean active() {
        if (!checked) {
            checked = true;
            active = false;
            try {
                if (shaderPackInUse == null && irisApi == null) {
                    Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                    irisApi = api.getMethod("getInstance").invoke(null);
                    shaderPackInUse = api.getMethod("isShaderPackInUse");
                }
                if (shaderPackInUse != null) {
                    active = (boolean) shaderPackInUse.invoke(irisApi);
                }
            } catch (ReflectiveOperationException | LinkageError e) {
                irisApi = Boolean.FALSE;
            }
        }
        return active;
    }

    public static boolean shadowPass() {
        if (!active()) {
            return false;
        }
        try {
            return (boolean) ShadowFlag.ACTIVE.invokeExact();
        } catch (Throwable e) {
            return false;
        }
    }

    public static void tick() {
        checked = false;
    }
}
