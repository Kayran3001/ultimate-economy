package fr.ueco;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class Config {
    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    public static final Path DIR = FabricLoader.getInstance().getConfigDir().resolve("ultimate_economy");

    public static class Settings {
        public String currencyName = "Dollars";
        public String currencySymbol = "$";
        public long startingBalance = 10_000;
        public long maxBalance = 1_000_000_000_000_000L;
        public long maxTransaction = 1_000_000_000_000L;
        public int maxBuyQuantity = 2304;
        public double buyMultiplier = 4.0;   // utilisé à la génération des prix
        public double priceMultiplier = 1.0; // multiplie achat ET vente
        public boolean sellAllKeepHotbar = true;
        public long potionBuyPrice = 100_000;
        public boolean sidebar = true;
        public int ahMaxListings = 20;          // annonces par joueur
        public int ahDurationHours = 48;         // durée d'une annonce
        public int ahMinPercentOfShopBuy = 0;    // 0 = prix libre ; 100 = jamais moins cher que la boutique
        public boolean botInfiniteFood = true;            // un bot sans nourriture ne meurt pas de faim
        public int botSellPercentOfShopBuy = 110;         // prix des bots à l'hôtel des ventes, en % du prix boutique
        public int botBuyMaxPercentOfShop = 150;          // un bot achète jusqu'à ce % du prix boutique
        public long botBuyBudgetPerHour = 200_000;        // dépense maximale d'un bot par heure
        public int botMaxPurchasesPerHour = 3;
        public List<String> botNames = new ArrayList<>(List.of("Lucas", "Emma", "Hugo", "Chloe", "Nathan", "Lea",
                "Louis", "Manon", "Jules", "Camille", "Gabriel", "Ines", "Arthur", "Sarah", "Noah", "Zoe"));
        public double spawnerKillsPerHour = 60;           // mobs « tués » par heure et par spawner de la pile
        public long spawnerMaxStack = 1_000_000;
        public long spawnerCapacityPerSpawner = 100_000;  // objets stockés par spawner de la pile
        public int spawnerRange = 32;                     // le spawner ne produit que si un joueur est à cette distance
        public boolean spawnerOnlyOwner = true;           // seul le propriétaire (ou un opérateur) utilise le spawner
        public boolean nameTags = true; // argent et shards au-dessus des têtes
        public int shardIntervalSeconds = 60;
        public long shardsPerInterval = 1;
        public int shardToolUses = 5000;
        public int questResetHours = 10; // les quêtes sont retirées au sort à ce rythme
        public double questRewardMultiplier = 3.0; // multiplie les récompenses de quests.json
        // une case par quête ; "*" = au hasard parmi Moyen, Difficile et Extrême
        public List<String> questSlots = new ArrayList<>(List.of("Facile", "Facile", "Moyen", "Difficile", "*"));
        public long shardPricePickaxe3 = 500;
        public long shardPricePickaxe5 = 700;
        public long shardPriceTreeAxe = 500;
        public long shardPricePickaxe3Eff = 1000;
        public long shardPricePickaxe5Eff = 1500;
    }

    public static Settings s = new Settings();
    private static Map<String, String> messages = new LinkedHashMap<>();

    public static void load() {
        s = read("config.json", Settings.class, new Settings());
        s.buyMultiplier = Math.max(1.25, s.buyMultiplier);
        if (!(s.priceMultiplier > 0)) s.priceMultiplier = 1;
        write("config.json", s);

        Map<String, String> def = new LinkedHashMap<>();
        def.put("sold", "§a✔ Vous avez vendu vos objets pour §6{amount} !");
        def.put("nothing", "§cAucun objet vendable.");
        def.put("bought", "§a✔ Achat : §f{qty} x {item} §apour §6{amount}");
        def.put("poor", "§cVous n'avez pas assez d'argent.");
        def.put("balance", "§aSolde : §6{amount}");
        def.put("paid", "§aVous avez envoyé §6{amount} §aà §f{player}");
        def.put("received", "§aVous avez reçu §6{amount} §ade §f{player}");
        def.put("invalid", "§cMontant ou joueur invalide.");
        def.put("limit", "§cLimite de transaction ou de solde dépassée.");
        messages = read("messages.json", new TypeToken<LinkedHashMap<String, String>>() {}.getType(), def);
        def.forEach(messages::putIfAbsent);
        write("messages.json", messages);
    }

    public static Component msg(String key, String... pairs) {
        String m = messages.getOrDefault(key, key);
        for (int i = 0; i + 1 < pairs.length; i += 2) m = m.replace("{" + pairs[i] + "}", pairs[i + 1]);
        return Component.literal(m);
    }

    /** Un fichier mal écrit arrête le chargement au lieu d'être écrasé. */
    public static <T> T read(String name, java.lang.reflect.Type type, T def) {
        Path p = DIR.resolve(name);
        if (!Files.exists(p)) return def;
        try (Reader r = Files.newBufferedReader(p, StandardCharsets.UTF_8)) {
            T v = GSON.fromJson(r, type);
            return v == null ? def : v;
        } catch (IOException | JsonParseException e) {
            throw new IllegalStateException("Fichier invalide : " + p, e);
        }
    }

    public static void write(String name, Object value) { writeAtomic(DIR.resolve(name), GSON.toJson(value)); }

    public static void writeAtomic(Path p, String text) {
        try {
            Files.createDirectories(p.getParent());
            Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
            Files.writeString(tmp, text, StandardCharsets.UTF_8);
            Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            EconomyMod.LOG.error("Ecriture impossible : {}", p, e);
        }
    }
}
