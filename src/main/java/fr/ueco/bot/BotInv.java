package fr.ueco.bot;

import net.minecraft.core.NonNullList;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.function.Predicate;

/** Petites aides pour l'inventaire du bot. */
public class BotInv {
    public static int count(BotPlayer bot, Predicate<ItemStack> test) {
        int n = 0;
        for (ItemStack s : bot.getInventory().getNonEquipmentItems()) if (!s.isEmpty() && test.test(s)) n += s.getCount();
        return n;
    }

    public static int count(BotPlayer bot, Item item) { return count(bot, s -> s.is(item)); }

    /** Retire jusqu'à n objets ; retourne combien ont été retirés. */
    public static int remove(BotPlayer bot, Predicate<ItemStack> test, int n) {
        int left = n;
        NonNullList<ItemStack> items = bot.getInventory().getNonEquipmentItems();
        for (int i = 0; i < items.size() && left > 0; i++) {
            ItemStack s = items.get(i);
            if (s.isEmpty() || !test.test(s)) continue;
            int take = Math.min(left, s.getCount());
            s.shrink(take);
            left -= take;
        }
        return n - left;
    }

    public static boolean give(BotPlayer bot, ItemStack stack) {
        if (stack.isEmpty()) return true;
        boolean ok = bot.getInventory().add(stack);
        if (!ok || !stack.isEmpty()) bot.drop(stack, false);
        return ok;
    }

    public static boolean isLog(ItemStack s) { return s.is(ItemTags.LOGS); }

    public static boolean isPlanks(ItemStack s) { return s.is(ItemTags.PLANKS); }

    public static boolean has(BotPlayer bot, net.minecraft.tags.TagKey<Item> tag) { return count(bot, s -> s.is(tag)) > 0; }

    public static boolean hasPickaxe(BotPlayer bot) { return has(bot, ItemTags.PICKAXES); }

    public static boolean hasAxe(BotPlayer bot) { return has(bot, ItemTags.AXES); }

    /** Met dans la main l'objet le plus rapide sur ce bloc (échange avec la case choisie de la barre). */
    public static void selectBest(BotPlayer bot, net.minecraft.world.level.block.state.BlockState state) {
        Inventory inv = bot.getInventory();
        int best = -1;
        float bestSpeed = 1.0F;
        for (int i = 0; i < 36; i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            float speed = s.getDestroySpeed(state);
            if (speed > bestSpeed) { bestSpeed = speed; best = i; }
        }
        if (best < 0) return;
        if (best < 9) { inv.setSelectedSlot(best); return; }
        int sel = inv.getSelectedSlot();
        ItemStack held = inv.getItem(sel).copy();
        inv.setItem(sel, inv.getItem(best).copy());
        inv.setItem(best, held);
    }

    public static boolean selectWeapon(BotPlayer bot) {
        Inventory inv = bot.getInventory();
        for (int i = 0; i < 9; i++) {
            if (inv.getItem(i).is(ItemTags.SWORDS)) { inv.setSelectedSlot(i); return true; }
        }
        for (int i = 9; i < 36; i++) {
            if (inv.getItem(i).is(ItemTags.SWORDS)) {
                int sel = inv.getSelectedSlot();
                ItemStack held = inv.getItem(sel).copy();
                inv.setItem(sel, inv.getItem(i).copy());
                inv.setItem(i, held);
                return true;
            }
        }
        return false;
    }

    /** Fabrication sans table : bois, bâtons et outils simples. */
    public static void craft(BotPlayer bot) {
        // planches depuis les troncs
        if (count(bot, BotInv::isPlanks) < 24 && count(bot, BotInv::isLog) > 0) {
            for (ItemStack s : bot.getInventory().getNonEquipmentItems()) {
                if (s.isEmpty() || !isLog(s)) continue;
                String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
                String plank = id.replace("_log", "_planks").replace("_stem", "_planks").replace("_wood", "_planks");
                var item = net.minecraft.core.registries.BuiltInRegistries.ITEM
                        .getOptional(net.minecraft.resources.Identifier.parse("minecraft:" + plank));
                if (item.isEmpty()) continue;
                s.shrink(1);
                give(bot, new ItemStack(item.get(), 4));
                break;
            }
        }
        int planks = count(bot, BotInv::isPlanks);
        int sticks = count(bot, Items.STICK);
        if (sticks < 6 && planks >= 2) {
            remove(bot, BotInv::isPlanks, 2);
            give(bot, new ItemStack(Items.STICK, 4));
            planks -= 2;
            sticks += 4;
        }
        if (sticks < 2) return;
        if (!hasPickaxe(bot) && planks >= 3) { remove(bot, BotInv::isPlanks, 3); remove(bot, s -> s.is(Items.STICK), 2); give(bot, new ItemStack(Items.WOODEN_PICKAXE)); return; }
        if (!hasAxe(bot) && planks >= 3) { remove(bot, BotInv::isPlanks, 3); remove(bot, s -> s.is(Items.STICK), 2); give(bot, new ItemStack(Items.WOODEN_AXE)); return; }
        if (!has(bot, ItemTags.SWORDS) && planks >= 2) { remove(bot, BotInv::isPlanks, 2); remove(bot, s -> s.is(Items.STICK), 1); give(bot, new ItemStack(Items.WOODEN_SWORD)); return; }
        int cobble = count(bot, s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE));
        boolean stonePick = count(bot, s -> s.is(Items.STONE_PICKAXE) || s.is(Items.IRON_PICKAXE) || s.is(Items.DIAMOND_PICKAXE)) > 0;
        boolean stoneAxe = count(bot, s -> s.is(Items.STONE_AXE) || s.is(Items.IRON_AXE) || s.is(Items.DIAMOND_AXE)) > 0;
        boolean stoneSword = count(bot, s -> s.is(Items.STONE_SWORD) || s.is(Items.IRON_SWORD) || s.is(Items.DIAMOND_SWORD)) > 0;
        Predicate<ItemStack> stone = s -> s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE);
        if (!stonePick && cobble >= 3) { remove(bot, stone, 3); remove(bot, s -> s.is(Items.STICK), 2); give(bot, new ItemStack(Items.STONE_PICKAXE)); return; }
        if (!stoneAxe && cobble >= 3) { remove(bot, stone, 3); remove(bot, s -> s.is(Items.STICK), 2); give(bot, new ItemStack(Items.STONE_AXE)); return; }
        if (!stoneSword && cobble >= 2) { remove(bot, stone, 2); remove(bot, s -> s.is(Items.STICK), 1); give(bot, new ItemStack(Items.STONE_SWORD)); }
    }
}
