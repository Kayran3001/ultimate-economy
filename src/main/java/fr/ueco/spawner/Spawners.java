package fr.ueco.spawner;

import com.google.gson.reflect.TypeToken;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import fr.ueco.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.storage.LevelResource;
import java.io.IOException;
import java.nio.file.*;
import java.text.NumberFormat;
import java.util.*;
import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** Spawners façon DonutSMP : pile de spawners, stockage virtuel, vente et XP en un clic. */
public class Spawners {
    private static List<SpawnerData> list = new ArrayList<>();
    private static MinecraftServer server;
    private static Path file;
    private static int ticks;

    public static void load(MinecraftServer s) {
        server = s;
        SpawnerMobs.load();
        file = s.getWorldPath(LevelResource.ROOT).resolve("ultimate_economy_spawners.json");
        list = new ArrayList<>();
        if (!Files.exists(file)) return;
        try {
            List<SpawnerData> l = Config.GSON.fromJson(Files.readString(file), new TypeToken<ArrayList<SpawnerData>>() {}.getType());
            if (l != null) list = l;
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Spawners illisibles, fichier conservé : " + file, e);
        }
    }

    public static void save() {
        if (file != null) Config.writeAtomic(file, Config.GSON.toJson(list));
    }

    public static String fmt(long v) { return NumberFormat.getIntegerInstance(Locale.US).format(v); }

    public static String dimOf(ServerLevel level) { return level.dimension().identifier().toString(); }

    public static SpawnerData at(ServerLevel level, BlockPos pos) {
        String dim = dimOf(level);
        for (SpawnerData d : list)
            if (d.x == pos.getX() && d.y == pos.getY() && d.z == pos.getZ() && d.dim.equals(dim)) return d;
        return null;
    }

    public static String mobName(String id) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(id))
                .map(t -> t.getDescription().getString()).orElse(id);
    }

    public static boolean isAdmin(ServerPlayer p) {
        return Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(p.createCommandSourceStack());
    }

    public static boolean canUse(ServerPlayer p, SpawnerData d) {
        return !Config.s.spawnerOnlyOwner || d.owner.equals(p.getUUID().toString()) || isAdmin(p);
    }

    // ------------------------------------------------------------------ objet spawner

    public static ItemStack item(String mob, long stack) {
        ItemStack s = new ItemStack(Items.SPAWNER);
        CompoundTag tag = new CompoundTag();
        tag.putString("ueco_spawner", mob);
        tag.putLong("ueco_stack", stack);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        s.set(DataComponents.CUSTOM_NAME, Component.literal("§6§l" + mobName(mob) + " Spawner").withStyle(st -> st.withItalic(false)));
        s.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("§7Pile : §f" + fmt(stack)).withStyle(st -> st.withItalic(false)),
                Component.literal("§8Clic droit pour poser").withStyle(st -> st.withItalic(false)),
                Component.literal("§8Clic droit sur un spawner pour empiler").withStyle(st -> st.withItalic(false)))));
        return s;
    }

    public static String itemMob(ItemStack s) {
        if (s.isEmpty() || !s.is(Items.SPAWNER)) return null;
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        if (d == null) return null;
        String mob = d.copyTag().getStringOr("ueco_spawner", "");
        return mob.isEmpty() ? null : mob;
    }

    public static long itemStack(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d == null ? 1 : Math.max(1, d.copyTag().getLongOr("ueco_stack", 1));
    }

    // ------------------------------------------------------------------ pose, empilage, type

    public static void configureBlock(ServerLevel level, BlockPos pos, String mob) {
        // le spawner vanilla ne fait apparaître aucun mob (MaxNearbyEntities 0) mais garde son animation
        String nbt = "{MaxNearbyEntities:0s,RequiredPlayerRange:16s,SpawnData:{entity:{id:\"" + mob + "\"}}}";
        CommandSourceStack src = level.getServer().createCommandSourceStack().withLevel(level).withSuppressedOutput();
        level.getServer().getCommands().performPrefixedCommand(src,
                "data merge block " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " " + nbt);
    }

    public static SpawnerData place(ServerPlayer p, ServerLevel level, BlockPos pos, String mob, long stack) {
        SpawnerData d = new SpawnerData();
        d.dim = dimOf(level);
        d.x = pos.getX(); d.y = pos.getY(); d.z = pos.getZ();
        d.mob = mob;
        d.stack = Math.min(stack, Config.s.spawnerMaxStack);
        d.owner = p.getUUID().toString();
        d.lastTick = level.getGameTime();
        list.add(d);
        configureBlock(level, pos, mob);
        save();
        return d;
    }

    /** Retire le spawner : tout le stockage est vendu et l'XP donnée. Retourne l'objet qui contient toute la pile. */
    public static ItemStack dismantle(ServerPlayer p, SpawnerData d) {
        long money = sellAll(p, d, false);
        giveXp(p, d);
        list.remove(d);
        save();
        if (money > 0) p.sendSystemMessage(Component.literal("§a✔ Le stockage a été vendu pour §6" + Money.format(money)));
        return item(d.mob, d.stack);
    }

    // ------------------------------------------------------------------ actions du menu

    public static long value(SpawnerData d) {
        long total = 0;
        for (Map.Entry<String, Long> e : d.items.entrySet()) {
            Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(e.getKey())).orElse(null);
            if (item != null) total = Money.plus(total, Money.times(Prices.sellValue(new ItemStack(item)), e.getValue()));
        }
        return total;
    }

    /** Vend tout ce qui a un prix. Retourne l'argent reçu (0 si rien ou si la limite de solde est atteinte). */
    public static long sellAll(ServerPlayer p, SpawnerData d, boolean announce) {
        long total = value(d);
        if (total <= 0) return 0;
        Bank.Account me = Bank.touch(p);
        if (!Bank.add(me, total)) {
            if (announce) p.sendSystemMessage(Config.msg("limit"));
            return 0;
        }
        me.sold = Money.plus(me.sold, total);
        d.items.entrySet().removeIf(e -> {
            Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(e.getKey())).orElse(null);
            return item != null && Prices.sellValue(new ItemStack(item)) > 0;
        });
        Bank.save();
        save();
        if (announce) p.sendSystemMessage(Config.msg("sold", "amount", Money.format(total)));
        return total;
    }

    public static long giveXp(ServerPlayer p, SpawnerData d) {
        long xp = Math.min((long) d.xp, 1_000_000_000L);
        if (xp <= 0) return 0;
        d.xp -= xp;
        p.giveExperiencePoints((int) xp);
        save();
        return xp;
    }

    // ------------------------------------------------------------------ production

    /** { objets par heure, argent par heure, XP par heure } pour toute la pile. */
    public static double[] rates(SpawnerData d) {
        SpawnerMobs.Mob m = SpawnerMobs.mobs.get(d.mob);
        if (m == null) return new double[]{0, 0, 0};
        double perKill = 0, money = 0;
        for (SpawnerMobs.Drop dr : m.drops) {
            Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(dr.item)).orElse(null);
            if (item == null) continue;
            perKill += dr.average();
            money += dr.average() * Prices.sellValue(new ItemStack(item));
        }
        double kills = d.stack * Config.s.spawnerKillsPerHour;
        return new double[]{perKill * kills, money * kills, m.xp * kills};
    }

    public static long capacity(SpawnerData d) { return Money.times(d.stack, Config.s.spawnerCapacityPerSpawner); }

    public static void tick(MinecraftServer s) {
        if (++ticks % 20 != 0 || list.isEmpty()) return;
        boolean changed = false;
        for (Iterator<SpawnerData> it = list.iterator(); it.hasNext(); ) {
            SpawnerData d = it.next();
            ServerLevel level = null;
            for (ServerLevel l : s.getAllLevels()) if (dimOf(l).equals(d.dim)) level = l;
            BlockPos pos = new BlockPos(d.x, d.y, d.z);
            if (level == null || !level.hasChunkAt(pos)) continue;
            if (ticks % 200 == 0 && !level.getBlockState(pos).is(net.minecraft.world.level.block.Blocks.SPAWNER)) {
                it.remove(); // détruit par une explosion ou un autre mod
                changed = true;
                continue;
            }
            long now = level.getGameTime();
            double dt = Math.max(0, now - d.lastTick) / 20.0;
            d.lastTick = now;
            if (!level.hasNearbyAlivePlayer(d.x + 0.5, d.y + 0.5, d.z + 0.5, Config.s.spawnerRange)) continue;
            if (produce(d, dt)) changed = true;
        }
        if (changed && ticks % 100 == 0) save();
    }

    private static boolean produce(SpawnerData d, double dt) {
        SpawnerMobs.Mob m = SpawnerMobs.mobs.get(d.mob);
        if (m == null) return false;
        d.killCarry += d.stack * Config.s.spawnerKillsPerHour * dt / 3600.0;
        long kills = (long) d.killCarry;
        if (kills <= 0) return false;
        d.killCarry -= kills;
        d.xp += kills * m.xp;
        long room = capacity(d) - d.totalItems();
        for (SpawnerMobs.Drop dr : m.drops) {
            if (room <= 0) break;
            double exact = kills * dr.average() + d.frac.getOrDefault(dr.item, 0.0);
            long whole = (long) exact;
            d.frac.put(dr.item, exact - whole);
            whole = Math.min(whole, room);
            if (whole <= 0) continue;
            d.items.merge(dr.item, whole, Long::sum);
            room -= whole;
        }
        return true;
    }

    // ------------------------------------------------------------------ commande

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        var root = literal("spawner").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS));
        root.then(literal("give").then(argument("joueur", StringArgumentType.word())
                .then(argument("mob", StringArgumentType.word()).suggests((c, b) -> SharedSuggestionProvider.suggest(
                        SpawnerMobs.mobs.keySet().stream().map(k -> k.replace("minecraft:", "")), b))
                        .executes(c -> give(c.getSource(), StringArgumentType.getString(c, "joueur"), StringArgumentType.getString(c, "mob"), 1))
                        .then(argument("pile", LongArgumentType.longArg(1))
                                .executes(c -> give(c.getSource(), StringArgumentType.getString(c, "joueur"),
                                        StringArgumentType.getString(c, "mob"), LongArgumentType.getLong(c, "pile")))))));
        root.then(literal("list").executes(c -> {
            c.getSource().sendSuccess(() -> Component.literal("§a" + list.size() + " spawner(s) posé(s)."), false);
            return 1;
        }));
        d.register(root);
    }

    private static int give(CommandSourceStack src, String player, String mob, long stack) {
        ServerPlayer p = src.getServer().getPlayerList().getPlayerByName(player);
        String id = mob.contains(":") ? mob : "minecraft:" + mob;
        if (p == null) { src.sendFailure(Component.literal("§cJoueur absent.")); return 0; }
        if (!SpawnerMobs.mobs.containsKey(id) || BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(id)).isEmpty()) {
            src.sendFailure(Component.literal("§cMob inconnu ou absent de spawners.json."));
            return 0;
        }
        p.getInventory().placeItemBackInInventory(item(id, Math.min(stack, Config.s.spawnerMaxStack)));
        src.sendSuccess(() -> Component.literal("§aSpawner " + mobName(id) + " (pile " + fmt(stack) + ") donné à " + p.getGameProfile().name()), false);
        return 1;
    }
}
