package fr.ueco.spawner;

import com.google.gson.reflect.TypeToken;
import fr.ueco.Config;
import java.util.*;

/** Ce que rapporte un mob : objets (avec chance) et XP. Fichier modifiable : spawners.json. */
public class SpawnerMobs {
    public static class Drop {
        public String item;
        public double min, max, chance = 1.0;
        Drop(String item, double min, double max, double chance) { this.item = "minecraft:" + item; this.min = min; this.max = max; this.chance = chance; }
        public double average() { return chance * (min + max) / 2.0; }
    }

    public static class Mob {
        public String id;
        public double xp;
        public List<Drop> drops = new ArrayList<>();
    }

    public static Map<String, Mob> mobs = new LinkedHashMap<>();

    public static void load() {
        List<Mob> list = Config.read("spawners.json", new TypeToken<ArrayList<Mob>>() {}.getType(), defaults());
        mobs = new LinkedHashMap<>();
        for (Mob m : list) mobs.put(m.id, m);
        Config.write("spawners.json", list);
    }

    private static Drop d(String item, double min, double max) { return new Drop(item, min, max, 1.0); }

    private static Drop d(String item, double min, double max, double chance) { return new Drop(item, min, max, chance); }

    private static Mob mob(String id, double xp, Drop... drops) {
        Mob m = new Mob();
        m.id = "minecraft:" + id;
        m.xp = xp;
        m.drops.addAll(Arrays.asList(drops));
        return m;
    }

    private static ArrayList<Mob> defaults() {
        ArrayList<Mob> l = new ArrayList<>();
        l.add(mob("pig", 2, d("porkchop", 1, 3)));
        l.add(mob("cow", 2, d("beef", 1, 3), d("leather", 0, 2)));
        l.add(mob("sheep", 2, d("mutton", 1, 2), d("white_wool", 1, 1)));
        l.add(mob("chicken", 2, d("chicken", 1, 1), d("feather", 0, 2)));
        l.add(mob("rabbit", 2, d("rabbit_hide", 0, 1), d("rabbit", 0, 1)));
        l.add(mob("squid", 2, d("ink_sac", 1, 3)));
        l.add(mob("zombie", 5, d("rotten_flesh", 0, 2), d("iron_ingot", 1, 1, 0.025)));
        l.add(mob("husk", 5, d("rotten_flesh", 0, 2)));
        l.add(mob("drowned", 5, d("rotten_flesh", 0, 2), d("copper_ingot", 1, 1, 0.11)));
        l.add(mob("skeleton", 5, d("bone", 0, 2), d("arrow", 0, 2)));
        l.add(mob("stray", 5, d("bone", 0, 2), d("arrow", 0, 2)));
        l.add(mob("spider", 5, d("string", 0, 2), d("spider_eye", 1, 1, 0.33)));
        l.add(mob("cave_spider", 5, d("string", 0, 2), d("spider_eye", 1, 1, 0.33)));
        l.add(mob("creeper", 5, d("gunpowder", 0, 2)));
        l.add(mob("enderman", 5, d("ender_pearl", 0, 1)));
        l.add(mob("blaze", 10, d("blaze_rod", 0, 1)));
        l.add(mob("ghast", 5, d("ghast_tear", 0, 1), d("gunpowder", 0, 2)));
        l.add(mob("iron_golem", 0, d("iron_ingot", 3, 5), d("poppy", 0, 2)));
        l.add(mob("zombified_piglin", 5, d("rotten_flesh", 0, 1), d("gold_nugget", 0, 1), d("gold_ingot", 1, 1, 0.025)));
        l.add(mob("wither_skeleton", 5, d("coal", 0, 1), d("bone", 0, 2), d("wither_skeleton_skull", 1, 1, 0.025)));
        l.add(mob("slime", 4, d("slime_ball", 0, 2)));
        l.add(mob("magma_cube", 4, d("magma_cream", 1, 1, 0.25)));
        l.add(mob("witch", 5, d("glass_bottle", 0, 2), d("glowstone_dust", 0, 2), d("redstone", 0, 2), d("spider_eye", 0, 2),
                d("sugar", 0, 2), d("stick", 0, 2), d("gunpowder", 0, 2)));
        l.add(mob("guardian", 10, d("prismarine_shard", 0, 2), d("cod", 0, 1)));
        return l;
    }
}
