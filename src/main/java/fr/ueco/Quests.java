package fr.ueco;

import com.google.gson.reflect.TypeToken;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.ServerStatsCounter;
import net.minecraft.stats.Stats;
import java.util.*;

/**
 * Quêtes uniques. La progression vient des statistiques vanilla, comptées depuis la première
 * connexion avec le mod. Chaque quête exige aussi un minimum de temps de jeu : on ne peut pas
 * tout valider en quelques minutes, même avec une ferme.
 */
public class Quests {
    public static class Quest {
        public String id, name, icon, type, difficulty, what;
        public List<String> targets = new ArrayList<>();
        public long amount, reward, minMinutes;
    }

    public static List<Quest> list = new ArrayList<>();
    private static final Map<UUID, Set<String>> notified = new HashMap<>();
    private static int ticks;

    public static void load() {
        list = Config.read("quests.json", new TypeToken<ArrayList<Quest>>() {}.getType(), defaults());
        Config.write("quests.json", list);
    }

    private static Quest q(String id, String name, String icon, String type, String diff, String what,
                           long amount, long reward, long min, String... targets) {
        Quest q = new Quest();
        q.id = id; q.name = name; q.icon = "minecraft:" + icon; q.type = type; q.difficulty = diff; q.what = what;
        q.amount = amount; q.reward = reward; q.minMinutes = min;
        for (String t : targets) q.targets.add("minecraft:" + t);
        return q;
    }

    private static ArrayList<Quest> defaults() {
        ArrayList<Quest> l = new ArrayList<>();
        String logs[] = {"oak_log", "spruce_log", "birch_log", "jungle_log", "acacia_log", "dark_oak_log", "mangrove_log", "cherry_log"};
        // Facile
        l.add(q("bucheron", "Bûcheron", "iron_axe", "MINE", "Facile", "troncs d'arbre", 300, 12, 20, logs));
        l.add(q("pierre", "Casseur de pierre", "stone_pickaxe", "MINE", "Facile", "blocs de pierre", 1000, 12, 20, "stone", "deepslate"));
        l.add(q("chasseur", "Chasseur", "stone_sword", "MOBS", "Facile", "monstres", 50, 12, 20));
        l.add(q("pecheur1", "Pêcheur", "fishing_rod", "FISH", "Facile", "prises", 30, 15, 25));
        l.add(q("marcheur1", "Promeneur", "leather_boots", "WALK", "Facile", "m à pied", 5000, 12, 20));
        l.add(q("fermier", "Fermier", "wheat", "MINE", "Facile", "cultures récoltées", 500, 15, 25, "wheat", "carrots", "potatoes", "beetroots"));
        // Moyen
        l.add(q("fer", "Mineur de fer", "iron_ingot", "MINE", "Moyen", "minerais de fer", 300, 35, 60, "iron_ore", "deepslate_iron_ore"));
        l.add(q("or", "Chercheur d'or", "gold_ingot", "MINE", "Moyen", "minerais d'or", 200, 35, 60, "gold_ore", "deepslate_gold_ore", "nether_gold_ore"));
        l.add(q("creeper", "Démineur", "gunpowder", "KILL", "Moyen", "creepers", 40, 35, 60, "creeper"));
        l.add(q("squelette", "Chasseur d'os", "bone", "KILL", "Moyen", "squelettes", 100, 40, 60, "skeleton"));
        l.add(q("canne", "Planteur de canne", "sugar_cane", "MINE", "Moyen", "cannes à sucre", 1500, 30, 50, "sugar_cane"));
        l.add(q("marcheur2", "Randonneur", "iron_boots", "WALK", "Moyen", "m à pied", 25000, 40, 60));
        l.add(q("pecheur2", "Pêcheur expert", "fishing_rod", "FISH", "Moyen", "prises", 150, 45, 75));
        l.add(q("vendeur1", "Petit marchand", "emerald", "SELL", "Moyen", "", 10_000_000L, 35, 60));
        // Difficile
        l.add(q("diamant", "Chercheur de diamants", "diamond", "MINE", "Difficile", "minerais de diamant", 100, 100, 180, "diamond_ore", "deepslate_diamond_ore"));
        l.add(q("emeraude", "Chercheur d'émeraudes", "emerald", "MINE", "Difficile", "minerais d'émeraude", 60, 90, 180, "emerald_ore", "deepslate_emerald_ore"));
        l.add(q("debris", "Archéologue du Nether", "ancient_debris", "MINE", "Difficile", "débris antiques", 40, 110, 180, "ancient_debris"));
        l.add(q("wither_sk", "Chasseur de wither squelettes", "wither_skeleton_skull", "KILL", "Difficile", "wither squelettes", 50, 100, 180, "wither_skeleton"));
        l.add(q("enderman", "Chasseur d'endermen", "ender_pearl", "KILL", "Difficile", "endermen", 100, 100, 180, "enderman"));
        l.add(q("vol", "Aventurier du ciel", "elytra", "FLY", "Difficile", "m en élytre", 20000, 90, 180));
        l.add(q("marcheur3", "Grand voyageur", "diamond_boots", "WALK", "Difficile", "m à pied", 100000, 110, 180));
        l.add(q("vendeur2", "Marchand", "gold_block", "SELL", "Difficile", "", 500_000_000L, 100, 180));
        // Extrême
        l.add(q("gardien", "Tueur de gardiens", "prismarine_shard", "KILL", "Extrême", "gardiens anciens", 3, 150, 300, "elder_guardian"));
        l.add(q("wither", "Tueur de Wither", "nether_star", "KILL", "Extrême", "Withers", 3, 180, 300, "wither"));
        l.add(q("dragon", "Tueur de dragon", "dragon_head", "KILL", "Extrême", "dragon de l'Ender", 1, 150, 240, "ender_dragon"));
        l.add(q("massacre", "Massacre", "netherite_sword", "MOBS", "Extrême", "monstres", 5000, 250, 480));
        l.add(q("vendeur3", "Magnat", "netherite_ingot", "SELL", "Extrême", "", 20_000_000_000L, 250, 480));
        return l;
    }

    private static long raw(Quest q, ServerPlayer p) {
        ServerStatsCounter st = p.getStats();
        return switch (q.type) {
            case "MINE" -> {
                long n = 0;
                for (String t : q.targets)
                    n += BuiltInRegistries.BLOCK.getOptional(Identifier.parse(t)).map(b -> (long) st.getValue(Stats.BLOCK_MINED.get(b))).orElse(0L);
                yield n;
            }
            case "KILL" -> {
                long n = 0;
                for (String t : q.targets)
                    n += BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(t)).map(e -> (long) st.getValue(Stats.ENTITY_KILLED.get(e))).orElse(0L);
                yield n;
            }
            case "MOBS" -> st.getValue(Stats.CUSTOM.get(Stats.MOB_KILLS));
            case "FISH" -> st.getValue(Stats.CUSTOM.get(Stats.FISH_CAUGHT));
            case "WALK" -> ((long) st.getValue(Stats.CUSTOM.get(Stats.WALK_ONE_CM)) + st.getValue(Stats.CUSTOM.get(Stats.SPRINT_ONE_CM))) / 100;
            case "FLY" -> (long) st.getValue(Stats.CUSTOM.get(Stats.AVIATE_ONE_CM)) / 100;
            case "SELL" -> Bank.touch(p).sold;
            default -> 0L;
        };
    }

    private static long resetMs() { return Math.max(1, Config.s.questResetHours) * 3_600_000L; }

    public static long reward(Quest q) { return Math.max(1, Math.round(q.reward * Config.s.questRewardMultiplier)); }

    /** Temps restant avant le prochain tirage, en ms. */
    public static long nextRollMs(ServerPlayer p) {
        return Math.max(0, resetMs() - (System.currentTimeMillis() - Bank.touch(p).qRollAt));
    }

    /** Les quêtes du cycle en cours (celles qui existent encore dans quests.json). */
    public static List<Quest> active(ServerPlayer p) {
        List<Quest> out = new ArrayList<>();
        for (String id : Bank.touch(p).qActive)
            for (Quest q : list) if (q.id.equals(id)) out.add(q);
        return out;
    }

    /** Tire de nouvelles quêtes si le cycle est fini. Retourne true si c'est le cas. */
    public static boolean refresh(ServerPlayer p) {
        Bank.Account a = Bank.touch(p);
        long now = System.currentTimeMillis();
        if (a.qRollAt != 0 && !a.qActive.isEmpty() && now - a.qRollAt < resetMs()) return false;
        Random rnd = new Random();
        List<Quest> pool = new ArrayList<>(list);
        List<Quest> picked = new ArrayList<>();
        for (String slot : Config.s.questSlots) {
            List<Quest> cands = new ArrayList<>();
            for (Quest q : pool)
                if (slot.equals("*") ? !q.difficulty.equals("Facile") : q.difficulty.equals(slot)) cands.add(q);
            if (cands.isEmpty()) cands = new ArrayList<>(pool);
            if (cands.isEmpty()) break;
            Quest q = cands.get(rnd.nextInt(cands.size()));
            picked.add(q);
            pool.remove(q);
        }
        a.qActive.clear();
        a.qDone.clear();
        a.qDoneAt.clear();
        for (Quest q : picked) {
            a.qActive.add(q.id);
            a.qBase.put(q.id, raw(q, p)); // départ de la quête
            a.qMinBase.put(q.id, a.playMinutes);
        }
        a.qRollAt = now;
        notified.remove(p.getUUID());
        Bank.save();
        return true;
    }

    private static void announceReset(ServerPlayer p) {
        p.sendSystemMessage(Component.literal("§e★ De nouvelles quêtes sont disponibles : tapez §f/quete§e."));
    }

    public static void ensure(ServerPlayer p) {
        if (refresh(p)) announceReset(p);
    }

    public static long progress(Quest q, ServerPlayer p) {
        Bank.Account a = Bank.touch(p);
        return Math.max(0, raw(q, p) - a.qBase.getOrDefault(q.id, raw(q, p)));
    }

    public static long minutes(Quest q, ServerPlayer p) {
        Bank.Account a = Bank.touch(p);
        return Math.max(0, a.playMinutes - a.qMinBase.getOrDefault(q.id, a.playMinutes));
    }

    public static boolean done(Quest q, ServerPlayer p) { return Bank.touch(p).qDone.contains(q.id); }

    public static boolean ready(Quest q, ServerPlayer p) {
        return !done(q, p) && progress(q, p) >= q.amount;
    }

    /** null si réussi, sinon le message d'erreur. */
    public static String claim(Quest q, ServerPlayer p) {
        if (!ready(q, p)) return "§cQuête non terminée.";
        Bank.Account a = Bank.touch(p);
        a.qDone.add(q.id);
        a.qDoneAt.put(q.id, System.currentTimeMillis());
        a.shards = Money.plus(a.shards, reward(q));
        Bank.save();
        p.sendSystemMessage(Component.literal("§a✔ Quête « " + q.name + " » terminée : §b+" + reward(q) + " shards"));
        return null;
    }

    public static String color(String difficulty) {
        return switch (difficulty) {
            case "Facile" -> "§a";
            case "Moyen" -> "§e";
            case "Difficile" -> "§c";
            default -> "§5";
        };
    }

    public static String objective(Quest q) {
        return switch (q.type) {
            case "SELL" -> "Vendre pour " + Money.format(q.amount) + " d'objets";
            case "MOBS" -> "Tuer " + q.amount + " monstres";
            case "FISH" -> "Pêcher " + q.amount + " fois";
            case "WALK" -> "Parcourir " + q.amount + " m à pied";
            case "FLY" -> "Voler " + q.amount + " m en élytre";
            case "KILL" -> "Tuer " + q.amount + " " + q.what;
            default -> "Miner " + q.amount + " " + q.what;
        };
    }

    /** Prévient le joueur une fois par connexion quand une quête est prête. */
    public static void tick(MinecraftServer server) {
        if (++ticks % 200 != 0) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p instanceof fr.ueco.bot.BotPlayer) continue;
            if (refresh(p)) announceReset(p);
            Set<String> seen = notified.computeIfAbsent(p.getUUID(), k -> new HashSet<>());
            for (Quest q : active(p)) {
                if (ready(q, p) && seen.add(q.id))
                    p.sendSystemMessage(Component.literal("§e★ Quête terminée : §f" + q.name + " §e- tapez §f/quete §epour réclamer."));
            }
        }
    }
}
