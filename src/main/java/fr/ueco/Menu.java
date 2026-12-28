package fr.ueco;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import java.util.*;
import java.util.function.Supplier;

/** Coffre 6 lignes côté serveur : aucun mod nécessaire chez les joueurs. */
public abstract class Menu extends ChestMenu {
    protected final SimpleContainer box;
    private long lastClick;

    protected Menu(int syncId, Inventory inv, SimpleContainer box) {
        super(MenuType.GENERIC_9x6, syncId, inv, box, 6);
        this.box = box;
    }

    static void open(ServerPlayer p, String title, Supplier<Factory> factory) {
        openTitled(p, title + " §8| §2" + Money.format(Bank.touch(p).money), factory);
    }

    public static void openTitled(ServerPlayer p, String fullTitle, Supplier<Factory> factory) {
        p.openMenu(new SimpleMenuProvider((id, inv, pl) -> factory.get().create(id, inv), Component.literal(fullTitle)));
    }

    protected static ItemStack shardIcon(ServerPlayer p) {
        return icon(Items.AMETHYST_SHARD, "§bShards : " + Money.compact(Bank.touch(p).shards));
    }

    public interface Factory { Menu create(int syncId, Inventory inv); }

    protected boolean cooldown() {
        long now = System.currentTimeMillis();
        if (now - lastClick < 250) return true;
        lastClick = now;
        return false;
    }

    protected static ItemStack icon(Item item, String name, String... lore) {
        return label(new ItemStack(item), name, lore);
    }

    protected static ItemStack label(ItemStack s, String name, String... lore) {
        if (name != null) s.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        List<Component> lines = new ArrayList<>();
        for (String l : lore) lines.add(Component.literal(l));
        s.set(DataComponents.LORE, new ItemLore(lines));
        return s;
    }

    protected static ItemStack balanceIcon(ServerPlayer p) {
        return icon(Items.GOLD_INGOT, "§6Solde : " + Money.format(Bank.touch(p).money));
    }
}
