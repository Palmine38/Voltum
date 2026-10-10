package voltum.render;

import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;

public final class SkinCache<K, V> {

    private static final int KEEP_TICKS = 20 * 60;

    private final Reference2ObjectOpenHashMap<K, Entry<V>> entries = new Reference2ObjectOpenHashMap<>();
    private int tick;

    private static final class Entry<V> {
        final V value;
        int lastUsed;

        Entry(V value, int lastUsed) {
            this.value = value;
            this.lastUsed = lastUsed;
        }
    }

    public V get(K key) {
        Entry<V> entry = entries.get(key);
        if (entry == null) {
            return null;
        }
        entry.lastUsed = tick;
        return entry.value;
    }

    public void put(K key, V value) {
        entries.put(key, new Entry<>(value, tick));
    }

    public void tick() {
        tick++;
        if (tick % 200 == 0) {
            entries.values().removeIf(entry -> tick - entry.lastUsed > KEEP_TICKS);
        }
    }

    public void clear() {
        entries.clear();
    }

    public int size() {
        return entries.size();
    }
}
