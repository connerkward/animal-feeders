package io.github.connerkward.animalfeeders.feeding;

import io.github.connerkward.animalfeeders.block.FeederBlockEntity;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.Level;

/**
 * Server-wide bookkeeping shared by all feeders: which animal is walking to which eating spot, which pairs were
 * put in love by which feeder (for quotas), cached path results, and when an animal was last served (fairness).
 * Everything here is transient; it is rebuilt naturally after a restart.
 */
public final class Claims {
    private Claims() {}

    public static final int SPOTS = 4;
    static final long CLAIM_TTL = 600, PAIR_TTL = 700, REACH_OK_TTL = 40, REACH_FAIL_TTL = 80, SERVED_MEMORY = 12000;
    static final int MAX_PATH_MISSES = 3;

    public record Feeder(ResourceKey<Level> dim, BlockPos pos) {
        public static Feeder of(FeederBlockEntity owner) {
            return new Feeder(owner.getLevel().dimension(), owner.getBlockPos().immutable());
        }
    }

    static final class Claim {
        final Feeder feeder;
        final int spot;
        final long expires;
        int misses;
        Claim(Feeder feeder, int spot, long expires) { this.feeder = feeder; this.spot = spot; this.expires = expires; }
    }

    private record ReachKey(UUID animal, Feeder feeder, int spot) {}
    private record Reach(boolean ok, long expires) {}
    private record Served(Feeder feeder, UUID animal) {}
    private record Pair(UUID lo, UUID hi) {
        static Pair of(UUID a, UUID b) { return a.compareTo(b) <= 0 ? new Pair(a, b) : new Pair(b, a); }
    }
    private record Pending(Feeder feeder, long expires) {}

    private static final Map<UUID, Claim> CLAIMS = new HashMap<>();
    private static final Map<ReachKey, Reach> REACH = new HashMap<>();
    private static final Map<Served, Long> SERVED = new HashMap<>();
    private static final Map<Pair, Pending> PENDING = new HashMap<>();
    private static final TreeSet<ResourceLocation> SEEN_SPECIES = new TreeSet<>();
    private static final Map<ResourceKey<Level>, Long> LAST_PRUNE = new HashMap<>();

    static {
        for (String s : new String[]{"cow", "mooshroom", "sheep", "pig", "chicken", "goat", "rabbit", "horse", "donkey",
                "mule", "llama", "trader_llama", "camel", "panda", "turtle", "armadillo", "frog", "sniffer", "hoglin",
                "fox", "ocelot", "axolotl"}) {
            SEEN_SPECIES.add(ResourceLocation.withDefaultNamespace(s));
        }
    }

    public static void reset() {
        CLAIMS.clear(); REACH.clear(); SERVED.clear(); PENDING.clear(); LAST_PRUNE.clear();
    }

    // ---- species ----
    public static ResourceLocation species(Animal a) {
        ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(a.getType());
        SEEN_SPECIES.add(id);
        return id;
    }

    /** Species offered in the picker: vanilla breedables plus every animal type a feeder has looked at. */
    public static Set<ResourceLocation> knownSpecies() {
        TreeSet<ResourceLocation> out = new TreeSet<>();
        for (ResourceLocation id : SEEN_SPECIES) if (BuiltInRegistries.ENTITY_TYPE.containsKey(id)) out.add(id);
        return out;
    }

    // ---- spot claims ----
    public static Integer spotOf(UUID animal, Feeder feeder) {
        Claim c = CLAIMS.get(animal);
        return c != null && c.feeder.equals(feeder) ? c.spot : null;
    }

    /** True if the animal is free, or already belongs to this feeder. */
    public static boolean availableTo(UUID animal, Feeder feeder, long now) {
        Claim c = CLAIMS.get(animal);
        return c == null || c.expires <= now || c.feeder.equals(feeder);
    }

    public static boolean spotFree(Feeder feeder, int spot) {
        for (Claim c : CLAIMS.values()) if (c.spot == spot && c.feeder.equals(feeder)) return false;
        return true;
    }

    static void claim(UUID animal, Feeder feeder, int spot, long now) {
        CLAIMS.put(animal, new Claim(feeder, spot, now + CLAIM_TTL));
    }

    /** Count a failed re-path; returns true when the claim should be dropped. */
    static boolean miss(UUID animal) {
        Claim c = CLAIMS.get(animal);
        return c == null || ++c.misses >= MAX_PATH_MISSES;
    }

    static void hit(UUID animal) {
        Claim c = CLAIMS.get(animal);
        if (c != null) c.misses = 0;
    }

    /** Drop the animal's claim. {@code served} records it for fairness ordering; {@code stop} halts its walk. */
    public static void release(ServerLevel level, UUID animal, boolean served, boolean stop, long now) {
        Claim c = CLAIMS.remove(animal);
        if (c == null) return;
        REACH.keySet().removeIf(k -> k.animal.equals(animal) && k.feeder.equals(c.feeder));
        if (served) SERVED.put(new Served(c.feeder, animal), now);
        if (stop && level != null && level.getEntity(animal) instanceof Animal a) a.getNavigation().stop();
    }

    static java.util.List<UUID> claimants(Feeder feeder) {
        return CLAIMS.entrySet().stream().filter(e -> e.getValue().feeder.equals(feeder)).map(Map.Entry::getKey).toList();
    }

    public static int claimCount(Feeder feeder) {
        int n = 0;
        for (Claim c : CLAIMS.values()) if (c.feeder.equals(feeder)) n++;
        return n;
    }

    public static void releaseFeeder(ServerLevel level, Feeder feeder, long now) {
        for (UUID id : CLAIMS.entrySet().stream().filter(e -> e.getValue().feeder.equals(feeder)).map(Map.Entry::getKey).toList()) {
            release(level, id, false, true, now);
        }
        REACH.keySet().removeIf(k -> k.feeder.equals(feeder));
    }

    /** Feeder broken: forget everything about it. */
    public static void forgetFeeder(ServerLevel level, Feeder feeder) {
        releaseFeeder(level, feeder, level.getGameTime());
        SERVED.keySet().removeIf(k -> k.feeder.equals(feeder));
        PENDING.values().removeIf(p -> p.feeder.equals(feeder));
    }

    public static long lastServed(Feeder feeder, UUID animal) {
        return SERVED.getOrDefault(new Served(feeder, animal), Long.MIN_VALUE);
    }

    // ---- reachability cache ----
    static Boolean cachedReach(UUID animal, Feeder feeder, int spot, long now) {
        Reach r = REACH.get(new ReachKey(animal, feeder, spot));
        return r == null || r.expires <= now ? null : r.ok;
    }

    static void cacheReach(UUID animal, Feeder feeder, int spot, boolean ok, long now) {
        REACH.put(new ReachKey(animal, feeder, spot), new Reach(ok, now + (ok ? REACH_OK_TTL : REACH_FAIL_TTL)));
    }

    // ---- breeding quota ----
    public static int pendingPairs(Feeder feeder) {
        int n = 0;
        for (Pending p : PENDING.values()) if (p.feeder.equals(feeder)) n++;
        return n;
    }

    static boolean promisePair(Feeder feeder, Animal a, Animal b, long now) {
        return PENDING.putIfAbsent(Pair.of(a.getUUID(), b.getUUID()), new Pending(feeder, now + PAIR_TTL)) == null;
    }

    public static void breedFinished(ServerLevel level, Animal a, Animal b) {
        Pending p = PENDING.remove(Pair.of(a.getUUID(), b.getUUID()));
        if (p == null || !p.feeder.dim().equals(level.dimension())) return;
        if (level.getBlockEntity(p.feeder.pos()) instanceof FeederBlockEntity be) be.owner().onBred();
    }

    // ---- housekeeping (once per level per tick) ----
    static void prune(ServerLevel level, long now) {
        Long last = LAST_PRUNE.put(level.dimension(), now);
        if (last != null && last == now) return;
        REACH.values().removeIf(r -> r.expires <= now);
        PENDING.values().removeIf(p -> p.expires <= now);
        SERVED.values().removeIf(t -> now - t > SERVED_MEMORY);
        for (Iterator<Map.Entry<UUID, Claim>> it = CLAIMS.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Claim> e = it.next();
            Claim c = e.getValue();
            boolean stale = c.expires <= now;
            if (!stale && c.feeder.dim().equals(level.dimension())) {
                boolean animalOk = level.getEntity(e.getKey()) instanceof Animal a && a.isAlive();
                boolean feederOk = level.getBlockEntity(c.feeder.pos()) instanceof FeederBlockEntity be
                        && be.isOwner() && be.settings().active;
                stale = !animalOk || !feederOk;
            }
            if (stale) {
                it.remove();
                UUID id = e.getKey();
                REACH.keySet().removeIf(k -> k.animal.equals(id));
                if (level.getEntity(id) instanceof Animal a) a.getNavigation().stop();
            }
        }
    }
}
