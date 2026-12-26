package fr.ueco.bot;

import fr.ueco.*;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.*;

/** Ce que les bots vendent et achètent à l'hôtel des ventes. L'argent des bots vient uniquement des joueurs. */
public class BotTrade {
    private static final Map<UUID, ArrayDeque<long[]>> history = new HashMap<>();

    private static int keep(Item item) {
        ItemStack s = new ItemStack(item);
        if (s.is(ItemTags.LOGS) || s.is(ItemTags.PLANKS)) return 64;
        if (s.is(Items.COBBLESTONE)) return 96;
        if (s.is(Items.STICK)) return 16;
        if (s.is(ItemTags.SAPLINGS)) return 8;
        if (s.is(Items.WHEAT_SEEDS) || s.is(Items.BEETROOT_SEEDS) || s.is(Items.CARROT) || s.is(Items.POTATO)) return 16;
        if (s.has(net.minecraft.core.component.DataComponents.FOOD)) return 12;
        return 0;
    }

    public static void sell(BotPlayer bot) {
        Map<Item, Integer> totals = new LinkedHashMap<>();
        for (ItemStack s : bot.getInventory().getNonEquipmentItems())
            if (!s.isEmpty() && !s.isDamageableItem() && s.getComponentsPatch().isEmpty()) totals.merge(s.getItem(), s.getCount(), Integer::sum);
        int listed = 0;
        for (Map.Entry<Item, Integer> e : totals.entrySet()) {
            if (listed >= 2) break;
            Item item = e.getKey();
            int surplus = e.getValue() - keep(item);
            String id = Prices.id(item);
            long shop = Prices.buyPrice(id);
            long unit = shop > 0 ? shop * Config.s.botSellPercentOfShopBuy / 100 : Prices.effectiveSell(id) * 3;
            int qty = Math.min(surplus, new ItemStack(item).getMaxStackSize());
            if (unit <= 0 || qty <= 0 || (qty < 8 && unit < 10_000)) continue;
            int removed = BotInv.remove(bot, s -> s.is(item) && s.getComponentsPatch().isEmpty(), qty);
            if (removed <= 0) continue;
            ItemStack stack = new ItemStack(item, removed);
            String err = Auction.list(bot.getUUID(), bot.getGameProfile().name(), stack, Math.max(1, Money.times(unit, removed)));
            if (err != null) BotInv.give(bot, stack); else listed++;
        }
    }

    /** Achète une annonce de joueur seulement si elle est proche du prix boutique, avec budget et quota par heure. */
    public static void buy(BotPlayer bot) {
        long now = System.currentTimeMillis();
        ArrayDeque<long[]> hist = history.computeIfAbsent(bot.getUUID(), k -> new ArrayDeque<>());
        hist.removeIf(h -> now - h[0] > 3_600_000L);
        long spent = 0;
        for (long[] h : hist) spent += h[1];
        if (hist.size() >= Config.s.botMaxPurchasesPerHour || bot.getInventory().getFreeSlot() < 0) return;
        Bank.Account me = Bank.touch(bot);
        Auction.Listing best = null;
        double bestRatio = Double.MAX_VALUE;
        for (Auction.Listing l : Auction.active()) {
            if (Bots.isBotUuid(l.seller) || l.seller.equals(bot.getUUID().toString())) continue;
            long shop = Money.times(Prices.buyPrice(Prices.id(l.stack.getItem())), l.stack.getCount());
            if (shop <= 0) continue; // sans prix boutique, un bot ne sait pas évaluer
            double ratio = (double) l.price / shop;
            if (ratio > Config.s.botBuyMaxPercentOfShop / 100.0) continue;
            if (l.price > me.money - 2000 || spent + l.price > Config.s.botBuyBudgetPerHour) continue;
            if (ratio < bestRatio) { bestRatio = ratio; best = l; }
        }
        if (best == null) return;
        Auction.Listing got = Auction.buyAs(bot.getUUID(), bot.getGameProfile().name(), best.id);
        if (got == null) return;
        hist.add(new long[]{now, got.price});
        BotInv.give(bot, got.stack.copy());
    }
}
