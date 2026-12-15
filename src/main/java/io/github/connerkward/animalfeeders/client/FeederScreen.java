package io.github.connerkward.animalfeeders.client;

import io.github.connerkward.animalfeeders.block.FeederBlockEntity;
import io.github.connerkward.animalfeeders.feeding.FeederSettings;
import io.github.connerkward.animalfeeders.menu.FeederMenu;
import io.github.connerkward.animalfeeders.net.Net;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Food slots, a status readout, a Settings button. Click the title to rename (Enter saves, Esc cancels). */
public class FeederScreen extends AbstractContainerScreen<FeederMenu> {
    static final int PANEL = 0xFFC9B89A, PANEL_EDGE = 0xFF5B4A33, HEADER = 0xFF7A5F3E, SLOT_EDGE = 0xFF4A4036,
            SLOT_FILL = 0xFF8C8172, TEXT = 0xFF3A2E20, RULE = 0xFF9C8868;

    private EditBox nameBox;
    private boolean renaming;

    public FeederScreen(FeederMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 176;
        imageHeight = 186;
        titleLabelX = 8;
        titleLabelY = 5;
        inventoryLabelY = FeederMenu.INV_Y - 11;
    }

    @Override
    protected void init() {
        super.init();
        addRenderableWidget(Button.builder(Component.translatable("button.tradewind_animal_feeders.settings"),
                b -> minecraft.setScreen(new SettingsScreen(this, menu))).bounds(leftPos + 112, topPos + 74, 56, 16).build());
        nameBox = new EditBox(font, leftPos + 6, topPos + 2, 140, 13, Component.translatable("narration.tradewind_animal_feeders.rename"));
        nameBox.setMaxLength(FeederBlockEntity.MAX_NAME);
        nameBox.visible = false;
        addRenderableWidget(nameBox);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, PANEL);
        g.renderOutline(x, y, imageWidth, imageHeight, PANEL_EDGE);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + 16, HEADER);
        g.fill(x + 6, y + 40, x + imageWidth - 6, y + 41, RULE);
        g.fill(x + 6, y + 92, x + imageWidth - 6, y + 93, RULE);
        for (Slot s : menu.slots) {
            g.fill(x + s.x - 1, y + s.y - 1, x + s.x + 17, y + s.y + 17, SLOT_EDGE);
            g.fill(x + s.x, y + s.y, x + s.x + 16, y + s.y + 16, SLOT_FILL);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        if (!renaming) g.drawString(font, menu.title(), titleLabelX, titleLabelY, 0xFFFFFFFF, true);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, TEXT, false);
        int flags = menu.data(FeederMenu.D_FLAGS);
        g.drawString(font, Component.translatable("status.tradewind_animal_feeders.food", menu.data(FeederMenu.D_FOOD), FeederBlockEntity.CAPACITY), 8, 44, TEXT, false);
        g.drawString(font, Component.translatable((flags & FeederMenu.F_ACTIVE) != 0 ? "status.tradewind_animal_feeders.active" : "status.tradewind_animal_feeders.paused"), 100, 44, TEXT, false);
        g.drawString(font, Component.translatable("status.tradewind_animal_feeders.range", menu.data(FeederMenu.D_RANGE),
                (flags & FeederMenu.F_CUSTOM_RANGE) != 0 ? "*" : ""), 8, 55, TEXT, false);
        g.drawString(font, (flags & FeederMenu.F_CUSTOM_SPECIES) == 0 ? Component.translatable("status.tradewind_animal_feeders.species_all")
                : Component.translatable("status.tradewind_animal_feeders.species_some", menu.data(FeederMenu.D_SPECIES)), 100, 55, TEXT, false);
        boolean breeding = (flags & FeederMenu.F_BREED) != 0 && (flags & FeederMenu.F_GLOBAL_BREEDING) != 0;
        g.drawString(font, Component.translatable("status.tradewind_animal_feeders.breeding", onOff(breeding)), 8, 66, TEXT, false);
        g.drawString(font, Component.translatable("status.tradewind_animal_feeders.babies", onOff((flags & FeederMenu.F_BABIES) != 0)), 100, 66, TEXT, false);
        g.drawString(font, quotaLine(), 8, 79, TEXT, false);
    }

    private Component quotaLine() {
        if (menu.data(FeederMenu.D_QUOTA_MODE) == FeederSettings.Quota.NONE.ordinal()) return Component.translatable("status.tradewind_animal_feeders.quota_none");
        int used = menu.data(FeederMenu.D_QUOTA_USED) + menu.data(FeederMenu.D_QUOTA_PENDING);
        int limit = menu.data(FeederMenu.D_QUOTA_LIMIT);
        return used >= limit ? Component.translatable("status.tradewind_animal_feeders.quota_full", limit)
                : Component.translatable("status.tradewind_animal_feeders.quota", used, limit);
    }

    static Component onOff(boolean on) {
        return Component.translatable(on ? "options.on" : "options.off");
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }

    // ---- rename ----
    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (renaming) {
            if (nameBox.isMouseOver(mx, my)) return nameBox.mouseClicked(mx, my, button);
            confirmRename();
            return true;
        }
        int w = font.width(menu.title());
        if (button == 0 && mx >= leftPos + titleLabelX && mx <= leftPos + titleLabelX + w && my >= topPos + 2 && my <= topPos + 15) {
            renaming = true;
            nameBox.visible = true;
            nameBox.setValue(menu.customName.isBlank() ? menu.title().getString() : menu.customName);
            setFocused(nameBox);
            nameBox.setFocused(true);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (renaming) {
            if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { confirmRename(); return true; }
            if (key == GLFW.GLFW_KEY_ESCAPE) { stopRenaming(); return true; }
            nameBox.keyPressed(key, scan, mods);
            return true; // swallow inventory hotkeys (E closes the screen otherwise)
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        return renaming ? nameBox.charTyped(c, mods) : super.charTyped(c, mods);
    }

    private void confirmRename() {
        String name = FeederBlockEntity.cleanName(nameBox.getValue());
        if (name.equals(Component.translatable("container.tradewind_animal_feeders.feeder").getString())) name = "";
        menu.customName = name;
        PacketDistributor.sendToServer(new Net.Rename(menu.containerId, menu.feederPos(), name));
        stopRenaming();
    }

    private void stopRenaming() {
        renaming = false;
        nameBox.visible = false;
        nameBox.setFocused(false);
        setFocused(null);
    }
}
