package fr.ueco;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ResolvableProfile;
import java.util.*;

/** Classement avec les têtes des joueurs ; l'argent ou les shards s'affichent au survol. */
public class TopMenu extends Menu {
    private static final int[] SLOTS = {4, 12, 14, 19, 20, 21, 22, 23, 24, 25, 28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
    private final ServerPlayer player;

    private TopMenu(int syncId, Inventory inv, ServerPlayer player, boolean shards) {
        super(syncId, inv, new SimpleContainer(54));
        this.player = player;
        for (int i = 0; i < 54; i++) box.setItem(i, icon(Items.BLACK_STAINED_GLASS_PANE, " "));
        List<Map.Entry<String, Bank.Account>> list = new ArrayList<>(Bank.entries().entrySet());
        list.sort(Comparator.comparingLong((Map.Entry<String, Bank.Account> e) -> shards ? e.getValue().shards : e.getValue().money)
                .reversed().thenComparing(e -> String.valueOf(e.getValue().name)));
        for (int i = 0; i < list.size() && i < SLOTS.length; i++) {
            Bank.Account a = list.get(i).getValue();
            String color = i == 0 ? "§6" : i == 1 ? "§f" : i == 2 ? "§c" : "§e";
            String value = shards ? "§7Shards : §b" + Money.compact(a.shards) : "§7Argent : §a" + Money.format(a.money);
            box.setItem(SLOTS[i], label(head(list.get(i).getKey(), a), color + "§l#" + (i + 1) + " §f" + a.name, value));
        }
        box.setItem(49, shards ? shardIcon(player) : balanceIcon(player));
        box.setItem(53, icon(Items.RED_STAINED_GLASS_PANE, "§c§lFermer"));
    }

    public static void open(ServerPlayer p, boolean shards) {
        Bank.Account me = Bank.touch(p);
        String title = shards ? "§bTop shards §8| §b" + Money.compact(me.shards) : "§6Top argent §8| §2" + Money.format(me.money);
        Menu.openTitled(p, title, () -> (id, inv) -> new TopMenu(id, inv, p, shards));
    }

    private static ItemStack head(String uuid, Bank.Account a) {
        ItemStack s = new ItemStack(Items.PLAYER_HEAD);
        UUID id = UUID.fromString(uuid);
        String name = a.name == null ? "?" : a.name;
        GameProfile gp = a.skin == null ? new GameProfile(id, name)
                : new GameProfile(id, name, new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", a.skin, a.skinSig))));
        s.set(DataComponents.PROFILE, ResolvableProfile.createResolved(gp));
        return s;
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player who) {
        if (slot == 53 && type == ClickType.PICKUP) player.closeContainer();
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player who, int index) { return ItemStack.EMPTY; }
}
