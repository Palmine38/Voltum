package voltum.render;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;

public final class SodiumPush {

    private static final int ENTITY_SIZE = 36;
    private static final int BATCH = 256;

    private SodiumPush() {
    }

    private static final class Writer {

        static final MethodHandle TRY_OF;
        static final MethodHandle PUSH;
        static final long SCRATCH;

        static {
            MethodHandle tryOf = null;
            MethodHandle push = null;
            try {
                Class<?> writer = Class.forName("net.caffeinemc.mods.sodium.api.vertex.buffer.VertexBufferWriter");
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                for (java.lang.reflect.Method method : writer.getMethods()) {
                    if (method.getName().equals("tryOf") && method.getParameterCount() == 1) {
                        tryOf = lookup.unreflect(method).asType(MethodType.methodType(Object.class, VertexConsumer.class));
                    } else if (method.getName().equals("push") && method.getParameterCount() == 4) {
                        push = lookup.unreflect(method).asType(MethodType.methodType(void.class, Object.class, MemoryStack.class, long.class, int.class, Object.class));
                    }
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
                tryOf = null;
            }
            if (tryOf == null || push == null) {
                tryOf = null;
                push = null;
            }
            TRY_OF = tryOf;
            PUSH = push;
            SCRATCH = tryOf == null ? 0L : MemoryUtil.nmemAlloc((long) BATCH * ENTITY_SIZE);
        }
    }

    private static Object writer(VertexConsumer out) {
        MethodHandle tryOf = Writer.TRY_OF;
        if (tryOf == null) {
            return null;
        }
        try {
            return (Object) tryOf.invokeExact(out);
        } catch (Throwable e) {
            return null;
        }
    }

    public static boolean pushRaw(VertexConsumer out, long address, int count, Object format) {
        Object writer = writer(out);
        if (writer == null) {
            return false;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            Writer.PUSH.invokeExact(writer, stack, address, count, format);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    public static boolean push(VertexConsumer out, float[] a, int floats, int stride, float ox, float oy, float oz) {
        Object writer = writer(out);
        if (writer == null) {
            return false;
        }
        //#if MC >= 26.1
        Object format = DefaultVertexFormat.ENTITY;
        //#else
        Object format = DefaultVertexFormat.NEW_ENTITY;
        //#endif
        long scratch = Writer.SCRATCH;
        int count = floats / stride;
        int done = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            while (done < count) {
                int batch = Math.min(BATCH, count - done);
                long p = scratch;
                for (int i = 0; i < batch; i++) {
                    int v = (done + i) * stride;
                    MemoryUtil.memPutFloat(p, a[v] + ox);
                    MemoryUtil.memPutFloat(p + 4, a[v + 1] + oy);
                    MemoryUtil.memPutFloat(p + 8, a[v + 2] + oz);
                    int argb = Float.floatToRawIntBits(a[v + 3]);
                    MemoryUtil.memPutInt(p + 12, argb & 0xFF00FF00 | (argb & 0xFF) << 16 | (argb >> 16) & 0xFF);
                    MemoryUtil.memPutFloat(p + 16, a[v + 4]);
                    MemoryUtil.memPutFloat(p + 20, a[v + 5]);
                    MemoryUtil.memPutInt(p + 24, Float.floatToRawIntBits(a[v + 6]));
                    MemoryUtil.memPutInt(p + 28, Float.floatToRawIntBits(a[v + 7]));
                    MemoryUtil.memPutInt(p + 32, normal(a[v + 8]) | normal(a[v + 9]) << 8 | normal(a[v + 10]) << 16);
                    p += ENTITY_SIZE;
                }
                Writer.PUSH.invokeExact(writer, stack, scratch, batch, format);
                done += batch;
            }
        } catch (Throwable e) {
            return done > 0;
        }
        return true;
    }

    private static int normal(float value) {
        return (int) (Math.clamp(value, -1.0F, 1.0F) * 127.0F) & 0xFF;
    }
}
