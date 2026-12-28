package fr.ueco.spawner;

import java.util.*;

/** Un spawner posé dans le monde : sa pile, son stockage virtuel et son XP. */
public class SpawnerData {
    public String dim, mob, owner;
    public int x, y, z;
    public long stack = 1;
    public long lastTick;
    public double killCarry, xp;
    public Map<String, Long> items = new LinkedHashMap<>();
    public Map<String, Double> frac = new HashMap<>();

    public String key() { return dim + "|" + x + "|" + y + "|" + z; }

    public long totalItems() {
        long n = 0;
        for (long v : items.values()) n += v;
        return n;
    }
}
