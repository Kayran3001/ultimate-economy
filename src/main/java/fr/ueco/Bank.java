package fr.ueco;

import com.google.gson.reflect.TypeToken;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Soldes, côté serveur uniquement, sauvegardés dans le dossier du monde. */
public class Bank {
    public static class Account {
        public String name;
        public long money;
        public long shards;
        public String rank; // grade (nom de Rank), null = MEMBRE
        public long sold, playMinutes; // total vendu, minutes de jeu (quêtes)
        public Map<String, Long> qBase = new HashMap<>(), qMinBase = new HashMap<>();
        public Set<String> qDone = new HashSet<>();
        public Map<String, Long> qDoneAt = new HashMap<>();
        public List<String> qActive = new ArrayList<>(); // les quêtes du cycle en cours
        public long qRollAt;                              // dernier tirage (ms)
        public String skin, skinSig; // pour afficher la tête hors ligne
    }

    private static Map<String, Account> accounts = new HashMap<>();
    private static Path file;

    public static void load(MinecraftServer server) {
        file = server.getWorldPath(LevelResource.ROOT).resolve("ultimate_economy_balances.json");
        accounts = new HashMap<>();
        if (!Files.exists(file)) return;
        try {
            Map<String, Account> m = Config.GSON.fromJson(Files.readString(file),
                    new TypeToken<HashMap<String, Account>>() {}.getType());
            if (m != null) accounts = m;
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Soldes illisibles, fichier conservé : " + file, e);
        }
    }

    public static void save() {
        if (file != null) Config.writeAtomic(file, Config.GSON.toJson(accounts));
    }

    public static Account touch(ServerPlayer p) {
        Account a = accounts.computeIfAbsent(p.getUUID().toString(), k -> {
            Account n = new Account();
            n.money = Config.s.startingBalance;
            return n;
        });
        a.name = p.getGameProfile().name();
        var textures = p.getGameProfile().properties().get("textures");
        if (!textures.isEmpty()) {
            var t = textures.iterator().next();
            a.skin = t.value();
            a.skinSig = t.signature();
        }
        return a;
    }

    public static Account byName(String name) {
        return accounts.values().stream().filter(a -> name.equalsIgnoreCase(a.name)).findFirst().orElse(null);
    }

    public static Map<String, Account> entries() { return accounts; }

    public static Collection<Account> all() { return accounts.values(); }

    public static boolean add(Account a, long amount) {
        if (amount < 0 || amount > Config.s.maxBalance - a.money) return false;
        a.money += amount;
        save();
        return true;
    }

    public static boolean take(Account a, long amount) {
        if (amount < 0 || a.money < amount) return false;
        a.money -= amount;
        save();
        return true;
    }

    public static boolean transfer(Account from, Account to, long amount) {
        if (from == to || amount <= 0 || from.money < amount || amount > Config.s.maxBalance - to.money) return false;
        from.money -= amount;
        to.money += amount;
        save();
        return true;
    }
}
