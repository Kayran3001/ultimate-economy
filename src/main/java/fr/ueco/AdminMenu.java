package fr.ueco;

import fr.ueco.spawner.Spawners;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import java.util.*;

/** Panneau d'administration (touche F4 ou /adminpanel) : raccourcis vers les menus, modes de jeu et grades. */
public class AdminMenu extends Menu {
    private final ServerPlayer player;
    private final Map<Integer, Runnable> buttons = new HashMap<>();

    private AdminMenu(int syncId, Inventory inv, ServerPlayer player) {
        super(syncId, inv, new SimpleContainer(54));
        this.player = player;
        draw();
    }

    public static void open(ServerPlayer p) {
        if (!Spawners.isAdmin(p)) {
            p.sendSystemMessage(Component.literal("§cVous n'avez pas la permission."));
            return;
        }
        Menu.openTitled(p, "§4§lAdmin Panel", () -> (id, inv) -> new AdminMenu(id, inv, p));
    }

    private void button(int slot, Item item, String name, String hint, Runnable action) {
        box.setItem(slot, icon(item, name, hint));
        buttons.put(slot, action);
    }

    private void gamemode(GameType type, String name) {
        player.closeContainer();
        player.gameMode.changeGameModeForPlayer(type);
        player.sendSystemMessage(Component.literal("§aMode de jeu : §f" + name));
    }

    private void draw() {
        buttons.clear();
        for (int i = 0; i < 54; i++) box.setItem(i, icon(Items.BLACK_STAINED_GLASS_PANE, " "));
        button(10, Items.GOLD_INGOT, "§6Vente", "§7/sell", () -> SellMenu.open(player));
        button(11, Items.EMERALD, "§aBoutique", "§7/shop", () -> ShopMenu.open(player));
        button(12, Items.BARREL, "§eHôtel des ventes", "§7/ah", () -> AuctionMenu.open(player));
        button(13, Items.AMETHYST_SHARD, "§bBoutique de shards", "§7/shardshop", () -> ShardShopMenu.open(player));
        button(14, Items.GOLD_BLOCK, "§6Classement", "§7/baltop", () -> TopMenu.open(player, false));
        button(15, Items.WRITABLE_BOOK, "§dQuêtes", "§7/quete", () -> QuestMenu.open(player));
        button(16, Items.ENDER_PEARL, "§5RTP", "§7/rtp", () -> {
            player.closeContainer();
            player.level().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), "rtp");
        });
        boolean god = player.isInvulnerable();
        button(19, god ? Items.TOTEM_OF_UNDYING : Items.IRON_CHESTPLATE, "§cInvincible : " + (god ? "§aON" : "§7OFF"),
                "§7Cliquer pour " + (god ? "désactiver" : "activer"), () -> {
                    player.setInvulnerable(!player.isInvulnerable());
                    draw();
                });
        button(20, Items.NAME_TAG, "§6Grades", "§7Donner un grade à un joueur", () -> RankMenu.open(player));
        button(28, Items.ENDER_EYE, "§7Spectateur", "§7gmsp", () -> gamemode(GameType.SPECTATOR, "Spectateur"));
        button(30, Items.GRASS_BLOCK, "§aCréatif", "§7gmcr", () -> gamemode(GameType.CREATIVE, "Créatif"));
        button(32, Items.MAP, "§eAventure", "§7gmad", () -> gamemode(GameType.ADVENTURE, "Aventure"));
        button(34, Items.IRON_SWORD, "§cSurvie", "§7gmsv", () -> gamemode(GameType.SURVIVAL, "Survie"));
        button(49, Items.RED_STAINED_GLASS_PANE, "§c§lFermer", "", player::closeContainer);
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player who) {
        if (type == ClickType.PICKUP && buttons.containsKey(slot) && !cooldown()) buttons.get(slot).run();
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player who, int index) { return ItemStack.EMPTY; }
}
