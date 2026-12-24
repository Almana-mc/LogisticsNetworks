package me.almana.logisticsnetworks.client.screen;

import me.almana.logisticsnetworks.client.theme.Theme;
import me.almana.logisticsnetworks.client.theme.Themes;
import me.almana.logisticsnetworks.data.NetworkProblem.Mark;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class DebugText {
    private record Run(@Nullable Mark mark, String text) {
    }

    private DebugText() {
    }

    static Component themed(Component text, Theme t) {
        MutableComponent out = Component.empty();
        for (Run run : runs(text)) {
            MutableComponent part = Component.literal(run.text());
            out.append(run.mark() == null ? part : part.withColor(color(run.mark(), t) & 0xFFFFFF));
        }
        return out;
    }

    static String markdown(Component text) {
        StringBuilder out = new StringBuilder();
        for (Run run : runs(text)) {
            String body = run.text().stripTrailing();
            String space = run.text().substring(body.length());
            if (run.mark() == null || body.isEmpty()) {
                out.append(escape(run.text()));
                continue;
            }
            out.append(switch (run.mark()) {
                case BAD -> "\u274C **" + escape(body) + "**";
                case GOOD -> "\u2705 **" + escape(body) + "**";
                case NAME -> "**" + escape(body) + "**";
                case TAG, POS -> "`" + body.replace('`', '\'') + "`";
            }).append(space);
        }
        return out.toString();
    }

    // Also stops pasted pings
    static String escape(String text) {
        return text.replaceAll("([\\\\*_~|`\\[\\]])", "\\\\$1").replace("@", "@\u200B");
    }

    private static List<Run> runs(Component text) {
        List<Run> runs = new ArrayList<>();
        text.visit((style, part) -> {
            Mark mark = mark(style);
            if (!runs.isEmpty() && runs.getLast().mark() == mark) {
                runs.add(new Run(mark, runs.removeLast().text() + part));
            } else if (!part.isEmpty()) {
                runs.add(new Run(mark, part));
            }
            return Optional.empty();
        }, Style.EMPTY);
        return runs;
    }

    @Nullable
    private static Mark mark(Style style) {
        for (Mark mark : Mark.values()) {
            if (mark.name().equals(style.getInsertion())) return mark;
        }
        return null;
    }

    private static int color(Mark mark, Theme t) {
        return switch (mark) {
            case BAD -> t.danger();
            case GOOD -> good(t);
            case TAG -> t.info();
            case NAME -> t.text();
            case POS -> t.warn();
        };
    }

    // Some accents are not green
    private static int good(Theme t) {
        boolean dark = (t.text() >> 8 & 0xFF) > 0x80;
        return (dark ? Themes.DARK : Themes.LIGHT).accent();
    }
}
