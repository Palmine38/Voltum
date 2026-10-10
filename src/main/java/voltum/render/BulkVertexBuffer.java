package voltum.render;

public interface BulkVertexBuffer {

    int voltum$vertexSize();

    long voltum$vertexEnd();

    long voltum$reserve(int count);

    Object voltum$format();

}
