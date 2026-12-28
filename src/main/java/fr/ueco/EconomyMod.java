package fr.ueco;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class EconomyMod implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("UltimateEconomy");

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.playS2C().register(PricesPayload.TYPE, PricesPayload.CODEC);
        CommandRegistrationCallback.EVENT.register((dispatcher, access, env) -> {
            Commandes.register(dispatcher);
            fr.ueco.bot.Bots.register(dispatcher);
            fr.ueco.spawner.Spawners.register(dispatcher);
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            Config.load();
            Quests.load();
            Prices.load(server);
            Bank.load(server);
            Auction.load(server);
            fr.ueco.bot.Bots.load(server);
            fr.ueco.spawner.Spawners.load(server);
        });
        ServerTickEvents.END_SERVER_TICK.register(Sidebar::tick);
        ServerTickEvents.END_SERVER_TICK.register(Shards::tick);
        ServerTickEvents.END_SERVER_TICK.register(Quests::tick);
        ServerTickEvents.END_SERVER_TICK.register(NameTags::tick);
        ServerTickEvents.END_SERVER_TICK.register(fr.ueco.bot.Bots::tick);
        ServerTickEvents.END_SERVER_TICK.register(fr.ueco.spawner.Spawners::tick);
        fr.ueco.spawner.SpawnerEvents.register();
        ToolEvents.register();
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            Sidebar.forget(handler.player);
            Shards.forget(handler.player);
            NameTags.leave(handler.player, server);
            fr.ueco.bot.Bots.onDisconnect(handler.player);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            Bank.save();
            Auction.save();
            fr.ueco.bot.Bots.save();
            fr.ueco.spawner.Spawners.save();
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            Bank.touch(handler.player);
            Sidebar.forget(handler.player);
            PricesPayload.send(handler.player);
            Quests.ensure(handler.player);
            NameTags.join(handler.player, server);
        });
    }
}
