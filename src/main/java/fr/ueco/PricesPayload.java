package fr.ueco;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import java.util.*;

/** Prix envoyés aux joueurs qui ont le mod, pour l'infobulle des objets. */
public record PricesPayload(Map<String, long[]> items, Map<String, Long> enchants) implements CustomPacketPayload {
    public static final Type<PricesPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("ultimate_economy", "prices"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PricesPayload> CODEC =
            StreamCodec.of((buf, p) -> p.write(buf), PricesPayload::read);

    @Override
    public Type<? extends CustomPacketPayload> type() { return TYPE; }

    void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(items.size());
        items.forEach((k, v) -> { buf.writeUtf(k); buf.writeVarLong(v[0]); buf.writeVarLong(v[1]); });
        buf.writeVarInt(enchants.size());
        enchants.forEach((k, v) -> { buf.writeUtf(k); buf.writeVarLong(v); });
    }

    static PricesPayload read(RegistryFriendlyByteBuf buf) {
        Map<String, long[]> items = new HashMap<>();
        for (int n = buf.readVarInt(); n > 0; n--) items.put(buf.readUtf(), new long[]{buf.readVarLong(), buf.readVarLong()});
        Map<String, Long> enchants = new HashMap<>();
        for (int n = buf.readVarInt(); n > 0; n--) enchants.put(buf.readUtf(), buf.readVarLong());
        return new PricesPayload(items, enchants);
    }

    public static void send(ServerPlayer p) {
        if (ServerPlayNetworking.canSend(p, TYPE))
            ServerPlayNetworking.send(p, new PricesPayload(Prices.snapshot(), Prices.enchantSnapshot()));
    }

    public static void sendAll(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p);
    }
}
