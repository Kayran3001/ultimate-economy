package fr.ueco;

import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import java.util.*;

/** Côté client : prix reçus du serveur et infobulle. */
public class ClientPrices {
    private static volatile Map<String, long[]> items = Map.of();
    private static volatile Map<String, Long> enchants = Map.of();

    public static void set(PricesPayload p) { items = p.items(); enchants = p.enchants(); }
    public static void clear() { items = Map.of(); enchants = Map.of(); }

    private static long value(ItemStack s) {
        if (SpecialTools.isSpecial(s)) return 0;
        long[] p = items.get(Prices.id(s.getItem()));
        if (p == null || p[0] <= 0) return 0;
        var box = s.get(DataComponents.CONTAINER);
        if (box != null && box.nonEmptyItems().iterator().hasNext()) return 0;
        var bundle = s.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null && !bundle.isEmpty()) return 0;
        long base = p[0];
        if (s.isDamageableItem())
            base = (long) (base * (double) (s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage());
        for (var en : EnchantmentHelper.getEnchantmentsForCrafting(s).entrySet()) {
            String key = en.getKey().unwrapKey().map(k -> k.identifier().toString()).orElse("");
            base = Money.plus(base, Money.times(enchants.getOrDefault(key, 0L), 1L << Math.min(20, Math.max(0, en.getIntValue() - 1))));
        }
        return base;
    }

    /** Valeur de vente de tout ce qu'il y a dans une shulker box. */
    private static long contents(ItemStack s) {
        long total = 0;
        var box = s.get(DataComponents.CONTAINER);
        if (box != null)
            for (ItemStack in : box.nonEmptyItems()) total = Money.plus(total, Money.times(value(in), in.getCount()));
        return total;
    }

    public static void tooltip(ItemStack s, List<Component> lines) {
        if (items.isEmpty() || s.isEmpty()) return;
        long v = value(s);
        if (v <= 0) {
            lines.add(Component.literal("§7Vente : §cinvendable"));
        } else {
            String pile = s.getCount() > 1 ? " §7(x" + s.getCount() + " : §6" + Money.format(Money.times(v, s.getCount())) + "§7)" : "";
            lines.add(Component.literal("§7Vente : §6" + Money.format(v) + pile));
        }
        var box = s.get(DataComponents.CONTAINER);
        if (box != null && box.nonEmptyItems().iterator().hasNext())
            lines.add(Component.literal("§7Contenu : §6" + Money.format(contents(s)) + " §8(vente)"));
        long[] p = items.get(Prices.id(s.getItem()));
        if (p != null && p[1] > 0) lines.add(Component.literal("§7Achat : §6" + Money.format(p[1])));
    }
}
