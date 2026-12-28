package fr.ueco.spawner;

import fr.ueco.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.*;

/** Menu du spawner : stockage sur 4 rangées, puis XP, « Tout vendre » et infos en bas. */
public class SpawnerMenu extends Menu {
    private final ServerPlayer player;
    private final SpawnerData sp;
    private final Map<Integer, String> slotItem = new HashMap<>();
    private int page;
    private long lastDraw;

    private SpawnerMenu(int syncId, Inventory inv, ServerPlayer player, SpawnerData sp) {
        super(syncId, inv, new SimpleContainer(54));
        this.player = player;
        this.sp = sp;
        draw();
    }

    public static void open(ServerPlayer p, SpawnerData d) {
        Menu.openTitled(p, "§8" + Spawners.mobName(d.mob) + " Spawner (" + Spawners.fmt(d.stack) + ")",
                () -> (id, inv) -> new SpawnerMenu(id, inv, p, d));
    }

    private void draw() {
        lastDraw = System.currentTimeMillis();
        box.clearContent();
        slotItem.clear();
        List<Map.Entry<String, Long>> entries = new ArrayList<>();
        for (Map.Entry<String, Long> e : sp.items.entrySet()) if (e.getValue() > 0) entries.add(e);
        entries.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        int pages = Math.max(1, (entries.size() + 35) / 36);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < 36; i++) {
            int idx = page * 36 + i;
            if (idx >= entries.size()) break;
            String id = entries.get(idx).getKey();
            long amount = entries.get(idx).getValue();
            Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElse(null);
            if (item == null) continue;
            long unit = Prices.sellValue(new ItemStack(item));
            ItemStack show = new ItemStack(item, (int) Math.min(amount, item.getDefaultMaxStackSize()));
            box.setItem(i, label(show, null, "§7Stocké : §f" + Spawners.fmt(amount),
                    unit > 0 ? "§7Valeur : §6" + Money.format(Money.times(unit, amount)) : "§cInvendable",
                    "§eClic : prendre une pile", "§eMaj + clic : tout prendre"));
            slotItem.put(i, id);
        }
        for (int i = 36; i < 54; i++) box.setItem(i, icon(Items.BLACK_STAINED_GLASS_PANE, " "));
        if (page > 0) box.setItem(36, icon(Items.ARROW, "§fPage précédente"));
        if (page + 1 < pages) box.setItem(44, icon(Items.ARROW, "§fPage suivante"));
        box.setItem(40, icon(Items.PAPER, "§fPage " + (page + 1) + " / " + pages));

        long total = sp.totalItems();
        box.setItem(48, icon(Items.EXPERIENCE_BOTTLE, "§aRécupérer l'XP",
                "§7" + Spawners.fmt((long) sp.xp) + " XP stockés", "", "§eCliquer pour récupérer"));
        box.setItem(49, icon(Items.GOLD_INGOT, "§6Tout vendre §a" + Money.format(Spawners.value(sp)),
                "§7" + Spawners.fmt(total) + " objets à l'intérieur", "", "§eCliquer pour tout vendre"));
        double[] r = Spawners.rates(sp);
        box.setItem(50, label(new ItemStack(Items.SPAWNER), "§b" + Spawners.mobName(sp.mob) + " Spawner",
                "§7Pile : §f" + Spawners.fmt(sp.stack) + "/" + Spawners.fmt(Config.s.spawnerMaxStack),
                "§7Argent : §a" + Money.format((long) r[1]) + "/h",
                "§7Objets : §f" + Spawners.fmt((long) r[0]) + "/h",
                "§7XP : §f" + Spawners.fmt((long) r[2]) + "/h",
                "§7Stockage : §f" + Spawners.fmt(total) + "/" + Spawners.fmt(Spawners.capacity(sp)),
                "",
                "§8Fonctionne si un joueur est à moins de " + Config.s.spawnerRange + " blocs",
                "§8Clic droit avec un autre spawner du même mob : empile",
                "§8Clic droit avec un œuf d'apparition : change le mob"));
        box.setItem(53, icon(Items.RED_STAINED_GLASS_PANE, "§c§lFermer"));
    }

    @Override
    public void broadcastChanges() {
        if (sp != null && System.currentTimeMillis() - lastDraw > 1000) draw();
        super.broadcastChanges();
    }

    private void take(String id, boolean all) {
        Item item = BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).orElse(null);
        if (item == null) return;
        int max = item.getDefaultMaxStackSize();
        for (int i = 0; i < (all ? 36 : 1); i++) {
            long have = sp.items.getOrDefault(id, 0L);
            if (have <= 0) break;
            ItemStack s = new ItemStack(item, (int) Math.min(max, have));
            int before = s.getCount();
            boolean ok = player.getInventory().add(s);
            long taken = before - s.getCount();
            if (taken > 0) sp.items.merge(id, -taken, Long::sum);
            if (!ok) break;
        }
        sp.items.values().removeIf(v -> v <= 0);
        Spawners.save();
    }

    @Override
    public void clicked(int slot, int button, ClickType type, Player who) {
        if (slot >= 0 && slot < 36 && slotItem.containsKey(slot) && (type == ClickType.PICKUP || type == ClickType.QUICK_MOVE)) {
            take(slotItem.get(slot), type == ClickType.QUICK_MOVE);
            draw();
        } else if (type == ClickType.PICKUP && slot >= 36 && slot < 54 && !cooldown()) {
            switch (slot) {
                case 36 -> { if (page > 0) page--; }
                case 44 -> page++;
                case 48 -> {
                    long xp = Spawners.giveXp(player, sp);
                    player.sendSystemMessage(Component.literal(xp > 0 ? "§a+" + Spawners.fmt(xp) + " XP" : "§cAucune XP à récupérer."));
                }
                case 49 -> {
                    if (Spawners.sellAll(player, sp, true) <= 0) player.sendSystemMessage(Config.msg("nothing"));
                }
                case 53 -> player.closeContainer();
                default -> { }
            }
            draw();
        }
        sendAllDataToRemote();
    }

    @Override
    public ItemStack quickMoveStack(Player who, int index) { return ItemStack.EMPTY; }
}
