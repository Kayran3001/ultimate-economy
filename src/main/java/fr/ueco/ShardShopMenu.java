package fr.ueco;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import java.util.*;

public class ShardShopMenu extends Menu {
    private final ServerPlayer player;
    private final Map<Integer, Runnable> buttons = new HashMap<>();
    private SpecialTools.Kind selected;

    private ShardShopMenu(int syncId, Inventory inv, ServerPlayer player) {
        super(syncId, inv, new SimpleContainer(54));
        this.player = player;
        draw();
    }

    public static void open(ServerPlayer p) {
        Menu.openTitled(p, "§5Boutique de shards §8| §b" + Money.compact(Bank.touch(p).shards),
                () -> (id, inv) -> new ShardShopMenu(id, inv, p));
    }

    private void button(int slot, ItemStack icon, Runnable action) {
        box.setItem(slot, icon);
        buttons.put(slot, action);
    }

    private ItemStack product(SpecialTools.Kind k) {
        return label(SpecialTools.create(k, Config.s.shardToolUses, player.level().registryAccess()), k.title,
                "§7" + k.desc, "§7Utilisations : §e" + Config.s.shardToolUses,
                "§7Prix : §b" + Money.compact(k.price()) + " shards");
    }

    private void draw() {
        buttons.clear();
        for (int i = 0; i < 54; i++) box.setItem(i, icon(Items.PURPLE_STAINED_GLASS_PANE, " "));
        box.setItem(49, shardIcon(player));
        button(53, icon(Items.RED_STAINED_GLASS_PANE, "§c§lFermer"), player::closeContainer);
        if (selected == null) {
            int[] slots = {20, 22, 24, 30, 32};
            SpecialTools.Kind[] kinds = SpecialTools.Kind.values();
            for (int i = 0; i < kinds.length; i++) {
                SpecialTools.Kind k = kinds[i];
                ItemStack p = product(k);
                button(slots[i], label(p, null, "§7" + k.desc, "§7Utilisations : §e" + Config.s.shardToolUses,
                        "§7Prix : §b" + Money.compact(k.price()) + " shards", "§eCliquer pour acheter"),
                        () -> { selected = k; draw(); });
            }
        } else {
            box.setItem(13, product(selected));
            button(31, icon(Items.LIME_STAINED_GLASS_PANE, "§a§lCONFIRMER",
                    "§7Prix : §b" + Money.compact(selected.price()) + " shards"), this::buy);
            button(45, icon(Items.ARROW, "§fRetour"), () -> { selected = null; draw(); });
        }
    }

    private void buy() {
        SpecialTools.Kind k = selected;
        Bank.Account a = Bank.touch(player);
        if (k == null || a.shards < k.price()) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§cPas assez de shards."));
            return;
        }
        a.shards -= k.price();
        Bank.save();
        player.getInventory().placeItemBackInInventory(SpecialTools.create(k, Config.s.shardToolUses, player.level().registryAccess()));
        player.sendSystemMessage(net.minecraft.network.chat.Component.literal("§a✔ Achat : " + k.title + " §apour §b" + Money.compact(k.price()) + " shards"));
        selected = null; // retour à la liste : pas de double achat
        draw();
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player who) {
        if (type == ClickType.PICKUP && buttons.containsKey(slot) && !cooldown()) buttons.get(slot).run();
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player who, int index) { return ItemStack.EMPTY; }
}
