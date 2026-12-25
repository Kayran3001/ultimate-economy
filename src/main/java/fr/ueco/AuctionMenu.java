package fr.ueco;

import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemLore;
import java.util.*;

public class AuctionMenu extends Menu {
    private enum Mode { MARKET, MINE, CONFIRM }

    private final ServerPlayer player;
    private final Map<Integer, Runnable> buttons = new HashMap<>();
    private Mode mode = Mode.MARKET;
    private int page;
    private String selected;

    private AuctionMenu(int syncId, Inventory inv, ServerPlayer player) {
        super(syncId, inv, new SimpleContainer(54));
        this.player = player;
        draw();
    }

    public static void open(ServerPlayer p) {
        Menu.open(p, "§6Hôtel des ventes", () -> (id, inv) -> new AuctionMenu(id, inv, p));
    }

    private void button(int slot, ItemStack icon, Runnable action) {
        box.setItem(slot, icon);
        buttons.put(slot, action);
    }

    /** Ajoute des lignes sous la description d'origine de l'objet. */
    private static ItemStack withLore(ItemStack base, String... lines) {
        ItemStack s = base.copy();
        List<Component> all = new ArrayList<>();
        ItemLore old = s.get(DataComponents.LORE);
        if (old != null) all.addAll(old.lines());
        for (String l : lines) all.add(Component.literal(l));
        s.set(DataComponents.LORE, new ItemLore(all));
        return s;
    }

    private static String time(long ms) {
        long min = Math.max(0, ms) / 60_000;
        return min >= 60 ? (min / 60) + " h " + (min % 60) + " min" : min + " min";
    }

    private void msg(String text) { player.sendSystemMessage(Component.literal(text)); }

    private void draw() {
        buttons.clear();
        box.clearContent();
        for (int i = 45; i < 54; i++) box.setItem(i, icon(Items.GRAY_STAINED_GLASS_PANE, " "));
        box.setItem(49, balanceIcon(player));
        button(53, icon(Items.RED_STAINED_GLASS_PANE, "§c§lFermer"), player::closeContainer);
        switch (mode) {
            case MARKET -> drawList(Auction.active(), false);
            case MINE -> drawList(Auction.mine(player.getUUID()), true);
            case CONFIRM -> drawConfirm();
        }
    }

    private void drawList(List<Auction.Listing> list, boolean mine) {
        int pages = Math.max(1, (list.size() + 44) / 45);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < 45 && page * 45 + i < list.size(); i++) {
            Auction.Listing l = list.get(page * 45 + i);
            ItemStack s = l.stack;
            long shop = Money.times(Prices.buyPrice(Prices.id(s.getItem())), s.getCount());
            List<String> lines = new ArrayList<>();
            lines.add("§7Vendeur : §f" + l.sellerName);
            lines.add("§7Prix : §6" + Money.format(l.price));
            if (s.getCount() > 1) lines.add("§7Par unité : §6" + Money.format(l.price / s.getCount()));
            if (shop > 0) lines.add("§7Prix boutique : §f" + Money.format(shop));
            boolean own = l.seller.equals(player.getUUID().toString());
            if (mine) {
                lines.add(Auction.expired(l) ? "§cExpirée" : "§7Expire dans §f" + time(l.expiresAt - System.currentTimeMillis()));
                lines.add("§e" + (Auction.expired(l) ? "Cliquer pour récupérer" : "Cliquer pour retirer"));
            } else {
                lines.add(own ? "§eVotre annonce : cliquer pour retirer" : "§eCliquer pour acheter");
            }
            button(i, withLore(s, lines.toArray(new String[0])), () -> {
                if (mine || own) {
                    String err = Auction.cancel(player, l.id);
                    if (err != null) msg(err); else msg("§a✔ Objet récupéré.");
                } else {
                    selected = l.id;
                    mode = Mode.CONFIRM;
                }
                draw();
            });
        }
        if (page > 0) button(45, icon(Items.ARROW, "§fPage précédente"), () -> { page--; draw(); });
        if (mine) button(47, icon(Items.ARROW, "§fRetour au marché"), () -> { mode = Mode.MARKET; page = 0; draw(); });
        else button(47, icon(Items.CHEST, "§e§lMes ventes", "§7Retirer ou récupérer vos annonces"), () -> { mode = Mode.MINE; page = 0; draw(); });
        box.setItem(50, icon(Items.PAPER, "§fPage " + (page + 1) + " / " + pages, "§7" + list.size() + " annonce(s)",
                "§7Vendre : §f/ah sell <prix>"));
        if (page + 1 < pages) button(51, icon(Items.ARROW, "§fPage suivante"), () -> { page++; draw(); });
    }

    private void drawConfirm() {
        Auction.Listing l = Auction.find(selected);
        if (l == null || l.stack.isEmpty() || Auction.expired(l)) {
            msg("§cAnnonce indisponible.");
            mode = Mode.MARKET;
            draw();
            return;
        }
        box.setItem(13, withLore(l.stack, "§7Vendeur : §f" + l.sellerName, "§7Prix : §6" + Money.format(l.price)));
        button(31, icon(Items.LIME_STAINED_GLASS_PANE, "§a§lCONFIRMER", "§7Payer §6" + Money.format(l.price)), () -> {
            String err = Auction.buy(player, l.id);
            if (err != null) msg(err);
            else msg("§a✔ Achat : §f" + l.stack.getCount() + "x " + l.stack.getHoverName().getString()
                    + " §apour §6" + Money.format(l.price));
            mode = Mode.MARKET; // retour à la liste : pas de double achat
            draw();
        });
        button(45, icon(Items.ARROW, "§fRetour"), () -> { mode = Mode.MARKET; draw(); });
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player who) {
        if (type == ClickType.PICKUP && buttons.containsKey(slot) && !cooldown()) buttons.get(slot).run();
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player who, int index) { return ItemStack.EMPTY; }
}
