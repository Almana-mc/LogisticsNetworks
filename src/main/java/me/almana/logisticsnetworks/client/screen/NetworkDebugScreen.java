package me.almana.logisticsnetworks.client.screen;

import me.almana.logisticsnetworks.client.theme.Theme;
import me.almana.logisticsnetworks.client.theme.ThemePaint;
import me.almana.logisticsnetworks.client.theme.ThemeState;
import me.almana.logisticsnetworks.data.NetworkFix;
import me.almana.logisticsnetworks.data.NetworkProblem;
import me.almana.logisticsnetworks.data.NetworkProblem.Mark;
import me.almana.logisticsnetworks.data.NetworkProblem.Tab;
import me.almana.logisticsnetworks.network.NetworkScanActionPayload;
import me.almana.logisticsnetworks.network.NetworkScanActionPayload.Action;
import me.almana.logisticsnetworks.network.SyncNetworkScanPayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class NetworkDebugScreen extends Screen {
    private static final int PAD = 8;
    private static final int BUTTON_W = 54;
    private static final int BUTTON_H = 14;
    private static final int LINE = 10;
    private static final int FIX_W = 28;
    private static final int FIX_H = 9;
    private static final int LIST_Y = 60;
    private static final int COPIED_MS = 1500;

    private record Row(FormattedCharSequence text, int indent, boolean header, @Nullable NetworkProblem fix) {
    }

    private final List<NetworkProblem> problems = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<FormattedCharSequence> notes = new ArrayList<>();
    private final long[] counts = new long[Tab.values().length];
    private Tab tab = Tab.PROBLEM;
    private int scanId = -1;
    private String networkName = "";
    private boolean finished;
    private int percent;
    private int loaded;
    private int unloaded;
    private int scroll;
    private int wantedScroll;
    @Nullable
    private NetworkProblem asked;
    private long copiedAt = -COPIED_MS;
    private int x;
    private int y;
    private int w;
    private int h;

    private NetworkDebugScreen() {
        super(Component.translatable("gui.logisticsnetworks.debug.title"));
    }

    public static void receive(SyncNetworkScanPayload payload) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof NetworkDebugScreen open) {
            open.accept(payload);
        } else if (payload.start() && minecraft.screen == null) {
            NetworkDebugScreen screen = new NetworkDebugScreen();
            minecraft.setScreen(screen);
            screen.accept(payload);
        }
    }

    private void accept(SyncNetworkScanPayload payload) {
        if (payload.start()) {
            scanId = payload.scanId();
            problems.clear();
            wantedScroll = payload.notes().isEmpty() ? 0 : scroll;
        } else if (payload.scanId() != scanId) {
            return;
        }
        networkName = payload.networkName();
        finished = payload.finished();
        percent = payload.percent();
        loaded = payload.loaded();
        unloaded = payload.unloaded();
        problems.addAll(payload.problems());
        payload.notes().forEach(note -> notes.addAll(font.split(note, w - 2 * PAD - 8)));
        scroll = wantedScroll;
        rebuildRows();
    }

    private void send(Action action, List<NetworkFix.Key> fixes) {
        asked = null;
        finished = false;
        notes.clear();
        PacketDistributor.sendToServer(new NetworkScanActionPayload(action, fixes));
    }

    @Override
    protected void init() {
        w = Math.min(340, width - 16);
        h = Math.min(230, height - 16);
        x = (width - w) / 2;
        y = (height - h) / 2;
        rebuildRows();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // Logout is handled server side
    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new NetworkScanActionPayload(Action.CLOSE));
        super.onClose();
    }

    private void rebuildRows() {
        rows.clear();
        for (Tab each : Tab.values()) {
            counts[each.ordinal()] = problems.stream().filter(problem -> problem.tab() == each)
                    .map(NetworkProblem::nodeId).distinct().count();
        }
        for (List<NetworkProblem> group : shown().values()) {
            addRows(header(group.getFirst()), 0, null);
            group.forEach(problem -> addRows(line(problem), 8, problem));
        }
        scroll = Math.clamp(scroll, 0, maxScroll());
    }

    private Map<UUID, List<NetworkProblem>> shown() {
        Map<UUID, List<NetworkProblem>> byNode = new LinkedHashMap<>();
        for (NetworkProblem problem : problems) {
            if (problem.tab() == tab) byNode.computeIfAbsent(problem.nodeId(), id -> new ArrayList<>()).add(problem);
        }
        return byNode;
    }

    private String markdown() {
        StringBuilder out = new StringBuilder("### ").append(DebugText.escape(heading()))
                .append(" · ").append(tabLabel(tab)).append('\n');
        for (List<NetworkProblem> group : shown().values()) {
            out.append(DebugText.markdown(header(group.getFirst()))).append('\n');
            group.forEach(problem -> out.append("- ").append(DebugText.markdown(line(problem))).append('\n'));
        }
        return out.toString();
    }

    private void addRows(Component text, int indent, @Nullable NetworkProblem problem) {
        NetworkProblem fix = problem == null || problem.fixes().isEmpty() ? null : problem;
        int room = w - 2 * PAD - indent - 10 - (fix == null ? 0 : FIX_W + 4);
        for (FormattedCharSequence part : font.split(DebugText.themed(text, ThemeState.active()), room)) {
            rows.add(new Row(part, indent, problem == null, fix));
            fix = null;
        }
    }

    static Component header(NetworkProblem problem) {
        MutableComponent name = problem.block().copy();
        if (!problem.label().isEmpty()) name.append(" \"" + problem.label() + "\"");
        MutableComponent text = Component.empty().append(Mark.NAME.on(name));
        problem.pos().ifPresent(pos -> {
            BlockPos at = pos.pos();
            text.append("  ").append(Mark.POS.on(at.getX() + ", " + at.getY() + ", " + at.getZ()))
                    .append("  " + pos.dimension().location().getPath());
        });
        return text;
    }

    static Component line(NetworkProblem problem) {
        if (problem.channel() < 0) return problem.text();
        return Component.translatable("gui.logisticsnetworks.computer.flow.channel_short", problem.channel())
                .append(" · ").append(problem.text());
    }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        Theme t = ThemeState.active();
        g.fill(0, 0, width, height, t.bg());
        ThemePaint.window(g, x, y, w, h, t);
        String name = font.plainSubstrByWidth(heading(), copyX() - x - 2 * PAD);
        g.drawString(font, name, x + PAD, y + PAD + 3, t.accent(), false);
        renderButton(g, t, copyX(), Util.getMillis() - copiedAt < COPIED_MS ? "copied" : "copy", canCopy(),
                mouseX, mouseY);
        renderButton(g, t, rescanX(), "rescan", finished, mouseX, mouseY);
        renderProgress(g, t);
        if (asked != null) {
            panel().render(g, t, asked, mouseX, mouseY);
            return;
        }
        for (Tab each : Tab.values()) {
            renderTab(g, t, each, mouseX, mouseY);
        }
        renderList(g, t, mouseX, mouseY);
    }

    private void renderButton(GuiGraphics g, Theme t, int bx, String key, boolean enabled, int mouseX, int mouseY) {
        String label = Component.translatable("gui.logisticsnetworks.debug." + key).getString();
        if (enabled) {
            ThemePaint.button(g, font, bx, y + PAD, BUTTON_W, BUTTON_H, label,
                    ColorPicker.inRect(mouseX, mouseY, bx, y + PAD, BUTTON_W, BUTTON_H), t);
        } else {
            ThemePaint.ghostButton(g, font, bx, y + PAD, BUTTON_W, BUTTON_H, label, false, t);
        }
    }

    private void renderProgress(GuiGraphics g, Theme t) {
        int barY = y + 26;
        int barW = w - 2 * PAD;
        g.fill(x + PAD, barY, x + PAD + barW, barY + 11, t.surfaceSunken());
        g.fill(x + PAD, barY, x + PAD + barW * percent / 100, barY + 11, t.accentSoft());
        Component text = finished
                ? Component.translatable("gui.logisticsnetworks.debug.done", loaded, unloaded)
                : Component.translatable("gui.logisticsnetworks.debug.scanning", percent);
        ThemePaint.drawCentered(g, font, text, x + w / 2, barY + 2, t.text());
    }

    private void renderTab(GuiGraphics g, Theme t, Tab each, int mouseX, int mouseY) {
        String label = tabLabel(each);
        int tx = tabX(each);
        ThemePaint.button(g, font, tx, y + 41, tabW(), BUTTON_H, label,
                each == tab || ColorPicker.inRect(mouseX, mouseY, tx, y + 41, tabW(), BUTTON_H), t);
        if (each == tab) g.renderOutline(tx, y + 41, tabW(), BUTTON_H, t.accent());
    }

    private void renderList(GuiGraphics g, Theme t, int mouseX, int mouseY) {
        for (int i = 0; i < notes.size(); i++) {
            g.drawString(font, notes.get(i), x + PAD + 4, y + LIST_Y + listH() + 3 + i * LINE, t.warn(), false);
        }
        int top = y + LIST_Y;
        ThemePaint.sunkPanel(g, x + PAD, top, w - 2 * PAD, listH(), t);
        if (rows.isEmpty()) {
            if (finished) {
                ThemePaint.drawCentered(g, font, Component.translatable(tab == Tab.PROBLEM
                        ? "gui.logisticsnetworks.debug.all_good" : "gui.logisticsnetworks.debug.tab_empty"),
                        x + w / 2, top + listH() / 2 - 4, t.textMuted());
            }
            return;
        }
        for (int i = 0; i < visibleRows() && scroll + i < rows.size(); i++) {
            Row row = rows.get(scroll + i);
            g.drawString(font, row.text(), x + PAD + 4 + row.indent(), top + 4 + i * LINE,
                    row.header() ? t.text() : t.textMuted(), false);
            if (row.fix() == null) continue;
            int rowY = fixY(i);
            ThemePaint.button(g, font, fixX(), rowY, FIX_W, FIX_H, Component.translatable(
                    "gui.logisticsnetworks.debug.fix").getString(),
                    finished && ColorPicker.inRect(mouseX, mouseY, fixX(), rowY, FIX_W, FIX_H), t);
        }
        if (maxScroll() > 0) {
            int track = listH() - 2;
            int thumb = Math.max(8, track * visibleRows() / rows.size());
            int thumbY = top + 1 + (track - thumb) * scroll / maxScroll();
            g.fill(x + w - PAD - 3, thumbY, x + w - PAD - 1, thumbY + thumb, t.borderStrong());
        }
    }

    private String heading() {
        return title.getString() + ": " + networkName;
    }

    private String tabLabel(Tab each) {
        return Component.translatable("gui.logisticsnetworks.debug.tab."
                + each.name().toLowerCase(Locale.ROOT), counts[each.ordinal()]).getString();
    }

    private boolean canCopy() {
        return finished && asked == null && !rows.isEmpty();
    }

    private DebugQuestionPanel panel() {
        return new DebugQuestionPanel(font, x + PAD, y + 41, w - 2 * PAD, h - 41 - PAD);
    }

    // Notes go below, rows stay
    private int listH() {
        return h - LIST_Y - PAD - (notes.isEmpty() ? 0 : notes.size() * LINE + 2);
    }

    private int fixX() {
        return x + w - PAD - 6 - FIX_W;
    }

    private int fixY(int visibleRow) {
        return y + LIST_Y + 3 + visibleRow * LINE;
    }

    private int copyX() {
        return rescanX() - BUTTON_W - 4;
    }

    private int rescanX() {
        return x + w - PAD - BUTTON_W;
    }

    private int tabW() {
        return (w - 2 * PAD - 8) / 3;
    }

    private int tabX(Tab each) {
        return x + PAD + each.ordinal() * (tabW() + 4);
    }

    private int visibleRows() {
        return (listH() - 6) / LINE;
    }

    private int maxScroll() {
        return Math.max(0, rows.size() - visibleRows());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        scroll = Math.clamp(scroll - (int) Math.signum(scrollY) * 3, 0, maxScroll());
        wantedScroll = scroll;
        return true;
    }

    private boolean clickFix(double mouseX, double mouseY) {
        for (int i = 0; i < visibleRows() && scroll + i < rows.size(); i++) {
            NetworkProblem fix = rows.get(scroll + i).fix();
            if (fix == null || !ColorPicker.inRect(mouseX, mouseY, fixX(), fixY(i), FIX_W, FIX_H)) continue;
            ClickSound.play();
            if (fix.question().isPresent()) asked = fix;
            else send(Action.FIX, fix.fixes());
            return true;
        }
        return false;
    }

    private void answer(double mouseX, double mouseY) {
        DebugQuestionPanel.Answer answer = panel().clicked(asked, mouseX, mouseY);
        if (answer == null) return;
        ClickSound.play();
        switch (answer) {
            case KEEP -> asked = null;
            case CHANGE -> send(Action.FIX, asked.fixes());
            case EDIT -> send(Action.EDIT, asked.fixes());
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button != 0) return super.mouseClicked(mouseX, mouseY, button);
        if (finished && ColorPicker.inRect(mouseX, mouseY, rescanX(), y + PAD, BUTTON_W, BUTTON_H)) {
            ClickSound.play();
            send(Action.RESCAN, List.of());
            return true;
        }
        if (asked != null) {
            answer(mouseX, mouseY);
            return true;
        }
        if (canCopy() && ColorPicker.inRect(mouseX, mouseY, copyX(), y + PAD, BUTTON_W, BUTTON_H)) {
            ClickSound.play();
            minecraft.keyboardHandler.setClipboard(markdown());
            copiedAt = Util.getMillis();
            return true;
        }
        for (Tab each : Tab.values()) {
            if (ColorPicker.inRect(mouseX, mouseY, tabX(each), y + 41, tabW(), BUTTON_H)) {
                ClickSound.play();
                tab = each;
                scroll = 0;
                wantedScroll = 0;
                notes.clear();
                rebuildRows();
                return true;
            }
        }
        if (finished && clickFix(mouseX, mouseY)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
