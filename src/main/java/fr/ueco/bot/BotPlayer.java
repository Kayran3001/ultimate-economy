package fr.ueco.bot;

import com.mojang.authlib.GameProfile;
import fr.ueco.EconomyMod;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import java.util.Set;
import java.util.UUID;

/** Un vrai joueur côté serveur (inventaire, santé, faim), piloté par un cerveau au lieu d'un clavier. */
public class BotPlayer extends ServerPlayer {
    public final BotBrain brain;
    public BlockPos home;
    private int errorPause;

    private BotPlayer(MinecraftServer server, ServerLevel level, GameProfile profile) {
        super(server, level, profile, ClientInformation.createDefault());
        this.brain = new BotBrain(this);
    }

    public static UUID uuidOf(String name) { return UUIDUtil.createOfflinePlayerUUID(name); }

    /** pos == null : le bot reprend sa position sauvegardée (redémarrage du serveur). */
    public static BotPlayer create(MinecraftServer server, String name, ServerLevel level, Vec3 pos) {
        GameProfile profile = new GameProfile(uuidOf(name), name);
        BotPlayer bot = new BotPlayer(server, level, profile);
        server.getPlayerList().placeNewPlayer(new FakeConnection(PacketFlow.SERVERBOUND), bot,
                new CommonListenerCookie(profile, 0, bot.clientInformation(), false));
        bot.stopRiding();
        if (pos != null) bot.teleportTo(level, pos.x, pos.y, pos.z, Set.of(), 0.0F, 0.0F, true);
        bot.setHealth(20.0F);
        bot.unsetRemoved();
        bot.getAttribute(Attributes.STEP_HEIGHT).setBaseValue(0.6F);
        bot.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        server.getPlayerList().broadcastAll(new ClientboundRotateHeadPacket(bot, (byte) (bot.yHeadRot * 256 / 360)), bot.level().dimension());
        server.getPlayerList().broadcastAll(ClientboundEntityPositionSyncPacket.of(bot), bot.level().dimension());
        bot.entityData.set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7f); // tous les calques de skin
        return bot;
    }

    @Override
    public void onEquipItem(EquipmentSlot slot, ItemStack previous, ItemStack stack) {
        if (!isUsingItem()) super.onEquipItem(slot, previous, stack);
    }

    @Override
    public void tick() {
        // les « touches » (avancer, sauter) doivent être posées avant que le joueur ne bouge
        if (errorPause > 0) {
            errorPause--;
        } else {
            try {
                brain.tick();
            } catch (RuntimeException e) {
                EconomyMod.LOG.error("Erreur du bot {}", getGameProfile().name(), e);
                errorPause = 200;
            }
        }
        if (level().getServer().getTickCount() % 10 == 0) {
            connection.resetPosition();
            level().getChunkSource().move(this);
        }
        try {
            super.tick();
            doTick();
        } catch (NullPointerException ignored) {
            // un joueur sans client peut déclencher des cas que le jeu ne prévoit pas
        }
    }

    /** Un bot qui meurt quitte la partie, puis revient au point d'apparition (voir Bots). */
    @Override
    public void die(DamageSource cause) {
        super.die(cause);
        setHealth(20.0F);
        foodData = new FoodData();
        Bots.onDeath(this);
        remove();
    }

    /** Fait partir le bot proprement, au prochain tick. */
    public void remove() {
        MinecraftServer server = level().getServer();
        server.schedule(new TickTask(server.getTickCount(), () ->
                connection.onDisconnect(new DisconnectionDetails(Component.literal("Bot retiré")))));
    }

    @Override
    public String getIpAddress() { return "127.0.0.1"; }
}
