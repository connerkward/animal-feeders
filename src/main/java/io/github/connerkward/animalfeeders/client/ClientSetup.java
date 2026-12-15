package io.github.connerkward.animalfeeders.client;

import io.github.connerkward.animalfeeders.AnimalFeeder;
import io.github.connerkward.animalfeeders.Registry;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

/** Client hooks; NeoForge routes each listener to the mod or game bus by event type. */
@EventBusSubscriber(modid = AnimalFeeder.MODID, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {}

    @SubscribeEvent
    static void screens(RegisterMenuScreensEvent e) {
        e.register(Registry.FEEDER_MENU.get(), FeederScreen::new);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post e) {
        RangePreview.tick();
    }
}
