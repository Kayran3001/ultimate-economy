package fr.ueco;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import java.util.*;

/** Liste en lecture seule : du prix de vente le plus élevé au plus bas. */
public class WorthMenu extends Menu {
    private final ServerPlayer player;
    private final List<String> ids = new ArrayList<>();
    private final Map<Integer, Runnable> buttons = new HashMap<>();
    private int page;

    private WorthMenu(int syncId, Inventory inv, ServerPlayer player) {
        super(syncId, inv, new SimpleContainer(54));
        this.player = player;
        for (String id : Prices.items.keySet())
            if (Prices.effectiveSell(id) > 0 || Prices.buyPrice(id) > 0) ids.add(id);
        ids.sort(Comparator.comparingLong((String id) -> Prices.effectiveSell(id)).reversed()
                .thenComparing(Comparator.comparingLong((String id) -> Prices.buyPrice(id)).reversed())
                .thenComparing(Comparator.naturalOrder()));
        draw();
    }

    public static void open(ServerPlayer p) {
        Menu.open(p, "§1Prix des objets", () -> (id, inv) -> new WorthMenu(id, inv, p));
    }

    private void button(int slot, ItemStack icon, Runnable action) {
        box.setItem(slot, icon);
        buttons.put(slot, action);
    }

    private void draw() {
        buttons.clear();
        box.clearContent();
        int pages = Math.max(1, (ids.size() + 44) / 45);
        for (int i = 0; i < 45; i++) {
            int index = page * 45 + i;
            if (index >= ids.size()) break;
            String id = ids.get(index);
            Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElse(null);
            if (item == null) continue;
            long sell = Prices.effectiveSell(id), buy = Prices.buyPrice(id);
            box.setItem(i, label(new ItemStack(item), null,
                    "§7Vente : " + (sell > 0 ? "§a" + Money.format(sell) : "§cinvendable"),
                    "§7Achat : " + (buy > 0 ? "§6" + Money.format(buy) : "§cnon vendu en boutique")));
        }
        for (int i = 45; i < 54; i++) box.setItem(i, icon(Items.GRAY_STAINED_GLASS_PANE, " "));
        if (page > 0) button(45, icon(Items.ARROW, "§fPage précédente"), () -> { page--; draw(); });
        box.setItem(47, icon(Items.PAPER, "§fPage " + (page + 1) + " / " + pages, "§7Classé par prix de vente"));
        box.setItem(49, balanceIcon(player));
        if (page + 1 < pages) button(51, icon(Items.ARROW, "§fPage suivante"), () -> { page++; draw(); });
        button(53, icon(Items.RED_STAINED_GLASS_PANE, "§c§lFermer"), player::closeContainer);
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player who) {
        if (type == ClickType.PICKUP && buttons.containsKey(slot) && !cooldown()) buttons.get(slot).run();
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player who, int index) { return ItemStack.EMPTY; }
}
