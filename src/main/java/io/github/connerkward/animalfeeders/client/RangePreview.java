package io.github.connerkward.animalfeeders.client;

import io.github.connerkward.animalfeeders.block.FeederBlock;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * "Show range": outlines the feeder's square reach with dust particles on the ground for ten seconds.
 * Client-only and purely visual; the server's reach is the same cube (range blocks each way from the feeder's middle).
 */
public final class RangePreview {
    private RangePreview() {}

    private static final int LIFETIME = 200, EVERY = 10, MAX_POINTS = 1024;
    private static final DustParticleOptions DUST = new DustParticleOptions(new Vector3f(0.95F, 0.82F, 0.30F), 0.8F);

    private record Active(ResourceKey<Level> dim, List<Vec3> points, int[] age) {}
    private static Active active;

    public static void show(BlockPos feederPos, int range) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        range = Math.max(1, Math.min(32, range));
        Vec3 c = middle(level, feederPos);
        double x0 = c.x - range, x1 = c.x + range, z0 = c.z - range, z1 = c.z + range;
        List<Vec3> pts = new ArrayList<>();
        double side = 2.0 * range, step = Math.max(0.5, 8.0 * side / MAX_POINTS);
        for (double t = 0; t < side && pts.size() < MAX_POINTS; t += step) {
            addGround(level, pts, x0 + t, z0, c.y, range);
            addGround(level, pts, x1, z0 + t, c.y, range);
            addGround(level, pts, x1 - t, z1, c.y, range);
            addGround(level, pts, x0, z1 - t, c.y, range);
        }
        active = new Active(level.dimension(), pts, new int[]{0});
        emit(level);
    }

    static void tick() {
        ClientLevel level = Minecraft.getInstance().level;
        if (active == null) return;
        if (level == null || !level.dimension().equals(active.dim) || ++active.age[0] >= LIFETIME) { active = null; return; }
        if (active.age[0] % EVERY == 0) emit(level);
    }

    private static void emit(ClientLevel level) {
        for (Vec3 p : active.points) level.addParticle(DUST, p.x, p.y, p.z, 0, 0, 0);
    }

    private static Vec3 middle(ClientLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        if (!(s.getBlock() instanceof FeederBlock)) return Vec3.atCenterOf(pos);
        BlockPos o = FeederBlock.ownerPos(pos, s);
        BlockState os = level.getBlockState(o);
        if (!(os.getBlock() instanceof FeederBlock)) return Vec3.atCenterOf(pos);
        BlockPos p = FeederBlock.partnerPos(o, os);
        return Vec3.atCenterOf(o).add(Vec3.atCenterOf(p)).scale(0.5); // single: p == o
    }

    /** Place a point on the walkable surface closest in height to the feeder, if there is one within range. */
    private static void addGround(ClientLevel level, List<Vec3> out, double x, double z, double y, int range) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z), by = (int) Math.floor(y);
        for (int d = 0; d <= range; d++) {
            for (int sign : new int[]{1, -1}) {
                BlockPos ground = new BlockPos(bx, by + sign * d - 1, bz);
                BlockState gs = level.getBlockState(ground);
                if (gs.isFaceSturdy(level, ground, Direction.UP)
                        && level.getBlockState(ground.above()).getCollisionShape(level, ground.above()).isEmpty()) {
                    out.add(new Vec3(x, ground.getY() + 1.15, z));
                    return;
                }
                if (d == 0) break;
            }
        }
    }
}
