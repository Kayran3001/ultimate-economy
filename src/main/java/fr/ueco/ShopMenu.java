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

/** Trois écrans : catégories, objets (paginés), confirmation de quantité. */
public class ShopMenu extends Menu {
    private final ServerPlayer player;
    private final Map<Integer, Runnable> buttons = new HashMap<>();
    private Prices.Category category;
    private Prices.Offer offer;
    private int page, qty = 1;

    private ShopMenu(int syncId, Inventory inv, ServerPlayer player) {
        super(syncId, inv, new SimpleContainer(54));
        this.player = player;
        draw();
    }

    public static void open(ServerPlayer p) {
        Menu.open(p, "§1Boutique", () -> (id, inv) -> new ShopMenu(id, inv, p));
    }

    private void button(int slot, ItemStack icon, Runnable action) {
        box.setItem(slot, icon);
        buttons.put(slot, action);
    }

    private void draw() {
        buttons.clear();
        box.clearContent();
        for (int i = 45; i < 54; i++) box.setItem(i, icon(Items.BLUE_STAINED_GLASS_PANE, " "));
        box.setItem(4 + 45, balanceIcon(player));
        button(53, icon(Items.RED_STAINED_GLASS_PANE, "§c§lFermer"), player::closeContainer);
        if (offer != null) drawConfirm();
        else if (category != null) drawItems();
        else drawCategories();
    }

    /** 3 rangées de 5, centrées : ressources, construction et nature, équipement et magie. */
    private static final List<String> ORDER = List.of(
            "minerais", "bois", "blocs", "nether", "end",
            "construction", "decoration", "nature", "nourriture", "divers",
            "armures", "outils", "enchantements", "potions", "oeufs");

    private void drawCategories() {
        for (int i = 0; i < 45; i++) box.setItem(i, icon(Items.BLACK_STAINED_GLASS_PANE, " "));
        int[] slots = {11, 12, 13, 14, 15, 20, 21, 22, 23, 24, 29, 30, 31, 32, 33};
        List<Prices.Category> list = new ArrayList<>(Prices.categories);
        list.sort(Comparator.comparingInt(c -> ORDER.contains(c.id()) ? ORDER.indexOf(c.id()) : ORDER.size()));
        // au-delà de 15 (catégories ajoutées), on remplit les cases restantes
        List<Integer> free = new ArrayList<>();
        for (int s : slots) free.add(s);
        for (int i = 0; i < 45; i++) if (!free.contains(i)) free.add(i);
        for (int i = 0; i < list.size() && i < free.size(); i++) {
            Prices.Category c = list.get(i);
            Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(c.icon())).orElse(Items.CHEST);
            button(free.get(i), icon(item, "§e§l" + c.name(), "§7" + Prices.offers(c.id()).size() + " articles"),
                    () -> { category = c; page = 0; draw(); });
        }
    }

    private void drawItems() {
        List<Prices.Offer> list = Prices.offers(category.id());
        int start = page * 45;
        for (int i = 0; i < 45 && start + i < list.size(); i++) {
            Prices.Offer o = list.get(start + i);
            button(i, label(o.stack().copy(), null, "§7Prix : §6" + Money.format(o.price()), "§eCliquer pour acheter"),
                    () -> { offer = o; qty = 1; draw(); });
        }
        button(45, icon(Items.ARROW, "§fRetour"), () -> { category = null; draw(); });
        if (page > 0) button(47, icon(Items.ARROW, "§fPage précédente"), () -> { page--; draw(); });
        if (start + 45 < list.size()) button(51, icon(Items.ARROW, "§fPage suivante"), () -> { page++; draw(); });
    }

    private void drawConfirm() {
        long total = Money.times(offer.price(), qty);
        box.setItem(13, label(offer.stack().copy(), null, "§7Quantité : §f" + qty, "§7Total : §6" + Money.format(total)));
        int[] steps = {-64, -10, -1, 1, 10, 64};
        int[] pos = {19, 20, 21, 23, 24, 25};
        for (int i = 0; i < steps.length; i++) {
            int d = steps[i];
            button(pos[i], icon(d < 0 ? Items.RED_DYE : Items.LIME_DYE, (d < 0 ? "§c" : "§a+") + d), () -> {
                qty = Math.max(1, Math.min(Config.s.maxBuyQuantity, qty + d));
                draw();
            });
        }
        button(31, icon(Items.LIME_STAINED_GLASS_PANE, "§a§lCONFIRMER", "§7" + qty + " pour §6" + Money.format(total)), this::buy);
        button(45, icon(Items.ARROW, "§fRetour"), () -> { offer = null; draw(); });
    }

    private void buy() {
        long total = Money.times(offer.price(), qty);
        if (total <= 0 || total > Config.s.maxTransaction) { player.sendSystemMessage(Config.msg("limit")); return; }
        if (!Bank.take(Bank.touch(player), total)) { player.sendSystemMessage(Config.msg("poor")); return; }
        int left = qty;
        while (left > 0) {
            ItemStack s = offer.stack().copy();
            s.setCount(Math.min(left, s.getMaxStackSize()));
            left -= s.getCount();
            player.getInventory().placeItemBackInInventory(s);
        }
        player.sendSystemMessage(Config.msg("bought", "qty", "" + qty,
                "item", offer.stack().getHoverName().getString(), "amount", Money.format(total)));
        offer = null; // retour à la liste : pas de double achat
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
