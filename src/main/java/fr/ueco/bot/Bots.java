package fr.ueco.bot;

import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import fr.ueco.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** Registre des bots, sauvegarde de leur liste (le reste est dans les données joueur du monde) et commande /bot. */
public class Bots {
    public static class Data {
        public String name;
        public boolean hasHome;
        public int hx, hy, hz;
    }

    private record Pending(String name, int[] ticks) {}

    private static List<Data> data = new ArrayList<>();
    private static final Map<String, BotPlayer> online = new HashMap<>();
    private static final List<Pending> pending = new ArrayList<>();
    private static MinecraftServer server;
    private static Path file;

    public static void load(MinecraftServer s) {
        server = s;
        file = s.getWorldPath(LevelResource.ROOT).resolve("ultimate_economy_bots.json");
        data = new ArrayList<>();
        online.clear();
        pending.clear();
        if (Files.exists(file)) {
            try {
                List<Data> l = Config.GSON.fromJson(Files.readString(file), new TypeToken<ArrayList<Data>>() {}.getType());
                if (l != null) data = l;
            } catch (IOException | RuntimeException e) {
                EconomyMod.LOG.error("Liste des bots illisible : {}", file, e);
            }
        }
        for (Data d : new ArrayList<>(data)) {
            try {
                BotPlayer bot = BotPlayer.create(s, d.name, s.overworld(), null);
                if (d.hasHome) bot.home = new BlockPos(d.hx, d.hy, d.hz);
                online.put(d.name.toLowerCase(), bot);
            } catch (RuntimeException e) {
                EconomyMod.LOG.error("Impossible de relancer le bot {}", d.name, e);
            }
        }
    }

    public static void save() {
        if (file == null) return;
        for (Data d : data) {
            BotPlayer b = online.get(d.name.toLowerCase());
            if (b != null && b.home != null) { d.hasHome = true; d.hx = b.home.getX(); d.hy = b.home.getY(); d.hz = b.home.getZ(); }
        }
        Config.writeAtomic(file, Config.GSON.toJson(data));
    }

    public static boolean isBotUuid(String uuid) {
        for (Data d : data) if (BotPlayer.uuidOf(d.name).toString().equals(uuid)) return true;
        return false;
    }

    public static void onDisconnect(ServerPlayer p) {
        if (p instanceof BotPlayer) online.values().removeIf(b -> b == p);
    }

    public static void onDeath(BotPlayer bot) {
        online.values().removeIf(b -> b == bot);
        pending.add(new Pending(bot.getGameProfile().name(), new int[]{100}));
    }

    public static void tick(MinecraftServer s) {
        if (pending.isEmpty()) return;
        Iterator<Pending> it = pending.iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            if (--p.ticks()[0] > 0) continue;
            it.remove();
            if (data.stream().noneMatch(d -> d.name.equalsIgnoreCase(p.name()))) continue; // retiré entre-temps
            try {
                BotPlayer bot = BotPlayer.create(s, p.name(), s.overworld(), null);
                data.stream().filter(d -> d.name.equalsIgnoreCase(p.name()) && d.hasHome).findFirst()
                        .ifPresent(d -> bot.home = new BlockPos(d.hx, d.hy, d.hz));
                online.put(p.name().toLowerCase(), bot);
            } catch (RuntimeException e) {
                EconomyMod.LOG.error("Retour du bot {} impossible", p.name(), e);
            }
        }
    }

    private static String randomName() {
        Random rnd = new Random();
        List<String> names = new ArrayList<>(Config.s.botNames);
        Collections.shuffle(names, rnd);
        for (String n : names) if (nameFree(n)) return n;
        String base = names.isEmpty() ? "Bot" : names.get(0);
        for (int i = 0; i < 50; i++) {
            String n = base + rnd.nextInt(1000);
            if (n.length() <= 16 && nameFree(n)) return n;
        }
        return null;
    }

    private static boolean nameFree(String n) {
        return n.matches("[A-Za-z0-9_]{3,16}") && !online.containsKey(n.toLowerCase())
                && server.getPlayerList().getPlayerByName(n) == null
                && data.stream().noneMatch(d -> d.name.equalsIgnoreCase(n));
    }

    /** null si réussi, sinon un message d'erreur. */
    public static String spawn(String name, ServerLevel level, Vec3 pos) {
        if (name == null || !nameFree(name)) return "§cNom invalide ou déjà utilisé (3 à 16 lettres, chiffres ou _).";
        try {
            BotPlayer bot = BotPlayer.create(server, name, level, pos);
            Data d = new Data();
            d.name = name;
            data.add(d);
            online.put(name.toLowerCase(), bot);
            save();
            return null;
        } catch (RuntimeException e) {
            EconomyMod.LOG.error("Création du bot {} impossible", name, e);
            return "§cImpossible de créer le bot, voir la console.";
        }
    }

    public static boolean remove(String name) {
        BotPlayer bot = online.remove(name.toLowerCase());
        boolean known = data.removeIf(d -> d.name.equalsIgnoreCase(name));
        pending.removeIf(p -> p.name().equalsIgnoreCase(name));
        if (bot != null) bot.remove();
        save();
        return bot != null || known;
    }

    // ------------------------------------------------------------------ commande

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        var root = literal("bot").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
        root.executes(c -> spawn(c, randomName()));
        root.then(literal("spawn").then(argument("nom", StringArgumentType.word()).executes(c -> spawn(c, StringArgumentType.getString(c, "nom")))));
        root.then(literal("remove").then(botArg().executes(c -> {
            String n = StringArgumentType.getString(c, "nom");
            if (!remove(n)) { c.getSource().sendFailure(Component.literal("§cBot inconnu.")); return 0; }
            c.getSource().sendSuccess(() -> Component.literal("§a" + n + " a quitté la partie."), false);
            return 1;
        })));
        root.then(literal("removeall").executes(c -> {
            for (String n : new ArrayList<>(data.stream().map(x -> x.name).toList())) remove(n);
            c.getSource().sendSuccess(() -> Component.literal("§aTous les bots ont été retirés."), false);
            return 1;
        }));
        root.then(literal("list").executes(c -> {
            String text = data.isEmpty() ? "§7Aucun bot." : "§aBots : §f" + String.join(", ", data.stream().map(x -> x.name).toList());
            c.getSource().sendSuccess(() -> Component.literal(text), false);
            return 1;
        }));
        root.then(literal("here").then(botArg().executes(c -> {
            ServerPlayer p = c.getSource().getPlayerOrException();
            BotPlayer b = online.get(StringArgumentType.getString(c, "nom").toLowerCase());
            if (b == null) { c.getSource().sendFailure(Component.literal("§cBot absent.")); return 0; }
            b.teleportTo(p.level(), p.getX(), p.getY(), p.getZ(), Set.of(), p.getYRot(), 0.0F, true);
            return 1;
        })));
        root.then(literal("status").then(botArg().executes(Bots::status)));
        d.register(root);
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, String> botArg() {
        return argument("nom", StringArgumentType.word()).suggests((c, b) ->
                SharedSuggestionProvider.suggest(data.stream().map(x -> x.name), b));
    }

    private static int spawn(CommandContext<CommandSourceStack> c, String name) throws CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        String err = name == null ? "§cAucun nom libre." : spawn(name, p.level(), p.position());
        if (err != null) { c.getSource().sendFailure(Component.literal(err)); return 0; }
        c.getSource().sendSuccess(() -> Component.literal("§a" + name + " est apparu. Il commence par couper du bois."), false);
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> c) {
        BotPlayer b = online.get(StringArgumentType.getString(c, "nom").toLowerCase());
        if (b == null) { c.getSource().sendFailure(Component.literal("§cBot absent.")); return 0; }
        Map<String, Integer> items = new TreeMap<>();
        for (ItemStack s : b.getInventory().getNonEquipmentItems())
            if (!s.isEmpty()) items.merge(s.getHoverName().getString(), s.getCount(), Integer::sum);
        StringBuilder inv = new StringBuilder();
        items.entrySet().stream().limit(10).forEach(e -> inv.append(e.getValue()).append("x ").append(e.getKey()).append(", "));
        Bank.Account a = Bank.touch(b);
        c.getSource().sendSuccess(() -> Component.literal("§a" + b.getGameProfile().name() + " §7| §f" + b.brain.status()
                + "\n§7Argent : §6" + Money.format(a.money) + " §7| Vie : §c" + (int) b.getHealth()
                + " §7| Faim : §6" + b.getFoodData().getFoodLevel()
                + "\n§7Inventaire : §f" + (inv.length() == 0 ? "vide" : inv)), false);
        return 1;
    }
}
