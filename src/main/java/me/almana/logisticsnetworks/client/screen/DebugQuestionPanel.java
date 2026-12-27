package me.almana.logisticsnetworks.client.screen;

import me.almana.logisticsnetworks.client.theme.Theme;
import me.almana.logisticsnetworks.client.theme.ThemePaint;
import me.almana.logisticsnetworks.data.NetworkFix;
import me.almana.logisticsnetworks.data.NetworkProblem;
import me.almana.logisticsnetworks.data.NetworkProblem.Question;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class DebugQuestionPanel {
    private static final int PAD = 8;
    private static final int GAP = 4;
    private static final int BUTTON_H = 16;
    private static final int LINE = 10;

    enum Answer { KEEP, CHANGE, EDIT }

    private record Choice(Answer answer, Component label) {
    }

    private final Font font;
    private final int x;
    private final int y;
    private final int w;
    private final int h;

    DebugQuestionPanel(Font font, int x, int y, int w, int h) {
        this.font = font;
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    void render(GuiGraphics g, Theme t, NetworkProblem problem, int mouseX, int mouseY) {
        ThemePaint.sunkPanel(g, x, y, w, h, t);
        Question question = problem.question().orElseThrow();
        int line = paragraph(g, t, NetworkDebugScreen.header(problem), y + PAD, t.text());
        line = paragraph(g, t, NetworkDebugScreen.line(problem), line, t.textMuted());
        line = paragraph(g, t, text(isFilter(problem) ? "filter" : "channel"), line + GAP, t.text());
        if (!question.label().isEmpty()) paragraph(g, t, text("label", question.label()), line, t.warn());
        List<Choice> choices = choices(problem);
        for (int i = 0; i < choices.size(); i++) {
            int bx = buttonX(i, choices.size());
            int bw = buttonW(choices.size());
            ThemePaint.button(g, font, bx, buttonY(), bw, BUTTON_H, choices.get(i).label().getString(),
                    ColorPicker.inRect(mouseX, mouseY, bx, buttonY(), bw, BUTTON_H), t);
        }
    }

    @Nullable
    Answer clicked(NetworkProblem problem, double mouseX, double mouseY) {
        List<Choice> choices = choices(problem);
        for (int i = 0; i < choices.size(); i++) {
            if (ColorPicker.inRect(mouseX, mouseY, buttonX(i, choices.size()), buttonY(), buttonW(choices.size()),
                    BUTTON_H)) {
                return choices.get(i).answer();
            }
        }
        return null;
    }

    private int paragraph(GuiGraphics g, Theme t, Component text, int top, int color) {
        for (FormattedCharSequence part : font.split(DebugText.themed(text, t), w - 2 * PAD)) {
            if (top + LINE > buttonY()) return top;
            g.drawString(font, part, x + PAD, top, color, false);
            top += LINE;
        }
        return top;
    }

    private static boolean isFilter(NetworkProblem problem) {
        return problem.fixes().getFirst().kind() == NetworkFix.Kind.FILTER;
    }

    private static List<Choice> choices(NetworkProblem problem) {
        boolean filter = isFilter(problem);
        List<Choice> choices = new ArrayList<>();
        choices.add(new Choice(Answer.KEEP, text(filter ? "keep_filter" : "keep_channel")));
        problem.question().orElseThrow().change().ifPresent(change -> choices.add(new Choice(Answer.CHANGE,
                filter ? text("use", change) : change)));
        if (filter) choices.add(new Choice(Answer.EDIT, text("edit")));
        return choices;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("gui.logisticsnetworks.debug.ask." + key, args);
    }

    private int buttonY() {
        return y + h - PAD - BUTTON_H;
    }

    private int buttonW(int count) {
        return (w - 2 * PAD - GAP * (count - 1)) / count;
    }

    private int buttonX(int index, int count) {
        return x + PAD + index * (buttonW(count) + GAP);
    }
}
