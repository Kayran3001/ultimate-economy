package fr.ueco;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;

/** 1 shard par minute de jeu (réglable). Compte aussi les minutes de jeu pour les quêtes. */
public class Shards {
    private static final Map<UUID, Integer> ticks = new HashMap<>(), minuteTicks = new HashMap<>();

    public static void forget(ServerPlayer p) {
        ticks.remove(p.getUUID());
        minuteTicks.remove(p.getUUID());
    }

    public static void tick(MinecraftServer server) {
        int interval = Math.max(20, Config.s.shardIntervalSeconds * 20);
        boolean any = false;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p instanceof fr.ueco.bot.BotPlayer) continue;
            if (minuteTicks.merge(p.getUUID(), 1, Integer::sum) >= 1200) {
                minuteTicks.put(p.getUUID(), 0);
                Bank.touch(p).playMinutes++;
                any = true;
            }
            if (ticks.merge(p.getUUID(), 1, Integer::sum) < interval) continue;
            ticks.put(p.getUUID(), 0);
            Bank.Account a = Bank.touch(p);
            a.shards = Money.plus(a.shards, Config.s.shardsPerInterval);
            any = true;
            p.displayClientMessage(Component.literal("§b+" + Config.s.shardsPerInterval + " shard §7(total " + Money.compact(a.shards) + ")"), true);
        }
        if (any) Bank.save();
    }
}
