package io.github.connerkward.animalfeeders.block;

import io.github.connerkward.animalfeeders.FeederConfig;
import io.github.connerkward.animalfeeders.Registry;
import io.github.connerkward.animalfeeders.feeding.Claims;
import io.github.connerkward.animalfeeders.feeding.FeederSettings;
import io.github.connerkward.animalfeeders.feeding.FeedingCycle;
import io.github.connerkward.animalfeeders.feeding.Foods;
import io.github.connerkward.animalfeeders.menu.FeederMenu;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Every feeder block carries one of these. A single feeder owns itself; in a double only the LEFT half's instance
 * (the "owner") stores food, settings and name and the RIGHT half's instance forwards every container call to it,
 * so hoppers work on either half. When feeders join or split, {@link #absorb} moves the data to the new owner.
 */
public class FeederBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    public static final int SLOTS = 9;
    public static final int CAPACITY = SLOTS * 64;
    public static final int MAX_NAME = 48;
    private static final int[] ALL_SLOTS = {0, 1, 2, 3, 4, 5, 6, 7, 8};

    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private FeederSettings settings = new FeederSettings();
    private String name = "";
    private long lastRun = Long.MIN_VALUE;
    private boolean fillDirty = false;

    public FeederBlockEntity(BlockPos pos, BlockState state) {
        super(Registry.FEEDER_BE.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, FeederBlockEntity be) {
        if (!(level instanceof ServerLevel server) || !be.isOwner()) return;
        if (be.fillDirty) {
            be.fillDirty = false;
            be.refreshFill();
        }
        long now = level.getGameTime();
        if (be.lastRun != Long.MIN_VALUE && now - be.lastRun < FeederConfig.CHECK_INTERVAL_TICKS.get()) return;
        be.lastRun = now;
        if (be.settings.rollDay(Math.floorDiv(now, 24000L))) be.setChanged();
        if (be.settings.active) FeedingCycle.run(server, be);
    }

    // ---- owner resolution ----
    public boolean isOwner() {
        return FeederBlock.isOwner(getBlockState());
    }

    /** Ask the owner to resync the visible fill level on its next tick (used after a join/split). */
    public void markFillDirty() {
        owner().fillDirty = true;
    }

    /**
     * Take over another feeder's food, settings and name (it becomes a forwarding half, or is being broken).
     * Food that does not fit is dropped at {@code from}'s position.
     */
    public void absorb(FeederBlockEntity from) {
        if (from == this) return;
        if (level instanceof ServerLevel sl) Claims.forgetFeeder(sl, Claims.Feeder.of(from));
        NonNullList<ItemStack> spill = NonNullList.create();
        for (int i = 0; i < SLOTS; i++) {
            ItemStack st = from.items.get(i);
            from.items.set(i, ItemStack.EMPTY);
            if (st.isEmpty()) continue;
            for (int j = 0; j < SLOTS && !st.isEmpty(); j++) {
                ItemStack here = items.get(j);
                if (here.isEmpty()) { items.set(j, st); st = ItemStack.EMPTY; }
                else if (ItemStack.isSameItemSameComponents(here, st)) {
                    int move = Math.min(st.getCount(), here.getMaxStackSize() - here.getCount());
                    here.grow(move);
                    st.shrink(move);
                }
            }
            if (!st.isEmpty()) spill.add(st);
        }
        // The absorbing side is always the blank one (a just-placed new owner, or a forwarding half), so take over.
        settings = from.settings.copy();
        name = from.name;
        lastRun = Long.MIN_VALUE;
        from.settings = new FeederSettings();
        from.name = "";
        if (level != null && !spill.isEmpty()) Containers.dropContents(level, from.worldPosition, spill);
        from.setChanged();
        setChanged();
        fillDirty = true;
    }

    public FeederBlockEntity owner() {
        if (level == null || isOwner()) return this;
        return level.getBlockEntity(FeederBlock.ownerPos(worldPosition, getBlockState())) instanceof FeederBlockEntity o ? o : this;
    }

    public FeederSettings settings() {
        return owner().settings;
    }

    public String customName() {
        return owner().name;
    }

    // ---- geometry ----
    /** The other half of a double, or null for a single (or a half whose partner is missing). */
    private @Nullable BlockPos joinedPartner(BlockPos pos, BlockState s) {
        BlockPos p = FeederBlock.partnerPos(pos, s);
        return !p.equals(pos) && FeederBlock.isPartner(s, level.getBlockState(p)) ? p : null;
    }

    /** Middle of the feeder: the block's centre, or the midpoint of both halves of a double. */
    public Vec3 center() {
        BlockPos o = FeederBlock.ownerPos(worldPosition, getBlockState());
        BlockState os = level.getBlockState(o);
        if (!(os.getBlock() instanceof FeederBlock)) return Vec3.atCenterOf(worldPosition);
        BlockPos p = joinedPartner(o, os);
        return p == null ? Vec3.atCenterOf(o) : Vec3.atCenterOf(o).add(Vec3.atCenterOf(p)).scale(0.5);
    }

    /**
     * Where animals stand to eat. Double: in front of and behind each half (4). Single: in front, behind, and the
     * four diagonal cells beside those (6), so a single set into a fenceline still has room for a pair on one side.
     * Owner only.
     */
    public List<BlockPos> eatingSpots() {
        if (!isOwner()) return List.of();
        BlockState s = getBlockState();
        Direction front = s.getValue(FeederBlock.FACING);
        BlockPos p = joinedPartner(worldPosition, s);
        if (p == null) {
            BlockPos f = worldPosition.relative(front), b = worldPosition.relative(front.getOpposite());
            Direction side = front.getClockWise();
            return List.of(f, b, f.relative(side), f.relative(side.getOpposite()), b.relative(side), b.relative(side.getOpposite()));
        }
        return List.of(worldPosition.relative(front), p.relative(front),
                worldPosition.relative(front.getOpposite()), p.relative(front.getOpposite()));
    }

    // ---- food ----
    /** First slot whose item this animal eats (for babies: an item that actually grows it). -1 if none. */
    public int foodSlotFor(Animal a) {
        FeederBlockEntity o = owner();
        for (int i = 0; i < SLOTS; i++) {
            ItemStack st = o.items.get(i);
            if (Foods.feeds(a, st) && (!a.isBaby() || Foods.babyGrowthSeconds(a, st) > 0)) return i;
        }
        return -1;
    }

    /** Like {@link #foodSlotFor(Animal)} but one item of {@code taken} is already promised to a partner. */
    public int foodSlotFor(Animal a, int taken) {
        FeederBlockEntity o = owner();
        for (int i = 0; i < SLOTS; i++) {
            ItemStack st = o.items.get(i);
            if (st.getCount() - (i == taken ? 1 : 0) > 0 && Foods.feeds(a, st)) return i;
        }
        return -1;
    }

    public void takeOne(int slot) {
        FeederBlockEntity o = owner();
        o.items.get(slot).shrink(1);
        if (o.items.get(slot).isEmpty()) o.items.set(slot, ItemStack.EMPTY);
        o.setChanged();
    }

    public int storedCount() {
        int n = 0;
        for (ItemStack st : owner().items) n += st.getCount();
        return n;
    }

    public int comparatorSignal() {
        return Math.round(storedCount() / (float) CAPACITY * 15.0F);
    }

    /** Sync the visible food level (0 empty, 1 up to a third, 2 up to two thirds, 3 more) on both halves. */
    public void refreshFill() {
        FeederBlockEntity o = owner();
        if (o != this) { o.refreshFill(); return; }
        if (level == null || level.isClientSide) return;
        int n = storedCount();
        double f = n / (double) CAPACITY;
        int fill = n <= 0 ? 0 : f <= 1 / 3.0 ? 1 : f <= 2 / 3.0 ? 2 : 3;
        BlockState s = getBlockState();
        if (s.getValue(FeederBlock.FILL_LEVEL) != fill) level.setBlock(worldPosition, s.setValue(FeederBlock.FILL_LEVEL, fill), Block.UPDATE_ALL);
        BlockPos p = joinedPartner(worldPosition, s);
        BlockState ps = p == null ? null : level.getBlockState(p);
        if (ps != null && ps.getValue(FeederBlock.FILL_LEVEL) != fill) level.setBlock(p, ps.setValue(FeederBlock.FILL_LEVEL, fill), Block.UPDATE_ALL);
        level.updateNeighbourForOutputSignal(worldPosition, s.getBlock());
    }

    public void dropAll() {
        if (level instanceof ServerLevel sl) Claims.forgetFeeder(sl, Claims.Feeder.of(this));
        if (level != null) Containers.dropContents(level, worldPosition, items);
        for (int i = 0; i < SLOTS; i++) items.set(i, ItemStack.EMPTY);
        setChanged();
    }

    // ---- settings ----
    public void onBred() {
        FeederBlockEntity o = owner();
        o.settings.countBreed();
        o.setChanged();
    }

    /** Apply edited settings from a player. Quota progress is kept unless {@code resetCount}. */
    public void applySettings(FeederSettings in, boolean resetCount) {
        FeederBlockEntity o = owner();
        if (o != this) { o.applySettings(in, resetCount); return; }
        boolean wasActive = settings.active;
        FeederSettings next = in.copy();
        next.quotaUsed = resetCount ? 0 : settings.quotaUsed;
        next.quotaDay = settings.quotaDay;
        next.normalise();
        settings = next;
        if (level instanceof ServerLevel sl) {
            if (wasActive && !settings.active) Claims.releaseFeeder(sl, Claims.Feeder.of(this), sl.getGameTime());
            settings.rollDay(Math.floorDiv(sl.getGameTime(), 24000L));
        }
        setChanged();
    }

    public void setCustomName(String raw) {
        FeederBlockEntity o = owner();
        o.name = cleanName(raw);
        o.setChanged();
    }

    public static String cleanName(String raw) {
        if (raw == null) return "";
        StringBuilder b = new StringBuilder();
        raw.strip().codePoints().filter(c -> !Character.isISOControl(c)).limit(MAX_NAME).forEach(b::appendCodePoint);
        return b.toString().strip();
    }

    public int pendingPairs() {
        return level instanceof ServerLevel ? Claims.pendingPairs(Claims.Feeder.of(owner())) : 0;
    }

    // ---- menu ----
    @Override
    public Component getDisplayName() {
        String n = customName();
        return n.isBlank() ? Component.translatable("container.tradewind_animal_feeders.feeder") : Component.literal(n);
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new FeederMenu(id, inv, owner());
    }

    public void writeOpenData(RegistryFriendlyByteBuf buf) {
        FeederBlockEntity o = owner();
        buf.writeBlockPos(o.worldPosition);
        o.settings.write(buf);
        FeederSettings.writeIds(buf, Claims.knownSpecies());
        buf.writeUtf(o.name, MAX_NAME * 4);
    }

    // ---- Container (all calls go to the owner) ----
    @Override public int getContainerSize() { return SLOTS; }

    @Override
    public boolean isEmpty() {
        for (ItemStack st : owner().items) if (!st.isEmpty()) return false;
        return true;
    }

    @Override public ItemStack getItem(int slot) { return owner().items.get(slot); }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        FeederBlockEntity o = owner();
        ItemStack out = ContainerHelper.removeItem(o.items, slot, amount);
        if (!out.isEmpty()) o.changed();
        return out;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        FeederBlockEntity o = owner();
        ItemStack out = ContainerHelper.takeItem(o.items, slot);
        if (!out.isEmpty()) o.changed();
        return out;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        FeederBlockEntity o = owner();
        if (!stack.isEmpty() && !Foods.storable(stack)) return;
        stack.limitSize(o.getMaxStackSize(stack));
        o.items.set(slot, stack);
        o.changed();
    }

    @Override public boolean canPlaceItem(int slot, ItemStack stack) { return Foods.storable(stack); }

    @Override
    public boolean stillValid(Player player) {
        FeederBlockEntity o = owner();
        return o.level != null && o.level.getBlockEntity(o.worldPosition) == o
                && player.distanceToSqr(Vec3.atCenterOf(o.worldPosition)) <= 64.0;
    }

    @Override
    public void clearContent() {
        FeederBlockEntity o = owner();
        for (int i = 0; i < SLOTS; i++) o.items.set(i, ItemStack.EMPTY);
        o.changed();
    }

    @Override public int[] getSlotsForFace(Direction side) { return ALL_SLOTS; }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        return FeederConfig.ALLOW_HOPPER_INPUT.get() && Foods.storable(stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return FeederConfig.ALLOW_HOPPER_EXTRACTION.get();
    }

    private void changed() {
        setChanged();
        refreshFill();
    }

    // ---- save ----
    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider regs) {
        super.saveAdditional(tag, regs);
        if (isOwner()) {
            ContainerHelper.saveAllItems(tag, items, regs);
            CompoundTag s = new CompoundTag();
            settings.save(s);
            tag.put("Feeder", s);
            if (!name.isBlank()) tag.putString("FeederName", name);
        }
        tag.putLong("LastRun", lastRun);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider regs) {
        super.loadAdditional(tag, regs);
        for (int i = 0; i < SLOTS; i++) items.set(i, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, items, regs);
        settings = new FeederSettings();
        settings.load(tag.getCompound("Feeder"));
        name = cleanName(tag.getString("FeederName"));
        lastRun = tag.contains("LastRun") ? tag.getLong("LastRun") : Long.MIN_VALUE;
    }
}
