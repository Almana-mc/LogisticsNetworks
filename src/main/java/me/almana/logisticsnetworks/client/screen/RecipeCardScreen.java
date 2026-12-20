package me.almana.logisticsnetworks.client.screen;

import me.almana.logisticsnetworks.client.ClientControls;
import me.almana.logisticsnetworks.component.RecipeCardData;
import me.almana.logisticsnetworks.filter.VirtualFilterType;
import me.almana.logisticsnetworks.menu.RecipeCardMenu;
import me.almana.logisticsnetworks.network.OpenNodeFilterPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

import static me.almana.logisticsnetworks.client.screen.RecipeCardCells.*;

public class RecipeCardScreen extends AbstractContainerScreen<RecipeCardMenu> {

    private static final int COLOR_PANEL = 0xFF1F1F1F;
    private static final int COLOR_BORDER = 0xFF3A3A3A;
    private static final int OUTPUT_X = 8;
    private static final int OUTPUT_Y = 20;
    private static final int BLOCK_X = 108;
    private static final int BLOCK_Y = 21;
    private static final int BLOCK_W = 72;
    private static final int WIDTH = 188;
    private static final int HEIGHT = RecipeCardMenu.INV_Y + 80;

    private final IngredientDetailHost host = new IngredientDetailHost(this);
    private final EntryDetailPage page = new EntryDetailPage(Minecraft.getInstance().font, host);
    private RecipeCardData known;

    public RecipeCardScreen(RecipeCardMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = WIDTH;
        imageHeight = HEIGHT;
        titleLabelY = 10_000;
        inventoryLabelY = 10_000;
    }

    @Override
    protected void init() {
        super.init();
        reconcile();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        reconcile();
        if (host.frozen() && page.isOpen()) page.close();
        page.tick();
    }

    private void reconcile() {
        // External change, drop stale focus
        if (menu.data() != known) {
            known = menu.data();
            setFocused(null);
            host.freeze();
        }
    }

    void edited() {
        known = menu.data();
    }

    Rect2i pagePanel() {
        return new Rect2i(leftPos + 4, topPos + 20, imageWidth - 8, imageHeight - 24);
    }

    // Recenters like init does
    void resizePage(int minWidth, int minHeight) {
        int pageWidth = Math.max(WIDTH, minWidth);
        int pageHeight = Math.max(HEIGHT, minHeight);
        if (pageWidth == imageWidth && pageHeight == imageHeight) return;
        imageWidth = pageWidth;
        imageHeight = pageHeight;
        rebuildWidgets();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int action = ClientControls.resolveMouseAction(button);
        if (page.isOpen()) {
            if (action != -1 && !page.mouseClicked(mouseX, mouseY, action)) page.close();
            return true;
        }
        boolean handled = action != -1 && clickCard((int) mouseX - leftPos, (int) mouseY - topPos, action);
        known = menu.data();
        return handled || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return page.isOpen() || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return page.isOpen() || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (page.isOpen()) return page.mouseScrolled(mouseX, mouseY, scrollY);
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (page.isOpen()) return page.charTyped(c, modifiers);
        return super.charTyped(c, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (page.isOpen()) {
            if (key == 256) page.escape();
            else page.keyPressed(key, scan, modifiers);
            return true;
        }
        int action = ClientControls.resolveKeyAction(key, scan);
        if (action != -1 && clickCard((int) ClientControls.cursorX(minecraft) - leftPos,
                (int) ClientControls.cursorY(minecraft) - topPos, action)) {
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public void onClose() {
        if (page.isOpen()) page.close();
        if (menu.isNodeTarget()) {
            PacketDistributor.sendToServer(new OpenNodeFilterPayload(menu.entityId(), menu.channel(),
                    menu.filterSlot(), VirtualFilterType.EXISTING));
        } else {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RecipeCardMenu.ID_BACK);
        }
    }

    @Override
    public void removed() {
        if (page.isOpen()) page.close();
        super.removed();
    }

    private boolean clickCard(int x, int y, int action) {
        if (inside(x, y, BLOCK_X, BLOCK_Y, BLOCK_W, 14)) {
            ClickSound.play();
            menu.edit(data -> data.withBlocking(!data.blocking()));
            return true;
        }
        List<RecipeCardData.Ingredient> list = menu.data().ingredients();
        int pencil = editButtonAt(x, y, list.size());
        if (pencil >= 0) {
            ClickSound.play();
            host.track();
            page.open(pencil);
            return true;
        }
        int tag = itemButtonAt(x, y, list, TAG_X);
        if (tag >= 0) {
            ClickSound.play();
            menu.edit(data -> data.withIngredient(tag, data.ingredients().get(tag).nextTag()));
            return true;
        }
        return false;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (page.isOpen()) {
            renderBackground(graphics, mouseX, mouseY, partialTick);
            // Above the card's item icons
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 300);
            page.render(graphics, mouseX, mouseY);
            graphics.pose().popPose();
            return;
        }
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (menu.getCarried().isEmpty()) renderCardTooltip(graphics, mouseX, mouseY);
    }

    private void renderCardTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = mouseX - leftPos;
        int y = mouseY - topPos;
        List<RecipeCardData.Ingredient> list = menu.data().ingredients();
        int cell = slotAt(x, y, list.size());
        if (cell >= 0) {
            graphics.renderComponentTooltip(font, RecipeCardCells.tooltip(list.get(cell)), mouseX, mouseY);
            return;
        }
        int pencil = editButtonAt(x, y, list.size());
        if (pencil >= 0) {
            graphics.renderComponentTooltip(font, editTooltip(list.get(pencil)), mouseX, mouseY);
            return;
        }
        int tag = itemButtonAt(x, y, list, TAG_X);
        if (tag >= 0) {
            graphics.renderTooltip(font, Component.translatable("gui.logisticsnetworks.recipe_card.tag_toggle"),
                    mouseX, mouseY);
        } else if (inside(x, y, BLOCK_X, BLOCK_Y, BLOCK_W, 14)) {
            graphics.renderTooltip(font, font.split(
                    Component.translatable("gui.logisticsnetworks.recipe_card.blocking.tooltip"), 180), mouseX, mouseY);
        } else if (inside(x, y, OUTPUT_X, OUTPUT_Y, 16, 16)) {
            menu.data().output().ifPresent(output -> graphics.renderTooltip(font, output.toStack(), mouseX, mouseY));
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int lp = leftPos;
        int tp = topPos;
        RecipeCardData data = menu.data();
        graphics.fill(lp, tp, lp + imageWidth, tp + imageHeight, COLOR_BORDER);
        graphics.fill(lp + 1, tp + 1, lp + imageWidth - 1, tp + imageHeight - 1, COLOR_PANEL);
        graphics.drawCenteredString(font, title, lp + imageWidth / 2, tp + 6, COLOR_TEXT);
        slot(graphics, lp + OUTPUT_X, tp + OUTPUT_Y);
        data.output().ifPresent(output -> graphics.renderItem(output.toStack(), lp + OUTPUT_X, tp + OUTPUT_Y));
        graphics.drawString(font, Component.translatable("gui.logisticsnetworks.recipe_card.output"),
                lp + OUTPUT_X + 20, tp + OUTPUT_Y + 4, COLOR_MUTED, false);
        graphics.fill(lp + BLOCK_X, tp + BLOCK_Y, lp + BLOCK_X + BLOCK_W, tp + BLOCK_Y + 14, COLOR_SLOT_BORDER);
        graphics.fill(lp + BLOCK_X + 1, tp + BLOCK_Y + 1, lp + BLOCK_X + BLOCK_W - 1, tp + BLOCK_Y + 13,
                data.blocking() ? COLOR_BTN_ON : COLOR_BTN);
        graphics.drawCenteredString(font, Component.translatable(data.blocking()
                        ? "tooltip.logisticsnetworks.recipe_card.blocking_on"
                        : "tooltip.logisticsnetworks.recipe_card.blocking_off"),
                lp + BLOCK_X + BLOCK_W / 2, tp + BLOCK_Y + 3, COLOR_TEXT);
        for (int i = 0; i < data.ingredients().size(); i++) {
            RecipeCardCells.cell(graphics, font, lp + cellX(i), tp + cellY(i) + 1, data.ingredients().get(i));
        }
        graphics.drawString(font, playerInventoryTitle, lp + RecipeCardMenu.INV_X, tp + RecipeCardMenu.INV_Y - 11,
                COLOR_MUTED, false);
        for (Slot slot : menu.slots) {
            slot(graphics, lp + slot.x, tp + slot.y);
        }
    }
}
