package fr.ueco.bot;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Déplacement : suit un chemin sûr calculé par BotPathfinder, comme un joueur qui appuie sur les touches. */
public class BotNav {
    public enum State { IDLE, MOVING, ARRIVED, FAILED }

    private final BotPlayer bot;
    private List<BlockPos> path;
    private int node, stuckTicks, repaths;
    private BlockPos goal;
    private double reach = 1.5;
    private boolean failed;
    private Vec3 lastPos = Vec3.ZERO;

    public BotNav(BotPlayer bot) { this.bot = bot; }

    public boolean hasGoal() { return goal != null; }

    public String describe() {
        if (goal == null) return "aucune destination";
        return failed ? "aucun chemin sûr vers " + goal.toShortString()
                : "chemin de " + (path == null ? 0 : path.size()) + " étapes vers " + goal.toShortString();
    }

    public void stop() {
        goal = null;
        path = null;
        failed = false;
        bot.zza = 0;
        bot.xxa = 0;
        bot.setSprinting(false);
    }

    public void setGoal(BlockPos target) { setGoal(target, 1.5); }

    /** reach : distance (en blocs, depuis les yeux) à laquelle on considère être arrivé. */
    public void setGoal(BlockPos target, double reach) {
        goal = target;
        this.reach = reach;
        repaths = 0;
        stuckTicks = 0;
        compute();
    }

    private void compute() {
        ServerLevel level = bot.level();
        path = BotPathfinder.find(level, bot.blockPosition(), goal, reach);
        node = 0;
        failed = path == null;
    }

    /** Avance tout droit vers un point, sans chemin : seulement pour sortir de la lave ou du feu. */
    public void walkToward(Vec3 t) {
        steer(t.x - bot.getX(), t.z - bot.getZ(), t.y > bot.getY() + 0.6, false);
    }

    private void steer(double dx, double dz, boolean stepUp, boolean sprint) {
        float yaw = (float) (Mth.atan2(dz, dx) * 57.29577951308232) - 90.0F;
        bot.setYRot(yaw);
        bot.setYHeadRot(yaw);
        bot.setXRot(0.0F);
        bot.zza = 1.0F;
        bot.setSprinting(sprint);
        if (bot.isInWater() || bot.isInLava()) bot.setJumping(true);
        else {
            bot.setJumping(false);
            if (bot.onGround() && (stepUp || bot.horizontalCollision)) bot.jumpFromGround();
        }
    }

    public State tick() {
        if (goal == null) return State.IDLE;
        if (failed) { stop(); return State.FAILED; }
        if (path == null || node >= path.size()) { stop(); return State.ARRIVED; }

        BlockPos n = path.get(node);
        double dx = n.getX() + 0.5 - bot.getX(), dz = n.getZ() + 0.5 - bot.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        if (dist < 0.4 && Math.abs(n.getY() - bot.getY()) < 1.3) {
            node++;
            return State.MOVING;
        }

        // on ne fait jamais un pas dans la lave, le feu ou le vide, même si le monde a changé depuis le calcul
        if (bot.onGround() && bot.tickCount % 2 == 0 && dist > 0.01) {
            Vec3 ahead = bot.position().add(dx / dist * 0.9, 0, dz / dist * 0.9);
            if (BotPathfinder.dangerous(bot.level(), BlockPos.containing(ahead.x, bot.getY() + 0.05, ahead.z))) {
                if (++repaths > 3) { stop(); return State.FAILED; }
                bot.zza = 0;
                compute();
                return State.MOVING;
            }
        }

        steer(dx, dz, n.getY() > bot.getY() + 0.6, path.size() - node > 6);

        // coincé : on recalcule, puis on abandonne
        if (bot.tickCount % 20 == 0) {
            Vec3 pos = bot.position();
            stuckTicks = pos.distanceToSqr(lastPos) < 0.04 ? stuckTicks + 1 : 0;
            lastPos = pos;
            if (stuckTicks >= 2) {
                stuckTicks = 0;
                if (++repaths > 3) { stop(); return State.FAILED; }
                compute();
            }
        }
        return State.MOVING;
    }
}
