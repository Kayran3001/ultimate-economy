package fr.ueco;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.BlankFormat;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import java.util.*;

/** Tableau à droite, envoyé à chaque joueur avec son propre solde et ses shards. */
public class Sidebar {
    private static final String ID = "ueco_money";
    private static final Map<UUID, long[]> shown = new HashMap<>();
    private static int ticks;

    public static void forget(ServerPlayer p) { shown.remove(p.getUUID()); }

    public static void tick(MinecraftServer server) {
        if (++ticks % 10 != 0 || !Config.s.sidebar) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p instanceof fr.ueco.bot.BotPlayer) continue;
            Bank.Account a = Bank.touch(p);
            long rank = 1;
            for (Bank.Account other : Bank.all()) if (other.money > a.money) rank++;
            var quests = Quests.active(p);
            long done = quests.stream().filter(q -> Quests.done(q, p)).count();
            long ready = quests.stream().filter(q -> Quests.ready(q, p)).count();
            long[] now = {a.money, a.shards, rank, done, ready, quests.size()};
            long[] old = shown.put(p.getUUID(), now);
            if (old != null && Arrays.equals(old, now)) continue;
            if (old == null) create(p);
            String rankColor = rank == 1 ? "§6" : rank == 2 ? "§f" : rank == 3 ? "§c" : "§e";
            line(p, "l10", 10, "§f» §e§l" + p.getGameProfile().name());
            line(p, "l9", 9, "§8§m              ");
            line(p, "l8", 8, "§7Argent §8· " + rankColor + "#" + rank);
            line(p, "l7", 7, "§a§l" + Money.format(now[0]));
            line(p, "l6", 6, " ");
            line(p, "l5", 5, "§7Shards");
            line(p, "l4", 4, "§b§l" + Money.compact(now[1]));
            line(p, "l3", 3, "  ");
            line(p, "l2", 2, "§7Quêtes §8· " + (ready > 0 ? "§e★ " + ready + " à réclamer" : "§d" + done + "/" + quests.size() + " terminées"));
            line(p, "l1", 1, "§8§m              ");
            line(p, "l0", 0, "§8/quete §7· §8/shardshop");
        }
    }

    private static void create(ServerPlayer p) {
        Objective objective = new Objective(new Scoreboard(), ID, ObjectiveCriteria.DUMMY,
                Component.literal("§6§l» ÉCONOMIE «"), ObjectiveCriteria.RenderType.INTEGER, false, BlankFormat.INSTANCE);
        p.connection.send(new ClientboundSetObjectivePacket(objective, 0));
        p.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, objective));
    }

    private static void line(ServerPlayer p, String key, int order, String text) {
        p.connection.send(new ClientboundSetScorePacket(key, ID, order,
                Optional.of(Component.literal(text)), Optional.of(BlankFormat.INSTANCE)));
    }
}
