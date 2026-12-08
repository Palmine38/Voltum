package voltum.bake;

public interface Bakeable {

    BakedBlocks.Section voltum$section();

    void voltum$setSection(BakedBlocks.Section section);

    int voltum$retryTick();

    void voltum$setRetryTick(int tick);

    Object voltum$sodiumCache();

    void voltum$setSodiumCache(Object cache);
}
