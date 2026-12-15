package fr.ueco;

import com.google.gson.reflect.TypeToken;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.item.crafting.display.*;
import net.minecraft.world.item.enchantment.*;
import java.util.*;

/** prices.json, enchantments.json et categories.json, plus les protections anti-arbitrage. */
public class Prices {
    public static class Entry {
        public long buy;   // 0 = pas en boutique
        public long sell;  // 0 = invendable
        public String category;
    }
    public record Category(String id, String name, String icon) {}
    public record Offer(ItemStack stack, long price) {}

    public static Map<String, Entry> items = new TreeMap<>();
    public static Map<String, Long> enchants = new TreeMap<>(); // revente par niveau I
    public static List<Category> categories = new ArrayList<>();
    private static final Map<String, Long> effectiveSell = new HashMap<>();
    private static final Map<String, List<Offer>> offers = new HashMap<>();

    /** Cassage et transformations hors recettes : achat d'un bloc -> objets obtenus. */
    private static final Object[][] BREAKS = {
        {"bookshelf", "book", 3}, {"ender_chest", "obsidian", 8}, {"clay", "clay_ball", 4},
        {"campfire", "charcoal", 2}, {"glowstone", "glowstone_dust", 4}, {"melon", "melon_slice", 9},
        {"sea_lantern", "prismarine_crystals", 5}, {"gravel", "flint", 1}, {"pumpkin", "carved_pumpkin", 1},
        {"dirt", "mud", 1}, {"dirt", "clay", 1}, {"dirt", "clay_ball", 4}};

    private static final Map<String, Long> BASE = new HashMap<>();
    static {
        String list = "kelp:2500 bamboo:3000 sugar_cane:4000 cactus:3500 wheat:2000 carrot:2500 potato:2500 "
          + "beetroot:2500 melon_slice:800 pumpkin:3000 nether_wart:3000 sweet_berries:1500 glow_berries:2000 "
          + "cocoa_beans:2000 apple:3000 chorus_fruit:3000 sea_pickle:2000 cobblestone:10 stone:20 dirt:5 "
          + "sand:20 gravel:20 netherrack:5 end_stone:50 obsidian:1000 coal:5000 raw_iron:15000 iron_ingot:18000 "
          + "raw_copper:4000 copper_ingot:5000 raw_gold:30000 gold_ingot:36000 redstone:4000 lapis_lazuli:6000 "
          + "quartz:8000 amethyst_shard:6000 diamond:250000 emerald:150000 ancient_debris:400000 netherite_scrap:420000 "
          + "netherite_ingot:2000000 rotten_flesh:500 bone:2000 bone_meal:600 string:1500 spider_eye:1500 "
          + "gunpowder:5000 ender_pearl:8000 blaze_rod:10000 ghast_tear:25000 slime_ball:5000 magma_cream:8000 "
          + "leather:3000 feather:1000 egg:800 beef:2500 porkchop:2500 chicken:2000 mutton:2000 rabbit:2500 "
          + "cod:2000 salmon:2500 ink_sac:1500 glow_ink_sac:3000 phantom_membrane:8000 prismarine_shard:4000 "
          + "prismarine_crystals:5000 shulker_shell:200000 nether_star:5000000 elytra:10000000 dragon_egg:50000000 "
          + "dragon_breath:15000 totem_of_undying:500000 trident:2000000 heavy_core:3000000 breeze_rod:15000 "
          + "enchanted_golden_apple:5000000 echo_shard:100000 nautilus_shell:30000 heart_of_the_sea:750000 "
          + "disc_fragment_5:50000 wither_skeleton_skull:300000 honeycomb:3000 honey_bottle:3000 milk_bucket:12000 "
          + "book:4000 glow_lichen:50 vine:50 clay_ball:100 flint:100 glowstone_dust:2500 snowball:10 "
          + "turtle_scute:20000 armadillo_scute:10000 goat_horn:20000 name_tag:50000 saddle:50000 "
          + "gilded_blackstone:20000 netherite_upgrade_smithing_template:1000000 experience_bottle:20000 water_bucket:11000 lava_bucket:16000 bucket:10000";
        for (String s : list.split(" ")) {
            String[] p = s.split(":");
            BASE.put("minecraft:" + p[0], Long.parseLong(p[1]));
        }
    }

    public static void load(MinecraftServer server) {
        loadCategories();
        loadEnchants(server);
        Map<String, Entry> saved = Config.read("prices.json",
                new TypeToken<TreeMap<String, Entry>>() {}.getType(), new TreeMap<String, Entry>());
        Map<String, List<Recipe>> recipes = recipes(server);
        lastRecipes = recipes;

        // Valeurs de départ des objets fabriqués : 80 % des ingrédients (seulement pour les nouveaux objets).
        Map<String, Long> value = new HashMap<>();
        for (Item item : BuiltInRegistries.ITEM) value.put(id(item), BASE.getOrDefault(id(item), guess(item)));
        for (int pass = 0; pass < 6; pass++) {
            recipes.forEach((out, list) -> {
                if (BASE.containsKey(out)) return;
                long best = Long.MAX_VALUE;
                for (Recipe r : list) {
                    long sum = 0;
                    for (List<String> slot : r.slots)
                        sum += slot.stream().mapToLong(i -> value.getOrDefault(i, 0L)).min().orElse(0);
                    best = Math.min(best, (long) (sum * 0.8 / r.count));
                }
                if (best != Long.MAX_VALUE) value.merge(out, best, Math::max);
            });
        }

        items = new TreeMap<>();
        items.putAll(saved);
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR) continue;
            String id = id(item);
            if (items.containsKey(id)) continue;
            String path = id.substring(id.indexOf(':') + 1);
            Entry e = new Entry();
            e.sell = forbidden(path) || path.endsWith("spawn_egg") ? 0 : value.get(id);
            e.buy = forbidden(path) || notBuyable(path) ? 0 : (long) (value.get(id) * buyRatio(value.get(id)));
            if (path.endsWith("spawn_egg")) e.buy = 50_000_000;
            e.category = category(item, path);
            items.put(id, e);
        }
        Config.write("prices.json", items);
        computeEffective(recipes);
        buildOffers(server);
    }

    /** Plus l'objet est courant, plus la marge à l'achat est faible (toujours au-dessus de la revente). */
    private static double buyRatio(long value) {
        if (value <= 10_000) return 1.5;
        if (value <= 100_000) return 2.5;
        return Config.s.buyMultiplier;
    }

    private static Map<String, List<Recipe>> lastRecipes = new HashMap<>();

    public static long effectiveSell(String id) { return effectiveSell.getOrDefault(id, 0L); }

    public static Map<String, long[]> snapshot() {
        Map<String, long[]> m = new HashMap<>();
        for (String id : items.keySet()) {
            long s = effectiveSell(id), b = buyPrice(id);
            if (s > 0 || b > 0) m.put(id, new long[]{s, b});
        }
        return m;
    }

    public static Map<String, Long> enchantSnapshot() {
        Map<String, Long> m = new HashMap<>();
        enchants.forEach((k, v) -> m.put(k, (long) (v * Config.s.priceMultiplier)));
        return m;
    }

    public static void reapply(MinecraftServer server) {
        computeEffective(lastRecipes);
        buildOffers(server);
        Config.write("prices.json", items);
    }

    /** Retourne null si tout va bien, sinon le message d'erreur. */
    public static String edit(MinecraftServer server, String id, boolean sellSide, long amount) {
        Entry e = items.get(id);
        if (e == null) return "§cObjet inconnu : " + id;
        long stored = Math.round(amount / Config.s.priceMultiplier);
        long sell = sellSide ? stored : e.sell, buy = sellSide ? e.buy : stored;
        if (buy > 0 && sell > 0 && sell * 1.25 > buy)
            return "§cLe prix d'achat doit dépasser le prix de vente d'au moins 25 %.";
        e.sell = sell;
        e.buy = buy;
        reapply(server);
        return null;
    }

    private record Recipe(List<List<String>> slots, int count) {}

    private static Map<String, List<Recipe>> recipes(MinecraftServer server) {
        Map<String, List<Recipe>> map = new HashMap<>();
        var context = SlotDisplayContext.fromLevel(server.overworld());
        for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
            var recipe = holder.value();
            List<List<String>> slots = new ArrayList<>();
            for (Ingredient ing : recipe.placementInfo().ingredients())
                slots.add(ing.items().map(h -> id(h.value())).toList());
            if (slots.isEmpty()) continue;
            for (RecipeDisplay d : recipe.display()) {
                for (ItemStack out : d.result().resolveForStacks(context)) {
                    if (!out.isEmpty())
                        map.computeIfAbsent(id(out.getItem()), k -> new ArrayList<>()).add(new Recipe(slots, out.getCount()));
                }
            }
        }
        // Poudre de béton -> béton (au contact de l'eau)
        for (Item item : BuiltInRegistries.ITEM) {
            String id = id(item);
            if (id.endsWith("_concrete_powder"))
                map.computeIfAbsent(id.replace("_powder", ""), k -> new ArrayList<>())
                        .add(new Recipe(List.of(List.of(id)), 1));
        }
        return map;
    }

    /** Applique le multiplicateur puis plafonne les ventes : acheter puis revendre/fabriquer perd toujours. */
    private static void computeEffective(Map<String, List<Recipe>> recipes) {
        effectiveSell.clear();
        double m = Config.s.priceMultiplier;
        items.forEach((id, e) -> {
            long sell = (long) (Math.max(0, e.sell) * m);
            long buy = buyPrice(id);
            if (buy > 0) sell = Math.min(sell, (long) (buy * 0.8));
            effectiveSell.put(id, sell);
        });
        recipes.forEach((out, list) -> {
            for (Recipe r : list) {
                double cost = 0;
                boolean allBuyable = true;
                for (List<String> slot : r.slots) {
                    long min = Long.MAX_VALUE;
                    for (String i : slot) {
                        long buy = buyPrice(i);
                        if (buy <= 0) continue;
                        // les seaux et bouteilles sont rendus après fabrication
                        if (i.endsWith("_bucket")) buy -= effectiveSell.getOrDefault("minecraft:bucket", 0L);
                        if (i.endsWith("honey_bottle")) buy -= effectiveSell.getOrDefault("minecraft:glass_bottle", 0L);
                        min = Math.min(min, Math.max(0, buy));
                    }
                    if (min == Long.MAX_VALUE) { allBuyable = false; break; }
                    cost += min;
                }
                if (allBuyable) cap(out, (long) (cost * 0.9 / r.count));
            }
        });
        for (Object[] b : BREAKS) {
            long buy = buyPrice("minecraft:" + b[0]);
            if (buy > 0) cap("minecraft:" + b[1], (long) (buy * 0.9 / (int) b[2]));
        }
    }

    private static void cap(String id, long max) {
        Long cur = effectiveSell.get(id);
        if (cur != null && cur > max) effectiveSell.put(id, max);
    }

    public static long buyPrice(String id) {
        Entry e = items.get(id);
        return e == null || e.buy <= 0 ? 0 : (long) (e.buy * Config.s.priceMultiplier);
    }

    /** Valeur de vente d'UN objet de la pile (durabilité et enchantements compris). */
    public static long sellValue(ItemStack stack) {
        if (stack.isEmpty() || SpecialTools.isSpecial(stack)) return 0;
        long base = effectiveSell.getOrDefault(id(stack.getItem()), 0L);
        if (base <= 0) return 0;
        // Ne jamais faire disparaître le contenu d'une shulker box ou d'un sac
        var box = stack.get(DataComponents.CONTAINER);
        if (box != null && box.nonEmptyItems().iterator().hasNext()) return 0;
        var bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && !bundle.isEmpty()) return 0;
        if (stack.isDamageableItem())
            base = (long) (base * (double) (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage());
        for (var en : EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()) {
            String key = en.getKey().unwrapKey().map(k -> k.identifier().toString()).orElse("");
            base = Money.plus(base, enchantValue(key, en.getIntValue()));
        }
        return base;
    }

    private static long enchantValue(String id, int level) {
        long unit = (long) (enchants.getOrDefault(id, 0L) * Config.s.priceMultiplier);
        return Money.times(unit, 1L << Math.min(20, Math.max(0, level - 1)));
    }

    public static List<Offer> offers(String category) { return offers.getOrDefault(category, List.of()); }

    private static void buildOffers(MinecraftServer server) {
        offers.clear();
        for (String id : items.keySet()) {
            long price = buyPrice(id);
            Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElse(null);
            if (item == null || price <= 0 || item == Items.ENCHANTED_BOOK) continue;
            add(items.get(id).category, new ItemStack(item), price);
        }
        if (buyPrice("minecraft:enchanted_book") > 0) {
            server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(ref -> {
                String key = ref.key().identifier().toString();
                if (enchants.getOrDefault(key, 0L) <= 0) return;
                for (int lvl = 1; lvl <= ref.value().getMaxLevel(); lvl++) {
                    ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
                    book.enchant(ref, lvl);
                    long price = Money.plus(buyPrice("minecraft:enchanted_book"),
                            Money.times(enchantValue(key, lvl), (long) Math.ceil(Config.s.buyMultiplier)));
                    add("enchantements", book, price);
                }
            });
        }
        // Potions : achat seulement si le prix dépasse la revente de l'objet
        for (Item type : new Item[]{Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION}) {
            long price = Math.max(Config.s.potionBuyPrice, 2 * effectiveSell.getOrDefault(id(type), 0L));
            if (price <= 0) continue;
            BuiltInRegistries.POTION.listElements()
                    .forEach(p -> add("potions", PotionContents.createItemStack(type, p), price));
        }
    }

    private static void add(String category, ItemStack stack, long price) {
        offers.computeIfAbsent(category, k -> new ArrayList<>()).add(new Offer(stack, price));
    }

    public static String id(Item item) { return BuiltInRegistries.ITEM.getKey(item).toString(); }

    private static boolean forbidden(String p) {
        return p.contains("command_block") || p.startsWith("structure_") || p.contains("spawner")
                || p.startsWith("test_") || Set.of("air", "barrier", "bedrock", "jigsaw", "debug_stick", "light",
                "knowledge_book", "end_portal_frame", "reinforced_deepslate").contains(p);
    }

    /** Fortune ou poudre d'os rendraient ces achats exploitables. */
    private static boolean notBuyable(String p) {
        return p.endsWith("_ore") || p.endsWith("_bud") || p.endsWith("_cluster") || p.startsWith("budding_")
                || Set.of("bone_meal", "bone", "bone_block", "written_book", "filled_map", "potion",
                "splash_potion", "lingering_potion", "tipped_arrow").contains(p);
    }

    private static long guess(Item item) {
        String p = id(item).substring(id(item).indexOf(':') + 1);
        if (p.endsWith("_log") || p.endsWith("_stem") && !p.contains("mushroom")) return 200;
        if (p.endsWith("_smithing_template")) return 500_000;
        if (p.startsWith("music_disc")) return 100_000;
        if (p.endsWith("_pottery_sherd") || p.endsWith("_banner_pattern")) return 50_000;
        if (p.endsWith("_sapling") || p.endsWith("_seeds")) return 100;
        if (p.endsWith("_head") || p.endsWith("_skull")) return 100_000;
        if (p.endsWith("_ore")) return 20_000;
        Rarity r = new ItemStack(item).getRarity();
        return r == Rarity.EPIC ? 500_000 : r == Rarity.RARE ? 100_000 : r == Rarity.UNCOMMON ? 10_000 : 50;
    }

    private static String category(Item item, String p) {
        if (p.endsWith("spawn_egg")) return "oeufs";
        if (p.endsWith("_ore") || p.endsWith("_ingot") || p.startsWith("raw_") || p.endsWith("_nugget")
                || Set.of("diamond", "emerald", "coal", "redstone", "lapis_lazuli", "quartz", "amethyst_shard",
                "ancient_debris", "netherite_scrap").contains(p)) return "minerais";
        if (p.matches(".*(_helmet|_chestplate|_leggings|_boots|elytra|shield)")) return "armures";
        if (p.matches(".*(_sword|_axe|_pickaxe|_shovel|_hoe|_spear|bow|trident|mace|arrow)")) return "outils";
        if (p.equals("enchanted_book")) return "enchantements";
        if (p.matches(".*(nether|crimson|warped|blaze|ghast|soul_|blackstone|basalt|magma|glowstone).*")) return "nether";
        if (p.matches("(.*(end_stone|purpur|chorus|shulker|dragon|ender).*)|end_.*")) return "end";
        if (new ItemStack(item).has(DataComponents.FOOD)) return "nourriture";
        if (p.matches(".*(sapling|seeds|wheat|kelp|bamboo|cactus|sugar_cane|flower|tulip|leaves|grass|fern|vine|mushroom|coral|moss|azalea|orchid|poppy|dandelion|rose|lilac|peony).*")) return "nature";
        if (p.matches(".*(_log|_wood|_planks|_stem|_hyphae)")) return "bois";
        if (p.matches(".*(_stairs|_slab|_wall|_door|_trapdoor|_fence|_fence_gate)")) return "construction";
        if (p.matches(".*(glass|carpet|wool|lantern|torch|candle|banner|_bed|bookshelf|sign|painting|frame|pot|concrete|terracotta).*")) return "decoration";
        if (item instanceof BlockItem) return "blocs";
        return "divers";
    }

    private static void loadCategories() {
        String[][] d = {{"minerais", "Minerais et lingots", "diamond"}, {"bois", "Bois", "oak_log"},
            {"blocs", "Pierres et blocs", "stone"}, {"construction", "Escaliers, dalles, portes", "oak_stairs"},
            {"decoration", "Décoration et lumières", "lantern"}, {"nature", "Plantes et cultures", "wheat"},
            {"nourriture", "Nourriture", "golden_apple"}, {"nether", "Nether", "netherrack"}, {"end", "End", "end_stone"},
            {"armures", "Armures", "diamond_chestplate"}, {"outils", "Outils et armes", "diamond_sword"},
            {"enchantements", "Livres enchantés", "enchanted_book"}, {"potions", "Potions", "potion"},
            {"oeufs", "Œufs d'apparition", "cow_spawn_egg"}, {"divers", "Objets rares et divers", "totem_of_undying"}};
        List<Category> def = new ArrayList<>();
        for (String[] c : d) def.add(new Category(c[0], c[1], "minecraft:" + c[2]));
        categories = Config.read("categories.json", new TypeToken<ArrayList<Category>>() {}.getType(), def);
        Config.write("categories.json", categories);
    }

    private static void loadEnchants(MinecraftServer server) {
        enchants = Config.read("enchantments.json", new TypeToken<TreeMap<String, Long>>() {}.getType(), new TreeMap<String, Long>());
        server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(ref -> {
            String key = ref.key().identifier().toString();
            long def = key.contains("curse") ? 0 : key.endsWith("mending") ? 500_000 : 25_000;
            enchants.putIfAbsent(key, def);
        });
        Config.write("enchantments.json", enchants);
    }
}
