package io.github.connerkward.animalfeeders.net;

import io.github.connerkward.animalfeeders.AnimalFeeder;
import io.github.connerkward.animalfeeders.block.FeederBlockEntity;
import io.github.connerkward.animalfeeders.feeding.FeederSettings;
import io.github.connerkward.animalfeeders.menu.FeederMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Four packets, all tied to an open feeder menu (menu id + feeder position, checked on the server):
 * client → server: save settings, rename; server → client: the stored result of either, echoed back.
 */
public final class Net {
    private Net() {}

    public record SaveSettings(int menu, BlockPos pos, FeederSettings settings, boolean resetCount) implements CustomPacketPayload {
        public static final Type<SaveSettings> TYPE = new Type<>(AnimalFeeder.id("save_settings"));
        static final StreamCodec<FriendlyByteBuf, SaveSettings> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeVarInt(p.menu); buf.writeBlockPos(p.pos); p.settings.write(buf); buf.writeBoolean(p.resetCount); },
                buf -> new SaveSettings(buf.readVarInt(), buf.readBlockPos(), FeederSettings.read(buf), buf.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Rename(int menu, BlockPos pos, String name) implements CustomPacketPayload {
        public static final Type<Rename> TYPE = new Type<>(AnimalFeeder.id("rename"));
        static final StreamCodec<FriendlyByteBuf, Rename> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeVarInt(p.menu); buf.writeBlockPos(p.pos); buf.writeUtf(p.name, FeederBlockEntity.MAX_NAME * 4); },
                buf -> new Rename(buf.readVarInt(), buf.readBlockPos(), buf.readUtf(FeederBlockEntity.MAX_NAME * 4)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record SettingsSync(int menu, BlockPos pos, FeederSettings settings) implements CustomPacketPayload {
        public static final Type<SettingsSync> TYPE = new Type<>(AnimalFeeder.id("settings_sync"));
        static final StreamCodec<FriendlyByteBuf, SettingsSync> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeVarInt(p.menu); buf.writeBlockPos(p.pos); p.settings.write(buf); },
                buf -> new SettingsSync(buf.readVarInt(), buf.readBlockPos(), FeederSettings.read(buf)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record NameSync(int menu, BlockPos pos, String name) implements CustomPacketPayload {
        public static final Type<NameSync> TYPE = new Type<>(AnimalFeeder.id("name_sync"));
        static final StreamCodec<FriendlyByteBuf, NameSync> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeVarInt(p.menu); buf.writeBlockPos(p.pos); buf.writeUtf(p.name, FeederBlockEntity.MAX_NAME * 4); },
                buf -> new NameSync(buf.readVarInt(), buf.readBlockPos(), buf.readUtf(FeederBlockEntity.MAX_NAME * 4)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("1");
        r.playToServer(SaveSettings.TYPE, SaveSettings.CODEC, Net::onSave);
        r.playToServer(Rename.TYPE, Rename.CODEC, Net::onRename);
        r.playToClient(SettingsSync.TYPE, SettingsSync.CODEC, Net::onSettingsSync);
        r.playToClient(NameSync.TYPE, NameSync.CODEC, Net::onNameSync);
    }

    private static void onSave(SaveSettings p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer sp) || !(sp.containerMenu instanceof FeederMenu m) || !m.targets(sp, p.menu, p.pos)) return;
        FeederBlockEntity be = m.feeder();
        be.applySettings(p.settings, p.resetCount);
        m.settings = be.settings().copy();
        PacketDistributor.sendToPlayer(sp, new SettingsSync(m.containerId, m.feederPos(), m.settings));
    }

    private static void onRename(Rename p, IPayloadContext ctx) {
        if (!(ctx.player() instanceof ServerPlayer sp) || !(sp.containerMenu instanceof FeederMenu m) || !m.targets(sp, p.menu, p.pos)) return;
        FeederBlockEntity be = m.feeder();
        be.setCustomName(p.name);
        m.customName = be.customName();
        PacketDistributor.sendToPlayer(sp, new NameSync(m.containerId, m.feederPos(), m.customName));
    }

    private static void onSettingsSync(SettingsSync p, IPayloadContext ctx) {
        if (ctx.player().containerMenu instanceof FeederMenu m && m.containerId == p.menu && m.feederPos().equals(p.pos)) m.settings = p.settings;
    }

    private static void onNameSync(NameSync p, IPayloadContext ctx) {
        if (ctx.player().containerMenu instanceof FeederMenu m && m.containerId == p.menu && m.feederPos().equals(p.pos)) m.customName = p.name;
    }
}
