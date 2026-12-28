package fr.ueco.spawner;

import fr.ueco.*;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Blocks;

/** Pose, empilage, changement de mob, ouverture du menu et récupération (Toucher de soie). */
public class SpawnerEvents {
    private static void msg(ServerPlayer p, String text) { p.sendSystemMessage(Component.literal(text)); }

    private static boolean silk(ServerPlayer p) {
        var holder = p.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SILK_TOUCH);
        return EnchantmentHelper.getItemEnchantmentLevel(holder, p.getMainHandItem()) > 0;
    }

    public static void register() {
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide() || !(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel world))
                return InteractionResult.PASS;
            BlockPos clicked = hit.getBlockPos();
            SpawnerData d = Spawners.at(world, clicked);
            ItemStack held = sp.getItemInHand(hand);
            String heldMob = Spawners.itemMob(held);

            if (d != null) {
                if (hand != InteractionHand.MAIN_HAND) return InteractionResult.SUCCESS;
                boolean egg = held.getItem() instanceof SpawnEggItem;
                // accroupi avec un bloc : on laisse le jeu le poser contre le spawner
                if (sp.isShiftKeyDown() && !held.isEmpty() && heldMob == null && !egg) return InteractionResult.PASS;
                if (!Spawners.canUse(sp, d)) { msg(sp, "§cCe spawner appartient à un autre joueur."); return InteractionResult.SUCCESS; }
                if (heldMob != null) {
                    if (!heldMob.equals(d.mob)) { msg(sp, "§cCe n'est pas le même mob."); return InteractionResult.SUCCESS; }
                    long per = Spawners.itemStack(held);
                    long fit = (Config.s.spawnerMaxStack - d.stack) / per;
                    int used = (int) Math.min(fit, held.getCount());
                    if (used <= 0) { msg(sp, "§cPile maximale atteinte (" + Spawners.fmt(Config.s.spawnerMaxStack) + ")."); return InteractionResult.SUCCESS; }
                    held.shrink(used);
                    d.stack += per * used;
                    Spawners.save();
                    msg(sp, "§a✔ Pile : §f" + Spawners.fmt(d.stack));
                    return InteractionResult.SUCCESS;
                }
                if (egg) {
                    String mob = "minecraft:" + BuiltInRegistries.ITEM.getKey(held.getItem()).getPath().replace("_spawn_egg", "");
                    if (!SpawnerMobs.mobs.containsKey(mob)) { msg(sp, "§cCe mob n'est pas configuré (spawners.json)."); return InteractionResult.SUCCESS; }
                    d.mob = mob;
                    Spawners.configureBlock(world, clicked, mob);
                    if (!sp.isCreative()) held.shrink(1);
                    Spawners.save();
                    msg(sp, "§a✔ Mob : §f" + Spawners.mobName(mob));
                    return InteractionResult.SUCCESS;
                }
                SpawnerMenu.open(sp, d);
                return InteractionResult.SUCCESS;
            }

            if (heldMob == null) return InteractionResult.PASS;
            BlockPos target = world.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(hit.getDirection());
            if (!world.getBlockState(target).canBeReplaced()) return InteractionResult.SUCCESS;
            if (!SpawnerMobs.mobs.containsKey(heldMob)) { msg(sp, "§cCe mob n'est pas configuré (spawners.json)."); return InteractionResult.SUCCESS; }
            world.setBlock(target, Blocks.SPAWNER.defaultBlockState(), 3);
            Spawners.place(sp, world, target, heldMob, Spawners.itemStack(held));
            world.playSound((Player) null, target, Blocks.SPAWNER.defaultBlockState().getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 1.0F);
            if (!sp.isCreative()) held.shrink(1);
            return InteractionResult.SUCCESS;
        });

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
            if (!state.is(Blocks.SPAWNER) || !(level instanceof ServerLevel world) || !(player instanceof ServerPlayer sp)) return true;
            SpawnerData d = Spawners.at(world, pos);
            if (d == null) return true;
            if (!Spawners.canUse(sp, d)) { msg(sp, "§cCe spawner appartient à un autre joueur."); return false; }
            if (!sp.isCreative() && !silk(sp)) { msg(sp, "§cIl faut un outil avec Toucher de soie pour récupérer ce spawner."); return false; }
            return true;
        });

        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
            if (!state.is(Blocks.SPAWNER) || !(level instanceof ServerLevel world) || !(player instanceof ServerPlayer sp)) return;
            SpawnerData d = Spawners.at(world, pos);
            if (d == null) return;
            sp.getInventory().placeItemBackInInventory(Spawners.dismantle(sp, d));
        });
    }
}
