package fr.ueco;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.*;

/** Liste de tous les joueurs connus (même hors ligne), puis choix du grade à leur donner. */
public class RankMenu extends Menu {
    private static final Item[] ICONS = {Items.NETHER_STAR, Items.REDSTONE, Items.PINK_DYE, Items.LAPIS_LAZULI, Items.AMETHYST_SHARD,
            Items.GOLD_INGOT, Items.GLOWSTONE_DUST, Items.GREEN_DYE, Items.LIME_DYE, Items.PRISMARINE_SHARD, Items.HEART_OF_THE_SEA};
    private static final int[] RANK_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22};

    private final ServerPlayer player;
    private final Map<Integer, Runnable> buttons = new HashMap<>();
    private String target; // uuid du joueur choisi
    private int page;

    private RankMenu(int syncId, Inventory inv, ServerPlayer player) {
        super(syncId, inv, new SimpleContainer(54));
        this.player = player;
        draw();
    }

    public static void open(ServerPlayer p) {
        Menu.openTitled(p, "§6Grades", () -> (id, inv) -> new RankMenu(id, inv, p));
    }

    private void button(int slot, ItemStack icon, Runnable action) {
        box.setItem(slot, icon);
        buttons.put(slot, action);
    }

    private void draw() {
        buttons.clear();
        box.clearContent();
        for (int i = 45; i < 54; i++) box.setItem(i, icon(Items.GRAY_STAINED_GLASS_PANE, " "));
        button(53, icon(Items.RED_STAINED_GLASS_PANE, "§c§lFermer"), player::closeContainer);
        if (target == null) drawPlayers(); else drawRanks();
    }

    private void drawPlayers() {
        List<Map.Entry<String, Bank.Account>> all = new ArrayList<>(Bank.entries().entrySet());
        Set<String> online = new HashSet<>();
        for (ServerPlayer p : player.level().getServer().getPlayerList().getPlayers()) online.add(p.getUUID().toString());
        all.sort(Comparator.comparing((Map.Entry<String, Bank.Account> e) -> !online.contains(e.getKey()))
                .thenComparing(e -> String.valueOf(e.getValue().name).toLowerCase()));
        int pages = Math.max(1, (all.size() + 44) / 45);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < 45 && page * 45 + i < all.size(); i++) {
            Map.Entry<String, Bank.Account> e = all.get(page * 45 + i);
            Bank.Account a = e.getValue();
            ItemStack head = TopMenu.head(e.getKey(), a);
            button(i, label(head, "§f" + a.name, "§7Grade : " + Rank.tag(a),
                    online.contains(e.getKey()) ? "§aEn ligne" : "§8Hors ligne", "", "§eCliquer pour changer son grade"),
                    () -> { target = e.getKey(); draw(); });
        }
        if (page > 0) button(45, icon(Items.ARROW, "§fPage précédente"), () -> { page--; draw(); });
        box.setItem(49, icon(Items.PAPER, "§fPage " + (page + 1) + " / " + pages, "§7" + all.size() + " joueur(s) connu(s)"));
        if (page + 1 < pages) button(51, icon(Items.ARROW, "§fPage suivante"), () -> { page++; draw(); });
    }

    private void drawRanks() {
        Bank.Account a = Bank.entries().get(target);
        if (a == null) { target = null; draw(); return; }
        box.setItem(4, label(TopMenu.head(target, a), "§f" + a.name, "§7Grade actuel : " + Rank.tag(a)));
        Rank[] ranks = Rank.values();
        for (int i = 0; i < ranks.length; i++) {
            Rank r = ranks[i];
            button(RANK_SLOTS[i], icon(ICONS[i], r.color + "§l" + r.label, "§7Donner ce grade", ""),
                    () -> assign(a, r));
        }
        button(23, icon(Items.GRAY_DYE, "§7§lMEMBRE", "§7Retirer le grade", ""), () -> assign(a, null));
        button(45, icon(Items.ARROW, "§fRetour"), () -> { target = null; draw(); });
    }

    private void assign(Bank.Account a, Rank rank) {
        a.rank = rank == null ? null : rank.name();
        Bank.save();
        player.sendSystemMessage(Component.literal("§a✔ " + a.name + " : " + Rank.tag(a)));
        ServerPlayer online = player.level().getServer().getPlayerList().getPlayerByName(a.name);
        if (online != null && online != player)
            online.sendSystemMessage(Component.literal("§eVotre grade est maintenant : " + Rank.tag(a)));
        target = null;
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
