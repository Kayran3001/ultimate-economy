package fr.ueco;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.*;

/** Pioches 3x3 / 5x5 et hache forestière. Une activation = une utilisation. */
public class ToolEvents {
    private static final Map<UUID, Direction> faces = new HashMap<>();
    private static boolean busy;

    public static void register() {
        // Avant la casse, le bloc existe encore : on mémorise la face visée.
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
            if (!busy && player instanceof ServerPlayer sp && SpecialTools.kind(sp.getMainHandItem()) != null) {
                HitResult hit = sp.pick(sp.blockInteractionRange(), 1.0F, false);
                if (hit instanceof BlockHitResult b && b.getBlockPos().equals(pos)) faces.put(sp.getUUID(), b.getDirection());
                else faces.remove(sp.getUUID());
            }
            return true;
        });
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, be) -> {
            if (busy || !(player instanceof ServerPlayer sp) || !(level instanceof ServerLevel world)) return;
            ItemStack tool = sp.getMainHandItem();
            SpecialTools.Kind kind = SpecialTools.kind(tool);
            int uses = SpecialTools.uses(tool);
            if (kind == null || uses <= 0) return;
            boolean matches = kind == SpecialTools.Kind.TREE_AXE ? state.is(BlockTags.LOGS)
                    : state.is(BlockTags.MINEABLE_WITH_PICKAXE);
            if (!matches) return;
            busy = true;
            try {
                if (kind == SpecialTools.Kind.TREE_AXE) chop(world, sp, pos);
                else dig(world, sp, pos, faces.get(sp.getUUID()), kind.radius);
            } finally {
                busy = false;
                tool.setDamageValue(0); // les blocs en plus n'usent pas l'outil vanilla
            }
            if (uses <= 1) {
                sp.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                sp.sendSystemMessage(Component.literal("§cVotre outil spécial est épuisé."));
            } else {
                SpecialTools.setUses(tool, uses - 1);
            }
        });
    }

    private static void dig(ServerLevel world, ServerPlayer sp, BlockPos pos, Direction face, int r) {
        if (face == null) return;
        for (int a = -r; a <= r; a++) {
            for (int b = -r; b <= r; b++) {
                if (a == 0 && b == 0) continue;
                BlockPos p = switch (face.getAxis()) {
                    case Y -> pos.offset(a, 0, b);
                    case X -> pos.offset(0, a, b);
                    default -> pos.offset(a, b, 0);
                };
                BlockState s = world.getBlockState(p);
                if (s.isAir() || !s.is(BlockTags.MINEABLE_WITH_PICKAXE) || s.getDestroySpeed(world, p) < 0
                        || world.getBlockEntity(p) != null) continue;
                sp.gameMode.destroyBlock(p);
            }
        }
    }

    /** Ne coupe que les arbres naturels : une feuille non posée par un joueur doit toucher les troncs. */
    private static void chop(ServerLevel world, ServerPlayer sp, BlockPos origin) {
        Set<BlockPos> seen = new HashSet<>();
        List<BlockPos> logs = new ArrayList<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        queue.add(origin);
        seen.add(origin);
        boolean natural = false;
        while (!queue.isEmpty() && logs.size() < 256) {
            BlockPos cur = queue.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = cur.offset(dx, dy, dz);
                if (!seen.add(n)) continue;
                if (Math.abs(n.getX() - origin.getX()) > 12 || Math.abs(n.getZ() - origin.getZ()) > 12
                        || n.getY() < origin.getY() - 2 || n.getY() > origin.getY() + 40) continue;
                BlockState s = world.getBlockState(n);
                if (s.is(BlockTags.LOGS)) {
                    logs.add(n);
                    queue.add(n);
                } else if (s.getBlock() instanceof LeavesBlock && s.hasProperty(LeavesBlock.PERSISTENT)
                        && !s.getValue(LeavesBlock.PERSISTENT)) {
                    natural = true;
                }
            }
        }
        if (!natural) return;
        for (BlockPos p : logs) sp.gameMode.destroyBlock(p);
    }
}
