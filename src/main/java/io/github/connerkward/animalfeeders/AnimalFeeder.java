package io.github.connerkward.animalfeeders;

import io.github.connerkward.animalfeeders.feeding.Claims;
import io.github.connerkward.animalfeeders.net.Net;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.Animal;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.items.wrapper.SidedInvWrapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Animal Feeders: wooden troughs that feed and breed nearby animals. */
@Mod(AnimalFeeder.MODID)
public final class AnimalFeeder {
    public static final String MODID = "tradewind_animal_feeders";
    public static final Logger LOG = LoggerFactory.getLogger("tradewind_animal_feeders");

    public AnimalFeeder(IEventBus modBus, ModContainer container) {
        Registry.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, FeederConfig.SPEC, "tradewind_animal_feeders-common.toml");
        modBus.addListener(Net::register);
        modBus.addListener(AnimalFeeder::capabilities);
        NeoForge.EVENT_BUS.addListener(AnimalFeeder::onBaby);
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> Claims.reset());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MODID, path);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, Registry.FEEDER_BE.get(), (be, side) -> {
            var owner = be.owner();
            return side == null ? new InvWrapper(owner) : new SidedInvWrapper(owner, side);
        });
    }

    private static void onBaby(BabyEntitySpawnEvent event) {
        if (event.getChild() == null) return;
        if (event.getParentA() instanceof Animal a && event.getParentB() instanceof Animal b
                && a.level() instanceof ServerLevel level) {
            Claims.breedFinished(level, a, b);
        }
    }
}
