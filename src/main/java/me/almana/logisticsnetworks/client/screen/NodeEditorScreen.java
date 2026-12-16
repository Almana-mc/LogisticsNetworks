package me.almana.logisticsnetworks.client.screen;

import me.almana.logisticsnetworks.data.ChannelData;
import me.almana.logisticsnetworks.data.ChannelMode;
import me.almana.logisticsnetworks.data.ChannelType;
import me.almana.logisticsnetworks.data.DistributionMode;
import me.almana.logisticsnetworks.data.FilterMode;
import me.almana.logisticsnetworks.data.NetworkColors;
import me.almana.logisticsnetworks.data.RedstoneMode;

import me.almana.logisticsnetworks.ClientConfig;
import me.almana.logisticsnetworks.LogisticsNetworks;
import me.almana.logisticsnetworks.filter.FilterItemData;
import me.almana.logisticsnetworks.filter.ModFilterData;
import me.almana.logisticsnetworks.filter.NameFilterData;
import me.almana.logisticsnetworks.filter.VirtualFilterType;
import me.almana.logisticsnetworks.registration.ModTags;
import me.almana.logisticsnetworks.integration.guideme.GuideMeCompat;
import me.almana.logisticsnetworks.entity.LogisticsNodeEntity;
import me.almana.logisticsnetworks.item.RecipeCardItem;
import me.almana.logisticsnetworks.menu.NodeMenu;
import me.almana.logisticsnetworks.network.AddNodeFilterItemPayload;
import me.almana.logisticsnetworks.network.AssignNetworkPayload;
import me.almana.logisticsnetworks.network.InstallStorageUpgradePayload;
import me.almana.logisticsnetworks.network.OpenNodeFilterPayload;
import me.almana.logisticsnetworks.network.RequestStorageUpgradeCatalogPayload;
import me.almana.logisticsnetworks.network.SetChannelFilterItemPayload;
import me.almana.logisticsnetworks.network.RenameNetworkPayload;
import me.almana.logisticsnetworks.network.SetNetworkColorPayload;
import me.almana.logisticsnetworks.network.DeleteNetworkLabelPayload;
import me.almana.logisticsnetworks.network.RequestNetworkLabelsPayload;
import me.almana.logisticsnetworks.network.SelectNodeChannelPayload;
import me.almana.logisticsnetworks.network.SetChannelNamePayload;
import me.almana.logisticsnetworks.network.SetNodeLabelPayload;
import me.almana.logisticsnetworks.network.SyncNetworkListPayload;
import me.almana.logisticsnetworks.network.SyncStorageUpgradeCatalogPayload;
import me.almana.logisticsnetworks.network.ToggleNodeVisibilityPayload;
import me.almana.logisticsnetworks.network.UpdateChannelPayload;
import me.almana.logisticsnetworks.network.ToggleNetworkFavoritePayload;
import me.almana.logisticsnetworks.client.ClientControls;
import me.almana.logisticsnetworks.client.theme.Theme;
import me.almana.logisticsnetworks.client.theme.ThemePaint;
import me.almana.logisticsnetworks.client.theme.ThemeState;
import me.almana.logisticsnetworks.client.theme.Themes;
import me.almana.logisticsnetworks.client.tooltip.FilterPreviewTooltip;
import me.almana.logisticsnetworks.upgrade.NodeUpgradeData;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.*;

public class NodeEditorScreen<T extends NodeMenu> extends AbstractContainerScreen<T> implements VirtualFilterTarget {

    private enum Page {
        NETWORK_SELECT, CHANNEL_CONFIG
    }

    // Constants
    private static final int GUI_WIDTH = 256;
    private static final int GUI_HEIGHT = 298;
    private static final int INV_X = 47;
    private static final int INV_Y = 218;
    private static final int NETWORKS_PER_PAGE = 6;
    private static final int NETWORK_LIST_Y = 63;
    private static final ResourceLocation CREATE_NETWORK_ICON = ResourceLocation.fromNamespaceAndPath(
            LogisticsNetworks.MOD_ID, "textures/gui/create_network.png");
    private static final int DELAY_MIN = 1;
    private static final int DELAY_MAX = 10_000;
    private static final int PRIORITY_MIN = -99;
    private static final int PRIORITY_MAX = 99;

    protected Theme theme() { return ThemeState.active(); }
    private int cPanel() { return theme().surface2(); }
    private int cBorder() { return theme().border(); }
    private int cBorderStrong() { return theme().borderStrong(); }
    private int cAccent() { return theme().accent(); }
    private int cDanger() { return theme().danger(); }
    private int cWarn() { return theme().warn(); }
    private int cInfo() { return theme().info(); }
    private int cText() { return theme().text(); }
    private int cMuted() { return theme().textMuted(); }
    private int cSubtle() { return theme().textSubtle(); }
    private int cHover() { return 0x22FFFFFF; }
    private final Runnable themeListener = () -> { if (getMenu() != null) rebuildPageLayout(); };

    private Page currentPage = Page.NETWORK_SELECT;
    private int selectedChannel = 0;
    public int getSelectedChannel() { return selectedChannel; }
    private boolean isInitialized = false;

    // State tracking
    private UUID lastKnownNetworkId = null;
    private int editingRow = -1;
    private EditBox numericEditBox = null;
    private long lastSettingClickTime = 0;
    private int lastSettingClickRow = -1;

    // Network select widgets
    private EditBox networkNameField;
    private List<SyncNetworkListPayload.NetworkEntry> networkList = new ArrayList<>();
    private String lastNetworkFilter = "";
    private int networkScrollOffset = 0;
    private NetworkSortMode sortMode = NetworkSortMode.NEW_OLD;

    private NetworkEditor networkEditor;
    private ConfirmationDialog confirmation;

    // Settings scroll state
    private int settingsScrollOffset = 0;
    private static final int SETTINGS_VISIBLE_ROWS = 8;
    private static final int SETTINGS_TOTAL_ROWS = 8;

    private int settingsHoverRow = -1;
    private long settingsHoverStartTime = 0;
    private boolean filterDisabledHover = false;
    private boolean filterPickerOpen = false;
    private ResourcesPopover resources;
    private int filterPickerSlot = -1;
    private boolean filterAddHover = false;
    private long filterAddedToastUntil = 0;
    private final StorageUpgradePicker storageUpgradePicker = new StorageUpgradePicker();
    private static final long TOOLTIP_DELAY = 1000L;

    private long lastTabClickTime = 0;
    private int lastTabClickIndex = -1;
    private boolean channelNameEditing = false;
    private EditBox channelNameEditBox = null;
    private int editingChannelIndex = -1;
    private Component hoveredChannelName = null;

    // Label picker state
    private boolean labelPickerOpen = false;
    private EditBox labelEditBox = null;
    private List<String> networkLabels = new ArrayList<>();
    private Map<String, Integer> labelNodeCounts = Map.of();
    private int labelScrollOffset = 0;
    private static final int LABEL_PICKER_ENTRY_H = 14;
    private static final int LABEL_PICKER_MAX_VISIBLE = 5;

    private int getLabelPickerWidth() {
        int maxW = font.width(tr("gui.logisticsnetworks.node.label.clear")) + 24;
        if (labelEditBox != null) {
            maxW = Math.max(maxW, font.width(labelEditBox.getValue()) + 24);
        }
        for (String lbl : networkLabels) {
            maxW = Math.max(maxW, font.width(lbl) + 28);
        }
        if (labelEditBox != null && labelEditBox.getValue().length() > 40) {
            maxW = Math.max(maxW, 90);
        }
        return Math.max(80, Math.min(144, maxW));
    }

    public NodeEditorScreen(T menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        this.imageWidth = GUI_WIDTH;
        this.imageHeight = GUI_HEIGHT;
        this.inventoryLabelY = 10_000;
        this.titleLabelY = 10_000;
    }

    @Override
    protected void init() {
        super.init();
        resources = new ResourcesPopover(font);
        positionEditor();

        if (!isInitialized) {
            isInitialized = true;
            LogisticsNodeEntity node = getMenu().getNode();
            if (node != null && node.getNetworkId() != null) {
                currentPage = Page.CHANNEL_CONFIG;
                lastKnownNetworkId = node.getNetworkId();
            }
            ThemeState.addListener(themeListener);
        }
        selectedChannel = getMenu().getSelectedChannel();
        rebuildPageLayout();
    }

    protected void positionEditor() {
        this.leftPos = (this.width - GUI_WIDTH) / 2;
        this.topPos = (this.height - GUI_HEIGHT) / 2;
    }

    protected void rebuildPageLayout() {
        stopNumericEdit(false);
        networkEditor = null;
        confirmation = null;
        clearWidgets();
        getMenu().setNodeSlotsVisible(currentPage == Page.CHANNEL_CONFIG);
        if (currentPage == Page.NETWORK_SELECT) {
            int[] b = createNetworkBounds();
            networkNameField = new EditBox(this.font, leftPos + 14, b[1], b[0] - 4 - (leftPos + 14), 16,
                    Component.empty());
            networkNameField.setMaxLength(32);
            networkNameField.setHint(Component.translatable("gui.logisticsnetworks.node.network_search_hint"));
            networkNameField.setBordered(true);
            addRenderableWidget(networkNameField);
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        LogisticsNodeEntity node = getMenu().getNode();
        if (node == null)
            return;

        UUID currentNetId = node.getNetworkId();
        if (!Objects.equals(lastKnownNetworkId, currentNetId)) {
            lastKnownNetworkId = currentNetId;
            if (currentPage == Page.NETWORK_SELECT && currentNetId != null) {
                currentPage = Page.CHANNEL_CONFIG;
                rebuildPageLayout();
            }
        }
    }

    private void validateChannelConfig(LogisticsNodeEntity node, ChannelData channel) {
        int tier = NodeUpgradeData.getUpgradeTier(node);
        for (ChannelType type : ChannelType.values()) {
            if (channel.getBatch(type) > NodeUpgradeData.getOperationCap(type, tier)) channel.setBatch(type, 0);
        }
        channel.setTickDelay(Math.max(channel.getTickDelay(), NodeUpgradeData.getMinTickDelay(tier)));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float pt) {
        boolean backgroundInteractive = networkEditor == null && confirmation == null
                && !storageUpgradePicker.isOpen() && !resources.isOpen();
        int backgroundMouseX = backgroundInteractive ? mx : Integer.MIN_VALUE;
        int backgroundMouseY = backgroundInteractive ? my : Integer.MIN_VALUE;
        super.render(g, backgroundMouseX, backgroundMouseY, pt);
        if (labelPickerOpen && currentPage == Page.CHANNEL_CONFIG) {
            renderLabelPicker(g, backgroundMouseX, backgroundMouseY, pt);
        }
        if (filterPickerOpen && currentPage == Page.CHANNEL_CONFIG) {
            renderFilterPicker(g, mx, my);
        }
        if (resources.isOpen() && currentPage == Page.CHANNEL_CONFIG) {
            resources.render(g, theme(), mx, my);
        }
        if (currentPage == Page.CHANNEL_CONFIG) {
            storageUpgradePicker.render(g, font, theme(), width, height, leftPos, topPos, mx, my);
        }
        if (tweaksOpen) {
            renderTweaksPanel(g, mx, my);
        }
        if (confirmation != null) {
            confirmation.render(g, mx, my, theme());
            return;
        }
        if (networkEditor != null) {
            networkEditor.render(g, mx, my, pt, theme());
            return;
        }
        if (!storageUpgradePicker.isOpen()) {
            this.renderTooltip(g, mx, my);
            if (currentPage == Page.NETWORK_SELECT && isInCreateNetwork(mx, my)) {
                List<Component> tip = new ArrayList<>(List.of(Component.translatable("gui.logisticsnetworks.create_network")));
                if (networkNameField.getValue().isBlank()) {
                    tip.add(Component.translatable("gui.logisticsnetworks.create_network.name_required")
                            .withStyle(ChatFormatting.GRAY));
                }
                g.renderComponentTooltip(font, tip, mx, my);
            }
            if (hoveredChannelName != null && currentPage == Page.CHANNEL_CONFIG) {
                g.renderTooltip(font, hoveredChannelName, mx, my);
            }
            if (settingsHoverRow >= 0 && currentPage == Page.CHANNEL_CONFIG
                    && System.currentTimeMillis() - settingsHoverStartTime >= TOOLTIP_DELAY && !tweaksOpen) {
                LogisticsNodeEntity node = getMenu().getNode();
                List<Component> tip = getSettingTooltip(node.getChannel(selectedChannel), settingsHoverRow);
                g.renderComponentTooltip(font, tip, mx, my);
            }
            if (filterDisabledHover && currentPage == Page.CHANNEL_CONFIG) {
                g.renderTooltip(font,
                        Component.translatable("gui.logisticsnetworks.node.filter.unfilterable"), mx, my);
            }
            if (filterAddHover && currentPage == Page.CHANNEL_CONFIG) {
                g.renderTooltip(font,
                        Component.translatable("gui.logisticsnetworks.node.filter.add.hint",
                                ClientControls.PRIMARY_INTERACTION.getTranslatedKeyMessage()), mx, my);
            }
            if (System.currentTimeMillis() < filterAddedToastUntil && currentPage == Page.CHANNEL_CONFIG) {
                g.renderTooltip(font,
                        Component.translatable("gui.logisticsnetworks.node.filter.add.done")
                                .withStyle(ChatFormatting.GREEN), mx, my);
            }
            renderFilterPreview(g, mx, my);
        }
        storageUpgradePicker.renderTooltip(g, font, mx, my);
    }

    @Override
    public void onClose() {
        ThemeState.removeListener(themeListener);
        super.onClose();
    }

    @Override
    public void removed() {
        ThemeState.removeListener(themeListener);
        super.removed();
    }

    private boolean tweaksOpen = false;

    private int tweaksFabX() { return leftPos + GUI_WIDTH - 56; }
    private int tweaksFabY() { return topPos + INV_Y - 36; }
    private int tweaksFabW() { return 48; }
    private int tweaksFabH() { return 10; }

    private boolean isInTweaksFab(double mx, double my) {
        return mx >= tweaksFabX() && mx <= tweaksFabX() + tweaksFabW()
                && my >= tweaksFabY() && my <= tweaksFabY() + tweaksFabH();
    }

    private int docsFabX() { return tweaksFabX() - (docsFabW() + 6); }
    private int docsFabY() { return tweaksFabY(); }
    private int docsFabW() { return 38; }
    private int docsFabH() { return tweaksFabH(); }

    private boolean isInDocsFab(double mx, double my) {
        return mx >= docsFabX() && mx <= docsFabX() + docsFabW()
                && my >= docsFabY() && my <= docsFabY() + docsFabH();
    }

    private void renderDocsFab(GuiGraphics g, int mx, int my) {
        if (currentPage != Page.CHANNEL_CONFIG) return;
        int fx = docsFabX();
        int fy = docsFabY();
        int fw = docsFabW();
        int fh = docsFabH();
        boolean hovered = !tweaksOpen && isInDocsFab(mx, my);
        String label = tr("gui.logisticsnetworks.node.docs");
        Theme t = theme();
        int bg = hovered ? t.surface() : t.surface2();
        int border = hovered ? t.accent() : t.borderStrong();
        ThemePaint.roundRect(g, fx, fy, fw, fh, fh / 2, bg, t.sharpCorners());
        ThemePaint.roundOutline(g, fx, fy, fw, fh, fh / 2, border, t.sharpCorners());
        int gx = fx + 4;
        int gy = fy + fh / 2 - 1;
        g.fill(gx, gy, gx + 3, gy + 1, t.text());
        g.drawString(font, label, fx + 10, fy + 1, t.text(), false);
    }

    private void renderTweaksFab(GuiGraphics g, int mx, int my) {
        if (currentPage != Page.CHANNEL_CONFIG) return;
        int fx = tweaksFabX();
        int fy = tweaksFabY();
        int fw = tweaksFabW();
        int fh = tweaksFabH();
        boolean hovered = !tweaksOpen && isInTweaksFab(mx, my);
        String label = tr("gui.logisticsnetworks.node.tweaks");
        Theme t = theme();
        int bg = hovered ? t.surface() : t.surface2();
        int border = hovered ? t.accent() : t.borderStrong();
        ThemePaint.roundRect(g, fx, fy, fw, fh, fh / 2, bg, t.sharpCorners());
        ThemePaint.roundOutline(g, fx, fy, fw, fh, fh / 2, border, t.sharpCorners());
        int gx = fx + 4;
        int gy = fy + fh / 2 - 1;
        g.fill(gx, gy, gx + 3, gy + 1, t.text());
        g.drawString(font, label, fx + 10, fy + 1, t.text(), false);
    }

    private static final int TWEAKS_W = 164;
    private static final int TWEAKS_H = 150;

    private int tweaksX() { return leftPos + (GUI_WIDTH - TWEAKS_W) / 2; }
    private int tweaksY() { return topPos + (GUI_HEIGHT - TWEAKS_H) / 2; }

    private void renderTweaksPanel(GuiGraphics g, int mx, int my) {
        Theme t = theme();
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        ThemePaint.modalVeil(g, leftPos, topPos, GUI_WIDTH, GUI_HEIGHT, t);

        int x = tweaksX();
        int y = tweaksY();
        ThemePaint.window(g, x, y, TWEAKS_W, TWEAKS_H, t);

        g.drawString(font, tr("gui.logisticsnetworks.node.tweaks"), x + 10, y + 8, cMuted(), false);
        String closeStr = "\u00D7";
        int closeX = x + TWEAKS_W - 14;
        int closeY = y + 6;
        boolean closeHover = mx >= closeX && mx <= closeX + 10 && my >= closeY && my <= closeY + 10;
        g.drawString(font, closeStr, closeX + 2, closeY + 1, closeHover ? cText() : cMuted(), false);

        ThemePaint.divider(g, x + 8, y + 20, TWEAKS_W - 16, t);

        g.drawString(font, tr("gui.logisticsnetworks.node.tweaks.theme"), x + 10, y + 26, cSubtle(), false);

        int cols = 2;
        int swatchW = (TWEAKS_W - 20 - (cols - 1) * 4) / cols;
        int swatchH = 22;
        int startY = y + 36;
        for (int i = 0; i < Themes.ALL.size(); i++) {
            Theme preview = Themes.ALL.get(i);
            int col = i % cols;
            int row = i / cols;
            int sx = x + 10 + col * (swatchW + 4);
            int sy = startY + row * (swatchH + 4);
            boolean active = preview.id().equals(t.id());
            boolean hovered = mx >= sx && mx <= sx + swatchW && my >= sy && my <= sy + swatchH;
            ThemePaint.swatchPreview(g, sx, sy, swatchW, 12, preview, t);
            int labelY = sy + 13;
            int fg = active ? cAccent() : (hovered ? cText() : cMuted());
            ThemePaint.drawCentered(g, font, preview.label(), sx + swatchW / 2, labelY, fg);
            if (active) {
                ThemePaint.roundOutline(g, sx, sy, swatchW, swatchH, 2, cAccent(), t.sharpCorners());
            }
        }

        g.pose().popPose();
    }

    private boolean handleTweaksClick(double mx, double my) {
        int x = tweaksX();
        int y = tweaksY();
        if (mx < x || mx > x + TWEAKS_W || my < y || my > y + TWEAKS_H) {
            tweaksOpen = false;
            return true;
        }
        int closeX = x + TWEAKS_W - 14;
        int closeY = y + 6;
        if (mx >= closeX && mx <= closeX + 10 && my >= closeY && my <= closeY + 10) {
            ClickSound.play();
            tweaksOpen = false;
            return true;
        }

        int cols = 2;
        int swatchW = (TWEAKS_W - 20 - (cols - 1) * 4) / cols;
        int swatchH = 22;
        int startY = y + 36;
        for (int i = 0; i < Themes.ALL.size(); i++) {
            int col = i % cols;
            int row = i / cols;
            int sx = x + 10 + col * (swatchW + 4);
            int sy = startY + row * (swatchH + 4);
            if (mx >= sx && mx <= sx + swatchW && my >= sy && my <= sy + swatchH) {
                ClickSound.play();
                ThemeState.setTheme(Themes.ALL.get(i));
                return true;
            }
        }

        return true;
    }

    @Override
    protected void renderBg(GuiGraphics g, float pt, int mx, int my) {
        Theme t = theme();
        ThemePaint.window(g, leftPos, topPos, GUI_WIDTH, GUI_HEIGHT, t);

        if (currentPage == Page.NETWORK_SELECT) {
            renderNetworkSelectionPage(g, mx, my);
        } else {
            renderChannelConfigPage(g, mx, my);
        }

        int sepY = topPos + INV_Y - 18;
        ThemePaint.divider(g, leftPos + 6, sepY, GUI_WIDTH - 12, t);
        g.drawString(font, Component.translatable("gui.logisticsnetworks.node.inventory"), leftPos + INV_X,
                topPos + INV_Y - 12, cSubtle(), false);

        renderPlayerSlots(g);

        renderDocsFab(g, mx, my);
        renderTweaksFab(g, mx, my);
    }

    private void renderPlayerSlots(GuiGraphics g) {
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int x = leftPos + INV_X + col * 18 - 1;
                int y = topPos + INV_Y + row * 18 - 1;
                drawSlot(g, x, y);
            }
        }
        for (int col = 0; col < 9; col++) {
            int x = leftPos + INV_X + col * 18 - 1;
            int y = topPos + INV_Y + 58 - 1;
            drawSlot(g, x, y);
        }
    }

    private void drawSlot(GuiGraphics g, int x, int y) {
        ThemePaint.slot(g, x, y, 18, theme());
    }

    private void renderNetworkSelectionPage(GuiGraphics g, int mx, int my) {
        int cx = leftPos + GUI_WIDTH / 2;
        ThemePaint.drawCentered(g, font, Component.translatable("gui.logisticsnetworks.select_network"), cx, topPos + 8, cAccent());

        drawCreateNetworkButton(g, mx, my);

        g.fill(leftPos + 12, topPos + 44, leftPos + GUI_WIDTH - 12, topPos + 45, cBorder());
        g.drawString(font, Component.translatable("gui.logisticsnetworks.node.existing_networks"), leftPos + 14,
                topPos + 50, cSubtle(), false);
        drawSortButton(g, mx, my);

        String currentFilter = networkNameField != null ? networkNameField.getValue().trim() : "";
        if (!currentFilter.equals(lastNetworkFilter)) {
            lastNetworkFilter = currentFilter;
            networkScrollOffset = 0;
        }

        List<NetworkGroups.Row> rows = getNetworkRows();
        int listY = topPos + NETWORK_LIST_Y;
        int endIdx = Math.min(networkScrollOffset + NETWORKS_PER_PAGE, rows.size());

        if (rows.isEmpty()) {
            ThemePaint.drawCentered(g, font, Component.translatable("gui.logisticsnetworks.no_networks"), cx, listY + 15, cSubtle());
        } else {
            for (int i = networkScrollOffset; i < endIdx; i++) {
                NetworkGroups.Row row = rows.get(i);
                int y = listY + (i - networkScrollOffset) * 20;
                if (row.header()) drawNetworkGroupHeader(g, row, leftPos + 14, y, GUI_WIDTH - 28, mx, my);
                else drawNetworkListEntry(g, row.entry(), row.label(), leftPos + 14, y, GUI_WIDTH - 28, mx, my);
            }
        }

        if (rows.size() > NETWORKS_PER_PAGE) {
            int pageInfoY = listY + NETWORKS_PER_PAGE * 20 + 4;
            String pageInfo = tr("gui.logisticsnetworks.node.page_info", networkScrollOffset + 1, endIdx,
                    rows.size());
            ThemePaint.drawCentered(g, font, pageInfo, cx, pageInfoY, cSubtle());
        }
    }

    private int[] createNetworkBounds() {
        return new int[] { leftPos + GUI_WIDTH - 14 - 16, topPos + 22, 16, 16 };
    }

    private boolean isInCreateNetwork(double mx, double my) {
        int[] b = createNetworkBounds();
        return isHoveringAbs(b[0], b[1], b[2], b[3], mx, my);
    }

    private void drawCreateNetworkButton(GuiGraphics g, int mx, int my) {
        int[] b = createNetworkBounds();
        boolean enabled = !networkNameField.getValue().isBlank();
        boolean hovered = enabled && isInCreateNetwork(mx, my);
        ThemePaint.button(g, font, b[0], b[1], b[2], b[3], "", hovered, theme());
        int color = !enabled ? cSubtle() : hovered ? cAccent() : cMuted();
        ThemePaint.icon(g, CREATE_NETWORK_ICON, b[0] + 3, b[1] + 3, 10, color);
    }

    private int[] sortButtonBounds() {
        String label = tr(sortMode.labelKey());
        int w = ThemePaint.sortButtonWidth(font, label);
        int h = 13;
        int x = leftPos + GUI_WIDTH - 14 - w;
        int y = topPos + 47;
        return new int[] { x, y, w, h };
    }

    private int[] starButtonBounds(int editBtnX, int rowY) {
        int w = font.width("★") + 4;
        int h = 17;
        int x = editBtnX - 2 - w;
        return new int[] { x, rowY, w, h };
    }

    private void drawSortButton(GuiGraphics g, int mx, int my) {
        int[] b = sortButtonBounds();
        boolean hovered = mx >= b[0] && mx <= b[0] + b[2] && my >= b[1] && my <= b[1] + b[3];
        ThemePaint.sortButton(g, font, b[0], b[1], tr(sortMode.labelKey()), hovered, theme());
    }

    private void drawNetworkGroupHeader(GuiGraphics g, NetworkGroups.Row row, int x, int y, int w, int mx, int my) {
        boolean hovered = mx >= x && mx <= x + w && my >= y && my <= y + 17;
        int hoverFg = (cBorderStrong() == cText()) ? theme().bg() : cText();
        g.fill(x, y, x + w, y + 17, hovered ? cBorderStrong() : theme().surfaceSunken());
        g.renderOutline(x, y, w, 17, hovered ? cAccent() : cBorder());
        String text = (row.open() ? "\u25BE " : "\u25B8 ")
                + tr("gui.logisticsnetworks.node.network_group", row.label(), row.count());
        g.drawString(font, font.plainSubstrByWidth(text, w - 10), x + 5, y + 4, hovered ? hoverFg : cAccent(),
                false);
    }

    private void drawNetworkListEntry(GuiGraphics g, SyncNetworkListPayload.NetworkEntry entry, String name,
            int x, int y, int w, int mx, int my) {
        int editBtnW = font.width(tr("gui.logisticsnetworks.node.edit")) + 14;
        int editBtnX = x + w - editBtnW;
        int[] stb = starButtonBounds(editBtnX, y);
        boolean hoveredEdit = mx >= editBtnX && mx <= editBtnX + editBtnW && my >= y && my <= y + 17;
        boolean hoveredStar = mx >= stb[0] && mx <= stb[0] + stb[2] && my >= stb[1] && my <= stb[1] + stb[3];
        boolean hoveredRow = mx >= x && mx <= x + w && my >= y && my <= y + 17 && !hoveredEdit && !hoveredStar;
        int hoverFg = (cBorderStrong() == cText()) ? theme().bg() : cText();

        g.fill(x, y, x + w, y + 17, hoveredRow ? cBorderStrong() : cPanel());
        g.renderOutline(x, y, w, 17, hoveredRow ? cAccent() : cBorder());
        g.fill(x + 5, y + 5, x + 13, y + 13, 0xFF000000 | entry.color());
        g.renderOutline(x + 5, y + 5, 8, 8, cBorder());
        g.drawString(font, name, x + 17, y + 4, hoveredRow ? hoverFg : cMuted(), false);

        String info = tr("gui.logisticsnetworks.node.network_nodes", entry.nodeCount());
        int infoX = stb[0] - font.width(info) - 2;
        g.drawString(font, info, infoX, y + 4, hoveredRow ? hoverFg : cSubtle(), false);

        String star = entry.pinned() ? "★" : "☆";
        int starColor = entry.pinned() ? 0xFFFFD700 : (hoveredStar ? cText() : cSubtle());
        g.drawString(font, star, stb[0] + (stb[2] - font.width(star)) / 2, y+4, starColor, false);

        g.fill(editBtnX, y, editBtnX + editBtnW, y + 17, hoveredEdit ? cBorderStrong() : cPanel());
        g.renderOutline(editBtnX, y, editBtnW, 17, hoveredEdit ? cAccent() : cBorder());
        ThemePaint.drawCentered(g, font, tr("gui.logisticsnetworks.node.edit"), editBtnX + editBtnW / 2, y + 4,
                hoveredEdit ? hoverFg : cMuted());
    }

    private void renderChannelConfigPage(GuiGraphics g, int mx, int my) {
        Theme t = theme();
        LogisticsNodeEntity node = getMenu().getNode();
        if (node == null)
            return;

        String netName = clipToWidth(getNetworkName(node.getNetworkId()), GUI_WIDTH - 140);
        int netNameW = font.width(netName);
        int netChipX = leftPos + (GUI_WIDTH - netNameW - 12) / 2;
        int chipSwatchX = netChipX - 11;
        g.fill(chipSwatchX, topPos + 5, chipSwatchX + 8, topPos + 13,
                0xFF000000 | getNetworkColor(node.getNetworkId()));
        g.renderOutline(chipSwatchX, topPos + 5, 8, 8, t.border());
        ThemePaint.chip(g, font, netChipX, topPos + 4, netName, t);

        boolean isVisible = node.isRenderVisible();
        String visibilityLabel = getVisibilityLabel(isVisible);
        int visW = font.width(visibilityLabel) + 16;
        boolean visHover = !labelPickerOpen && mx >= leftPos + 8 && mx <= leftPos + 8 + visW
                && my >= topPos + 4 && my <= topPos + 16;
        ThemePaint.visibleToggle(g, font, leftPos + 8, topPos + 4, visW, 12,
                visibilityLabel, isVisible, visHover, t);

        String changeLabel = tr("gui.logisticsnetworks.node.change_network");
        boolean changeHover = !labelPickerOpen && mx >= leftPos + GUI_WIDTH - 52 && mx <= leftPos + GUI_WIDTH - 8
                && my >= topPos + 4 && my <= topPos + 16;
        ThemePaint.ghostButton(g, font, leftPos + GUI_WIDTH - 52, topPos + 4, 44, 12,
                changeLabel, changeHover, t);

        drawChannelTabs(g, node, topPos + 22, mx, my);

        hoveredChannelName = null;
        if (!channelNameEditing) {
            for (int i = 0; i < 9; i++) {
                ChannelData ch = node.getChannel(i);
                if (ch != null) {
                    int tabX = leftPos + 10 + i * 26;
                    if (mx >= tabX && mx <= tabX + 24 && my >= topPos + 22 && my <= topPos + 38) {
                        if (!ch.getName().isEmpty()) {
                            hoveredChannelName = Component.literal(ch.getName());
                        } else {
                            hoveredChannelName = Component.translatable(
                                    "gui.logisticsnetworks.node.channel_name.set_tooltip",
                                    ClientControls.PRIMARY_INTERACTION.getTranslatedKeyMessage());
                        }
                    }
                }
            }
        }

        if (!channelNameEditing) {
            String nodeLabel = node.getNodeLabel();
            String labelDisplay = nodeLabel.isEmpty() ? tr("gui.logisticsnetworks.node.label.set") : nodeLabel;
            int labelW = font.width(labelDisplay) + 14;
            int labelX = leftPos + 10 + (148 - labelW) / 2;
            int labelY = topPos + 44;
            boolean labelHover = !labelPickerOpen && mx >= labelX && mx <= labelX + labelW
                    && my >= labelY && my <= labelY + 12;
            ThemePaint.setLabelBtn(g, font, labelX, labelY, labelW, 12, labelDisplay, labelHover, t);
        } else if (channelNameEditBox != null) {
            int ebx = channelNameEditBox.getX() - 2;
            int eby = channelNameEditBox.getY() - 2;
            int ebw = channelNameEditBox.getWidth() + 4;
            int ebh = channelNameEditBox.getHeight() + 4;
            ThemePaint.panel(g, ebx, eby, ebw, ebh, t);
            ThemePaint.roundOutline(g, ebx, eby, ebw, ebh, 2, cAccent(), t.sharpCorners());
        }

        ChannelData channel = node.getChannel(selectedChannel);
        if (channel == null)
            return;

        drawSettingsPanel(g, channel, leftPos + 10, topPos + 62, mx, my);
        drawFilterGrid(g, channel, leftPos + 168, topPos + 60, mx, my);
    }

    private void renderLabelPicker(GuiGraphics g, int mx, int my, float pt) {
        int pickerW = getLabelPickerWidth();
        int pickerX = leftPos + 10 + (148 - pickerW) / 2;
        int pickerY = topPos + 62;
        int entryCount = Math.min(networkLabels.size(), LABEL_PICKER_MAX_VISIBLE);
        int listH = entryCount * LABEL_PICKER_ENTRY_H;
        int pickerH = 22 + listH + (networkLabels.isEmpty() ? 0 : 4) + 16; // edit + list + clear btn

        if (labelEditBox != null) {
            labelEditBox.setX(pickerX + 2);
            labelEditBox.setWidth(pickerW - 4);
        }

        g.pose().pushPose();
        g.pose().translate(0, 0, 200);

        // Background
        g.fill(pickerX - 1, pickerY - 1, pickerX + pickerW + 1, pickerY + pickerH + 1, cBorder());
        g.fill(pickerX, pickerY, pickerX + pickerW, pickerY + pickerH, cPanel());

        // Edit Box
        if (labelEditBox != null) {
            labelEditBox.render(g, mx, my, pt);
        }

        // Character counter (shown only when > 40 chars)
        if (labelEditBox != null && labelEditBox.getValue().length() > 40) {
            String counter = labelEditBox.getValue().length() + "/48";
            int counterX = pickerX + pickerW - font.width(counter) - 3;
            int counterColor = labelEditBox.getValue().length() >= 48 ? cDanger() : cSubtle();
            g.drawString(font, counter, counterX, pickerY + 22, counterColor, false);
        }

        // Existing labels list
        int listY = pickerY + 22;
        int maxScroll = Math.max(0, networkLabels.size() - LABEL_PICKER_MAX_VISIBLE);
        labelScrollOffset = Math.max(0, Math.min(labelScrollOffset, maxScroll));

        for (int i = 0; i < LABEL_PICKER_MAX_VISIBLE && (i + labelScrollOffset) < networkLabels.size(); i++) {
            int idx = i + labelScrollOffset;
            String label = networkLabels.get(idx);
            int entryY = listY + i * LABEL_PICKER_ENTRY_H;
            boolean hovered = mx >= pickerX + 2 && mx < pickerX + pickerW - 2
                    && my >= entryY && my < entryY + LABEL_PICKER_ENTRY_H;
            if (hovered) {
                g.fill(pickerX + 2, entryY, pickerX + pickerW - 2,
                        entryY + LABEL_PICKER_ENTRY_H, cHover());
            }
            String display = label;
            if (font.width(display) > pickerW - 28) {
                display = font.plainSubstrByWidth(display, pickerW - 37) + "...";
            }
            ThemePaint.labelDeleteIcon(g, pickerX + 4, entryY + 3,
                    isOverLabelDelete(pickerX, entryY, mx, my), theme());
            ThemePaint.drawCentered(g, font, display, pickerX + pickerW / 2, entryY + 3, cInfo());
        }

        // Clear button
        int clearY = listY + listH + 2;
        String clearLabel = tr("gui.logisticsnetworks.node.label.clear");
        int clearW = font.width(clearLabel) + 8;
        int clearX = pickerX + (pickerW - clearW) / 2;
        boolean clearHovered = mx >= clearX && mx < clearX + clearW
                && my >= clearY && my < clearY + 12;
        g.fill(clearX, clearY, clearX + clearW, clearY + 12,
                clearHovered ? cBorderStrong() : cPanel());
        g.renderOutline(clearX, clearY, clearW, 12, cBorder());
        g.drawString(font, clearLabel, clearX + 4, clearY + 2, cMuted(), false);

        g.pose().popPose();
    }

    private String getNetworkName(UUID netId) {
        if (netId == null)
            return tr("gui.logisticsnetworks.node.network.none");
        String listName = networkList.stream()
                .filter(e -> e.id().equals(netId))
                .map(SyncNetworkListPayload.NetworkEntry::name)
                .findFirst()
                .orElse(null);
        if (listName != null)
            return listName;
        // Fallback to entity synced name
        LogisticsNodeEntity node = getMenu().getNode();
        if (node != null) {
            String syncedName = node.getNetworkName();
            if (syncedName != null && !syncedName.isBlank())
                return syncedName;
        }
        return tr("gui.logisticsnetworks.node.network.fallback", netId.toString().substring(0, 8));
    }

    private int getNetworkColor(UUID networkId) {
        if (networkId == null) {
            return NetworkColors.DEFAULT;
        }
        for (SyncNetworkListPayload.NetworkEntry entry : networkList) {
            if (entry.id().equals(networkId)) {
                return entry.color();
            }
        }
        LogisticsNodeEntity node = getMenu().getNode();
        return node != null ? node.getNetworkColor() : NetworkColors.DEFAULT;
    }

    private String clipToWidth(String text, int maxWidth) {
        if (text == null)
            return "";
        if (maxWidth <= 0)
            return "";
        if (font.width(text) <= maxWidth)
            return text;

        String ellipsis = "...";
        if (font.width(ellipsis) > maxWidth)
            return "";

        String value = text;
        while (!value.isEmpty() && font.width(value + ellipsis) > maxWidth) {
            value = value.substring(0, value.length() - 1);
        }

        return value.isEmpty() ? ellipsis : value + ellipsis;
    }

    private void drawChannelTabs(GuiGraphics g, LogisticsNodeEntity node, int y, int mx, int my) {
        Theme t = theme();
        int startX = leftPos + 10;
        for (int i = 0; i < 9; i++) {
            ChannelData ch = node.getChannel(i);
            boolean isSelected = (i == selectedChannel);
            boolean isEnabled = ch != null && ch.isEnabled();
            int x = startX + i * 26;
            boolean hovered = !labelPickerOpen && mx >= x && mx <= x + 24 && my >= y && my <= y + 16;
            boolean hasDot = !isSelected && isEnabled;
            ThemePaint.channelTab(g, font, x, y, 24, 16, String.valueOf(i), ch != null ? ch.getTypes() : 0,
                    isSelected, hasDot, hovered, t);
            if (isSelected && !isEnabled) {
                ThemePaint.roundOutline(g, x, y, 24, 16, 2, cDanger(), t.sharpCorners());
            }
        }
    }

    private void drawSettingsPanel(GuiGraphics g, ChannelData ch, int x, int y, int mx, int my) {
        Theme t = theme();
        int w = 148;
        int rowH = 14;
        int h = rowH * SETTINGS_VISIBLE_ROWS + 4;

        ThemePaint.panel(g, x, y, w, h, t);

        String[] labels = {
                tr("gui.logisticsnetworks.node.setting.status"),
                tr("gui.logisticsnetworks.node.setting.mode"),
                tr("gui.logisticsnetworks.node.setting.type"),
                tr("gui.logisticsnetworks.node.setting.side"),
                tr("gui.logisticsnetworks.node.setting.redstone"),
                tr("gui.logisticsnetworks.node.setting.distribution"),
                tr("gui.logisticsnetworks.node.setting.priority"),
                tr("gui.logisticsnetworks.node.setting.delay")
        };
        String[] values = {
                ch.isEnabled() ? tr("gui.logisticsnetworks.node.value.enabled")
                        : tr("gui.logisticsnetworks.node.value.disabled"),
                getChannelModeLabel(ch.getMode()),
                ResourceLabels.summary(ch.getTypes()),
                getDirectionLabel(ch.getIoSide().key()),
                getRedstoneModeLabel(ch.getRedstoneMode()),
                getDistributionModeLabel(ch.getDistributionMode()),
                editingRow == 6 ? "" : String.valueOf(ch.getPriority()),
                editingRow == 7 ? "" : tr("gui.logisticsnetworks.node.value.tick_delay", ch.getTickDelay())
        };
        Theme.Variant[] variants = {
                ch.isEnabled() ? Theme.Variant.ACCENT : Theme.Variant.NEUTRAL,
                getModeVariant(ch.getMode()),
                Theme.Variant.NEUTRAL,
                Theme.Variant.NEUTRAL,
                getRedstoneVariant(ch.getRedstoneMode()),
                getDistributionVariant(ch.getDistributionMode()),
                Theme.Variant.NEUTRAL,
                Theme.Variant.NEUTRAL
        };
        boolean[] enabled = new boolean[SETTINGS_TOTAL_ROWS];
        for (int i = 0; i < SETTINGS_TOTAL_ROWS; i++)
            enabled[i] = !isSettingDisabled(ch, i);

        int maxScroll = SETTINGS_TOTAL_ROWS - SETTINGS_VISIBLE_ROWS;
        settingsScrollOffset = Math.max(0, Math.min(settingsScrollOffset, maxScroll));

        int rowW = w - 4;
        int rx = x + 2;
        int ry = y + 2;

        int hoveredRow = -1;
        for (int vi = 0; vi < SETTINGS_VISIBLE_ROWS; vi++) {
            int row = vi + settingsScrollOffset;
            if (row >= SETTINGS_TOTAL_ROWS)
                break;
            drawSettingRow(g, rx, ry + vi * rowH, rowW, rowH, labels[row], values[row], variants[row], row, mx, my, enabled[row], vi < SETTINGS_VISIBLE_ROWS - 1);
            if (!labelPickerOpen && enabled[row] && editingRow == -1
                    && mx >= rx && mx <= rx + rowW && my >= ry + vi * rowH && my <= ry + vi * rowH + rowH) {
                hoveredRow = row;
            }
        }

        int summaryW = font.width(values[2]) + 8;
        ResourceLabels.dots(g, rx + rowW - summaryW - 3 - 22, ry + 2 * rowH + 5, ch.getTypes(), t);

        if (hoveredRow != settingsHoverRow) {
            settingsHoverRow = hoveredRow;
            settingsHoverStartTime = System.currentTimeMillis();
        }

        if (settingsScrollOffset > 0) {
            g.drawString(font, "\u25B2", x + w + 2, y + 1, cSubtle(), false);
        }
        if (settingsScrollOffset < maxScroll) {
            g.drawString(font, "\u25BC", x + w + 2, y + h - 9, cSubtle(), false);
        }
    }

    private Theme.Variant getModeVariant(ChannelMode mode) {
        return mode == ChannelMode.EXPORT ? Theme.Variant.WARN : Theme.Variant.ACCENT;
    }

    private Theme.Variant getRedstoneVariant(RedstoneMode mode) {
        return switch (mode) {
            case IGNORED -> Theme.Variant.NEUTRAL;
            case HIGH -> Theme.Variant.ACCENT;
            case LOW -> Theme.Variant.WARN;
        };
    }

    private Theme.Variant getDistributionVariant(DistributionMode mode) {
        return switch (mode) {
            case PRIORITY -> Theme.Variant.INFO;
            case ROUND_ROBIN, PRIORITY_ROBIN -> Theme.Variant.ACCENT;
            case NEAREST_FIRST -> Theme.Variant.WARN;
            case FARTHEST_FIRST -> Theme.Variant.WARN;
        };
    }

    private void drawFilterGrid(GuiGraphics g, ChannelData ch, int x, int y, int mx, int my) {
        filterDisabledHover = false;
        filterAddHover = false;
        Theme t = theme();
        String filtersLabel = tr("gui.logisticsnetworks.node.filters");
        g.drawString(font, filtersLabel, x, y, cMuted(), false);

        String modeLabel = getFilterModeLabel(ch.getFilterMode());
        int btnW = font.width(modeLabel) + 10;
        int btnX = x + font.width(filtersLabel) + 4;
        boolean modeHover = !labelPickerOpen && mx >= btnX && mx <= btnX + btnW
                && my >= y - 1 && my <= y + 9;
        ThemePaint.button(g, font, btnX, y - 1, btnW, 10, modeLabel, modeHover, t);

        int gridY = y + 12;
        int gridW = 3 * 19 - 1;
        boolean filterable = ch.hasFilterableType();
        ThemePaint.sunkPanel(g, x - 2, gridY - 2, gridW + 4, 2 * 19 + 2, t);
        for (int i = 0; i < ChannelData.FILTER_SIZE; i++) {
            int bx = x + (i % 3) * 19;
            int by = gridY + (i / 3) * 19;
            boolean hovered = filterable && !labelPickerOpen && !filterPickerOpen
                    && mx >= bx - 1 && mx <= bx + 17 && my >= by - 1 && my <= by + 17;
            ItemStack stack = ch.getFilterItem(i);
            String label = filterable ? filterButtonText(stack) : "";
            ThemePaint.button(g, font, bx - 1, by - 1, 18, 18, label, hovered, t);
            if (hovered && !menu.getCarried().isEmpty() && !menu.getCarried().is(ModTags.FILTERS)
                    && isFilterSlotItemAddable(i)) {
                filterAddHover = true;
            }
        }
        if (!filterable) {
            g.fill(x - 2, gridY - 2, x - 2 + gridW + 4, gridY - 2 + 2 * 19 + 2, 0x99202020);
            if (!labelPickerOpen && mx >= x - 2 && mx <= x + gridW && my >= gridY - 2 && my <= gridY + 2 * 19) {
                filterDisabledHover = true;
            }
        }

        // bottom flush with settings
        int upgY = y + 70;
        String upgradesLabel = Component.translatable("gui.logisticsnetworks.node.upgrades").getString();
        g.drawString(font, upgradesLabel, x, upgY, cMuted(), false);

        ThemePaint.sunkPanel(g, x - 2, upgY + 8, gridW + 4, 2 * 19 + 2, t);
        drawSlotGrid(g, x, upgY + 10, 2, 3, mx, my);
        if (menu.hasStorageUpgradeAccess()) {
            LogisticsNodeEntity node = menu.getNode();
            for (int slot = 0; slot < LogisticsNodeEntity.UPGRADE_SLOT_COUNT; slot++) {
                if (!node.getUpgradeItem(slot).isEmpty()) continue;
                int slotX = x + (slot % 3) * 19;
                int slotY = upgY + 10 + (slot / 3) * 19;
                boolean hovered = !storageUpgradePicker.isOpen() && menu.getCarried().isEmpty()
                        && mx >= slotX && mx < slotX + 16 && my >= slotY && my < slotY + 16;
                ThemePaint.drawCentered(g, font, "+", slotX + 8, slotY + 5,
                        hovered ? cAccent() : cMuted());
            }
        }
    }

    private int filterButtonX(int slot) {
        return leftPos + 168 + (slot % 3) * 19;
    }

    private int filterButtonY(int slot) {
        return topPos + 72 + (slot / 3) * 19;
    }

    public int getFilterSlotCount() {
        return ChannelData.FILTER_SIZE;
    }

    public boolean isFilterSlotItemAddable(int slot) {
        LogisticsNodeEntity node = getMenu().getNode();
        if (node == null) {
            return false;
        }
        ChannelData ch = node.getChannel(selectedChannel);
        if (ch == null || !ch.hasFilterableType()) {
            return false;
        }
        ItemStack filter = ch.getFilterItem(slot);
        return filter.isEmpty() || FilterItemData.isFilterItem(filter);
    }

    public Rect2i getFilterSlotArea(int slot) {
        return new Rect2i(filterButtonX(slot) - 1, filterButtonY(slot) - 1, 18, 18);
    }

    public void addItemToFilterSlot(int slot, ItemStack item) {
        LogisticsNodeEntity node = getMenu().getNode();
        if (node == null || item.isEmpty() || item.is(ModTags.FILTERS)) {
            return;
        }
        ChannelData ch = node.getChannel(selectedChannel);
        if (ch == null || !ch.hasFilterableType()) {
            return;
        }
        ItemStack filter = ch.getFilterItem(slot);
        if (filter.isEmpty()) {
            filter = VirtualFilterType.SMALL.createStack();
        } else if (!FilterItemData.isFilterItem(filter)) {
            return;
        } else {
            filter = filter.copy();
        }
        if (!FilterItemData.addItem(filter, item)) {
            return;
        }
        ch.setFilterItem(slot, filter);
        PacketDistributor.sendToServer(new AddNodeFilterItemPayload(
                node.getId(), selectedChannel, slot, item.copyWithCount(1)));
        filterAddedToastUntil = System.currentTimeMillis() + 1500;
    }

    private boolean isHoveringFilterButton(int slot, double mx, double my) {
        int x = filterButtonX(slot);
        int y = filterButtonY(slot);
        return mx >= x - 1 && mx <= x + 17 && my >= y - 1 && my <= y + 17;
    }

    private String filterButtonText(ItemStack stack) {
        if (isFilterButtonEmpty(stack)) {
            return "+";
        }
        return switch (VirtualFilterType.fromStack(stack)) {
            case MOD -> "Mo";
            case NAME -> "Rx";
            default -> "N";
        };
    }

    private boolean isFilterButtonEmpty(ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        VirtualFilterType type = VirtualFilterType.fromStack(stack);
        return switch (type) {
            case EXISTING -> false;
            case SMALL, MEDIUM, BIG -> !FilterItemData.hasAnyEntries(stack);
            case MOD -> !ModFilterData.hasAnyMods(stack);
            case NAME -> !NameFilterData.hasNameFilter(stack);
        };
    }

    private void renderFilterPreview(GuiGraphics graphics, int mouseX, int mouseY) {
        if (currentPage != Page.CHANNEL_CONFIG || tweaksOpen || labelPickerOpen || filterPickerOpen
                || filterDisabledHover || filterAddHover || System.currentTimeMillis() < filterAddedToastUntil) {
            return;
        }

        ChannelData channel = menu.getNode().getChannel(selectedChannel);
        for (int slot = 0; slot < ChannelData.FILTER_SIZE; slot++) {
            if (!isHoveringFilterButton(slot, mouseX, mouseY)) {
                continue;
            }

            ItemStack filter = channel.getFilterItem(slot);
            if (isFilterButtonEmpty(filter)) {
                return;
            }

            if (FilterItemData.isFilterItem(filter)) {
                FilterPreviewTooltip preview = FilterPreviewTooltip.from(filter, minecraft.level.registryAccess());
                graphics.renderTooltip(font, List.of(Component.translatable(
                                "tooltip.logisticsnetworks.filter.entries",
                                preview.entries().size(), FilterItemData.getCapacity(filter))),
                        Optional.of(preview), filter, mouseX, mouseY);
            } else if (NameFilterData.isNameFilter(filter)) {
                renderFilterInputPreview(graphics, filter, "tooltip.logisticsnetworks.filter.name",
                        NameFilterData.getNameFilter(filter), mouseX, mouseY);
            } else if (ModFilterData.isModFilter(filter)) {
                renderFilterInputPreview(graphics, filter, "tooltip.logisticsnetworks.filter.mod",
                        String.join(", ", ModFilterData.getModFilters(filter)), mouseX, mouseY);
            }
            return;
        }
    }

    private void renderFilterInputPreview(GuiGraphics graphics, ItemStack filter, String translationKey,
            String input, int mouseX, int mouseY) {
        graphics.renderTooltip(font, List.of(Component.translatable(translationKey, input)),
                Optional.empty(), filter, mouseX, mouseY);
    }

    private static final int FILTER_PICKER_W = 56;
    private static final int FILTER_PICKER_ROW_H = 13;

    private void openFilterPicker(int slot) {
        filterPickerOpen = true;
        filterPickerSlot = slot;
    }

    private void closeFilterPicker() {
        filterPickerOpen = false;
        filterPickerSlot = -1;
    }

    private int filterPickerX() {
        int x = filterButtonX(filterPickerSlot);
        int max = leftPos + GUI_WIDTH - 6 - FILTER_PICKER_W;
        return Math.min(x, max);
    }

    private int filterPickerY() {
        return filterButtonY(filterPickerSlot) + 18;
    }

    private void renderFilterPicker(GuiGraphics g, int mx, int my) {
        int px = filterPickerX();
        int py = filterPickerY();
        int pw = FILTER_PICKER_W;
        int ph = 3 * FILTER_PICKER_ROW_H;
        String[] labels = {
                tr("gui.logisticsnetworks.node.filter.pick.normal"),
                tr("gui.logisticsnetworks.node.filter.pick.mod"),
                tr("gui.logisticsnetworks.node.filter.pick.regex")
        };
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        g.fill(px - 1, py - 1, px + pw + 1, py + ph + 1, cBorder());
        g.fill(px, py, px + pw, py + ph, cPanel());
        for (int r = 0; r < labels.length; r++) {
            int ry = py + r * FILTER_PICKER_ROW_H;
            boolean hovered = mx >= px && mx < px + pw && my >= ry && my < ry + FILTER_PICKER_ROW_H;
            if (hovered) {
                g.fill(px, ry, px + pw, ry + FILTER_PICKER_ROW_H, cHover());
            }
            g.drawString(font, labels[r], px + 4, ry + 3, cInfo(), false);
        }
        g.pose().popPose();
    }

    private boolean handleFilterPickerClick(LogisticsNodeEntity node, double mx, double my) {
        ChannelData channel = node.getChannel(selectedChannel);
        if (channel == null) {
            return false;
        }
        int slot = filterPickerSlot;
        VirtualFilterType[] opts = {
                VirtualFilterType.SMALL, VirtualFilterType.MOD, VirtualFilterType.NAME
        };
        int px = filterPickerX();
        int py = filterPickerY();
        for (int r = 0; r < opts.length; r++) {
            int ry = py + r * FILTER_PICKER_ROW_H;
            if (mx >= px && mx < px + FILTER_PICKER_W && my >= ry && my < ry + FILTER_PICKER_ROW_H) {
                ClickSound.play();
                VirtualFilterType type = opts[r];
                channel.setFilterItem(slot, type.createStack());
                PacketDistributor.sendToServer(new OpenNodeFilterPayload(
                        node.getId(), selectedChannel, slot, type));
                closeFilterPicker();
                return true;
            }
        }
        return false;
    }

    private void drawSlotGrid(GuiGraphics g, int startX, int startY, int rows, int cols, int mx, int my) {
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int x = startX + c * 19;
                int y = startY + r * 19;
                drawSlot(g, x - 1, y - 1);
            }
        }
    }

    private void drawSettingRow(GuiGraphics g, int x, int y, int w, int rowH, String label, String value,
            Theme.Variant variant, int row, int mx, int my, boolean enabled, boolean showDivider) {
        Theme t = theme();
        boolean hovered = !labelPickerOpen && mx >= x && mx <= x + w && my >= y && my <= y + rowH;
        if (enabled && hovered) {
            g.fill(x, y, x + w, y + rowH, cHover());
        }

        int valueBoxW;
        if (value.isEmpty()) {
            valueBoxW = 0;
        } else if (row >= 6 || row == 3 || row == 2) {
            valueBoxW = font.width(value) + 8;
        } else {
            valueBoxW = ThemePaint.pillWidth(font, value);
        }

        int textY = y + (rowH - 7) / 2;
        int chipY = y + (rowH - 9) / 2;
        int pillY = y + (rowH - 10) / 2;

        int labelX = x + 4;
        int labelMaxW = w - 4 - valueBoxW - 6;
        String labelDraw = label;
        if (font.width(labelDraw) > labelMaxW && labelMaxW > 0) {
            labelDraw = font.plainSubstrByWidth(labelDraw, labelMaxW);
        }
        g.drawString(font, labelDraw, labelX, textY, enabled ? cMuted() : cSubtle(), false);

        if (showDivider) {
            g.fill(x + 2, y + rowH - 1, x + w - 2, y + rowH, t.border());
        }

        if (value.isEmpty()) return;

        if (!enabled) {
            g.drawString(font, value, x + w - font.width(value) - 4, textY, cSubtle(), false);
            return;
        }

        if (row >= 6 || row == 3 || row == 2) {
            int vx = x + w - valueBoxW - 3;
            g.fill(vx, chipY, vx + valueBoxW, chipY + 9, t.surfaceSunken());
            g.drawString(font, value, vx + 4, chipY + 1, cText(), false);
            return;
        }

        int pillX = x + w - valueBoxW - 3;
        ThemePaint.pill(g, font, pillX, pillY, value, variant, false, t);
    }

    private boolean isSettingDisabled(ChannelData ch, int row) {
        if (ch.getMode() == ChannelMode.IMPORT) {
            return row == 5 || row == 7;
        }
        return ch.getTypes() == ChannelType.ENERGY.bit() && row == 7;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int btn) {
        int action = ClientControls.resolveMouseAction(btn);
        if (confirmation != null) {
            confirmation.mouseClicked(mx, my, action);
            return true;
        }
        if (networkEditor != null) {
            if (action != -1) {
                networkEditor.mouseClicked(mx, my, action);
            }
            return true;
        }
        if (storageUpgradePicker.isOpen()) {
            handleStorageUpgradePickerAction(mx, my, action);
            return true;
        }
        if (action != -1 && handleInteraction(mx, my, action))
            return true;
        if (resources.isOpen())
            return true;
        return super.mouseClicked(mx, my, btn);
    }

    protected boolean handleInteraction(double mx, double my, int action) {
        if (action != 0 && action != 1)
            return false;

        if (confirmation != null) {
            confirmation.mouseClicked(mx, my, action);
            return true;
        }
        if (networkEditor != null) {
            return networkEditor.mouseClicked(mx, my, action);
        }
        if (storageUpgradePicker.isOpen()) {
            handleStorageUpgradePickerAction(mx, my, action);
            return true;
        }
        if (currentPage == Page.CHANNEL_CONFIG && resources.isOpen()) {
            return resources.click(mx, my, action);
        }
        if (tweaksOpen) {
            if (action == 0) return handleTweaksClick(mx, my);
            return true;
        }
        if (currentPage == Page.CHANNEL_CONFIG && action == 0 && isInDocsFab(mx, my)) {
            ClickSound.play();
            if (minecraft != null && minecraft.player != null) {
                GuideMeCompat.openGuide(minecraft.player,
                        ResourceLocation.fromNamespaceAndPath(LogisticsNetworks.MOD_ID, "guide"));
            }
            return true;
        }
        if (currentPage == Page.CHANNEL_CONFIG && action == 0 && isInTweaksFab(mx, my)) {
            ClickSound.play();
            tweaksOpen = true;
            return true;
        }
        if (editingRow != -1 && numericEditBox != null && !numericEditBox.isMouseOver(mx, my)) {
            stopNumericEdit(true);
        }
        if (channelNameEditing && channelNameEditBox != null && !channelNameEditBox.isMouseOver(mx, my)) {
            stopChannelNameEdit(true);
        }

        int storageSlot = hoveredStorageUpgradeSlot(mx, my);
        if (currentPage == Page.CHANNEL_CONFIG && action == 0 && storageSlot >= 0
                && !labelPickerOpen && !filterPickerOpen
                && menu.hasStorageUpgradeAccess() && menu.getCarried().isEmpty()
                && menu.getNode().getUpgradeItem(storageSlot).isEmpty()) {
            ClickSound.play();
            storageUpgradePicker.open(storageSlot);
            PacketDistributor.sendToServer(new RequestStorageUpgradeCatalogPayload(
                    menu.containerId, menu.getNodeId(), storageSlot));
            return true;
        }

        if (isHoveringMenuSlot(mx, my)) {
            return false;
        }

        if (currentPage == Page.NETWORK_SELECT) {
            if (handleNetworkPageClick(mx, my))
                return true;
        } else {
            if (handleChannelPageClick(mx, my, action))
                return true;
        }
        return false;
    }

    private void handleStorageUpgradePickerAction(double mx, double my, int action) {
        if (action == 0) {
            SyncStorageUpgradeCatalogPayload.Entry entry = storageUpgradePicker.entryAt(mx, my);
            if (entry != null) {
                ClickSound.play();
                PacketDistributor.sendToServer(new InstallStorageUpgradePayload(
                        menu.containerId, menu.getNodeId(), storageUpgradePicker.preferredSlot(),
                        BuiltInRegistries.ITEM.getKey(entry.item().getItem())));
                storageUpgradePicker.close();
                return;
            }
        }
        if (!storageUpgradePicker.contains(mx, my)) {
            storageUpgradePicker.close();
        }
    }

    private boolean handleNetworkPageClick(double mx, double my) {
        int[] sb = sortButtonBounds();
        if (isHoveringAbs(sb[0], sb[1], sb[2], sb[3], mx, my)) {
            ClickSound.play();
            sortMode = sortMode.next();
            networkScrollOffset = 0;
            return true;
        }

        if (isInCreateNetwork(mx, my)) {
            String name = networkNameField.getValue().trim();
            if (name.isEmpty()) return true;
            ClickSound.play();
            networkNameField.setFocused(false);
            confirmation = ConfirmationDialog.networkCreation(ClientConfig.confirmNetworkCreation,
                    font, width, height, name, () -> sendNetworkAssign(Optional.empty(), name),
                    () -> confirmation = null);
            return true;
        }

        return handleNetworkRowClick(mx, my);
    }

    private boolean handleNetworkRowClick(double mx, double my) {
        List<NetworkGroups.Row> rows = getNetworkRows();
        int listY = topPos + NETWORK_LIST_Y;
        int entryW = GUI_WIDTH - 28;
        int endIdx = Math.min(networkScrollOffset + NETWORKS_PER_PAGE, rows.size());
        for (int i = networkScrollOffset; i < endIdx; i++) {
            NetworkGroups.Row row = rows.get(i);
            int y = listY + (i - networkScrollOffset) * 20;
            if (row.header()) {
                if (!isHoveringAbs(leftPos + 14, y, entryW, 17, mx, my)) continue;
                ClickSound.play();
                NetworkGroups.toggle(row.label());
                networkScrollOffset = Math.min(networkScrollOffset,
                        Math.max(0, getNetworkRows().size() - NETWORKS_PER_PAGE));
                return true;
            }
            SyncNetworkListPayload.NetworkEntry entry = row.entry();
            int editBtnW = font.width(tr("gui.logisticsnetworks.node.edit")) + 14;
            int editBtnX = leftPos + 14 + entryW - editBtnW;
            int[] stb = starButtonBounds(editBtnX, y);
            if (isHoveringAbs(editBtnX, y, editBtnW, 17, mx, my)) {
                ClickSound.play();
                openNetworkEditor(entry);
                return true;
            }
            if (isHoveringAbs(stb[0], stb[1], stb[2], stb[3], mx, my)) {
                ClickSound.play();
                PacketDistributor.sendToServer(new ToggleNetworkFavoritePayload(entry.id()));
                return true;
            }
            if (isHoveringAbs(leftPos + 14, y, entryW, 17, mx, my)) {
                ClickSound.play();
                sendNetworkAssign(Optional.of(entry.id()), "");
                return true;
            }
        }
        return false;
    }

    private void openNetworkEditor(SyncNetworkListPayload.NetworkEntry entry) {
        UUID id = entry.id();
        String oldName = entry.name();
        int oldColor = entry.color();
        networkEditor = new NetworkEditor(font, width, height, oldName, oldColor,
                (name, color) -> {
                    if (!name.isEmpty() && !name.equals(oldName)) {
                        PacketDistributor.sendToServer(new RenameNetworkPayload(id, name));
                    }
                    if (color != oldColor) {
                        PacketDistributor.sendToServer(new SetNetworkColorPayload(id, color));
                    }
                },
                () -> networkEditor = null);
    }

    private void openLabelPicker(LogisticsNodeEntity node) {
        closeLabelPicker();
        labelPickerOpen = true;
        labelScrollOffset = 0;

        int pickerW = getLabelPickerWidth();
        int pickerX = leftPos + 10 + (148 - pickerW) / 2;
        int pickerY = topPos + 62;

        labelEditBox = new EditBox(font, pickerX + 2, pickerY + 2, pickerW - 4, 16, Component.empty());
        labelEditBox.setMaxLength(48);
        labelEditBox.setValue(node.getNodeLabel());
        labelEditBox.setBordered(true);
        labelEditBox.setFocused(true);
        addRenderableWidget(labelEditBox);
        setFocused(labelEditBox);

        // Request existing labels from server
        if (node.getNetworkId() != null) {
            PacketDistributor.sendToServer(new RequestNetworkLabelsPayload(node.getNetworkId()));
        }
    }

    protected void closeLabelPicker() {
        labelPickerOpen = false;
        if (labelEditBox != null) {
            removeWidget(labelEditBox);
            labelEditBox = null;
        }
        networkLabels.clear();
    }

    protected void commitLabelChange(String label) {
        LogisticsNodeEntity node = getMenu().getNode();
        if (node != null) {
            node.setNodeLabel(label);
            PacketDistributor.sendToServer(new SetNodeLabelPayload(node.getId(), label));
        }
        closeLabelPicker();
    }

    private boolean handleLabelPickerClick(LogisticsNodeEntity node, double mx, double my) {
        int pickerW = getLabelPickerWidth();
        int pickerX = leftPos + 10 + (148 - pickerW) / 2;
        int pickerY = topPos + 62;
        int entryCount = Math.min(networkLabels.size(), LABEL_PICKER_MAX_VISIBLE);
        int listH = entryCount * LABEL_PICKER_ENTRY_H;
        int pickerH = 22 + listH + (networkLabels.isEmpty() ? 0 : 4) + 16;

        // Check if click is inside picker area
        if (mx < pickerX || mx > pickerX + pickerW || my < pickerY || my > pickerY + pickerH) {
            return false; // Outside picker
        }

        // Check label list entries
        int listY = pickerY + 22;
        for (int i = 0; i < LABEL_PICKER_MAX_VISIBLE && (i + labelScrollOffset) < networkLabels.size(); i++) {
            int idx = i + labelScrollOffset;
            int entryY = listY + i * LABEL_PICKER_ENTRY_H;
            if (mx >= pickerX + 2 && mx < pickerX + pickerW - 2
                    && my >= entryY && my < entryY + LABEL_PICKER_ENTRY_H) {
                ClickSound.play();
                if (isOverLabelDelete(pickerX, entryY, mx, my)) requestLabelDeletion(node, networkLabels.get(idx));
                else commitLabelChange(networkLabels.get(idx));
                return true;
            }
        }

        // Check clear button
        int clearY = listY + listH + 2;
        String clearLabel = tr("gui.logisticsnetworks.node.label.clear");
        int clearW = font.width(clearLabel) + 8;
        int clearX = pickerX + (pickerW - clearW) / 2;
        if (mx >= clearX && mx < clearX + clearW && my >= clearY && my < clearY + 12) {
            ClickSound.play();
            commitLabelChange("");
            return true;
        }

        return true; // Absorb click inside picker
    }

    private boolean isOverLabelDelete(int pickerX, int entryY, double mx, double my) {
        return mx >= pickerX + 2 && mx < pickerX + 14 && my >= entryY && my < entryY + LABEL_PICKER_ENTRY_H;
    }

    private void requestLabelDeletion(LogisticsNodeEntity node, String label) {
        UUID networkId = node.getNetworkId();
        confirmation = ConfirmationDialog.labelDeletion(font, width, height, label,
                labelNodeCounts.getOrDefault(label, 0), () -> deleteLabel(networkId, label),
                () -> confirmation = null);
    }

    private void deleteLabel(UUID networkId, String label) {
        PacketDistributor.sendToServer(new DeleteNetworkLabelPayload(networkId, label));
        if (labelEditBox != null && label.equals(labelEditBox.getValue())) labelEditBox.setValue("");
    }

    public void receiveNetworkLabels(Map<String, Integer> labels) {
        this.networkLabels = new ArrayList<>(labels.keySet());
        this.labelNodeCounts = labels;
    }

    private boolean handleChannelPageClick(double mx, double my, int action) {
        LogisticsNodeEntity node = getMenu().getNode();
        if (node == null)
            return false;

        // Handle label picker clicks first if open
        if (labelPickerOpen) {
            if (handleLabelPickerClick(node, mx, my))
                return true;
            // Click outside picker closes it
            closeLabelPicker();
            return true;
        }

        if (filterPickerOpen) {
            if (handleFilterPickerClick(node, mx, my))
                return true;
            closeFilterPicker();
            return true;
        }

        if (resources.isOpen()) {
            return resources.click(mx, my, action);
        }

        String visibilityLabel = getVisibilityLabel(node.isRenderVisible());
        if (isHoveringAbs(leftPos + 8, topPos + 4, font.width(visibilityLabel) + 16, 12, mx, my)) {
            ClickSound.play();
            node.setRenderVisible(!node.isRenderVisible());
            PacketDistributor.sendToServer(new ToggleNodeVisibilityPayload(node.getId()));
            return true;
        }

        if (isHoveringAbs(leftPos + GUI_WIDTH - 52, topPos + 4, 44, 12, mx, my)) {
            ClickSound.play();
            currentPage = Page.NETWORK_SELECT;
            rebuildPageLayout();
            return true;
        }

        if (!channelNameEditing) {
            String nodeLabel = node.getNodeLabel();
            String labelDisplay = nodeLabel.isEmpty() ? tr("gui.logisticsnetworks.node.label.set") : nodeLabel;
            int labelW = font.width(labelDisplay) + 14;
            int labelX = leftPos + 10 + (148 - labelW) / 2;
            int labelY = topPos + 44;
            if (isHoveringAbs(labelX, labelY, labelW, 12, mx, my)) {
                ClickSound.play();
                openLabelPicker(node);
                return true;
            }
        }

        for (int i = 0; i < 9; i++) {
            if (isHoveringAbs(leftPos + 10 + i * 26, topPos + 22, 24, 16, mx, my)) {
                if (i == selectedChannel && checkTabDoubleClick(i)) {
                    startChannelNameEdit(node, i);
                } else {
                    ClickSound.play();
                    selectedChannel = i;
                    settingsScrollOffset = 0;
                    getMenu().setSelectedChannel(i);
                    PacketDistributor.sendToServer(new SelectNodeChannelPayload(node.getId(), i));
                }
                return true;
            }
        }

        if (action == 0 || action == 1) {
            ChannelData channel = node.getChannel(selectedChannel);
            if (channel != null && channel.hasFilterableType()) {
                for (int i = 0; i < ChannelData.FILTER_SIZE; i++) {
                    if (isHoveringFilterButton(i, mx, my)) {
                        ItemStack carried = menu.getCarried();
                        if (!carried.isEmpty() && !carried.is(ModTags.FILTERS)
                                && isFilterSlotItemAddable(i)) {
                            ClickSound.play();
                            addItemToFilterSlot(i, carried);
                            return true;
                        }
                        ItemStack current = channel.getFilterItem(i);
                        if (isFilterButtonEmpty(current)) {
                            if (action == 0) {
                                ClickSound.play();
                                openFilterPicker(i);
                            }
                            return true;
                        }
                        if (action == 1) {
                            ClickSound.play();
                            channel.setFilterItem(i, ItemStack.EMPTY);
                            PacketDistributor.sendToServer(new SetChannelFilterItemPayload(
                                    node.getId(), selectedChannel, i, ItemStack.EMPTY));
                            return true;
                        }
                        ClickSound.play();
                        PacketDistributor.sendToServer(new OpenNodeFilterPayload(
                                node.getId(), selectedChannel, i, VirtualFilterType.EXISTING));
                        return true;
                    }
                }
            }
        }

        return handleSettingsClick(node, mx, my, action);
    }

    private boolean handleSettingsClick(LogisticsNodeEntity node, double mx, double my, int action) {
        ChannelData ch = node.getChannel(selectedChannel);
        if (ch == null || (action != 0 && action != 1))
            return false;

        int rowH = 14;
        int startY = topPos + 64;
        int startX = leftPos + 12;
        int w = 144;

        for (int vi = 0; vi < SETTINGS_VISIBLE_ROWS; vi++) {
            int row = vi + settingsScrollOffset;
            if (row >= SETTINGS_TOTAL_ROWS)
                break;
            int y = startY + vi * rowH;
            if (isHoveringAbs(startX, y, w, rowH, mx, my)) {
                if (isSettingDisabled(ch, row))
                    return true;

                if (row == 2) {
                    ClickSound.play();
                    resources.open(resourcesTarget(node, ch), leftPos + 40, topPos + 106);
                    return true;
                }

                if (row >= 6) {
                    if (ClientControls.modifier3Down()) {
                        ClickSound.play();
                        setNumericExtremum(ch, row, action == 0);
                        commitChannelUpdate(node, ch);
                        return true;
                    }
                    if (checkDoubleClicks(row)) {
                        startNumericEdit(ch, row, startX + w / 2 + 2, y);
                        return true;
                    }
                }

                ClickSound.play();
                int dir = (action == 0) ? 1 : -1;
                cycleSetting(ch, row, dir);
                commitChannelUpdate(node, ch);
                return true;
            }
        }

        int modeBtnX = leftPos + 168 + font.width(tr("gui.logisticsnetworks.node.filters")) + 4;
        int modeBtnY = topPos + 60 - 1;
        String modeLabel = getFilterModeLabel(ch.getFilterMode());
        int modeBtnW = font.width(modeLabel) + 8;

        if (isHoveringAbs(modeBtnX, modeBtnY, modeBtnW, 10, mx, my)) {
            ClickSound.play();
            ch.setFilterMode(cycleEnum(ch.getFilterMode(), (action == 0) ? 1 : -1));
            commitChannelUpdate(node, ch);
            return true;
        }

        return false;
    }

    private void cycleSetting(ChannelData ch, int row, int dir) {
        switch (row) {
            case 0 -> ch.setEnabled(!ch.isEnabled());
            case 1 -> ch.setMode(cycleModeForNode(ch.getMode(), dir));
            case 3 -> ch.setIoSide(cycleEnum(ch.getIoSide(), dir));
            case 4 -> ch.setRedstoneMode(cycleEnum(ch.getRedstoneMode(), dir));
            case 5 -> ch.setDistributionMode(cycleEnum(ch.getDistributionMode(), dir));
            case 6 -> ch.setPriority(ch.getPriority() + (ClientControls.modifier1Down() ? 10 : 1) * dir);
            case 7 -> ch.setTickDelay(ch.getTickDelay() + (ClientControls.modifier1Down() ? 10 : 1) * dir);
        }
    }

    private ChannelMode cycleModeForNode(ChannelMode current, int dir) {
        ChannelMode[] values = ChannelMode.values();
        int len = values.length;
        int index = (current.ordinal() + dir + len) % len;
        return values[index];
    }

    private <T extends Enum<T>> T cycleEnum(T current, int dir) {
        T[] values = current.getDeclaringClass().getEnumConstants();
        int index = (current.ordinal() + dir + values.length) % values.length;
        return values[index];
    }

    private void startNumericEdit(ChannelData ch, int row, int x, int y) {
        stopNumericEdit(false);
        editingRow = row;

        String val = switch (row) {
            case 6 -> String.valueOf(ch.getPriority());
            case 7 -> String.valueOf(ch.getTickDelay());
            default -> "";
        };

        numericEditBox = new EditBox(font, x, y, 70, 11, Component.empty());
        numericEditBox.setMaxLength(32);
        numericEditBox.setValue(val);
        numericEditBox.setBordered(true);
        numericEditBox.setFocused(true);
        addRenderableWidget(numericEditBox);
        setFocused(numericEditBox);
    }

    private void stopNumericEdit(boolean commit) {
        if (editingRow == -1 || numericEditBox == null)
            return;

        if (commit) {
            try {
                int val = ArithmeticExpression.evaluate(numericEditBox.getValue().trim());
                LogisticsNodeEntity node = getMenu().getNode();
                ChannelData ch = node.getChannel(selectedChannel);
                if (ch != null) {
                    switch (editingRow) {
                        case 6 -> ch.setPriority(val);
                        case 7 -> ch.setTickDelay(val);
                    }
                    commitChannelUpdate(node, ch);
                }
            } catch (NumberFormatException ignored) {
            }
        }

        removeWidget(numericEditBox);
        numericEditBox = null;
        editingRow = -1;
    }

    private void commitChannelUpdate(LogisticsNodeEntity node, ChannelData ch) {
        validateChannelConfig(node, ch);
        PacketDistributor.sendToServer(UpdateChannelPayload.of(node.getId(), selectedChannel, ch));
    }

    private ResourcesPopover.Target resourcesTarget(LogisticsNodeEntity node, ChannelData ch) {
        return new ResourcesPopover.Target() {
            @Override
            public int types() {
                return ch.getTypes();
            }

            @Override
            public void setTypes(int mask) {
                ch.setTypes(mask);
            }

            @Override
            public int available() {
                return NodeUpgradeData.availableTypes(node);
            }

            @Override
            public int batch(ChannelType type) {
                return ch.getBatch(type);
            }

            @Override
            public void setBatch(ChannelType type, int value) {
                ch.setBatch(type, value);
            }

            @Override
            public int cap(ChannelType type) {
                return NodeUpgradeData.getOperationCap(type, NodeUpgradeData.getUpgradeTier(node));
            }

            @Override
            public long energyCap() {
                return NodeUpgradeData.getEnergyOperationCap(NodeUpgradeData.getUpgradeTier(node));
            }

            @Override
            public int recipeSets() {
                return ch.getRecipeSets();
            }

            @Override
            public void setRecipeSets(int value) {
                ch.setRecipeSets(value);
            }

            @Override
            public boolean exporting() {
                return ch.getMode() == ChannelMode.EXPORT;
            }

            @Override
            public boolean hasCard() {
                return RecipeCardItem.anyIn(ch.getFilterItems());
            }

            @Override
            public void commit() {
                commitChannelUpdate(node, ch);
            }
        };
    }

    private void sendNetworkAssign(Optional<UUID> id, String name) {
        LogisticsNodeEntity node = getMenu().getNode();
        if (node != null) {
            PacketDistributor.sendToServer(new AssignNetworkPayload(node.getId(), id, name));
        }
    }

    private boolean checkDoubleClicks(int row) {
        long now = System.currentTimeMillis();
        boolean isDouble = (lastSettingClickRow == row && now - lastSettingClickTime < 250);
        lastSettingClickRow = row;
        lastSettingClickTime = now;
        return isDouble;
    }

    private boolean checkTabDoubleClick(int tabIndex) {
        long now = System.currentTimeMillis();
        boolean isDouble = (lastTabClickIndex == tabIndex && now - lastTabClickTime < 250);
        lastTabClickIndex = tabIndex;
        lastTabClickTime = now;
        return isDouble;
    }

    private void startChannelNameEdit(LogisticsNodeEntity node, int channelIndex) {
        stopChannelNameEdit(false);
        channelNameEditing = true;
        editingChannelIndex = channelIndex;

        ChannelData ch = node.getChannel(channelIndex);
        int tabX = leftPos + 10 + channelIndex * 26;
        int editX = Math.max(leftPos + 4, Math.min(tabX - 20, leftPos + GUI_WIDTH - 84));

        channelNameEditBox = new FlatEditBox(font, editX, topPos + 44, 80, 12, Component.empty());
        channelNameEditBox.setMaxLength(24);
        channelNameEditBox.setValue(ch.getName());
        channelNameEditBox.setTextColor(cText());
        channelNameEditBox.setFocused(true);
        addRenderableWidget(channelNameEditBox);
        setFocused(channelNameEditBox);
    }

    private void stopChannelNameEdit(boolean commit) {
        if (!channelNameEditing || channelNameEditBox == null)
            return;

        if (commit) {
            String name = channelNameEditBox.getValue().trim();
            LogisticsNodeEntity node = getMenu().getNode();
            if (node != null) {
                ChannelData ch = node.getChannel(editingChannelIndex);
                if (ch != null) {
                    ch.setName(name);
                    PacketDistributor.sendToServer(new SetChannelNamePayload(node.getId(), editingChannelIndex, name));
                }
            }
        }

        removeWidget(channelNameEditBox);
        channelNameEditBox = null;
        channelNameEditing = false;
        editingChannelIndex = -1;
    }

    private void setNumericExtremum(ChannelData ch, int row, boolean max) {
        switch (row) {
            case 6 -> ch.setPriority(max ? PRIORITY_MAX : PRIORITY_MIN);
            case 7 -> ch.setTickDelay(max ? DELAY_MAX : DELAY_MIN);
        }
    }

    @Override
    protected boolean isHovering(int x, int y, int w, int h, double mx, double my) {
        if (currentPage == Page.NETWORK_SELECT) {
            // Only allow hover on player inventory slots (below the GUI area)
            if (y < INV_Y)
                return false;
        }
        if (labelPickerOpen || filterPickerOpen || tweaksOpen || resources.isOpen()
                || storageUpgradePicker.isOpen() || networkEditor != null || confirmation != null)
            return false;
        return super.isHovering(x, y, w, h, mx, my);
    }

    private boolean isHoveringAbs(int x, int y, int w, int h, double mx, double my) {
        return mx >= x && mx <= x + w && my >= y && my <= y + h;
    }

    private boolean isHoveringMenuSlot(double mx, double my) {
        for (Slot slot : menu.slots) {
            if (isHovering(slot.x, slot.y, 16, 16, mx, my)) {
                return true;
            }
        }
        return false;
    }

    private int hoveredStorageUpgradeSlot(double mx, double my) {
        for (int slot = 0; slot < LogisticsNodeEntity.UPGRADE_SLOT_COUNT; slot++) {
            Slot menuSlot = menu.slots.get(slot);
            if (isHovering(menuSlot.x, menuSlot.y, 16, 16, mx, my)) return slot;
        }
        return -1;
    }

    protected void commitPendingEdits() {
        stopNumericEdit(true);
        stopChannelNameEdit(true);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (confirmation != null) return true;
        if (networkEditor != null) {
            networkEditor.mouseDragged(mx, my, button);
            return true;
        }
        if (storageUpgradePicker.isOpen()) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (confirmation != null) return true;
        if (networkEditor != null) {
            networkEditor.mouseReleased(mx, my, button);
            return true;
        }
        if (storageUpgradePicker.isOpen()) return true;
        return super.mouseReleased(mx, my, button);
    }

    protected double editorMouseX() {
        return ClientControls.cursorX(minecraft);
    }

    protected double editorMouseY() {
        return ClientControls.cursorY(minecraft);
    }

    protected boolean isStorageUpgradePickerOpen() {
        return storageUpgradePicker.isOpen();
    }

    public List<Rect2i> getUpgradePickerAreas() {
        return storageUpgradePicker.isOpen() ? List.of(storageUpgradePicker.bounds()) : List.of();
    }

    protected boolean handleScreenKey(int key, int scan, int modifiers) {
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (confirmation != null) {
            confirmation.keyPressed(key, scan, modifiers);
            return true;
        }
        if (networkEditor != null) {
            if (key == 256) {
                networkEditor = null;
                return true;
            }
            networkEditor.keyPressed(key, scan, modifiers);
            return true;
        }
        if (storageUpgradePicker.isOpen()) {
            if (key == 256) {
                storageUpgradePicker.close();
            } else {
                int action = ClientControls.resolveKeyAction(key, scan);
                if (action != -1) handleStorageUpgradePickerAction(editorMouseX(), editorMouseY(), action);
            }
            return true;
        }
        if (resources.keyPressed(key, scan, modifiers)) return true;
        if (key == 256) {
            if (channelNameEditing) {
                stopChannelNameEdit(false);
                return true;
            }
            if (filterPickerOpen) {
                closeFilterPicker();
                return true;
            }
            if (labelPickerOpen) {
                closeLabelPicker();
                return true;
            }
            return super.keyPressed(key, scan, modifiers);
        }

        if (channelNameEditing && channelNameEditBox != null) {
            if (key == 257 || key == 335) {
                stopChannelNameEdit(true);
            } else {
                channelNameEditBox.keyPressed(key, scan, modifiers);
            }
            return true;
        }
        if (labelPickerOpen && labelEditBox != null) {
            if (key == 257 || key == 335) {
                String val = labelEditBox.getValue().trim();
                commitLabelChange(val);
            } else {
                labelEditBox.keyPressed(key, scan, modifiers);
            }
            return true;
        }
        if (editingRow != -1) {
            if (key == 257 || key == 335)
                stopNumericEdit(true);
            else
                numericEditBox.keyPressed(key, scan, modifiers);
            return true;
        }
        if (networkNameField != null && networkNameField.isFocused()) {
            if (key == 257 || key == 335)
                networkNameField.setFocused(false);
            else
                networkNameField.keyPressed(key, scan, modifiers);
            return true;
        }

        int action = ClientControls.resolveKeyAction(key, scan);
        if (action != -1) {
            handleInteraction(editorMouseX(), editorMouseY(), action);
            return true;
        }
        checkHotbarKeyPressed(key, scan);
        return true;
    }

    @Override
    public boolean charTyped(char ch, int modifiers) {
        if (confirmation != null) return true;
        if (networkEditor != null) {
            return networkEditor.charTyped(ch);
        }
        if (storageUpgradePicker.isOpen()) return true;
        if (resources.charTyped(ch, modifiers)) return true;
        if (channelNameEditing && channelNameEditBox != null) {
            return channelNameEditBox.charTyped(ch, modifiers);
        }
        if (labelPickerOpen && labelEditBox != null) {
            return labelEditBox.charTyped(ch, modifiers);
        }
        if (editingRow != -1 && numericEditBox != null) {
            if (ArithmeticExpression.accepts(ch))
                return numericEditBox.charTyped(ch, modifiers);
            return true;
        }
        if (networkNameField != null && networkNameField.isFocused()) {
            return networkNameField.charTyped(ch, modifiers);
        }
        return super.charTyped(ch, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (confirmation != null || networkEditor != null) {
            return true;
        }
        if (storageUpgradePicker.isOpen()) {
            storageUpgradePicker.scroll(mx, my, sy);
            return true;
        }
        if (labelPickerOpen && networkLabels.size() > LABEL_PICKER_MAX_VISIBLE) {
            int pickerW = getLabelPickerWidth();
            int pickerX = leftPos + 10 + (148 - pickerW) / 2;
            int pickerY = topPos + 62;
            int entryCount = Math.min(networkLabels.size(), LABEL_PICKER_MAX_VISIBLE);
            int listH = entryCount * LABEL_PICKER_ENTRY_H;
            int pickerH = 22 + listH + (networkLabels.isEmpty() ? 0 : 4) + 16;
            if (mx >= pickerX && mx <= pickerX + pickerW
                    && my >= pickerY && my <= pickerY + pickerH) {
                int maxScroll = networkLabels.size() - LABEL_PICKER_MAX_VISIBLE;
                if (sy > 0 && labelScrollOffset > 0)
                    labelScrollOffset--;
                else if (sy < 0 && labelScrollOffset < maxScroll)
                    labelScrollOffset++;
                return true;
            }
        }
        if (currentPage == Page.CHANNEL_CONFIG) {
            int panelX = leftPos + 10;
            int panelY = topPos + 62;
            int panelW = 148;
            int panelH = 14 * SETTINGS_VISIBLE_ROWS + 4;
            if (mx >= panelX && mx <= panelX + panelW && my >= panelY && my <= panelY + panelH) {
                int maxScroll = SETTINGS_TOTAL_ROWS - SETTINGS_VISIBLE_ROWS;
                if (sy > 0 && settingsScrollOffset > 0) {
                    settingsScrollOffset--;
                    return true;
                } else if (sy < 0 && settingsScrollOffset < maxScroll) {
                    settingsScrollOffset++;
                    return true;
                }
            }
        }
        if (currentPage == Page.NETWORK_SELECT) {
            int rowCount = getNetworkRows().size();
            if (sy > 0 && networkScrollOffset > 0)
                networkScrollOffset--;
            else if (sy < 0 && networkScrollOffset + NETWORKS_PER_PAGE < rowCount)
                networkScrollOffset++;
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    public void receiveNetworkList(List<SyncNetworkListPayload.NetworkEntry> networks) {
        this.networkList = new ArrayList<>(networks);
    }

    public void receiveStorageUpgradeCatalog(SyncStorageUpgradeCatalogPayload payload) {
        if (menu.containerId == payload.containerId() && menu.getNodeId() == payload.entityId()) {
            storageUpgradePicker.receive(payload.preferredSlot(), payload.backend(), payload.available(), payload.entries());
        }
    }

    private List<SyncNetworkListPayload.NetworkEntry> getFilteredNetworks() {
        String filter = networkNameField != null ? networkNameField.getValue().trim().toLowerCase() : "";
        List<SyncNetworkListPayload.NetworkEntry> filtered = new ArrayList<>();
        for (SyncNetworkListPayload.NetworkEntry entry : networkList) {
            if (filter.isEmpty() || entry.name().toLowerCase().contains(filter))
                filtered.add(entry);
        }
        filtered.sort(sortMode.comparator());
        return filtered;
    }

    private List<NetworkGroups.Row> getNetworkRows() {
        boolean searching = networkNameField != null && !networkNameField.getValue().isBlank();
        List<NetworkGroups.Row> rows = new ArrayList<>();
        List<SyncNetworkListPayload.NetworkEntry> rest = new ArrayList<>();

        for (SyncNetworkListPayload.NetworkEntry entry :
        getFilteredNetworks()) {
            if (entry.pinned()) {
                rows.add(new NetworkGroups.Row(entry, entry.name(), 0, true));
            } else {
                rest.add(entry);
            }
        }
        rows.addAll(NetworkGroups.rows(rest, searching));
        return rows;
    }

    private String tr(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private String getVisibilityLabel(boolean visible) {
        return tr(visible
                ? "gui.logisticsnetworks.node.visibility.visible"
                : "gui.logisticsnetworks.node.visibility.hidden");
    }

    private List<Component> getSettingTooltip(ChannelData ch, int row) {
        String[] tipKeys = {
                "gui.logisticsnetworks.node.tip.status",
                "gui.logisticsnetworks.node.tip.mode",
                "gui.logisticsnetworks.node.tip.type",
                "gui.logisticsnetworks.node.tip.side",
                "gui.logisticsnetworks.node.tip.redstone",
                "gui.logisticsnetworks.node.tip.distribution",
                "gui.logisticsnetworks.node.tip.priority",
                "gui.logisticsnetworks.node.tip.delay"
        };

        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable(tipKeys[row]));

        String valueTipKey = null;
        if (row == 1) {
            valueTipKey = "gui.logisticsnetworks.node.tip.mode." + ch.getMode().name().toLowerCase(Locale.ROOT);
        } else if (row == 3 && ch.getIoSide().direction() == null) {
            valueTipKey = "gui.logisticsnetworks.node.tip.side." + ch.getIoSide().key();
        } else if (row == 4) {
            valueTipKey = "gui.logisticsnetworks.node.tip.redstone." + ch.getRedstoneMode().name().toLowerCase(Locale.ROOT);
        } else if (row == 5) {
            valueTipKey = "gui.logisticsnetworks.node.tip.distribution." + ch.getDistributionMode().name().toLowerCase(Locale.ROOT);
        }

        if (valueTipKey != null) {
            lines.add(Component.translatable(valueTipKey).withStyle(style -> style.withColor(0x999999)));
        }

        return lines;
    }

    private String getChannelModeLabel(ChannelMode mode) {
        return tr("gui.logisticsnetworks.channel_mode." + mode.name().toLowerCase(Locale.ROOT));
    }

    private String getRedstoneModeLabel(RedstoneMode mode) {
        return tr("gui.logisticsnetworks.redstone_mode." + mode.name().toLowerCase(Locale.ROOT));
    }

    private String getDistributionModeLabel(DistributionMode mode) {
        return tr("gui.logisticsnetworks.distribution_mode." + mode.name().toLowerCase(Locale.ROOT));
    }

    private String getDirectionLabel(String directionName) {
        return tr("gui.logisticsnetworks.direction." + directionName.toLowerCase(Locale.ROOT));
    }

    private String getFilterModeLabel(FilterMode mode) {
        return tr(mode == FilterMode.MATCH_ALL
                ? "gui.logisticsnetworks.filter_mode.match_all"
                : "gui.logisticsnetworks.filter_mode.match_any");
    }
}
