/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.server;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/**
 * Text heuristics for server inventory-menu titles, item lore and monetary amounts.
 *
 * <p>These parsers recognize selected English labels and abbreviations. A match does
 * not establish the identity of a server, menu or transaction. Monetary values use
 * the server's unspecified currency; no currency conversion is performed.</p>
 */
public final class AuctionMenuParser {

    private static final Pattern FORMATTING = Pattern.compile("§.");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern MONEY = Pattern.compile(
            "\\$?[ \\t]*([0-9][0-9,]*(?:\\.[0-9]+)?)[ \\t]*([kmbt])?(?![a-z0-9])");
    private static final Pattern DOLLAR_MONEY = Pattern.compile(
            "\\$[ \\t]*([0-9][0-9,]*(?:\\.[0-9]+)?)[ \\t]*([kmbt])?(?![a-z0-9])");
    private static final Pattern SELLER = Pattern.compile("^(?:seller|sold by|owner|player|from)\\s*:?\\s*(\\S+)");
    private static final Pattern TIME = Pattern.compile("^(?:time left|expires(?: in)?|ends in)\\s*:?\\s*(.+)$");
    private static final String SMALL_CAPS = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘʀѕꜱᴛᴜᴠᴡʏᴢ";
    private static final String SMALL_CAPS_PLAIN = "abcdefghijklmnoprsstuvwyz";

    private AuctionMenuParser() {
    }

    /**
     * Price and descriptive fields extracted from one menu entry.
     * When only one price is present, the parser derives the other from the stack size.
     * When both are present, their consistency is not checked.
     *
     * @param seller normalized seller token, or an empty string if absent
     * @param totalPrice price for the entire stack
     * @param unitPrice price for one item
     * @param count stack size, at least one for parsed entries
     * @param timeLeft normalized expiry text, or an empty string if absent
     */
    public record Listing(String seller, double totalPrice, double unitPrice, int count, String timeLeft) {

        /** Returns whether the stored unit price is strictly positive. */
        public boolean priced() {
            return unitPrice > 0.0;
        }
    }

    /**
     * Monetary value extracted from a balance report.
     * @param value amount truncated toward zero to two decimal places without a suffix,
     *              or to whole units after the abbreviated-value adjustment
     * @param exact whether the source had no magnitude suffix; not a guarantee of server accuracy
     */
    public record Amount(BigDecimal value, boolean exact) {
    }

    /** Title classifications produced by the parser, not verified container types. */
    public enum Menu {
        AUCTION,
        AUCTION_CONFIRM,
        ORDERS,
        ORDER_DELIVER,
        SELL,
        OTHER
    }

    /**
     * Normalizes text for case-insensitive label matching. Removes matched section-sign
     * formatting pairs, folds the supported small-cap characters and two arrow symbols,
     * lowercases with {@link Locale#ROOT}, collapses default-regex whitespace and trims.
     * @param raw source text, possibly {@code null}
     * @return normalized text, or an empty string for {@code null}
     */
    public static String normalize(String raw) {
        if (raw == null) return "";
        String text = FORMATTING.matcher(raw).replaceAll("");
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            int small = SMALL_CAPS.indexOf(c);
            if (small >= 0) {
                out.append(SMALL_CAPS_PLAIN.charAt(small));
            } else if (c == '➜' || c == '→') {
                out.append('-');
            } else {
                out.append(c);
            }
        }
        return WHITESPACE.matcher(out.toString().toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    /**
     * Classifies a title using ordered substring heuristics. An otherwise unrecognized
     * title containing {@code confirm} is classified as {@link Menu#AUCTION_CONFIRM}.
     * @param title title text, possibly {@code null}
     * @return inferred classification, or {@link Menu#OTHER} if unmatched
     */
    public static Menu menuOf(String title) {
        String t = normalize(title);
        if (t.isEmpty()) return Menu.OTHER;
        boolean confirm = t.contains("confirm");
        if (t.contains("auction") || t.equals("ah") || t.startsWith("ah ")) {
            return confirm ? Menu.AUCTION_CONFIRM : Menu.AUCTION;
        }
        if (t.contains("deliver")) return Menu.ORDER_DELIVER;
        if (t.contains("order")) return confirm ? Menu.ORDER_DELIVER : Menu.ORDERS;
        if (t.contains("sell")) return Menu.SELL;
        return confirm ? Menu.AUCTION_CONFIRM : Menu.OTHER;
    }

    /**
     * Extracts plain text from the stack's lore component, in component order.
     * @param stack source stack, possibly {@code null} or empty
     * @return independent mutable list, empty if the stack or lore is absent
     */
    public static List<String> lore(ItemStack stack) {
        List<String> out = new ArrayList<>();
        if (stack == null || stack.isEmpty()) return out;
        for (Component line : stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
            out.add(line.getString());
        }
        return out;
    }

    /**
     * Returns the registered item identifier rather than its display name.
     * @param stack non-null stack whose item is registered
     * @return registry identifier including namespace
     */
    public static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    /**
     * Parses a stack's lore using its current item count.
     * @param stack source stack, possibly {@code null} or empty
     * @return parsed listing, or {@code null} for an absent stack or unrecognized price
     */
    public static Listing parse(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        return parseLines(lore(stack), stack.getCount());
    }

    /**
     * Extracts the first positive unit and total prices from recognized price lines.
     * The substrings {@code each}, {@code per item}, {@code /ea} and {@code per unit}
     * identify unit prices. Lines containing known balance or wallet markers are excluded.
     * Later matching seller or expiry lines replace earlier values.
     * @param lines non-null list of lore lines; null elements are ignored
     * @param count stack size, clamped to at least one
     * @return listing with both finite prices populated, or {@code null} if neither price
     *         was found or the derived total exceeds double precision range
     */
    public static Listing parseLines(List<String> lines, int count) {
        int stackSize = Math.max(1, count);
        String seller = "";
        String timeLeft = "";
        double total = -1.0;
        double unit = -1.0;

        for (String raw : lines) {
            String line = bullet(normalize(raw));
            if (line.isEmpty()) continue;

            Matcher sellerMatch = SELLER.matcher(line);
            if (sellerMatch.find()) {
                seller = sellerMatch.group(1);
                continue;
            }
            Matcher timeMatch = TIME.matcher(line);
            if (timeMatch.find()) {
                timeLeft = timeMatch.group(1);
                continue;
            }
            if (isNotPrice(line)) continue;

            boolean perItem = line.contains("each") || line.contains("per item") || line.contains("/ea")
                    || line.contains("per unit");
            boolean priceLine = line.contains("price") || line.contains("cost") || line.contains("pay")
                    || line.contains("$");
            if (!priceLine) continue;

            double value = firstMoney(line);
            if (value <= 0.0) continue;
            if (perItem) {
                if (unit < 0.0) unit = value;
            } else if (total < 0.0) {
                total = value;
            }
        }

        if (unit < 0.0 && total < 0.0) return null;
        if (total < 0.0) total = unit * stackSize;
        if (unit < 0.0) unit = total / stackSize;
        if (!Double.isFinite(total)) return null;
        return new Listing(seller, total, unit, stackSize, timeLeft);
    }

    private static boolean isNotPrice(String line) {
        return line.contains("balance") || line.contains("you have") || line.contains("your money")
                || line.contains("wallet") || line.contains("bank");
    }

    private static String bullet(String text) {
        int start = 0;
        while (start < text.length() && !Character.isLetterOrDigit(text.charAt(start)) && text.charAt(start) != '$') {
            start++;
        }
        return text.substring(start);
    }

    /** Scans dollar-prefixed matches if any dollar sign occurs, otherwise general money matches. */
    private static double firstMoney(String line) {
        Matcher m = (line.contains("$") ? DOLLAR_MONEY : MONEY).matcher(line);
        while (m.find()) {
            double value = scale(m.group(1), m.group(2));
            if (value > 0.0) return value;
        }
        return -1.0;
    }

    /**
     * Parses a complete nonnegative amount with optional dollar sign, commas, decimal
     * fraction and magnitude suffix ({@code k}, {@code m}, {@code b}, {@code t}).
     * Comma grouping is not validated. Decimal conversion uses double precision.
     * @param raw amount text, possibly {@code null}
     * @return finite parsed amount, or {@code -1.0} for a syntax or conversion failure
     *         (including overflow)
     */
    public static double parseMoney(String raw) {
        if (raw == null) return -1.0;
        String text = raw.trim().toLowerCase(Locale.ROOT);
        Matcher m = MONEY.matcher(text);
        if (!m.matches()) return -1.0;
        return scale(m.group(1), m.group(2));
    }

    /**
     * Extracts the first matching amount from a normalized line containing a balance,
     * money or dollar marker. This heuristic does not verify that the line is a balance report.
     *
     * <p>For a magnitude suffix, subtracts half the last displayed decimal unit,
     * clamps at zero, applies the suffix and truncates to whole currency units. This
     * estimates a lower bound if the server rounds to the nearest displayed unit;
     * it does not guarantee that the reported balance is current or spendable.</p>
     * @param message source chat text, possibly {@code null}
     * @return parsed amount, or {@code null} when no accepted match can be converted
     */
    public static Amount parseBalance(String message) {
        String line = normalize(message);
        if (!line.contains("balance") && !line.contains("money") && !line.contains("$")) return null;
        Matcher m = (line.contains("$") ? DOLLAR_MONEY : MONEY).matcher(line.replace("balance", ""));
        if (!m.find()) return null;
        BigDecimal value;
        try {
            value = new BigDecimal(m.group(1).replace(",", ""));
        } catch (NumberFormatException e) {
            return null;
        }
        String suffix = m.group(2);
        if (suffix == null) return new Amount(value.setScale(2, RoundingMode.DOWN), true);
        BigDecimal half = BigDecimal.ONE.movePointLeft(Math.max(0, value.scale())).divide(BigDecimal.valueOf(2));
        BigDecimal low = value.subtract(half).max(BigDecimal.ZERO).multiply(BigDecimal.valueOf(multiplier(suffix)));
        return new Amount(low.setScale(0, RoundingMode.DOWN), false);
    }

    private static double scale(String number, String suffix) {
        double value;
        try {
            value = Double.parseDouble(number.replace(",", ""));
        } catch (NumberFormatException e) {
            return -1.0;
        }
        double scaled = suffix == null ? value : value * multiplier(suffix);
        return Double.isFinite(scaled) ? scaled : -1.0;
    }

    private static long multiplier(String suffix) {
        return switch (suffix) {
            case "k" -> 1_000L;
            case "m" -> 1_000_000L;
            case "b" -> 1_000_000_000L;
            default -> 1_000_000_000_000L;
        };
    }
}
