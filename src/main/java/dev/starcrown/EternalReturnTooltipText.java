package dev.starcrown;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

/** The relic has one body type style; colors and semantic native components remain local. */
final class EternalReturnTooltipText {
    private static final Pattern NUMBER = Pattern.compile(
            "[+\\-−]?[0-9]+(?:[,.][0-9]+)*(?:×[0-9]+)?(?:[ \\u00a0]*[%％点秒次格转层级件倍])?");
    private static final ThreadLocal<BreakIterator> LINES = ThreadLocal.withInitial(
            () -> BreakIterator.getLineInstance(Locale.SIMPLIFIED_CHINESE));

    private record Run(int start, int end, Style style) {}

    private EternalReturnTooltipText() {}

    private static Style regularStyle(Style style) {
        return style.withFont(Style.DEFAULT_FONT).withBold(false).withItalic(false)
                .withStrikethrough(false).withUnderlined(false).withObfuscated(false);
    }

    static Component regular(FormattedText text) {
        var out = Component.empty();
        text.visit((style, part) -> {
            if (!part.isEmpty()) out.append(Component.literal(part).setStyle(regularStyle(style)));
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    static List<Component> wrap(Font font, int maxWidth, FormattedText input) {
        var uniform = regular(input);
        var splitter = font.getSplitter();
        if (splitter.stringWidth(uniform) <= maxWidth) return List.of(uniform);

        var line = new StringBuilder();
        var runs = new ArrayList<Run>();
        uniform.visit((style, part) -> {
            int start = line.length();
            line.append(part);
            if (!part.isEmpty()) runs.add(new Run(start, line.length(), style));
            return Optional.empty();
        }, Style.EMPTY);
        String plain = line.toString();
        int length = plain.length();
        var glue = new BitSet(length + 1);
        var numbers = NUMBER.matcher(plain);
        while (numbers.find()) glue.set(numbers.start() + 1, numbers.end());

        var breaks = LINES.get();
        breaks.setText(plain);
        var rows = new ArrayList<Component>();
        float[] widths = new float[length + 1];
        for (int i = 0; i < length;) {
            int next = i + Character.charCount(plain.codePointAt(i));
            widths[next] = widths[i] + splitter.stringWidth(plain.substring(i, next));
            i = next;
        }
        for (int start = 0; start < length;) {
            int limit = start;
            while (limit < length) {
                int next = limit + Character.charCount(plain.codePointAt(limit));
                if (limit > start && widths[next] - widths[start] > maxWidth) break;
                limit = next;
            }
            int end = limit;
            if (limit < length) {
                int safe = limit;
                while (safe > start && glue.get(safe)) safe = plain.offsetByCodePoints(safe, -1);
                if (safe > start) {
                    int natural = breaks.isBoundary(safe) ? safe : breaks.preceding(safe);
                    while (natural > start && glue.get(natural)) natural = breaks.preceding(natural);
                    end = natural > start ? natural : safe;
                }
                // A token wider than the entire viewport is the only time it may be split.
            }
            int textEnd = end;
            while (textEnd > start && plain.charAt(textEnd - 1) == ' ') --textEnd;
            var row = Component.empty();
            for (var run : runs) {
                int left = Math.max(start, run.start()), right = Math.min(textEnd, run.end());
                if (left < right) row.append(Component.literal(plain.substring(left, right)).setStyle(run.style()));
            }
            if (textEnd > start) rows.add(row);
            start = end;
            while (start < length && plain.charAt(start) == ' ') ++start;
        }
        return rows.isEmpty() ? List.of(uniform) : rows;
    }
}
