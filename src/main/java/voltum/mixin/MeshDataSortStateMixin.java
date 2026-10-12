package voltum.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexSorting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import voltum.render.QuadSorting;
//#if MC >= 1.21.10
import com.mojang.blaze3d.vertex.CompactVectorArray;
//#else
import org.joml.Vector3f;
//#endif

@Mixin(MeshData.SortState.class)
public class MeshDataSortStateMixin {

    //#if MC >= 1.21.10
    @WrapOperation(method = "buildSortedIndexBuffer", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexSorting;sort(Lcom/mojang/blaze3d/vertex/CompactVectorArray;)[I"))
    private int[] voltum$radixSort(VertexSorting sorting, CompactVectorArray points, Operation<int[]> original) {
    //#else
    @WrapOperation(method = "buildSortedIndexBuffer", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/VertexSorting;sort([Lorg/joml/Vector3f;)[I"))
    private int[] voltum$radixSort(VertexSorting sorting, Vector3f[] points, Operation<int[]> original) {
    //#endif
        if (sorting == VertexSorting.DISTANCE_TO_ORIGIN) {
            int[] order = QuadSorting.byDistanceToOrigin(points);
            if (order != null) {
                return order;
            }
        }
        return original.call(sorting, points);
    }
}
