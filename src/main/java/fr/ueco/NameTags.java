package fr.ueco;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import java.util.*;

/**
 * Argent et shards au-dessus de la tête des joueurs, via des équipes envoyées par paquets
 * (rien n'est enregistré dans le monde). Les équipes ne servent qu'à l'affichage du nom.
 */
public class NameTags {
    private static final Map<UUID, PlayerTeam> teams = new HashMap<>();
    private static final Map<UUID, String> last = new HashMap<>();
    private static int ticks;

    private static String text(Bank.Account a) { return Rank.tag(a) + "|" + Money.format(a.money) + "|" + Money.compact(a.shards); }

    private static PlayerTeam team(ServerPlayer p) {
        PlayerTeam t = teams.computeIfAbsent(p.getUUID(), id -> {
            PlayerTeam n = new PlayerTeam(new Scoreboard(), "ue" + id.toString().replace("-", "").substring(0, 10));
            n.getPlayers().add(p.getScoreboardName());
            return n;
        });
        Bank.Account a = Bank.touch(p);
        t.setPlayerPrefix(Component.literal(Rank.tag(a) + " §a" + Money.format(a.money) + " §f"));
        t.setPlayerSuffix(Component.literal(" §b" + Money.compact(a.shards) + " shards"));
        last.put(p.getUUID(), text(a));
        return t;
    }

    public static void join(ServerPlayer p, MinecraftServer server) {
        if (!Config.s.nameTags) return;
        PlayerTeam mine = team(p);
        for (ServerPlayer other : server.getPlayerList().getPlayers()) {
            // le nouveau reçoit toutes les équipes, les autres reçoivent la sienne
            p.connection.send(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(other == p ? mine : team(other), true));
            if (other != p) other.connection.send(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(mine, true));
        }
    }

    public static void leave(ServerPlayer p, MinecraftServer server) {
        PlayerTeam t = teams.remove(p.getUUID());
        last.remove(p.getUUID());
        if (t == null) return;
        for (ServerPlayer other : server.getPlayerList().getPlayers())
            if (other != p) other.connection.send(ClientboundSetPlayerTeamPacket.createRemovePacket(t));
    }

    public static void tick(MinecraftServer server) {
        if (++ticks % 20 != 0 || !Config.s.nameTags) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            PlayerTeam t = teams.get(p.getUUID());
            if (t == null || text(Bank.touch(p)).equals(last.get(p.getUUID()))) continue;
            team(p); // met à jour le texte
            var packet = ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(t, false);
            for (ServerPlayer other : server.getPlayerList().getPlayers()) other.connection.send(packet);
        }
    }
}
