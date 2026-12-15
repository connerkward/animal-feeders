package io.github.connerkward.animalfeeders.feeding;

import io.github.connerkward.animalfeeders.FeederConfig;
import io.github.connerkward.animalfeeders.block.FeederBlockEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * One feeding pass of one feeder (run every {@code checkIntervalTicks}).
 *
 * <p>Up to four animals at a time (two for a single feeder) get an eating spot (front and back of each block). Adults are only recruited in
 * same-species pairs that are ready to breed (age 0, not in love) and only while the breeding quota has room;
 * babies are recruited only when baby growth is on. An animal walks to its spot only if a path actually reaches
 * it. Once both animals of a pair stand at their spots, each eats one item and is put in love; vanilla breeding
 * does the rest, and its cooldown keeps them away until they are ready again.
 */
public final class FeedingCycle {
    private FeedingCycle() {}

    private static final double EAT_DIST_SQ = 2.25;
    private static final double WALK_SPEED = 1.15;

    private record Target(BlockPos pos, Path path) {}

    public static void run(ServerLevel level, FeederBlockEntity feeder) {
        long now = level.getGameTime();
        Claims.prune(level, now);
        FeederSettings s = feeder.settings();
        Claims.Feeder id = Claims.Feeder.of(feeder);
        boolean breeding = FeederConfig.ENABLE_BREEDING.get() && s.breedAdults;
        List<BlockPos> spots = feeder.eatingSpots();
        if (!s.active || feeder.isEmpty() || !(breeding || s.growBabies) || spots.isEmpty()) {
            Claims.releaseFeeder(level, id, now);
            return;
        }

        Vec3 center = feeder.center();
        AABB box = new AABB(center, center).inflate(s.rangeOr(FeederConfig.radius()));
        int pairBudget = s.pairsLeft(Claims.pendingPairs(id));
        boolean wantAdults = breeding && pairBudget > 0;
        List<Animal> pool = new ArrayList<>(level.getEntitiesOfClass(Animal.class, box, a -> eligible(feeder, s, a, wantAdults, center)));

        Set<UUID> poolIds = new HashSet<>();
        for (Animal a : pool) poolIds.add(a.getUUID());
        for (UUID claimed : Claims.claimants(id)) {
            if (!poolIds.contains(claimed)) Claims.release(level, claimed, false, true, now);
        }

        pool.sort(Comparator.<Animal>comparingInt(a -> Claims.spotOf(a.getUUID(), id) != null ? 0 : 1)
                .thenComparingLong(a -> Claims.lastServed(id, a.getUUID()))
                .thenComparingDouble(a -> a.distanceToSqr(center)));

        List<Animal> going = new ArrayList<>();
        for (Animal a : pool) if (Claims.spotOf(a.getUUID(), id) != null) going.add(a);
        Map<UUID, Target> targets = new HashMap<>();

        // An adult that kept its spot from an earlier pass needs a partner, or it gives the spot up.
        for (Animal a : new ArrayList<>(going)) {
            if (a.isBaby() || hasPartner(a, going)) continue;
            Animal mate = findMate(feeder, a, pool, going, id, now);
            if (mate == null) {
                Claims.release(level, a.getUUID(), false, false, now);
                going.remove(a);
            } else {
                Target t = claimSpot(level, mate, id, spots, now);
                if (t != null) { going.add(mate); targets.put(mate.getUUID(), t); }
            }
        }

        int pairs = (int) going.stream().filter(a -> !a.isBaby()).count() / 2;
        for (Animal a : pool) {
            if (going.size() >= Claims.SPOTS) break;
            if (going.contains(a) || !Claims.availableTo(a.getUUID(), id, now) || feeder.foodSlotFor(a) < 0) continue;
            if (a.isBaby()) {
                Target t = claimSpot(level, a, id, spots, now);
                if (t != null) { going.add(a); targets.put(a.getUUID(), t); }
            } else if (going.size() + 2 <= Claims.SPOTS && pairs < pairBudget) {
                Animal mate = findMate(feeder, a, pool, going, id, now);
                if (mate == null) continue;
                Target t1 = claimSpot(level, a, id, spots, now);
                if (t1 == null) continue;
                Target t2 = claimSpot(level, mate, id, spots, now);
                if (t2 == null) { Claims.release(level, a.getUUID(), false, false, now); continue; }
                going.add(a); going.add(mate);
                targets.put(a.getUUID(), t1); targets.put(mate.getUUID(), t2);
                pairs++;
            }
        }

        int max = FeederConfig.MAX_ANIMALS_PER_CYCLE.get();
        int fed = 0;
        List<Animal> atTrough = new ArrayList<>();
        for (Animal a : going) {
            int slot = feeder.foodSlotFor(a);
            if (slot < 0) { Claims.release(level, a.getUUID(), false, false, now); continue; }
            Target t = targets.get(a.getUUID());
            if (t == null) t = claimSpot(level, a, id, spots, now);
            if (t == null) continue;
            if (a.distanceToSqr(Vec3.atCenterOf(t.pos)) > EAT_DIST_SQ) {
                walk(a, t, center);
            } else if (a.isBaby()) {
                if (fed < max && feedBaby(level, feeder, s, a, slot)) {
                    fed++;
                    Claims.release(level, a.getUUID(), true, false, now);
                } else if (!a.isBaby()) {
                    Claims.release(level, a.getUUID(), false, false, now);
                }
            } else {
                atTrough.add(a);
            }
        }

        if (breeding) fed += breedPairs(level, feeder, s, id, atTrough, max, fed, now);

        for (Animal a : going) {
            if (!a.isBaby() && !a.isInLove() && Claims.spotOf(a.getUUID(), id) != null && !hasPartner(a, going)) {
                Claims.release(level, a.getUUID(), false, false, now);
            }
        }
        if (fed > 0) feeder.refreshFill();
    }

    private static boolean eligible(FeederBlockEntity feeder, FeederSettings s, Animal a, boolean wantAdults, Vec3 center) {
        if (!a.isAlive() || a.isRemoved() || a instanceof TamableAnimal || a.getType() == EntityType.BEE) return false;
        if (!s.admits(Claims.species(a))) return false;
        if (FeederConfig.REQUIRE_LINE_OF_SIGHT.get() && !canSee(feeder, a, center)) return false;
        if (a.isBaby()) return s.growBabies;
        return wantAdults && a.getAge() == 0 && !a.isInLove();
    }

    private static boolean canSee(FeederBlockEntity feeder, Animal a, Vec3 center) {
        return feeder.getLevel().clip(new ClipContext(center.add(0, 0.35, 0), a.getEyePosition(),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, a)).getType() == HitResult.Type.MISS;
    }

    private static boolean hasPartner(Animal a, List<Animal> going) {
        for (Animal o : going) if (o != a && !o.isBaby() && o.getType() == a.getType()) return true;
        return false;
    }

    private static Animal findMate(FeederBlockEntity feeder, Animal a, List<Animal> pool, List<Animal> going, Claims.Feeder id, long now) {
        int slot = feeder.foodSlotFor(a);
        if (slot < 0) return null;
        for (Animal c : pool) {
            if (c != a && !c.isBaby() && c.getType() == a.getType() && !going.contains(c)
                    && Claims.availableTo(c.getUUID(), id, now) && feeder.foodSlotFor(c, slot) >= 0) {
                return c;
            }
        }
        return null;
    }

    /** Keep or take an eating spot the animal can actually walk to. Null = no spot this pass. */
    private static Target claimSpot(ServerLevel level, Animal a, Claims.Feeder id, List<BlockPos> spots, long now) {
        UUID uuid = a.getUUID();
        Integer mine = Claims.spotOf(uuid, id);
        if (mine != null && mine >= spots.size()) { // the feeder shrank from a double to a single
            Claims.release(level, uuid, false, false, now);
            mine = null;
        }
        if (mine != null) {
            BlockPos pos = spots.get(mine);
            if (!standable(level, pos)) { Claims.release(level, uuid, false, true, now); return null; }
            Target t = reach(a, id, mine, pos, now);
            if (t == null) {
                if (Claims.miss(uuid)) Claims.release(level, uuid, false, true, now);
                return null;
            }
            Claims.hit(uuid);
            return t;
        }
        if (!Claims.availableTo(uuid, id, now)) return null;
        Claims.release(level, uuid, false, false, now); // expired claim somewhere else
        List<Integer> free = new ArrayList<>();
        for (int i = 0; i < spots.size(); i++) if (Claims.spotFree(id, i) && standable(level, spots.get(i))) free.add(i);
        free.sort(Comparator.comparingDouble(i -> a.distanceToSqr(Vec3.atCenterOf(spots.get(i)))));
        for (int i : free) {
            Target t = reach(a, id, i, spots.get(i), now);
            if (t != null) {
                Claims.claim(uuid, id, i, now);
                return t;
            }
        }
        return null;
    }

    private static Target reach(Animal a, Claims.Feeder id, int spot, BlockPos pos, long now) {
        if (a.distanceToSqr(Vec3.atCenterOf(pos)) <= EAT_DIST_SQ) return new Target(pos, null);
        if (Boolean.FALSE.equals(Claims.cachedReach(a.getUUID(), id, spot, now))) return null;
        Path path = a.getNavigation().createPath(pos, 0);
        boolean ok = path != null && path.canReach() && pos.equals(path.getTarget());
        Claims.cacheReach(a.getUUID(), id, spot, ok, now);
        return ok ? new Target(pos, path) : null;
    }

    private static boolean standable(ServerLevel level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    private static void walk(Animal a, Target t, Vec3 center) {
        a.getLookControl().setLookAt(center.x, center.y + 0.25, center.z);
        if (t.path != null) a.getNavigation().moveTo(t.path, WALK_SPEED);
        else a.getNavigation().moveTo(t.pos.getX() + 0.5, t.pos.getY(), t.pos.getZ() + 0.5, WALK_SPEED);
        WalkToSpotGoal.order(a, t.pos, WALK_SPEED, FeederConfig.CHECK_INTERVAL_TICKS.get() + 20L);
    }

    private static boolean feedBaby(ServerLevel level, FeederBlockEntity feeder, FeederSettings s, Animal a, int slot) {
        ItemStack bite = feeder.getItem(slot).copyWithCount(1);
        int seconds = Foods.babyGrowthSeconds(a, bite);
        if (seconds <= 0) return false;
        a.ageUp(seconds * s.growth.factor, true);
        feeder.takeOne(slot);
        a.getNavigation().stop();
        effects(level, a, bite, false);
        return true;
    }

    private static int breedPairs(ServerLevel level, FeederBlockEntity feeder, FeederSettings s, Claims.Feeder id,
                                  List<Animal> atTrough, int max, int fedSoFar, long now) {
        int fed = 0;
        Set<Animal> done = new HashSet<>();
        for (int i = 0; i < atTrough.size(); i++) {
            Animal a = atTrough.get(i);
            if (done.contains(a) || fedSoFar + fed + 2 > max) continue;
            for (int j = i + 1; j < atTrough.size(); j++) {
                Animal b = atTrough.get(j);
                if (done.contains(b) || b.getType() != a.getType()) continue;
                int sa = feeder.foodSlotFor(a), sb = feeder.foodSlotFor(b, sa);
                if (sa < 0 || sb < 0) {
                    Claims.release(level, a.getUUID(), false, false, now);
                    Claims.release(level, b.getUUID(), false, false, now);
                    continue;
                }
                done.add(a); done.add(b);
                if (s.pairsLeft(Claims.pendingPairs(id)) <= 0 || !Claims.promisePair(id, a, b, now)) {
                    Claims.release(level, a.getUUID(), false, false, now);
                    Claims.release(level, b.getUUID(), false, false, now);
                    break;
                }
                ItemStack biteA = feeder.getItem(sa).copyWithCount(1), biteB = feeder.getItem(sb).copyWithCount(1);
                feeder.takeOne(sa);
                feeder.takeOne(sb);
                for (Animal x : new Animal[]{a, b}) {
                    x.setInLoveTime(600);
                    x.getNavigation().stop();
                    Claims.release(level, x.getUUID(), true, false, now);
                }
                effects(level, a, biteA, true);
                effects(level, b, biteB, true);
                fed += 2;
                break;
            }
        }
        return fed;
    }

    private static void effects(ServerLevel level, Animal a, ItemStack bite, boolean hearts) {
        if (FeederConfig.SHOW_PARTICLES.get()) {
            if (hearts) level.sendParticles(ParticleTypes.HEART, a.getX(), a.getY(0.8), a.getZ(), 3, 0.25, 0.25, 0.25, 0.01);
            Vec3 look = a.getLookAngle().multiply(1, 0, 1);
            if (look.lengthSqr() > 1.0E-5) look = look.normalize();
            Vec3 mouth = new Vec3(a.getX(), a.getEyeY() - Math.min(0.22, a.getBbHeight() * 0.12), a.getZ())
                    .add(look.scale(Math.min(0.35, a.getBbWidth() * 0.35)));
            level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, bite), mouth.x, mouth.y, mouth.z, 5, 0.12, 0.08, 0.12, 0.015);
        }
        if (FeederConfig.PLAY_SOUNDS.get()) {
            level.playSound(null, a.getX(), a.getY(), a.getZ(), SoundEvents.GENERIC_EAT, SoundSource.NEUTRAL,
                    0.3F, 0.95F + a.getRandom().nextFloat() * 0.1F);
        }
    }
}
