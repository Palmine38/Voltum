package voltum.render;

import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryUtil;

import java.util.Arrays;
import java.util.List;

public final class VertexRecorder implements VertexConsumer {

    public static final int STRIDE = 11;

    private static long staging;
    private static int stagingSize;
    private static float[] subset = new float[0];

    public final FloatArrayList data = new FloatArrayList();
    private final IntArrayList memberStarts = new IntArrayList();
    private final IntArrayList memberIds = new IntArrayList();
    private boolean normals;
    private int vertex = -STRIDE;
    private byte[] packed;
    private float[] transformed;
    private int packedVertexSize;
    private int normalOffset = -1;
    private int[] periods;

    public void clear() {
        data.clear();
        memberStarts.clear();
        memberIds.clear();
        vertex = -STRIDE;
        packed = null;
        normalOffset = -1;
        periods = null;
        normals = false;
    }

    public String describe(int member) {
        int total = data.size();
        int vertices = 0;
        int first = -1;
        for (int r = 0; r < memberIds.size(); r++) {
            if (memberIds.getInt(r) == member) {
                int from = memberStarts.getInt(r);
                int to = r + 1 < memberIds.size() ? memberStarts.getInt(r + 1) : total;
                vertices += (to - from) / STRIDE;
                if (first < 0 && to > from) {
                    first = from;
                }
            }
        }
        StringBuilder out = new StringBuilder().append(vertices).append(" vertices for this one, ").append(total / STRIDE).append(" in the layer");
        if (first >= 0) {
            float[] a = data.elements();
            out.append(", first at ").append(a[first]).append(' ').append(a[first + 1]).append(' ').append(a[first + 2])
                    .append(" color ").append(Integer.toHexString(Float.floatToRawIntBits(a[first + 3])))
                    .append(" uv ").append(a[first + 4]).append(' ').append(a[first + 5])
                    .append(" light ").append(Integer.toHexString(Float.floatToRawIntBits(a[first + 7])));
        }
        return out.toString();
    }

    public boolean bounds(int member, float[] box) {
        int total = data.size();
        float[] a = data.elements();
        boolean any = false;
        for (int r = memberIds.size() - 1; r >= 0; r--) {
            if (memberIds.getInt(r) != member) {
                continue;
            }
            int to = r + 1 < memberIds.size() ? memberStarts.getInt(r + 1) : total;
            for (int i = memberStarts.getInt(r); i < to; i += STRIDE) {
                for (int axis = 0; axis < 3; axis++) {
                    float value = a[i + axis];
                    box[axis] = Math.min(box[axis], value);
                    box[axis + 3] = Math.max(box[axis + 3], value);
                }
                any = true;
            }
        }
        return any;
    }

    public void mark(int member) {
        int last = memberIds.size() - 1;
        if (last < 0 || memberIds.getInt(last) != member) {
            if (last >= 0 && memberStarts.getInt(last) == data.size()) {
                memberIds.set(last, member);
            } else {
                memberIds.add(member);
                memberStarts.add(data.size());
            }
        }
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        vertex = data.size();
        if (vertex + STRIDE > data.elements().length) {
            data.ensureCapacity(Math.max(vertex + STRIDE, data.elements().length * 2));
        }
        data.size(vertex + STRIDE);
        float[] a = data.elements();
        a[vertex] = x;
        a[vertex + 1] = y;
        a[vertex + 2] = z;
        a[vertex + 3] = Float.intBitsToFloat(-1);
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        return set(3, Float.intBitsToFloat(alpha << 24 | red << 16 | green << 8 | blue));
    }

    //#if MC >= 1.21.11
    @Override
    public VertexConsumer setColor(int color) {
        return set(3, Float.intBitsToFloat(color));
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        return this;
    }
    //#endif

    @Override
    public VertexConsumer setUv(float u, float v) {
        set(4, u);
        return set(5, v);
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        return set(6, Float.intBitsToFloat(u & 0xFFFF | v << 16));
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        return set(7, Float.intBitsToFloat(u & 0xFFFF | v << 16));
    }

    //#if MC >= 26.3
    @Override
    public VertexConsumer setUv3(float u, float v) {
        return this;
    }
    //#endif

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        normals = true;
        set(8, x);
        set(9, y);
        return set(10, z);
    }

    private VertexConsumer set(int offset, float value) {
        data.elements()[vertex + offset] = value;
        return this;
    }

    public void replay(VertexConsumer out, float ox, float oy, float oz) {
        int count = data.size() / STRIDE;
        if (count == 0) {
            return;
        }
        if (out instanceof BulkVertexBuffer bulk && (normals || !Shaders.active())) {
            int size = bulk.voltum$vertexSize();
            if (packed != null && packedVertexSize == size) {
                if (Shaders.active()) {
                    if (staging == 0L || stagingSize < packed.length) {
                        MemoryUtil.nmemFree(staging);
                        stagingSize = Math.max(packed.length, stagingSize * 2);
                        staging = MemoryUtil.nmemAlloc(stagingSize);
                    }
                    copy(staging, size, count, ox, oy, oz);
                    if (SodiumPush.pushRaw(out, staging, count, bulk.voltum$format())) {
                        return;
                    }
                    packed = null;
                    write(out, ox, oy, oz);
                    return;
                }
                copy(bulk.voltum$reserve(count), size, count, ox, oy, oz);
                return;
            }
            write(out, ox, oy, oz);
            float[] a = data.elements();
            pack(bulk.voltum$vertexEnd(), size, count, a[0] + ox, a[1] + oy, a[2] + oz);
            return;
        }
        write(out, ox, oy, oz);
    }

    private void write(VertexConsumer out, float ox, float oy, float oz) {
        if (!normals || !SodiumPush.push(out, data.elements(), data.size(), STRIDE, ox, oy, oz)) {
            writeEach(out, data.elements(), data.size(), ox, oy, oz);
        }
    }

    public void replay(VertexConsumer out, Matrix4f pose, Matrix3f normal, float ox, float oy, float oz) {
        int size = data.size();
        if (size == 0) {
            return;
        }
        transform(0, size, pose, normal, ox, oy, oz);
        flush(out, size);
    }

    public void replay(VertexConsumer out, IntArrayList starts, List<Matrix4f> poses, List<Matrix3f> normalMatrices) {
        int size = data.size();
        if (size == 0) {
            return;
        }
        int parts = starts.size();
        if (periods == null || periods.length != parts) {
            periods = new int[parts];
            for (int p = 0; p < parts; p++) {
                periods[p] = period(starts.getInt(p), p + 1 < parts ? starts.getInt(p + 1) : size);
            }
        }
        for (int p = 0; p < parts; p++) {
            int from = starts.getInt(p);
            transform(from, from + periods[p], poses.get(p), normalMatrices.get(p), 0.0F, 0.0F, 0.0F);
        }
        if (out instanceof BulkVertexBuffer bulk && normals && !Shaders.active()) {
            int vertexSize = bulk.voltum$vertexSize();
            int count = size / STRIDE;
            if (packed != null && packedVertexSize == vertexSize && normalOffset >= 0) {
                copyMoved(bulk.voltum$reserve(count), vertexSize, starts, size);
                return;
            }
            repeat(starts, size);
            flush(out, size);
            float[] t = transformed;
            if (pack(bulk.voltum$vertexEnd(), vertexSize, count, t[0], t[1], t[2])) {
                normalOffset = findNormal(vertexSize, count);
            }
            return;
        }
        repeat(starts, size);
        flush(out, size);
    }

    public void replay(VertexConsumer out, boolean[] members, Matrix4f pose, Matrix3f normal, float ox, float oy, float oz) {
        int total = data.size();
        int runs = memberIds.size();
        float[] a = data.elements();
        int size = 0;
        for (int r = 0; r < runs; r++) {
            if (members[memberIds.getInt(r)]) {
                int from = memberStarts.getInt(r);
                int to = r + 1 < runs ? memberStarts.getInt(r + 1) : total;
                size = gather(a, from, to, size);
            }
        }
        if (size == 0) {
            return;
        }
        if (pose != null) {
            transformSubset(0, size, pose, normal, ox, oy, oz);
            ox = oy = oz = 0.0F;
        }
        if (!normals || !SodiumPush.push(out, subset, size, STRIDE, ox, oy, oz)) {
            writeEach(out, subset, size, ox, oy, oz);
        }
    }

    public void replay(VertexConsumer out, IntArrayList starts, List<Matrix4f> poses, List<Matrix3f> normalMatrices, IntArrayList owners, boolean[] members) {
        int total = data.size();
        int parts = starts.size();
        float[] a = data.elements();
        int size = 0;
        for (int p = 0; p < parts; p++) {
            if (members[owners.getInt(p)]) {
                int from = starts.getInt(p);
                int to = p + 1 < parts ? starts.getInt(p + 1) : total;
                int at = size;
                size = gather(a, from, to, size);
                transformSubset(at, size, poses.get(p), normalMatrices.get(p), 0.0F, 0.0F, 0.0F);
            }
        }
        if (size == 0) {
            return;
        }
        if (!normals || !SodiumPush.push(out, subset, size, STRIDE, 0.0F, 0.0F, 0.0F)) {
            writeEach(out, subset, size, 0.0F, 0.0F, 0.0F);
        }
    }

    public void replay(VertexConsumer out, boolean[] members, Matrix4f[] poses, Matrix3f[] normalMatrices) {
        int total = data.size();
        int runs = memberIds.size();
        float[] a = data.elements();
        int size = 0;
        for (int r = 0; r < runs; r++) {
            int member = memberIds.getInt(r);
            if (members != null && !members[member]) {
                continue;
            }
            int from = memberStarts.getInt(r);
            int to = r + 1 < runs ? memberStarts.getInt(r + 1) : total;
            int at = size;
            size = gather(a, from, to, size);
            if (normals) {
                transformSubset(at, size, poses[member], normalMatrices[member], 0.0F, 0.0F, 0.0F);
            } else {
                transformPositions(at, size, poses[member]);
            }
        }
        if (size == 0) {
            return;
        }
        if (!normals || !SodiumPush.push(out, subset, size, STRIDE, 0.0F, 0.0F, 0.0F)) {
            writeEach(out, subset, size, 0.0F, 0.0F, 0.0F);
        }
    }

    private static void transformPositions(int from, int to, Matrix4f pose) {
        float[] t = subset;
        float m00 = pose.m00(), m01 = pose.m01(), m02 = pose.m02();
        float m10 = pose.m10(), m11 = pose.m11(), m12 = pose.m12();
        float m20 = pose.m20(), m21 = pose.m21(), m22 = pose.m22();
        float m30 = pose.m30(), m31 = pose.m31(), m32 = pose.m32();
        for (int i = from; i < to; i += STRIDE) {
            float x = t[i];
            float y = t[i + 1];
            float z = t[i + 2];
            t[i] = m00 * x + m10 * y + m20 * z + m30;
            t[i + 1] = m01 * x + m11 * y + m21 * z + m31;
            t[i + 2] = m02 * x + m12 * y + m22 * z + m32;
        }
    }

    private static int gather(float[] a, int from, int to, int size) {
        int length = to - from;
        if (size + length > subset.length) {
            subset = Arrays.copyOf(subset, Math.max(size + length, subset.length * 2));
        }
        System.arraycopy(a, from, subset, size, length);
        return size + length;
    }

    private static void transformSubset(int from, int to, Matrix4f pose, Matrix3f normal, float ox, float oy, float oz) {
        float[] t = subset;
        Vector3f v = new Vector3f();
        for (int i = from; i < to; i += STRIDE) {
            pose.transformPosition(v.set(t[i] + ox, t[i + 1] + oy, t[i + 2] + oz));
            t[i] = v.x;
            t[i + 1] = v.y;
            t[i + 2] = v.z;
            normal.transform(v.set(t[i + 8], t[i + 9], t[i + 10])).normalize();
            t[i + 8] = v.x;
            t[i + 9] = v.y;
            t[i + 10] = v.z;
        }
    }

    private void repeat(IntArrayList starts, int size) {
        int parts = starts.size();
        for (int p = 0; p < parts; p++) {
            int from = starts.getInt(p);
            int to = p + 1 < parts ? starts.getInt(p + 1) : size;
            if (periods[p] < to - from) {
                repeat(from, to, periods[p]);
            }
        }
    }

    private void transform(int from, int to, Matrix4f pose, Matrix3f normal, float ox, float oy, float oz) {
        if (transformed == null || transformed.length < data.size()) {
            transformed = new float[data.elements().length];
        }
        float[] a = data.elements();
        float[] t = transformed;
        Vector3f v = new Vector3f();
        for (int i = from; i < to; i += STRIDE) {
            pose.transformPosition(v.set(a[i] + ox, a[i + 1] + oy, a[i + 2] + oz));
            t[i] = v.x;
            t[i + 1] = v.y;
            t[i + 2] = v.z;
            System.arraycopy(a, i + 3, t, i + 3, 5);
            normal.transform(v.set(a[i + 8], a[i + 9], a[i + 10])).normalize();
            t[i + 8] = v.x;
            t[i + 9] = v.y;
            t[i + 10] = v.z;
        }
    }

    public int period(int from, int to) {
        float[] a = data.elements();
        for (int period = STRIDE; period < to - from; period += STRIDE) {
            if ((to - from) % period != 0 || !sameShape(a, from, from + period)) {
                continue;
            }
            boolean repeats = true;
            for (int i = from + period; i < to && repeats; i += STRIDE) {
                repeats = sameShape(a, i, i - period);
            }
            if (repeats) {
                return period;
            }
        }
        return to - from;
    }

    private static boolean sameShape(float[] a, int i, int j) {
        return a[i] == a[j] && a[i + 1] == a[j + 1] && a[i + 2] == a[j + 2] && a[i + 8] == a[j + 8] && a[i + 9] == a[j + 9] && a[i + 10] == a[j + 10];
    }

    private void repeat(int from, int to, int period) {
        float[] a = data.elements();
        float[] t = transformed;
        for (int i = from + period; i < to; i += STRIDE) {
            int j = i - period;
            t[i] = t[j];
            t[i + 1] = t[j + 1];
            t[i + 2] = t[j + 2];
            System.arraycopy(a, i + 3, t, i + 3, 5);
            t[i + 8] = t[j + 8];
            t[i + 9] = t[j + 9];
            t[i + 10] = t[j + 10];
        }
    }

    private void flush(VertexConsumer out, int size) {
        if (!normals || !SodiumPush.push(out, transformed, size, STRIDE, 0.0F, 0.0F, 0.0F)) {
            writeEach(out, transformed, size, 0.0F, 0.0F, 0.0F);
        }
    }

    private void writeEach(VertexConsumer out, float[] a, int size, float ox, float oy, float oz) {
        if (!normals) {
            for (int i = 0; i < size; i += STRIDE) {
                int overlay = Float.floatToRawIntBits(a[i + 6]);
                int light = Float.floatToRawIntBits(a[i + 7]);
                out.addVertex(a[i] + ox, a[i + 1] + oy, a[i + 2] + oz).setColor(Float.floatToRawIntBits(a[i + 3])).setUv(a[i + 4], a[i + 5])
                        .setUv1(overlay & 0xFFFF, overlay >>> 16).setUv2(light & 0xFFFF, light >>> 16);
            }
            return;
        }
        for (int i = 0; i < size; i += STRIDE) {
            out.addVertex(a[i] + ox, a[i + 1] + oy, a[i + 2] + oz, Float.floatToRawIntBits(a[i + 3]), a[i + 4], a[i + 5],
                    Float.floatToRawIntBits(a[i + 6]), Float.floatToRawIntBits(a[i + 7]), a[i + 8], a[i + 9], a[i + 10]);
        }
    }

    private boolean pack(long end, int size, int count, float x, float y, float z) {
        if (end == -1L || size < 12) {
            return false;
        }
        int bytes = count * size;
        long start = end - bytes;
        if (MemoryUtil.memGetFloat(start) != x || MemoryUtil.memGetFloat(start + 4) != y || MemoryUtil.memGetFloat(start + 8) != z) {
            return false;
        }
        byte[] copy = new byte[bytes];
        MemoryUtil.memByteBuffer(start, bytes).get(copy);
        packed = copy;
        packedVertexSize = size;
        return true;
    }

    private int findNormal(int size, int count) {
        float[] t = transformed;
        for (int offset = 12; offset + 3 <= size; offset++) {
            boolean match = true;
            for (int i = 0; i < count && match; i++) {
                int v = i * STRIDE;
                int b = i * size + offset;
                match = packed[b] == normalByte(t[v + 8]) && packed[b + 1] == normalByte(t[v + 9]) && packed[b + 2] == normalByte(t[v + 10]);
            }
            if (match) {
                return offset;
            }
        }
        return -1;
    }

    private static byte normalByte(float value) {
        return (byte) ((int) (Math.clamp(value, -1.0F, 1.0F) * 127.0F) & 0xFF);
    }

    private void copyMoved(long address, int size, IntArrayList starts, int total) {
        MemoryUtil.memByteBuffer(address, packed.length).put(packed);
        float[] t = transformed;
        int normal = normalOffset;
        long p = address;
        int parts = starts.size();
        for (int part = 0; part < parts; part++) {
            int from = starts.getInt(part);
            int to = part + 1 < parts ? starts.getInt(part + 1) : total;
            int end = from + periods[part];
            for (int v = from, j = from; v < to; v += STRIDE) {
                MemoryUtil.memPutFloat(p, t[j]);
                MemoryUtil.memPutFloat(p + 4, t[j + 1]);
                MemoryUtil.memPutFloat(p + 8, t[j + 2]);
                MemoryUtil.memPutByte(p + normal, normalByte(t[j + 8]));
                MemoryUtil.memPutByte(p + normal + 1, normalByte(t[j + 9]));
                MemoryUtil.memPutByte(p + normal + 2, normalByte(t[j + 10]));
                p += size;
                j += STRIDE;
                if (j == end) {
                    j = from;
                }
            }
        }
    }

    private void copy(long address, int size, int count, float ox, float oy, float oz) {
        MemoryUtil.memByteBuffer(address, packed.length).put(packed);
        float[] a = data.elements();
        long p = address;
        for (int i = 0; i < count; i++) {
            int v = i * STRIDE;
            MemoryUtil.memPutFloat(p, a[v] + ox);
            MemoryUtil.memPutFloat(p + 4, a[v + 1] + oy);
            MemoryUtil.memPutFloat(p + 8, a[v + 2] + oz);
            p += size;
        }
    }

}
