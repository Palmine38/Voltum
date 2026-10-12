package voltum.render;

import voltum.Voltum;
import voltum.bake.BakedBlocks;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

public final class IrisShadows {

    private static boolean tried;
    private static boolean installed;

    private IrisShadows() {
    }

    public static boolean install() {
        if (!tried) {
            tried = true;
            try {
                Class<?> state = Class.forName("net.irisshaders.iris.shadows.ShadowRenderingState");
                Class<?> function = Class.forName("net.irisshaders.iris.shadows.ShadowRenderingState$BlockEntityRenderFunction");
                Field field = state.getDeclaredField("function");
                field.setAccessible(true);
                Object original = field.get(null);
                Method setter = state.getMethod("setBlockEntityRenderFunction", function);
                InvocationHandler handler = (proxy, method, args) -> {
                    if (method.getDeclaringClass() == Object.class) {
                        return switch (method.getName()) {
                            case "hashCode" -> System.identityHashCode(proxy);
                            case "equals" -> proxy == args[0];
                            default -> "Voltum shadow block entities";
                        };
                    }
                    try {
                        return method.invoke(original, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    } finally {
                        BakedBlocks.INSTANCE.flush(false);
                        BakedBlocks.INSTANCE.flush(true);
                    }
                };
                setter.invoke(null, Proxy.newProxyInstance(IrisShadows.class.getClassLoader(), new Class<?>[] {function}, handler));
                installed = true;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                Voltum.LOGGER.info("Iris shadow pass hook not found, baked blocks are copied each frame with shaders");
            }
        }
        return installed;
    }
}
