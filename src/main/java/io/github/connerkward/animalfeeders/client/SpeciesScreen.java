package io.github.connerkward.animalfeeders.client;

import io.github.connerkward.animalfeeders.feeding.FeederSettings;
import io.github.connerkward.animalfeeders.menu.FeederMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/**
 * Pick which animals a feeder serves. Lists known species (vanilla breedables + any seen near a feeder) and
 * hand-typed ids; clicking a row toggles it. The first toggle while "all animals" is on switches to a custom
 * list that starts with everything ticked.
 */
public class SpeciesScreen extends Screen {
    private static final int W = 300, H = 236, ROWS = 6;
    private final SettingsScreen parent;
    private final FeederSettings draft;
    private final TreeSet<ResourceLocation> listed = new TreeSet<>();
    private final List<Button> rows = new ArrayList<>(), removers = new ArrayList<>();
    private EditBox search, typed;
    private Button prev, next;
    private int page, x, y;
    private Component status = Component.translatable("status.tradewind_animal_feeders.type_hint");

    SpeciesScreen(SettingsScreen parent, FeederMenu menu) {
        super(Component.translatable("screen.tradewind_animal_feeders.species"));
        this.parent = parent;
        this.draft = parent.draft;
        listed.addAll(menu.knownSpecies);
        listed.addAll(draft.species);
        listed.addAll(draft.typedSpecies);
    }

    @Override
    protected void init() {
        x = Math.max(0, (width - W) / 2);
        y = Math.max(0, (height - H) / 2);
        search = addRenderableWidget(new EditBox(font, x + 10, y + 26, W - 20, 18, Component.translatable("narration.tradewind_animal_feeders.search")));
        search.setHint(Component.translatable("hint.tradewind_animal_feeders.search"));
        search.setResponder(s -> { page = 0; refresh(); });
        typed = addRenderableWidget(new EditBox(font, x + 10, y + 48, W - 88, 18, Component.translatable("narration.tradewind_animal_feeders.custom_id")));
        typed.setHint(Component.literal("modid:animal"));
        addRenderableWidget(Button.builder(Component.translatable("button.tradewind_animal_feeders.add"), b -> addTyped()).bounds(x + W - 74, y + 48, 64, 18).build());
        rows.clear();
        removers.clear();
        for (int i = 0; i < ROWS; i++) {
            int row = i;
            rows.add(addRenderableWidget(Button.builder(Component.empty(), b -> toggle(row)).bounds(x + 10, y + 70 + i * 20, W - 50, 18).build()));
            removers.add(addRenderableWidget(Button.builder(Component.literal("x"), b -> removeTyped(row)).bounds(x + W - 36, y + 70 + i * 20, 26, 18).build()));
        }
        prev = addRenderableWidget(Button.builder(Component.literal("<"), b -> { page--; refresh(); }).bounds(x + 10, y + H - 26, 24, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("button.tradewind_animal_feeders.all"), b -> {
            draft.anySpecies = true;
            status = Component.translatable("status.tradewind_animal_feeders.all_on");
            refresh();
        }).bounds(x + 38, y + H - 26, 50, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("button.tradewind_animal_feeders.none"), b -> {
            draft.anySpecies = false;
            draft.species.clear();
            draft.typedSpecies.clear();
            status = Component.translatable("status.tradewind_animal_feeders.none_on");
            refresh();
        }).bounds(x + 92, y + H - 26, 50, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(x + 146, y + H - 26, W - 184, 20).build());
        next = addRenderableWidget(Button.builder(Component.literal(">"), b -> { page++; refresh(); }).bounds(x + W - 34, y + H - 26, 24, 20).build());
        refresh();
    }

    private List<ResourceLocation> visible() {
        String q = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        List<ResourceLocation> out = new ArrayList<>();
        for (ResourceLocation id : listed) if (q.isEmpty() || id.toString().contains(q)) out.add(id);
        return out;
    }

    private void refresh() {
        List<ResourceLocation> v = visible();
        int pages = Math.max(1, (v.size() + ROWS - 1) / ROWS);
        page = Math.max(0, Math.min(page, pages - 1));
        for (int i = 0; i < ROWS; i++) {
            int idx = page * ROWS + i;
            Button row = rows.get(i), rm = removers.get(i);
            if (idx < v.size()) {
                ResourceLocation id = v.get(idx);
                boolean on = draft.anySpecies || draft.species.contains(id);
                row.visible = true;
                row.setMessage(Component.literal((on ? "[x] " : "[ ] ") + id));
                rm.visible = draft.typedSpecies.contains(id);
            } else {
                row.visible = false;
                rm.visible = false;
            }
        }
        prev.active = page > 0;
        next.active = page < pages - 1;
    }

    private void toggle(int row) {
        List<ResourceLocation> v = visible();
        int idx = page * ROWS + row;
        if (idx >= v.size()) return;
        if (draft.anySpecies) {
            draft.anySpecies = false;
            draft.species.clear();
            draft.species.addAll(listed);
        }
        ResourceLocation id = v.get(idx);
        if (!draft.species.remove(id)) draft.species.add(id);
        draft.normalise();
        status = Component.translatable("status.tradewind_animal_feeders.custom_count", draft.species.size());
        refresh();
    }

    private void addTyped() {
        ResourceLocation id = ResourceLocation.tryParse(typed.getValue().trim().toLowerCase(Locale.ROOT));
        if (id == null || typed.getValue().indexOf(':') < 0) {
            status = Component.translatable("status.tradewind_animal_feeders.bad_id");
            return;
        }
        if (draft.anySpecies) {
            draft.anySpecies = false;
            draft.species.clear();
            draft.species.addAll(listed);
        }
        listed.add(id);
        draft.species.add(id);
        draft.typedSpecies.add(id);
        draft.normalise();
        typed.setValue("");
        status = Component.translatable("status.tradewind_animal_feeders.added", id.toString());
        refresh();
    }

    private void removeTyped(int row) {
        List<ResourceLocation> v = visible();
        int idx = page * ROWS + row;
        if (idx >= v.size()) return;
        ResourceLocation id = v.get(idx);
        draft.typedSpecies.remove(id);
        draft.species.remove(id);
        listed.remove(id);
        status = Component.translatable("status.tradewind_animal_feeders.removed", id.toString());
        refresh();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (typed.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) { addTyped(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        super.renderBackground(g, mx, my, partial);
        g.fill(x, y, x + W, y + H, FeederScreen.PANEL);
        g.renderOutline(x, y, W, H, FeederScreen.PANEL_EDGE);
        g.fill(x + 1, y + 1, x + W - 1, y + 22, FeederScreen.HEADER);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        g.drawCenteredString(font, title, width / 2, y + 8, 0xFFFFFFFF);
        g.drawString(font, status, x + 10, y + 70 + ROWS * 20 + 4, FeederScreen.TEXT, false);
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
