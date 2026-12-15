package io.github.connerkward.animalfeeders.client;

import io.github.connerkward.animalfeeders.feeding.FeederSettings;
import io.github.connerkward.animalfeeders.menu.FeederMenu;
import io.github.connerkward.animalfeeders.net.Net;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/** Edits a copy of the feeder's settings; nothing is sent until Apply. Shift-click +/- steps by 5 (quota by 10). */
public class SettingsScreen extends Screen {
    private static final int W = 296, H = 232;
    private final FeederScreen parent;
    private final FeederMenu menu;
    final FeederSettings draft;
    private boolean resetCount;
    private int x, y;

    SettingsScreen(FeederScreen parent, FeederMenu menu) {
        super(Component.translatable("screen.tradewind_animal_feeders.settings"));
        this.parent = parent;
        this.menu = menu;
        this.draft = menu.settings.copy();
    }

    @Override
    protected void init() {
        labels.clear();
        x =Math.max(0, (width - W) / 2);
        y = Math.max(0, (height - H) / 2);
        int l = x + 12, r = x + 152, half = 132;

        toggle(l, y + 28, half, () -> label("option.tradewind_animal_feeders.active", FeederScreen.onOff(draft.active)), () -> draft.active = !draft.active);
        addRenderableWidget(Button.builder(Component.translatable("button.tradewind_animal_feeders.show_range"), b -> {
            RangePreview.show(menu.feederPos(), draft.customRange ? draft.range : menu.data(FeederMenu.D_RANGE));
            if (minecraft.player != null) minecraft.player.closeContainer();
            minecraft.setScreen(null);
        }).bounds(r, y + 28, half, 20).tooltip(Tooltip.create(Component.translatable("tooltip.tradewind_animal_feeders.show_range"))).build());

        toggle(l, y + 64, half, () -> label("option.tradewind_animal_feeders.breeding", FeederScreen.onOff(draft.breedAdults)), () -> draft.breedAdults = !draft.breedAdults);
        toggle(r, y + 64, half, () -> label("option.tradewind_animal_feeders.babies", FeederScreen.onOff(draft.growBabies)), () -> draft.growBabies = !draft.growBabies)
                .setTooltip(Tooltip.create(Component.translatable("tooltip.tradewind_animal_feeders.babies")));
        toggle(l, y + 86, W - 24, () -> label("option.tradewind_animal_feeders.growth", Component.translatable("option.tradewind_animal_feeders.growth." + draft.growth.factor)),
                () -> draft.growth = draft.growth.next()).setTooltip(Tooltip.create(Component.translatable("tooltip.tradewind_animal_feeders.growth")));

        toggle(l, y + 122, half, () -> Component.translatable(draft.customRange ? "option.tradewind_animal_feeders.range_custom" : "option.tradewind_animal_feeders.range_default"),
                () -> draft.customRange = !draft.customRange);
        stepper(r, y + 122, () -> Component.translatable("option.tradewind_animal_feeders.blocks", draft.range), d -> draft.range += d, 1, 5);

        toggle(l, y + 158, half, () -> draft.anySpecies ? Component.translatable("option.tradewind_animal_feeders.species_all")
                : Component.translatable("option.tradewind_animal_feeders.species_some", draft.species.size()), () -> draft.anySpecies = !draft.anySpecies);
        addRenderableWidget(Button.builder(Component.translatable("button.tradewind_animal_feeders.choose_species"),
                b -> minecraft.setScreen(new SpeciesScreen(this, menu))).bounds(r, y + 158, half, 20).build());

        toggle(l, y + 194, 92, () -> Component.translatable("option.tradewind_animal_feeders.quota." + draft.quota.name().toLowerCase()), () -> draft.quota = draft.quota.next());
        stepper(l + 96, y + 194, () -> Component.literal(Integer.toString(draft.quotaLimit)), d -> draft.quotaLimit += d, 1, 10);
        Button reset = toggle(l + 236, y + 194, 36, () -> Component.translatable(resetCount ? "button.tradewind_animal_feeders.reset_armed" : "button.tradewind_animal_feeders.reset"),
                () -> resetCount = !resetCount);
        reset.setTooltip(Tooltip.create(Component.translatable("tooltip.tradewind_animal_feeders.reset")));

        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose()).bounds(x + W - 168, y + H + 4, 78, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("button.tradewind_animal_feeders.apply"), b -> apply()).bounds(x + W - 86, y + H + 4, 78, 20).build());
    }

    private Component label(String key, Component value) {
        return Component.translatable(key, value);
    }

    /** A button whose label is recomputed after every click. */
    private Button toggle(int bx, int by, int bw, Supplier<Component> text, Runnable action) {
        Button[] self = new Button[1];
        self[0] = addRenderableWidget(Button.builder(text.get(), b -> { action.run(); draft.normalise(); refresh(); }).bounds(bx, by, bw, 20).build());
        labels.add(() -> self[0].setMessage(text.get()));
        return self[0];
    }

    private void stepper(int bx, int by, Supplier<Component> text, java.util.function.IntConsumer add, int step, int bigStep) {
        addRenderableWidget(Button.builder(Component.literal("-"), b -> { add.accept(-(hasShiftDown() ? bigStep : step)); draft.normalise(); refresh(); })
                .bounds(bx, by, 20, 20).build());
        Button value = addRenderableWidget(Button.builder(text.get(), b -> {}).bounds(bx + 22, by, 92, 20).build());
        value.active = false;
        labels.add(() -> value.setMessage(text.get()));
        addRenderableWidget(Button.builder(Component.literal("+"), b -> { add.accept(hasShiftDown() ? bigStep : step); draft.normalise(); refresh(); })
                .bounds(bx + 22 + 92 + 2, by, 20, 20).build());
    }

    private final java.util.List<Runnable> labels = new java.util.ArrayList<>();

    private void refresh() {
        labels.forEach(Runnable::run);
    }

    private void apply() {
        draft.normalise();
        FeederSettings optimistic = draft.copy();
        if (resetCount) optimistic.quotaUsed = 0;
        menu.settings = optimistic;
        PacketDistributor.sendToServer(new Net.SaveSettings(menu.containerId, menu.feederPos(), draft, resetCount));
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        g.drawCenteredString(font, title, width / 2, y + 8, 0xFFFFFFFF);
        g.drawString(font, Component.translatable("section.tradewind_animal_feeders.feeding"), x + 12, y + 54, FeederScreen.TEXT, false);
        g.drawString(font, Component.translatable("section.tradewind_animal_feeders.range"), x + 12, y + 112, FeederScreen.TEXT, false);
        g.drawString(font, Component.translatable("section.tradewind_animal_feeders.species"), x + 12, y + 148, FeederScreen.TEXT, false);
        g.drawString(font, Component.translatable("section.tradewind_animal_feeders.quota"), x + 12, y + 184, FeederScreen.TEXT, false);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        super.renderBackground(g, mx, my, partial);
        g.fill(x, y, x + W, y + H + 28, FeederScreen.PANEL);
        g.renderOutline(x, y, W, H + 28, FeederScreen.PANEL_EDGE);
        g.fill(x + 1, y + 1, x + W - 1, y + 22, FeederScreen.HEADER);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
