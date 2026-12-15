package io.github.connerkward.animalfeeders.feeding;

import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;

/**
 * Top-priority goal that keeps a claimed animal walking to its eating spot. A one-off navigation order is overridden
 * on the next tick by lower-priority goals (a baby's follow-the-parent goal in particular), so the feeder refreshes
 * this goal's target each cycle and the goal re-issues the move until the order lapses.
 */
final class WalkToSpotGoal extends Goal {
    private final Animal animal;
    private final double speed;
    private BlockPos target;
    private long until;

    private WalkToSpotGoal(Animal animal, double speed) {
        this.animal = animal;
        this.speed = speed;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** Order {@code a} to walk to {@code pos} for the next {@code ticks} ticks. */
    static void order(Animal a, BlockPos pos, double speed, long ticks) {
        WalkToSpotGoal g = null;
        for (var w : a.goalSelector.getAvailableGoals()) {
            if (w.getGoal() instanceof WalkToSpotGoal existing) { g = existing; break; }
        }
        if (g == null) {
            g = new WalkToSpotGoal(a, speed);
            a.goalSelector.addGoal(0, g);
        }
        g.target = pos;
        g.until = a.level().getGameTime() + ticks;
    }

    @Override
    public boolean canUse() {
        return target != null && animal.level().getGameTime() < until;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void tick() {
        if (animal.getNavigation().isDone()) {
            animal.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, speed);
        }
    }

    @Override
    public void stop() {
        target = null;
    }
}
