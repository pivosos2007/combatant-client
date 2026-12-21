/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Stateless predicates and text transformations used by the teleport-command modules.
 * Callers supply position samples, deadlines and chat text; these helpers do not query the world,
 * schedule commands or verify that the server accepted a request.
 */
public final class ServerHopRules {

    private ServerHopRules() {
    }

    /** Selects which supplied proximity predicates must hold for {@link #conditionMet}. */
    public enum StopCondition {
        /** No other player within the radius. */
        NO_PLAYERS_NEARBY,
        /** At least the minimum horizontal distance from the spawn point. */
        FAR_FROM_SPAWN,
        /** Both proximity predicates must hold. */
        BOTH,
        /** At least one proximity predicate must hold. */
        EITHER,
        /** The condition predicate is always false, regardless of the supplied measurements. */
        NEVER
    }

    /**
     * Evaluates the selected stopping predicate against measurements supplied by the caller.
     * @param condition the combination of proximity predicates
     * @param playersNearby the number of nearby players; non-positive values count as none
     * @param distanceFromSpawn horizontal distance in blocks
     * @param minSpawnDistance minimum qualifying distance in blocks, inclusive
     * @return whether the selected predicate holds; false for {@link StopCondition#NEVER}
     * @throws NullPointerException if the condition is null
     */
    public static boolean conditionMet(StopCondition condition, int playersNearby, double distanceFromSpawn,
                                       double minSpawnDistance) {
        boolean alone = playersNearby <= 0;
        boolean far = distanceFromSpawn >= minSpawnDistance;
        return switch (condition) {
            case NO_PLAYERS_NEARBY -> alone;
            case FAR_FROM_SPAWN -> far;
            case BOTH -> alone && far;
            case EITHER -> alone || far;
            case NEVER -> false;
        };
    }

    /**
     * Calculates the Euclidean distance in the XZ plane, ignoring height.
     * @param x first X coordinate in blocks
     * @param z first Z coordinate in blocks
     * @param otherX second X coordinate in blocks
     * @param otherZ second Z coordinate in blocks
     * @return horizontal distance in blocks for finite world coordinates
     */
    public static double horizontalDistance(double x, double z, double otherX, double otherZ) {
        double dx = x - otherX;
        double dz = z - otherZ;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * Detects a displacement whose squared magnitude reaches the squared threshold.
     * This is a position-based heuristic, not evidence of a particular server packet or cause.
     * @param dx change in X in blocks between the caller's samples
     * @param dy change in Y in blocks between the caller's samples
     * @param dz change in Z in blocks between the caller's samples
     * @param threshold non-negative finite displacement threshold in blocks
     * @return whether the inclusive threshold is reached
     */
    public static boolean isTeleport(double dx, double dy, double dz, double threshold) {
        return dx * dx + dy * dy + dz * dz >= threshold * threshold;
    }

    /**
     * Tests an inclusive deadline using ordinary signed comparison, without wraparound handling.
     * @param now current counter value
     * @param nextAt deadline in the same units and counter domain
     * @return whether the deadline has been reached
     */
    public static boolean due(long now, long nextAt) {
        return now >= nextAt;
    }

    /**
     * Parses comma-separated literal phrases using {@link String#strip()} and the root locale.
     * Empty fields are omitted; order and duplicates are retained. Quoting and escaping are not supported.
     * @param csv input text, or null for an empty list
     * @return a new mutable list of normalized phrases
     */
    public static List<String> parsePhrases(String csv) {
        List<String> out = new ArrayList<>();
        if (csv == null) return out;
        int start = 0;
        while (start < csv.length()) {
            int comma = csv.indexOf(',', start);
            int end = comma < 0 ? csv.length() : comma;
            String phrase = csv.substring(start, end).strip().toLowerCase(Locale.ROOT);
            if (!phrase.isEmpty()) out.add(phrase);
            if (comma < 0) break;
            start = comma + 1;
        }
        return out;
    }

    /**
     * Tests for a literal substring after lowercasing the message with the root locale.
     * The phrases themselves are not normalized by this method.
     * @param message candidate text; null or empty text never matches
     * @param phrases non-null list of non-null, already lowercased phrases, normally from {@link #parsePhrases}
     * @return whether at least one phrase occurs; an empty phrase matches any non-empty message
     */
    public static boolean containsAny(String message, List<String> phrases) {
        if (message == null || message.isEmpty() || phrases.isEmpty()) return false;
        String lower = message.toLowerCase(Locale.ROOT);
        for (String phrase : phrases) {
            if (lower.contains(phrase)) return true;
        }
        return false;
    }

    /**
     * Substitutes every literal {@code %s} marker or appends the stripped argument after one space.
     * No command validation, escaping or dispatch is performed.
     * @param template command text; null is treated as empty and surrounding whitespace is stripped
     * @param argument replacement text; null or blank leaves the stripped template unchanged
     * @return the resulting command text; an empty template remains empty even with a non-blank argument
     */
    public static String fillCommand(String template, String argument) {
        String base = template == null ? "" : template.strip();
        if (argument == null || argument.isBlank()) return base;
        if (base.contains("%s")) return base.replace("%s", argument.strip());
        return base.isEmpty() ? base : base + " " + argument.strip();
    }
}
