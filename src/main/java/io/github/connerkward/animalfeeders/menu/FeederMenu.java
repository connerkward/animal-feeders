package io.github.connerkward.animalfeeders.menu;

import io.github.connerkward.animalfeeders.FeederConfig;
import io.github.connerkward.animalfeeders.Registry;
import io.github.connerkward.animalfeeders.block.FeederBlockEntity;
import io.github.connerkward.animalfeeders.feeding.FeederSettings;
import io.github.connerkward.animalfeeders.feeding.Foods;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Nine food slots plus the player inventory. Live numbers (food count, effective range, quota) are synced as
 * container data; the full settings object travels in the open packet and in {@code SettingsSync} after edits.
 */
public class FeederMenu extends AbstractContainerMenu {
    public static final int D_FOOD = 0, D_RANGE = 1, D_FLAGS = 2, D_QUOTA_MODE = 3, D_QUOTA_LIMIT = 4,
            D_QUOTA_USED = 5, D_QUOTA_PENDING = 6, D_SPECIES = 7, D_COUNT = 8;
    public static final int F_BREED = 1, F_BABIES = 2, F_CUSTOM_RANGE = 4, F_CUSTOM_SPECIES = 8, F_GLOBAL_BREEDING = 16, F_ACTIVE = 32;
    public static final int INV_Y = 104;

    private final Container container;
    private final ContainerData data;
    private final @Nullable FeederBlockEntity feeder;
    private final BlockPos feederPos;
    // client-side copies, refreshed by sync packets
    public FeederSettings settings;
    public List<ResourceLocation> knownSpecies;
    public String customName;

    public FeederMenu(int id, Inventory inv, FeederBlockEntity owner) {
        this(id, inv, owner, serverData(owner), owner, owner.getBlockPos(), owner.settings().copy(), List.of(), owner.customName());
    }

    public static FeederMenu fromNetwork(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        FeederSettings s = FeederSettings.read(buf);
        List<ResourceLocation> known = new ArrayList<>();
        FeederSettings.readIds(buf, known);
        String name = FeederBlockEntity.cleanName(buf.readUtf(FeederBlockEntity.MAX_NAME * 4));
        return new FeederMenu(id, inv, new SimpleContainer(FeederBlockEntity.SLOTS), new SimpleContainerData(D_COUNT), null, pos, s, known, name);
    }

    private FeederMenu(int id, Inventory inv, Container container, ContainerData data, @Nullable FeederBlockEntity feeder,
                       BlockPos pos, FeederSettings settings, List<ResourceLocation> known, String name) {
        super(Registry.FEEDER_MENU.get(), id);
        checkContainerSize(container, FeederBlockEntity.SLOTS);
        checkContainerDataCount(data, D_COUNT);
        this.container = container;
        this.data = data;
        this.feeder = feeder;
        this.feederPos = pos.immutable();
        this.settings = settings;
        this.knownSpecies = known;
        this.customName = name;
        container.startOpen(inv.player);
        for (int i = 0; i < FeederBlockEntity.SLOTS; i++) {
            addSlot(new Slot(container, i, 8 + i * 18, 20) {
                @Override public boolean mayPlace(ItemStack stack) { return Foods.storable(stack); }
            });
        }
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col + row * 9 + 9, 8 + col * 18, INV_Y + row * 18));
        }
        for (int col = 0; col < 9; col++) addSlot(new Slot(inv, col, 8 + col * 18, INV_Y + 58));
        addDataSlots(data);
    }

    private static ContainerData serverData(FeederBlockEntity be) {
        return new ContainerData() {
            @Override
            public int get(int i) {
                FeederSettings s = be.settings();
                return switch (i) {
                    case D_FOOD -> be.storedCount();
                    case D_RANGE -> s.rangeOr(FeederConfig.radius());
                    case D_FLAGS -> (s.breedAdults ? F_BREED : 0) | (s.growBabies ? F_BABIES : 0) | (s.customRange ? F_CUSTOM_RANGE : 0)
                            | (s.anySpecies ? 0 : F_CUSTOM_SPECIES) | (FeederConfig.ENABLE_BREEDING.get() ? F_GLOBAL_BREEDING : 0)
                            | (s.active ? F_ACTIVE : 0);
                    case D_QUOTA_MODE -> s.quota.ordinal();
                    case D_QUOTA_LIMIT -> s.quotaLimit;
                    case D_QUOTA_USED -> s.quotaUsed;
                    case D_QUOTA_PENDING -> be.pendingPairs();
                    case D_SPECIES -> s.species.size();
                    default -> 0;
                };
            }
            @Override public void set(int i, int v) {}
            @Override public int getCount() { return D_COUNT; }
        };
    }

    public int data(int i) { return data.get(i); }
    public BlockPos feederPos() { return feederPos; }
    public @Nullable FeederBlockEntity feeder() { return feeder; }

    public Component title() {
        return customName.isBlank() ? Component.translatable("container.tradewind_animal_feeders.feeder") : Component.literal(customName);
    }

    /** Server check that a packet really targets this open menu. */
    public boolean targets(Player player, int menuId, BlockPos pos) {
        return containerId == menuId && feederPos.equals(pos) && feeder != null && stillValid(player);
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int feed = FeederBlockEntity.SLOTS, invEnd = feed + 27, hotEnd = invEnd + 9;
        boolean moved;
        if (index < feed) moved = moveItemStackTo(stack, feed, hotEnd, true);
        else if (Foods.storable(stack)) moved = moveItemStackTo(stack, 0, feed, false);
        else if (index < invEnd) moved = moveItemStackTo(stack, invEnd, hotEnd, false);
        else moved = moveItemStackTo(stack, feed, invEnd, false);
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        return before;
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        container.stopOpen(player);
    }
}
