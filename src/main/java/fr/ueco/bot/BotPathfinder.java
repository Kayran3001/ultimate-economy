package fr.ueco.bot;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/**
 * Recherche de chemin maison (A*). Le bot évite la lave, le feu, l'eau, les cactus, les toiles, les portails,
 * les chutes de plus de 3 blocs et les cases collées à de la lave. Il saute d'un bloc et descend jusqu'à 3.
 */
public class BotPathfinder {
    private static final int MAX_EXPANSIONS = 4000, MAX_RANGE = 48;

    private static final class Node {
        final BlockPos pos;
        final Node parent;
        final double g, h, f;
        Node(BlockPos pos, Node parent, double g, double h) { this.pos = pos; this.parent = parent; this.g = g; this.h = h; this.f = g + h; }
    }

    /** Lecture des blocs avec mémoire : les zones non chargées sont traitées comme des murs. */
    static final class Ctx {
        final ServerLevel level;
        private final Map<Long, BlockState> cache = new HashMap<>();
        Ctx(ServerLevel level) { this.level = level; }

        BlockState st(BlockPos p) {
            return cache.computeIfAbsent(p.asLong(), k -> {
                if (level.isOutsideBuildHeight(p)) return Blocks.AIR.defaultBlockState();
                if (!level.hasChunkAt(p)) return Blocks.BEDROCK.defaultBlockState();
                return level.getBlockState(p);
            });
        }

        boolean hazard(BlockState s) {
            if (!s.getFluidState().isEmpty()) return true; // lave et eau
            Block b = s.getBlock();
            return s.is(BlockTags.FIRE) || b == Blocks.CACTUS || b == Blocks.SWEET_BERRY_BUSH || b == Blocks.WITHER_ROSE
                    || b == Blocks.COBWEB || b == Blocks.POWDER_SNOW || b == Blocks.NETHER_PORTAL || b == Blocks.END_PORTAL
                    || b == Blocks.END_GATEWAY || b == Blocks.MAGMA_BLOCK || b == Blocks.CAMPFIRE || b == Blocks.SOUL_CAMPFIRE
                    || b == Blocks.TNT;
        }

        /** Une case où le corps du bot peut se trouver. */
        boolean free(BlockPos p) {
            BlockState s = st(p);
            return !hazard(s) && s.getCollisionShape(level, p).isEmpty();
        }

        boolean solidFloor(BlockPos p) {
            BlockState s = st(p);
            return !hazard(s) && s.isFaceSturdy(level, p, Direction.UP);
        }

        boolean lavaNear(BlockPos p) {
            for (Direction d : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                BlockPos n = p.relative(d);
                if (st(n).getFluidState().is(FluidTags.LAVA) || st(n.above()).getFluidState().is(FluidTags.LAVA)
                        || st(n.below()).getFluidState().is(FluidTags.LAVA)) return true;
            }
            return st(p.below()).getFluidState().is(FluidTags.LAVA) || st(p.above(2)).getFluidState().is(FluidTags.LAVA);
        }

        boolean valid(BlockPos feet) {
            return free(feet) && free(feet.above()) && solidFloor(feet.below()) && !lavaNear(feet);
        }
    }

    private static double eyeDist(BlockPos p, Vec3 target) {
        return new Vec3(p.getX() + 0.5, p.getY() + 1.62, p.getZ() + 0.5).distanceTo(target);
    }

    /** Liste des cases à parcourir (vide si on est déjà assez près), ou null si aucun chemin sûr n'existe. */
    public static List<BlockPos> find(ServerLevel level, BlockPos start, BlockPos goal, double reach) {
        Ctx c = new Ctx(level);
        Vec3 target = Vec3.atCenterOf(goal);
        PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble((Node n) -> n.f));
        Map<Long, Double> best = new HashMap<>();
        Set<Long> closed = new HashSet<>();
        Node first = new Node(start, null, 0, Math.max(0, eyeDist(start, target) - reach));
        Node closest = first;
        open.add(first);
        best.put(start.asLong(), 0.0);
        int expanded = 0;
        while (!open.isEmpty() && expanded < MAX_EXPANSIONS) {
            Node n = open.poll();
            if (!closed.add(n.pos.asLong())) continue;
            if (eyeDist(n.pos, target) <= reach) return build(n);
            expanded++;
            if (n.h < closest.h) closest = n;
            for (Object[] move : moves(c, n.pos)) {
                BlockPos p = (BlockPos) move[0];
                if (Math.abs(p.getX() - start.getX()) > MAX_RANGE || Math.abs(p.getZ() - start.getZ()) > MAX_RANGE) continue;
                double g = n.g + (double) move[1];
                Double old = best.get(p.asLong());
                if (old != null && old <= g) continue;
                best.put(p.asLong(), g);
                open.add(new Node(p, n, g, Math.max(0, eyeDist(p, target) - reach)));
            }
        }
        // cible inatteignable : on se rapproche autant que possible
        if (closest != first && first.h - closest.h >= 2.0) return build(closest);
        return null;
    }

    private static List<BlockPos> build(Node end) {
        LinkedList<BlockPos> path = new LinkedList<>();
        for (Node n = end; n.parent != null; n = n.parent) path.addFirst(n.pos);
        return path;
    }

    private static List<Object[]> moves(Ctx c, BlockPos cur) {
        List<Object[]> out = new ArrayList<>();
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            BlockPos flat = cur.offset(d[0], 0, d[1]);
            if (c.valid(flat)) {
                out.add(new Object[]{flat, 1.0});
            } else {
                BlockPos up = flat.above();
                if (c.free(cur.above(2)) && c.valid(up)) out.add(new Object[]{up, 1.6});
            }
            // descente : on avance dans le vide d'au plus 3 blocs, jamais plus
            if (c.free(flat) && c.free(flat.above()) && !c.solidFloor(flat.below())) {
                for (int k = 1; k <= 3; k++) {
                    BlockPos land = flat.below(k);
                    if (!c.free(land)) break;
                    if (c.valid(land)) { out.add(new Object[]{land, 1.0 + 0.4 * k}); break; }
                }
            }
        }
        int[][] diag = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        for (int[] d : diag) {
            BlockPos t = cur.offset(d[0], 0, d[1]);
            BlockPos a = cur.offset(d[0], 0, 0), b = cur.offset(0, 0, d[1]);
            if (c.valid(t) && c.free(a) && c.free(a.above()) && c.free(b) && c.free(b.above())) out.add(new Object[]{t, 1.42});
        }
        return out;
    }

    /** Un pas vers cette case est-il dangereux (lave, feu, eau, vide) ? Un mur n'est pas un danger. */
    public static boolean dangerous(ServerLevel level, BlockPos feet) {
        Ctx c = new Ctx(level);
        if (c.hazard(c.st(feet)) || c.hazard(c.st(feet.above()))) return true;
        if (!c.st(feet).getCollisionShape(level, feet).isEmpty()) return false;
        if (c.lavaNear(feet)) return true;
        for (int k = 1; k <= 4; k++) {
            BlockState s = c.st(feet.below(k));
            if (c.hazard(s)) return true;
            if (!s.getCollisionShape(level, feet.below(k)).isEmpty()) return false;
        }
        return true; // pas de sol à moins de 4 blocs
    }

    /** La case sûre la plus proche, pour sortir de la lave ou du feu. */
    public static BlockPos safeSpot(ServerLevel level, BlockPos center, int radius) {
        Ctx c = new Ctx(level);
        BlockPos best = null;
        for (int dx = -radius; dx <= radius; dx++) for (int dz = -radius; dz <= radius; dz++) for (int dy = -2; dy <= 2; dy++) {
            BlockPos p = center.offset(dx, dy, dz);
            if (!c.valid(p)) continue;
            if (best == null || p.distSqr(center) < best.distSqr(center)) best = p;
        }
        return best;
    }
}
