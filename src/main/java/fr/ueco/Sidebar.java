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
            Bank.Account a = Bank.touch(p);
            long[] now = {a.money, a.shards};
            long[] old = shown.put(p.getUUID(), now);
            if (old != null && old[0] == now[0] && old[1] == now[1]) continue;
            if (old == null) create(p);
            line(p, "l5", 5, " ");
            line(p, "l4", 4, "§7Votre argent :");
            line(p, "l3", 3, "§a§l" + Money.format(now[0]));
            line(p, "l2", 2, "§7Vos shards :");
            line(p, "l1", 1, "§b§l" + Money.compact(now[1]));
            line(p, "l0", 0, "  ");
        }
    }

    private static void create(ServerPlayer p) {
        Objective objective = new Objective(new Scoreboard(), ID, ObjectiveCriteria.DUMMY,
                Component.literal("§6§l  ÉCONOMIE  "), ObjectiveCriteria.RenderType.INTEGER, false, BlankFormat.INSTANCE);
        p.connection.send(new ClientboundSetObjectivePacket(objective, 0));
        p.connection.send(new ClientboundSetDisplayObjectivePacket(DisplaySlot.SIDEBAR, objective));
    }

    private static void line(ServerPlayer p, String key, int order, String text) {
        p.connection.send(new ClientboundSetScorePacket(key, ID, order,
                Optional.of(Component.literal(text)), Optional.of(BlankFormat.INSTANCE)));
    }
}
