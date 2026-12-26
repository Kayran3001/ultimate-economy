package fr.ueco.bot;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

/** Déplacement : le chemin est calculé par le pathfinding d'un zombie invisible, le bot le suit comme un joueur. */
public class BotNav {
    public enum State { IDLE, MOVING, ARRIVED, FAILED }

    private final BotPlayer bot;
    private Mob proxy;
    private ServerLevel proxyLevel;
    private Path path;
    private int node, stuckTicks, repaths;
    private BlockPos goal;
    private Vec3 lastPos = Vec3.ZERO;

    public BotNav(BotPlayer bot) { this.bot = bot; }

    public boolean hasGoal() { return goal != null; }

    public BlockPos goal() { return goal; }

    public void stop() {
        goal = null;
        path = null;
        bot.zza = 0;
        bot.xxa = 0;
        bot.setSprinting(false);
    }

    public void setGoal(BlockPos target) {
        goal = target;
        repaths = 0;
        stuckTicks = 0;
        computePath();
    }

    private void computePath() {
        ServerLevel level = bot.level();
        if (proxy == null || proxyLevel != level) {
            proxy = EntityType.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
            proxyLevel = level;
        }
        path = null;
        node = 0;
        if (proxy == null || goal == null) return;
        proxy.snapTo(bot.getX(), bot.getY(), bot.getZ(), 0.0F, 0.0F);
        path = proxy.getNavigation().createPath(goal, 1);
        if (path != null && path.getNodeCount() > 0) {
            Node end = path.getNode(path.getNodeCount() - 1);
            // un chemin qui finit loin de la cible ne sert à rien
            if (Vec3.atCenterOf(goal).distanceToSqr(end.x + 0.5, end.y, end.z + 0.5) > 9.0) path = null;
        }
    }

    public State tick() {
        if (goal == null) return State.IDLE;
        if (path == null) {
            if (++repaths > 3) { stop(); return State.FAILED; }
            computePath();
            if (path == null) { stop(); return State.FAILED; }
        }
        if (node >= path.getNodeCount()) { stop(); return State.ARRIVED; }

        Node n = path.getNode(node);
        double tx = n.x + 0.5, tz = n.z + 0.5;
        double dx = tx - bot.getX(), dz = tz - bot.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist < 0.45 && Math.abs(n.y - bot.getY()) < 1.6) {
            node++;
            return State.MOVING;
        }
        float yaw = (float) (Mth.atan2(dz, dx) * 57.29577951308232) - 90.0F;
        bot.setYRot(yaw);
        bot.setYHeadRot(yaw);
        bot.setXRot(0.0F);
        bot.zza = 1.0F;
        bot.setSprinting(path.getNodeCount() - node > 6);
        if (bot.isInWater()) bot.setJumping(true);
        else {
            bot.setJumping(false);
            if (bot.onGround() && (n.y > bot.getY() + 0.6 || bot.horizontalCollision)) bot.jumpFromGround();
        }

        // coincé : on recalcule, puis on abandonne
        if (bot.tickCount % 20 == 0) {
            Vec3 pos = bot.position();
            stuckTicks = pos.distanceToSqr(lastPos) < 0.04 ? stuckTicks + 1 : 0;
            lastPos = pos;
            if (stuckTicks >= 2) {
                stuckTicks = 0;
                if (++repaths > 3) { stop(); return State.FAILED; }
                computePath();
            }
        }
        return State.MOVING;
    }
}
