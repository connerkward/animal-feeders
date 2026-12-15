package io.github.connerkward.animalfeeders.feeding;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

/** Per-feeder options, edited from the settings screen. Mutable; lives in the owning block entity. */
public final class FeederSettings {
    public static final int RANGE_MIN = 1, RANGE_MAX = 32, QUOTA_MIN = 1, QUOTA_MAX = 999, MAX_SPECIES = 256;

    public enum Growth {
        NORMAL(1), DOUBLE(2), QUADRUPLE(4);
        public final int factor;
        Growth(int factor) { this.factor = factor; }
        public Growth next() { return values()[(ordinal() + 1) % values().length]; }
    }

    public enum Quota {
        NONE, DAILY, UNTIL_RESET;
        public Quota next() { return values()[(ordinal() + 1) % values().length]; }
    }

    public boolean active = true;
    public boolean breedAdults = true;
    public boolean growBabies = false;
    public Growth growth = Growth.NORMAL;
    public boolean customRange = false;
    public int range = 6;
    /** true: every animal that eats the food may come. false: only {@link #species}. */
    public boolean anySpecies = true;
    public final TreeSet<ResourceLocation> species = new TreeSet<>();
    /** Ids the player typed in by hand (kept so they stay listed even if never seen). Subset of {@link #species}. */
    public final TreeSet<ResourceLocation> typedSpecies = new TreeSet<>();
    public Quota quota = Quota.NONE;
    public int quotaLimit = 5;
    public int quotaUsed = 0;
    public long quotaDay = -1;

    public int rangeOr(int global) {
        return clamp(customRange ? range : global, RANGE_MIN, RANGE_MAX);
    }

    public boolean admits(ResourceLocation type) {
        return anySpecies || species.contains(type);
    }

    /** Breeding pairs still allowed before the quota is hit, given pairs already promised. */
    public int pairsLeft(int pending) {
        if (quota == Quota.NONE) return Integer.MAX_VALUE;
        return Math.max(0, quotaLimit - quotaUsed - pending);
    }

    public void countBreed() {
        if (quota != Quota.NONE) quotaUsed = Math.min(quotaLimit, quotaUsed + 1);
    }

    /** Daily quota resets when the game-time day changes. Returns true if anything changed. */
    public boolean rollDay(long day) {
        if (quotaDay == day) return false;
        if (quota == Quota.DAILY) quotaUsed = 0;
        quotaDay = day;
        return true;
    }

    public void normalise() {
        range = clamp(range, RANGE_MIN, RANGE_MAX);
        quotaLimit = clamp(quotaLimit, QUOTA_MIN, QUOTA_MAX);
        quotaUsed = clamp(quotaUsed, 0, quotaLimit);
        while (species.size() > MAX_SPECIES) species.pollLast();
        typedSpecies.retainAll(species);
    }

    public FeederSettings copy() {
        FeederSettings c = new FeederSettings();
        CompoundTag t = new CompoundTag();
        save(t);
        c.load(t);
        return c;
    }

    // ---- persistence ----
    public void save(CompoundTag tag) {
        tag.putBoolean("active", active);
        tag.putBoolean("breedAdults", breedAdults);
        tag.putBoolean("growBabies", growBabies);
        tag.putString("growth", growth.name());
        tag.putBoolean("customRange", customRange);
        tag.putInt("range", range);
        tag.putBoolean("anySpecies", anySpecies);
        tag.put("species", ids(species));
        tag.put("typedSpecies", ids(typedSpecies));
        tag.putString("quota", quota.name());
        tag.putInt("quotaLimit", quotaLimit);
        tag.putInt("quotaUsed", quotaUsed);
        tag.putLong("quotaDay", quotaDay);
    }

    public void load(CompoundTag tag) {
        active = !tag.contains("active") || tag.getBoolean("active");
        breedAdults = !tag.contains("breedAdults") || tag.getBoolean("breedAdults");
        growBabies = tag.getBoolean("growBabies");
        growth = parse(Growth.class, tag.getString("growth"), Growth.NORMAL);
        customRange = tag.getBoolean("customRange");
        range = tag.contains("range") ? tag.getInt("range") : 6;
        anySpecies = !tag.contains("anySpecies") || tag.getBoolean("anySpecies");
        readIds(tag.getList("species", Tag.TAG_STRING), species);
        readIds(tag.getList("typedSpecies", Tag.TAG_STRING), typedSpecies);
        quota = parse(Quota.class, tag.getString("quota"), Quota.NONE);
        quotaLimit = tag.contains("quotaLimit") ? tag.getInt("quotaLimit") : 5;
        quotaUsed = tag.getInt("quotaUsed");
        quotaDay = tag.contains("quotaDay") ? tag.getLong("quotaDay") : -1;
        normalise();
    }

    // ---- network ----
    public void write(FriendlyByteBuf buf) {
        buf.writeBoolean(active);
        buf.writeBoolean(breedAdults);
        buf.writeBoolean(growBabies);
        buf.writeEnum(growth);
        buf.writeBoolean(customRange);
        buf.writeVarInt(range);
        buf.writeBoolean(anySpecies);
        writeIds(buf, species);
        writeIds(buf, typedSpecies);
        buf.writeEnum(quota);
        buf.writeVarInt(quotaLimit);
        buf.writeVarInt(quotaUsed);
    }

    public static FeederSettings read(FriendlyByteBuf buf) {
        FeederSettings s = new FeederSettings();
        s.active = buf.readBoolean();
        s.breedAdults = buf.readBoolean();
        s.growBabies = buf.readBoolean();
        s.growth = buf.readEnum(Growth.class);
        s.customRange = buf.readBoolean();
        s.range = buf.readVarInt();
        s.anySpecies = buf.readBoolean();
        readIds(buf, s.species);
        readIds(buf, s.typedSpecies);
        s.quota = buf.readEnum(Quota.class);
        s.quotaLimit = buf.readVarInt();
        s.quotaUsed = buf.readVarInt();
        s.normalise();
        return s;
    }

    public static void writeIds(FriendlyByteBuf buf, java.util.Collection<ResourceLocation> ids) {
        List<ResourceLocation> list = new ArrayList<>(ids);
        int n = Math.min(list.size(), 512);
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) buf.writeResourceLocation(list.get(i));
    }

    public static void readIds(FriendlyByteBuf buf, java.util.Collection<ResourceLocation> into) {
        int n = buf.readVarInt();
        if (n < 0 || n > 512) throw new IllegalArgumentException("species list too long: " + n);
        into.clear();
        for (int i = 0; i < n; i++) into.add(buf.readResourceLocation());
    }

    private static ListTag ids(java.util.Collection<ResourceLocation> ids) {
        ListTag list = new ListTag();
        ids.forEach(id -> list.add(StringTag.valueOf(id.toString())));
        return list;
    }

    private static void readIds(ListTag list, java.util.Collection<ResourceLocation> into) {
        into.clear();
        for (int i = 0; i < list.size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(list.getString(i));
            if (id != null) into.add(id);
        }
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String name, E fallback) {
        try { return Enum.valueOf(type, name); } catch (IllegalArgumentException e) { return fallback; }
    }

    static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
