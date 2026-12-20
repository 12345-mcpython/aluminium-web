package com.laosun.web.battle;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The game's own description text, made readable: its markup stripped, and its {@code #N[fmt]} slots filled
 * from the numbers the data carries for that superimposition rank or that set bonus.
 *
 * <p>Nothing is invented. A slot the data has no number for is left exactly as it was written, because a
 * guessed number in a light cone's description is worse than an obviously unfilled slot.
 *
 * <h2>How a slot is read</h2>
 * The data writes {@code #1[i]%} and {@code #2[f1]}: the index is 1-based into the row's own value list, and
 * the letter says how to print it ({@code i} whole, {@code f1} / {@code f2} with that many decimals). A slot
 * followed by {@code %} is a ratio in the data (0.12) and a percentage on screen (12%), which is how the
 * shipped rows read: every {@code [i]} slot in {@code weapons.json} resolves to a whole number once the
 * percent scaling is applied.
 */
final class GameText {

    private static final Pattern SLOT = Pattern.compile("#(\\d+)\\[([a-z0-9]+)](%?)");
    private static final Pattern MARKUP = Pattern.compile("</?(?:color(?:=[^>]*)?|unbreak)>");

    private GameText() {
    }

    /**
     * The text with markup removed and its slots filled.
     *
     * @param text   the data's own description, possibly null
     * @param values the row's values, or null when the data states none
     * @return the readable text, never null
     */
    static String fill(String text, List<Double> values) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        String stripped = MARKUP.matcher(text).replaceAll("");
        if (values == null || values.isEmpty()) {
            return stripped;
        }
        Matcher matcher = SLOT.matcher(stripped);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String replacement = matcher.group();
            int index = Integer.parseInt(matcher.group(1)) - 1;
            if (index >= 0 && index < values.size() && values.get(index) != null) {
                double value = values.get(index);
                if (!matcher.group(3).isEmpty()) {
                    value *= 100;
                }
                replacement = format(value, matcher.group(2)) + matcher.group(3);
            }
            matcher.appendReplacement(out, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static String format(double value, String spec) {
        return switch (spec) {
            case "i" -> String.valueOf(Math.round(value));
            case "f1" -> String.format(Locale.ROOT, "%.1f", value);
            case "f2" -> String.format(Locale.ROOT, "%.2f", value);
            default -> trimmed(value);
        };
    }

    /** A number without a trailing {@code .0}: 12 rather than 12.0, 12.5 kept. */
    private static String trimmed(double value) {
        double rounded = Math.round(value * 100) / 100.0;
        return rounded == Math.floor(rounded) ? String.valueOf((long) rounded) : String.valueOf(rounded);
    }
}
