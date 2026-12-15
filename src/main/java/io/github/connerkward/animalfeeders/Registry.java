package io.github.connerkward.animalfeeders;

import io.github.connerkward.animalfeeders.block.FeederBlock;
import io.github.connerkward.animalfeeders.block.FeederBlockEntity;
import io.github.connerkward.animalfeeders.menu.FeederMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Registry {
    private Registry() {}

    /** One feeder per wood. . Nether woods don't burn. */
    public record Wood(String id, Block planks, boolean burns) {}

    public static final List<Wood> WOODS = List.of(
            new Wood("oak_feeder", Blocks.OAK_PLANKS, true),
            new Wood("spruce_feeder", Blocks.SPRUCE_PLANKS, true),
            new Wood("birch_feeder", Blocks.BIRCH_PLANKS, true),
            new Wood("jungle_feeder", Blocks.JUNGLE_PLANKS, true),
            new Wood("acacia_feeder", Blocks.ACACIA_PLANKS, true),
            new Wood("dark_oak_feeder", Blocks.DARK_OAK_PLANKS, true),
            new Wood("mangrove_feeder", Blocks.MANGROVE_PLANKS, true),
            new Wood("cherry_feeder", Blocks.CHERRY_PLANKS, true),
            new Wood("bamboo_feeder", Blocks.BAMBOO_PLANKS, true),
            new Wood("crimson_feeder", Blocks.CRIMSON_PLANKS, false),
            new Wood("warped_feeder", Blocks.WARPED_PLANKS, false));

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(AnimalFeeder.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(AnimalFeeder.MODID);
    static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, AnimalFeeder.MODID);
    static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, AnimalFeeder.MODID);
    static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, AnimalFeeder.MODID);

    public static final List<DeferredBlock<FeederBlock>> FEEDER_BLOCKS = new ArrayList<>();
    public static final List<DeferredItem<BlockItem>> FEEDER_ITEMS = new ArrayList<>();

    static {
        for (Wood wood : WOODS) {
            DeferredBlock<FeederBlock> block = BLOCKS.register(wood.id(), () -> new FeederBlock(
                    BlockBehaviour.Properties.ofFullCopy(wood.planks()).noOcclusion().strength(2.0F, 3.0F)
                            .pushReaction(PushReaction.BLOCK), wood.burns()));
            FEEDER_BLOCKS.add(block);
            FEEDER_ITEMS.add(ITEMS.register(wood.id(), () -> new BlockItem(block.get(), new Item.Properties()) {
                @Override
                public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
                    lines.add(Component.translatable("tooltip.tradewind_animal_feeders.feeder").withStyle(net.minecraft.ChatFormatting.GRAY));
                }
            }));
        }
    }

    
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FeederBlockEntity>> FEEDER_BE =
            BLOCK_ENTITIES.register("feeder", () -> BlockEntityType.Builder.of(FeederBlockEntity::new,
                    FEEDER_BLOCKS.stream().map(DeferredBlock::get).toArray(Block[]::new)).build(null));

    public static final DeferredHolder<MenuType<?>, MenuType<FeederMenu>> FEEDER_MENU =
            MENUS.register("feeder", () -> IMenuTypeExtension.create(FeederMenu::fromNetwork));

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("item_group",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.animalfeeders"))
                    .icon(() -> new ItemStack(FEEDER_ITEMS.get(0).get()))
                    .displayItems((params, out) -> FEEDER_ITEMS.forEach(i -> out.accept(i.get())))
                    .build());

    public static final TagKey<Item> ANIMAL_FEED = TagKey.create(Registries.ITEM, AnimalFeeder.id("animal_feed"));

    private static ResourceLocation old(String path) {
        return ResourceLocation.fromNamespaceAndPath(LegacyIds.OLD_NAMESPACE, path);
    }

    /** Old pre-release ids (animalfeederplus:*) resolve to the new ones, so existing worlds keep their feeders. */
    private static void addAliases() {
        LegacyIds.blocksAndItems().forEach((from, to) -> {
            BLOCKS.addAlias(old(from), AnimalFeeder.id(to));
            ITEMS.addAlias(old(from), AnimalFeeder.id(to));
        });
        BLOCK_ENTITIES.addAlias(old(LegacyIds.OLD_BLOCK_ENTITY), AnimalFeeder.id(LegacyIds.NEW_BLOCK_ENTITY));
        MENUS.addAlias(old(LegacyIds.OLD_MENU), AnimalFeeder.id(LegacyIds.NEW_MENU));
    }

    static void register(IEventBus bus) {
        addAliases();
        BLOCKS.register(bus);
        ITEMS.register(bus);
        BLOCK_ENTITIES.register(bus);
        MENUS.register(bus);
        TABS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) FEEDER_ITEMS.forEach(i -> e.accept(i.get()));
        });
    }
}
