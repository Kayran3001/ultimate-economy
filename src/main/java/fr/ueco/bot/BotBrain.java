package fr.ueco.bot;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Le cerveau : choisit une activité, la mène à bien, puis en choisit une autre. */
public class BotBrain {
    private enum Mode { IDLE, WANDER, WOOD, MINE, FARM, BUILD, PICKUP, HOME }

    private final BotPlayer bot;
    private final BotNav nav;
    private final Random rnd = new Random();
    private final Set<BlockPos> blacklist = new HashSet<>();
    private Mode mode = Mode.IDLE;
    private int modeTicks, idleTicks = 40, noReach, produced;
    private boolean fighting, wanderFar;
    private String note = "";
    private long nextSell, nextBuy;

    // minage
    private BlockPos mining;
    private float progress;
    // bois / mine / ferme
    private List<BlockPos> logs = new ArrayList<>();
    private BlockPos mineTarget, cropTarget;
    // construction
    private List<BlockPos> plan;
    private int planIndex;
    private BlockPos buildCenter;
    // ramassage
    private ItemEntity pickupTarget;

    public BotBrain(BotPlayer bot) {
        this.bot = bot;
        this.nav = new BotNav(bot);
    }

    public String status() {
        return mode.name() + (bot.home != null ? " | maison " + bot.home.toShortString() : " | pas de maison")
                + " | position " + bot.blockPosition().toShortString()
                + "\n§7Déplacement : §f" + nav.describe() + (note.isEmpty() ? "" : "\n§7Dernier souci : §e" + note);
    }

    // ------------------------------------------------------------------ boucle

    public void tick() {
        ServerLevel level = bot.level();
        if (!bot.isAlive() || bot.isSleeping()) return;
        if (escape(level)) return;
        if (bot.tickCount % 20 == 0) housekeeping(level);
        if (fight(level)) return;

        boolean done = false;
        modeTicks++;
        switch (mode) {
            case IDLE -> tickIdle(level);
            case WANDER -> done = tickWander(level) || modeTicks > 1200;
            case WOOD -> done = tickWood(level) || modeTicks > 2400;
            case MINE -> done = tickMine(level) || modeTicks > 2400;
            case FARM -> done = tickFarm(level) || modeTicks > 1800;
            case BUILD -> done = tickBuild(level) || modeTicks > 3000;
            case PICKUP -> done = tickPickup(level) || modeTicks > 400;
            case HOME -> done = tickHome(level) || modeTicks > 1500;
        }
        if (done) endMode(20 + rnd.nextInt(60));
    }

    private void start(Mode m) {
        mode = m;
        modeTicks = 0;
        produced = 0;
        noReach = 0;
        nav.stop();
        if (m == Mode.BUILD) { planIndex = 0; }
    }

    private void endMode(int pause) {
        nav.stop();
        if (mining != null) bot.level().destroyBlockProgress(bot.getId(), mining, -1);
        mining = null;
        progress = 0;
        logs.clear();
        mineTarget = null;
        cropTarget = null;
        pickupTarget = null;
        mode = Mode.IDLE;
        idleTicks = pause;
        if (blacklist.size() > 200) blacklist.clear();
    }

    private void tickIdle(ServerLevel level) {
        if (bot.tickCount % 50 == 0) {
            float yaw = bot.getYRot() + (rnd.nextFloat() - 0.5F) * 80.0F;
            bot.setYRot(yaw);
            bot.setYHeadRot(yaw);
            bot.setXRot((rnd.nextFloat() - 0.5F) * 30.0F);
        }
        if (--idleTicks > 0) return;
        choose(level);
    }

    private void choose(ServerLevel level) {
        if (isNight(level) && bot.home != null) { start(Mode.HOME); return; }
        if (nearestItem(level) != null) { start(Mode.PICKUP); return; }
        if (wanderFar) { wanderFar = false; start(Mode.WANDER); return; }
        if (!BotInv.hasPickaxe(bot)) { start(Mode.WOOD); return; }
        if (bot.home == null && materials() >= 80 && planBuild(level)) { start(Mode.BUILD); return; }
        int r = rnd.nextInt(100);
        if (r < 28) start(Mode.WOOD);
        else if (r < 62) start(Mode.MINE);
        else if (r < 80 && findCrop(level) != null) start(Mode.FARM);
        else if (r < 92) start(Mode.WANDER);
        else idleTicks = 100;
    }

    private boolean isNight(ServerLevel level) {
        long t = level.getDayTime() % 24000L;
        return t > 13000L && t < 23000L;
    }

    // ------------------------------------------------------------------ vie courante

    private void housekeeping(ServerLevel level) {
        FoodData food = bot.getFoodData();
        if (food.getFoodLevel() <= 14) {
            for (ItemStack s : bot.getInventory().getNonEquipmentItems()) {
                FoodProperties f = s.isEmpty() ? null : s.get(DataComponents.FOOD);
                if (f == null || s.is(Items.ROTTEN_FLESH) || s.is(Items.SPIDER_EYE) || s.is(Items.POISONOUS_POTATO)
                        || s.is(Items.PUFFERFISH) || s.is(Items.SUSPICIOUS_STEW)) continue;
                food.eat(f);
                s.shrink(1);
                break;
            }
            if (food.getFoodLevel() <= 8 && fr.ueco.Config.s.botInfiniteFood) food.setFoodLevel(20);
        }
        BotInv.craft(bot);
        plantSapling(level);
        long now = level.getGameTime();
        if (now >= nextSell) {
            nextSell = now + 1200 + rnd.nextInt(600);
            BotTrade.sell(bot);
        }
        if (now >= nextBuy) {
            nextBuy = now + 2400 + rnd.nextInt(1200);
            BotTrade.buy(bot);
        }
    }

    private void plantSapling(ServerLevel level) {
        if (bot.tickCount % 100 != 0) return;
        for (ItemStack s : bot.getInventory().getNonEquipmentItems()) {
            if (s.isEmpty() || !s.is(net.minecraft.tags.ItemTags.SAPLINGS) || !(s.getItem() instanceof BlockItem bi)) continue;
            BlockState sapling = bi.getBlock().defaultBlockState();
            BlockPos c = bot.blockPosition();
            for (int i = 0; i < 12; i++) {
                BlockPos p = c.offset(rnd.nextInt(9) - 4, rnd.nextInt(3) - 1, rnd.nextInt(9) - 4);
                if (level.getBlockState(p).isAir() && sapling.canSurvive(level, p)) {
                    level.setBlock(p, sapling, 3);
                    s.shrink(1);
                    bot.swing(InteractionHand.MAIN_HAND);
                    return;
                }
            }
            return;
        }
    }

    private boolean escaping;

    /** Dans la lave ou en feu : on saute et on file vers la case sûre la plus proche. */
    private boolean escape(ServerLevel level) {
        boolean danger = bot.isInLava() || (bot.isOnFire() && !bot.isInWater());
        if (!danger) {
            if (escaping) { escaping = false; bot.setJumping(false); bot.zza = 0; }
            return false;
        }
        escaping = true;
        nav.stop();
        mining = null;
        BlockPos safe = BotPathfinder.safeSpot(level, bot.blockPosition(), 6);
        bot.setJumping(true);
        if (safe != null) nav.walkToward(Vec3.atBottomCenterOf(safe));
        note = "a fui un danger (lave ou feu)";
        return true;
    }

    private boolean fight(ServerLevel level) {
        if (bot.tickCount % 4 != 0) return fighting;
        List<Monster> list = level.getEntitiesOfClass(Monster.class, bot.getBoundingBox().inflate(3.0, 1.5, 3.0),
                m -> m.isAlive() && bot.hasLineOfSight(m));
        if (list.isEmpty()) { fighting = false; return false; }
        Monster target = list.get(0);
        for (Monster m : list) if (bot.distanceToSqr(m) < bot.distanceToSqr(target)) target = m;
        fighting = true;
        nav.stop();
        BotInv.selectWeapon(bot);
        bot.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
        if (bot.distanceToSqr(target) < 9.0 && bot.getAttackStrengthScale(0.5F) >= 1.0F) {
            bot.attack(target);
            bot.swing(InteractionHand.MAIN_HAND);
        }
        return true;
    }

    // ------------------------------------------------------------------ aides

    private boolean reachable(BlockPos p) {
        return bot.getEyePosition().distanceToSqr(Vec3.atCenterOf(p)) <= 4.3 * 4.3;
    }

    /** Casse un bloc comme un joueur : il faut le temps que l'outil demande. Retourne true quand le bloc a disparu. */
    private boolean digBlock(BlockPos pos) {
        ServerLevel level = bot.level();
        BlockState st = level.getBlockState(pos);
        if (st.isAir()) { mining = null; progress = 0; return true; }
        if (st.getDestroySpeed(level, pos) < 0) { blacklist.add(pos); return true; }
        if (!pos.equals(mining)) {
            mining = pos;
            progress = 0;
            BotInv.selectBest(bot, st);
        }
        bot.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(pos));
        progress += st.getDestroyProgress(bot, level, pos);
        if (bot.tickCount % 4 == 0) bot.swing(InteractionHand.MAIN_HAND);
        if (progress >= 1.0F) {
            level.destroyBlockProgress(bot.getId(), pos, -1);
            bot.gameMode.destroyBlock(pos);
            mining = null;
            progress = 0;
            return true;
        }
        level.destroyBlockProgress(bot.getId(), pos, (int) (progress * 10.0F));
        return false;
    }

    private ItemEntity nearestItem(ServerLevel level) {
        if (bot.getInventory().getFreeSlot() < 0) return null;
        List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, bot.getBoundingBox().inflate(12, 6, 12),
                e -> e.isAlive() && !e.getItem().isEmpty());
        ItemEntity best = null;
        for (ItemEntity e : items) if (best == null || bot.distanceToSqr(e) < bot.distanceToSqr(best)) best = e;
        return best;
    }

    private int materials() {
        return BotInv.count(bot, s -> s.is(Items.COBBLESTONE) || BotInv.isPlanks(s)) + BotInv.count(bot, BotInv::isLog) * 4;
    }

    // ------------------------------------------------------------------ errer, ramasser, rentrer

    private BlockPos randomGoal(ServerLevel level, int minD, int maxD) {
        double angle = rnd.nextDouble() * Math.PI * 2;
        double d = minD + rnd.nextDouble() * (maxD - minD);
        int x = (int) (bot.getX() + Math.cos(angle) * d), z = (int) (bot.getZ() + Math.sin(angle) * d);
        BlockPos probe = new BlockPos(x, bot.getBlockY(), z);
        if (!level.hasChunkAt(probe)) return null;
        return new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
    }

    private boolean tickWander(ServerLevel level) {
        if (!nav.hasGoal()) {
            BlockPos g = randomGoal(level, 10, 28);
            if (g == null) { note = "zone d'errance non chargée"; return true; }
            nav.setGoal(g);
        }
        BotNav.State st = nav.tick();
        if (st == BotNav.State.FAILED) note = "marche bloquée";
        return st == BotNav.State.ARRIVED || st == BotNav.State.FAILED;
    }

    private boolean tickPickup(ServerLevel level) {
        if (pickupTarget == null || !pickupTarget.isAlive()) {
            pickupTarget = nearestItem(level);
            nav.stop();
            if (pickupTarget == null) return true;
        }
        if (!nav.hasGoal()) nav.setGoal(pickupTarget.blockPosition());
        BotNav.State st = nav.tick();
        if (st == BotNav.State.FAILED) { pickupTarget = null; return false; }
        if (st == BotNav.State.ARRIVED && pickupTarget != null && bot.distanceToSqr(pickupTarget) > 2.0) pickupTarget = null;
        return false;
    }

    private boolean tickHome(ServerLevel level) {
        if (!isNight(level) || bot.home == null) return true;
        if (Vec3.atCenterOf(bot.home).distanceToSqr(bot.position()) > 4.0) {
            if (!nav.hasGoal()) nav.setGoal(bot.home);
            return nav.tick() == BotNav.State.FAILED;
        }
        nav.stop();
        return false;
    }

    // ------------------------------------------------------------------ bois

    private boolean tickWood(ServerLevel level) {
        if (logs.isEmpty()) {
            List<BlockPos> tree = findTree(level);
            if (tree == null) { note = "aucun arbre naturel à 16 blocs"; wanderFar = true; return true; }
            logs = tree;
            nav.stop();
        }
        logs.removeIf(p -> !level.getBlockState(p).is(BlockTags.LOGS));
        if (logs.isEmpty()) return true;
        Vec3 eye = bot.getEyePosition();
        BlockPos near = null;
        double best = 4.3 * 4.3;
        for (BlockPos p : logs) {
            double d = Vec3.atCenterOf(p).distanceToSqr(eye);
            if (d <= best) { best = d; near = p; }
        }
        if (near != null) {
            nav.stop();
            noReach = 0;
            digBlock(near);
            return false;
        }
        if (!nav.hasGoal()) nav.setGoal(lowest(logs), 3.2);
        BotNav.State st = nav.tick();
        if (st == BotNav.State.FAILED) { note = "arbre inaccessible"; blacklist.add(lowest(logs)); logs.clear(); return true; }
        if (st == BotNav.State.ARRIVED && ++noReach > 2) { logs.clear(); return true; } // il reste des troncs trop hauts
        return false;
    }

    private BlockPos lowest(List<BlockPos> list) {
        BlockPos low = list.get(0);
        for (BlockPos p : list) if (p.getY() < low.getY()) low = p;
        return low;
    }

    private List<BlockPos> findTree(ServerLevel level) {
        BlockPos c = bot.blockPosition();
        List<BlockPos> cands = new ArrayList<>();
        for (int dx = -16; dx <= 16; dx++) for (int dz = -16; dz <= 16; dz++) for (int dy = -4; dy <= 8; dy++) {
            BlockPos p = c.offset(dx, dy, dz);
            if (blacklist.contains(p) || !level.hasChunkAt(p)) continue;
            if (level.getBlockState(p).is(BlockTags.LOGS)) cands.add(p);
        }
        cands.sort(Comparator.comparingDouble(p -> p.distSqr(c)));
        int tries = 0;
        for (BlockPos p : cands) {
            if (tries++ > 5) break;
            List<BlockPos> tree = naturalTree(level, p);
            if (tree != null) return tree;
            blacklist.add(p); // construction de joueur : on n'y touche pas
        }
        return null;
    }

    /** Un arbre naturel a des feuilles non posées par un joueur contre ses troncs. */
    private List<BlockPos> naturalTree(ServerLevel level, BlockPos start) {
        Set<BlockPos> seen = new HashSet<>();
        List<BlockPos> tree = new ArrayList<>();
        Deque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        seen.add(start);
        tree.add(start);
        boolean natural = false;
        while (!queue.isEmpty() && tree.size() < 120) {
            BlockPos cur = queue.poll();
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = cur.offset(dx, dy, dz);
                if (!seen.add(n) || Math.abs(n.getX() - start.getX()) > 8 || Math.abs(n.getZ() - start.getZ()) > 8
                        || n.getY() < start.getY() - 3 || n.getY() > start.getY() + 30) continue;
                BlockState s = level.getBlockState(n);
                if (s.is(BlockTags.LOGS)) { tree.add(n); queue.add(n); }
                else if (s.getBlock() instanceof LeavesBlock && s.hasProperty(LeavesBlock.PERSISTENT)
                        && !s.getValue(LeavesBlock.PERSISTENT)) natural = true;
            }
        }
        return natural ? tree : null;
    }

    // ------------------------------------------------------------------ mine

    private boolean isOre(BlockState s) {
        return s.is(BlockTags.COAL_ORES) || s.is(BlockTags.IRON_ORES) || s.is(BlockTags.COPPER_ORES)
                || s.is(BlockTags.GOLD_ORES) || s.is(BlockTags.REDSTONE_ORES) || s.is(BlockTags.LAPIS_ORES)
                || s.is(BlockTags.DIAMOND_ORES) || s.is(BlockTags.EMERALD_ORES);
    }

    private boolean canHarvest(BlockState s) {
        if (!s.requiresCorrectToolForDrops()) return true;
        for (ItemStack i : bot.getInventory().getNonEquipmentItems()) if (!i.isEmpty() && i.isCorrectToolForDrops(s)) return true;
        return false;
    }

    private boolean minable(BlockState s) {
        return (s.is(BlockTags.BASE_STONE_OVERWORLD) || isOre(s)) && canHarvest(s);
    }

    private boolean exposed(ServerLevel level, BlockPos p) {
        boolean open = false;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            BlockPos n = p.relative(d);
            if (!level.getFluidState(n).isEmpty()) return false; // pas de lave ni d'eau derrière
            if (level.getBlockState(n).isAir()) open = true;
        }
        return open;
    }

    private BlockPos findMineTarget(ServerLevel level) {
        BlockPos c = bot.blockPosition();
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (int dx = -12; dx <= 12; dx++) for (int dz = -12; dz <= 12; dz++) for (int dy = -8; dy <= 6; dy++) {
            BlockPos p = c.offset(dx, dy, dz);
            if (blacklist.contains(p) || !level.hasChunkAt(p)) continue;
            BlockState s = level.getBlockState(p);
            if (!minable(s) || !exposed(level, p) || (dx == 0 && dz == 0 && dy < 0)) continue;
            double score = p.distSqr(c) - (isOre(s) ? 150 : 0);
            if (score < bestScore) { bestScore = score; best = p; }
        }
        return best;
    }

    private boolean tickMine(ServerLevel level) {
        if (!BotInv.hasPickaxe(bot)) return true;
        if (mineTarget == null || !minable(level.getBlockState(mineTarget))) {
            mineTarget = findMineTarget(level);
            if (mineTarget == null) { note = "aucune pierre ni minerai visible"; wanderFar = true; return true; }
            nav.stop();
        }
        if (reachable(mineTarget)) {
            nav.stop();
            noReach = 0;
            if (digBlock(mineTarget)) {
                mineTarget = null;
                if (++produced >= 12) return true;
            }
            return false;
        }
        if (!nav.hasGoal()) nav.setGoal(mineTarget, 3.2);
        BotNav.State st = nav.tick();
        if (st == BotNav.State.FAILED || (st == BotNav.State.ARRIVED && ++noReach > 2)) {
            blacklist.add(mineTarget);
            mineTarget = null;
            noReach = 0;
        }
        return false;
    }

    // ------------------------------------------------------------------ ferme

    private boolean mature(BlockState s) {
        return s.getBlock() instanceof CropBlock c && c.isMaxAge(s);
    }

    private BlockPos findCrop(ServerLevel level) {
        BlockPos c = bot.blockPosition();
        BlockPos best = null;
        for (int dx = -14; dx <= 14; dx++) for (int dz = -14; dz <= 14; dz++) for (int dy = -3; dy <= 3; dy++) {
            BlockPos p = c.offset(dx, dy, dz);
            if (blacklist.contains(p) || !level.hasChunkAt(p) || !mature(level.getBlockState(p))) continue;
            if (best == null || p.distSqr(c) < best.distSqr(c)) best = p;
        }
        return best;
    }

    private net.minecraft.world.item.Item seedFor(Block b) {
        if (b == Blocks.WHEAT) return Items.WHEAT_SEEDS;
        if (b == Blocks.CARROTS) return Items.CARROT;
        if (b == Blocks.POTATOES) return Items.POTATO;
        if (b == Blocks.BEETROOTS) return Items.BEETROOT_SEEDS;
        return null;
    }

    private boolean tickFarm(ServerLevel level) {
        if (cropTarget == null || !mature(level.getBlockState(cropTarget))) {
            cropTarget = findCrop(level);
            if (cropTarget == null) return true;
            nav.stop();
        }
        if (reachable(cropTarget)) {
            nav.stop();
            noReach = 0;
            Block crop = level.getBlockState(cropTarget).getBlock();
            BlockPos at = cropTarget;
            if (digBlock(at)) {
                net.minecraft.world.item.Item seed = seedFor(crop);
                if (seed != null && level.getBlockState(at).isAir() && level.getBlockState(at.below()).is(Blocks.FARMLAND)
                        && BotInv.remove(bot, s -> s.is(seed), 1) == 1) {
                    level.setBlock(at, crop.defaultBlockState(), 3); // on replante
                }
                cropTarget = null;
                if (++produced >= 40) return true;
            }
            return false;
        }
        if (!nav.hasGoal()) nav.setGoal(cropTarget, 2.6);
        BotNav.State st = nav.tick();
        if (st == BotNav.State.FAILED || (st == BotNav.State.ARRIVED && ++noReach > 2)) {
            blacklist.add(cropTarget);
            cropTarget = null;
            noReach = 0;
        }
        return false;
    }

    // ------------------------------------------------------------------ cabane

    private boolean planBuild(ServerLevel level) {
        BlockPos c = bot.blockPosition();
        BlockPos best = null;
        int bestH = 0;
        for (int dx = -10; dx <= 10; dx++) for (int dz = -10; dz <= 10; dz++) {
            int x = c.getX() + dx, z = c.getZ() + dz;
            if (!level.hasChunkAt(new BlockPos(x, c.getY(), z))) continue;
            int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            boolean flat = true;
            for (int ox = -2; ox <= 2 && flat; ox++) for (int oz = -2; oz <= 2 && flat; oz++) {
                if (!level.hasChunkAt(new BlockPos(x + ox, c.getY(), z + oz))
                        || level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + ox, z + oz) != h) { flat = false; break; }
                BlockState ground = level.getBlockState(new BlockPos(x + ox, h - 1, z + oz));
                if (!ground.blocksMotion() || !ground.getFluidState().isEmpty() || ground.getBlock() instanceof LeavesBlock) flat = false;
            }
            if (flat && (best == null || dx * dx + dz * dz < best.distSqr(new BlockPos(c.getX(), best.getY(), c.getZ())))) {
                best = new BlockPos(x, h, z);
                bestH = h;
            }
        }
        if (best == null) return false;
        buildCenter = best;
        plan = new ArrayList<>();
        for (int y = 0; y < 3; y++) {
            for (int ox = -2; ox <= 2; ox++) for (int oz = -2; oz <= 2; oz++) {
                boolean wall = Math.abs(ox) == 2 || Math.abs(oz) == 2;
                boolean door = ox == 0 && oz == 2 && y < 2;
                if (wall && !door) plan.add(new BlockPos(best.getX() + ox, bestH + y, best.getZ() + oz));
            }
        }
        for (int ox = -2; ox <= 2; ox++) for (int oz = -2; oz <= 2; oz++)
            plan.add(new BlockPos(best.getX() + ox, bestH + 3, best.getZ() + oz));
        return true;
    }

    private ItemStack material() {
        for (ItemStack s : bot.getInventory().getNonEquipmentItems())
            if (!s.isEmpty() && s.getItem() instanceof BlockItem && (s.is(Items.COBBLESTONE) || BotInv.isPlanks(s))) return s;
        return ItemStack.EMPTY;
    }

    private boolean tickBuild(ServerLevel level) {
        if (plan == null || buildCenter == null) return true;
        if (Vec3.atBottomCenterOf(buildCenter).distanceToSqr(bot.position()) > 1.5) {
            if (!nav.hasGoal()) nav.setGoal(buildCenter, 1.3);
            BotNav.State st = nav.tick();
            return st == BotNav.State.FAILED;
        }
        nav.stop();
        if (bot.tickCount % 4 != 0) return false;
        if (planIndex >= plan.size()) {
            bot.home = buildCenter;
            Bots.save();
            return true;
        }
        BlockPos p = plan.get(planIndex++);
        BlockState existing = level.getBlockState(p);
        if (!existing.isAir() && !existing.canBeReplaced()) return false;
        ItemStack mat = material();
        if (mat.isEmpty()) {
            bot.home = buildCenter; // plus de matériaux : la cabane restera telle quelle
            Bots.save();
            return true;
        }
        BlockState place = ((BlockItem) mat.getItem()).getBlock().defaultBlockState();
        level.setBlock(p, place, 3);
        level.playSound((net.minecraft.world.entity.player.Player) null, p, place.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 1.0F);
        mat.shrink(1);
        bot.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(p));
        bot.swing(InteractionHand.MAIN_HAND);
        return false;
    }
}
