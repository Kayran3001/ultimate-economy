package fr.ueco;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantments;
import java.util.List;

/** Outils de la boutique de shards : une étiquette dans les données de l'objet. */
public class SpecialTools {
    private static final String KEY = "ueco_tool", USES = "ueco_uses";

    public enum Kind {
        PICKAXE3("pick3", "§6§lPioche 3x3", Items.NETHERITE_PICKAXE, 1, 0, "Mine une zone de 3x3"),
        PICKAXE5("pick5", "§c§lPioche 5x5", Items.NETHERITE_PICKAXE, 2, 0, "Mine une zone de 5x5"),
        TREE_AXE("tree", "§2§lHache forestière", Items.NETHERITE_AXE, 0, 0, "Abat un arbre en entier"),
        PICKAXE3_EFF("pick3e", "§6§lPioche 3x3 Efficacité 10", Items.NETHERITE_PICKAXE, 1, 10, "Mine en 3x3, Efficacité 10"),
        PICKAXE5_EFF("pick5e", "§c§lPioche 5x5 Efficacité 10", Items.NETHERITE_PICKAXE, 2, 10, "Mine en 5x5, Efficacité 10");

        public final String code, title, desc;
        public final Item base;
        public final int radius, efficiency;

        Kind(String code, String title, Item base, int radius, int efficiency, String desc) {
            this.code = code; this.title = title; this.base = base; this.radius = radius;
            this.efficiency = efficiency; this.desc = desc;
        }

        public long price() {
            return switch (this) {
                case PICKAXE3 -> Config.s.shardPricePickaxe3;
                case PICKAXE5 -> Config.s.shardPricePickaxe5;
                case TREE_AXE -> Config.s.shardPriceTreeAxe;
                case PICKAXE3_EFF -> Config.s.shardPricePickaxe3Eff;
                case PICKAXE5_EFF -> Config.s.shardPricePickaxe5Eff;
            };
        }
    }

    public static Kind kind(ItemStack s) {
        if (s.isEmpty()) return null;
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        if (d == null) return null;
        String code = d.copyTag().getStringOr(KEY, "");
        for (Kind k : Kind.values()) if (k.code.equals(code)) return k;
        return null;
    }

    public static boolean isSpecial(ItemStack s) { return kind(s) != null; }

    public static int uses(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d == null ? 0 : d.copyTag().getIntOr(USES, 0);
    }

    public static ItemStack create(Kind k, int uses, HolderLookup.Provider registries) {
        ItemStack s = new ItemStack(k.base);
        if (k.efficiency > 0)
            s.enchant(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY), k.efficiency);
        CompoundTag tag = new CompoundTag();
        tag.putString(KEY, k.code);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        s.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        setUses(s, k, uses);
        return s;
    }

    public static void setUses(ItemStack s, int uses) { setUses(s, kind(s), uses); }

    private static void setUses(ItemStack s, Kind k, int uses) {
        CompoundTag tag = s.get(DataComponents.CUSTOM_DATA).copyTag();
        tag.putInt(USES, uses);
        s.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        s.set(DataComponents.CUSTOM_NAME, line(k.title));
        s.set(DataComponents.LORE, new ItemLore(List.of(line("§7" + k.desc),
                line("§7Utilisations restantes : §e" + uses), line("§8Invendable"))));
    }

    private static Component line(String text) {
        return Component.literal(text).withStyle(st -> st.withItalic(false));
    }
}
