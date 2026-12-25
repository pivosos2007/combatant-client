/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.logging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Arrays;
import java.util.IllegalFormatException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Objects;

/**
 * Process-wide diagnostic logging with mode-based admission before dispatch to SLF4J.
 *
 * <p>Errors are admitted in every mode except {@link DebugMode#OFF}; warnings are also
 * suppressed in {@link DebugMode#ERROR_ONLY}. General, configuration, render-thread and
 * server messages require the corresponding mode or {@link DebugMode#ALL}. The render-thread
 * branch categorizes messages; it neither checks thread identity nor transfers execution.
 * The logging backend may independently filter admitted messages.</p>
 *
 * <p>One-shot keys and state histories occupy two separate, process-wide namespaces shared
 * across branches and severities. Each retains at most 4096 entries in least-recently-used
 * order, independent of mode changes. Eviction permits a key to be observed again as new.
 * These are entry-count limits, not byte limits. A null key shares the literal {@code <null>} key.
 * One-shot methods reserve a key only after passing mode admission, but before formatting
 * or backend dispatch. A failed or backend-filtered dispatch still consumes the key while retained.
 * State changes are detected by the result of {@link String#valueOf(Object)}, not object identity
 * or equality. A non-null state must return non-null text from its {@code toString()} method.
 * State history is updated even for suppressed calls; mode changes do not replay messages.
 * Each logging operation captures its admission decision once, before history updates or
 * formatting. An admitted operation may dispatch after a concurrent mode change; a suppressed
 * operation does not become admitted retroactively. History updates are serialized within each
 * namespace, but backend dispatch is outside the history lock and need not follow history order.</p>
 *
 * <p>Message methods accept SLF4J-style {@code {}} placeholders or a legacy printf pattern.
 * An unescaped SLF4J placeholder takes precedence over legacy formatting. A null argument array
 * is treated as empty; an admitted message must not be null. Formatting and dispatch occur
 * on the calling thread.</p>
 */
public enum DebugLog {
    ;

    private static final Logger LOGGER = LoggerFactory.getLogger("Combatant");
    private static final String ROOT_PREFIX = "[Combatant][Debug] ";
    private static final int HISTORY_LIMIT = 4096;
    private static final History<Boolean> ONCE_KEYS = new History<>(HISTORY_LIMIT);
    private static final History<String> LAST_STATES = new History<>(HISTORY_LIMIT);
    private static volatile DebugMode mode = DebugMode.OFF;

    /**
     * Changes the diagnostic admission policy without resetting one-shot keys or state histories.
     * Operations that already captured admission retain their decision.
     * @param mode the new mode, or {@code null} to disable diagnostics
     */
    public static void setMode(DebugMode mode) {
        DebugLog.mode = mode == null ? DebugMode.OFF : mode;
    }

    public static DebugMode mode() {
        return mode;
    }

    /**
     * Returns whether at least error diagnostics are admitted by the current mode.
     * @return {@code true} unless the mode is off; independent of backend log levels
     */
    public static boolean isEnabled() {
        return mode != DebugMode.OFF;
    }

    /** Returns whether the server-specific mode is selected, not whether server messages are enabled. */
    public static boolean serverOnly() {
        return mode == DebugMode.SERVERDEBUG;
    }

    /** Returns whether the general INFO/DEBUG branch is admitted by the current mode. */
    public static boolean isGeneralInfoEnabled() {
        return branchEnabled(mode, Branch.GENERAL);
    }

    /** Returns whether the render-thread branch is admitted by the current mode. */
    public static boolean isRenderThreadDebugEnabled() {
        return branchEnabled(mode, Branch.RENDER_THREAD);
    }

    /** Returns whether the configuration branch is admitted by the current mode. */
    public static boolean isConfigDebugEnabled() {
        return branchEnabled(mode, Branch.CONFIG);
    }

    /**
     * Submits a general message at the backend DEBUG level.
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the message is null and admitted
     */
    public static void debug(String message, Object... args) {
        logInfo(LogLevel.DEBUG, Branch.GENERAL, "", message, args);
    }

    /**
     * Submits a general message at the backend INFO level.
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the message is null and admitted
     */
    public static void info(String message, Object... args) {
        logInfo(LogLevel.INFO, Branch.GENERAL, "", message, args);
    }

    /**
     * Submits a configuration diagnostic at INFO.
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the message is null and admitted
     */
    public static void config(String message, Object... args) {
        logInfo(LogLevel.INFO, Branch.CONFIG, "[CONFIG] ", message, args);
    }

    /**
     * Submits a render-category diagnostic at INFO, on the calling thread.
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the message is null and admitted
     */
    public static void renderThread(String message, Object... args) {
        logInfo(LogLevel.INFO, Branch.RENDER_THREAD, "[RENDER] ", message, args);
    }

    /**
     * Submits a server-category diagnostic at INFO.
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the message is null and admitted
     */
    public static void server(String message, Object... args) {
        logInfo(LogLevel.INFO, Branch.SERVER, "[SERVER] ", message, args);
    }

    /**
     * Submits a warning unless warnings are disabled by the mode.
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the message is null and admitted
     */
    public static void warn(String message, Object... args) {
        if (!admitted(LogLevel.WARN, Branch.GENERAL)) return;
        log(LogLevel.WARN, "[WARN] ", message, args);
    }

    /**
     * Submits an error unless diagnostics are off.
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the message is null and admitted
     */
    public static void error(String message, Object... args) {
        if (!admitted(LogLevel.ERROR, Branch.GENERAL)) return;
        log(LogLevel.ERROR, "[ERROR] ", message, args);
    }

    /**
     * Submits an error, appending the supplied throwable to the formatting arguments when non-null.
     * @param message the diagnostic pattern
     * @param throwable the exception to report, or null to leave the arguments unchanged
     * @param args the formatting arguments
     * @throws NullPointerException if the message is null and admitted
     */
    public static void error(String message, Throwable throwable, Object... args) {
        if (!admitted(LogLevel.ERROR, Branch.GENERAL)) return;
        Object[] withThrowable = appendThrowable(args, throwable);
        log(LogLevel.ERROR, "[ERROR] ", message, withThrowable);
    }

    /**
     * Submits the first general DEBUG message for a key while its mode is admitted.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void debugOnce(String key, String message, Object... args) {
        logOnce(LogLevel.DEBUG, Branch.GENERAL, "", key, message, args);
    }

    /**
     * Submits the first general INFO message for a key while its mode is admitted.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void infoOnce(String key, String message, Object... args) {
        logOnce(LogLevel.INFO, Branch.GENERAL, "", key, message, args);
    }

    /**
     * Submits the first configuration message for a key while its mode is admitted.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void configOnce(String key, String message, Object... args) {
        logOnce(LogLevel.INFO, Branch.CONFIG, "[CONFIG] ", key, message, args);
    }

    /**
     * Submits the first render-category message for a key while its mode is admitted.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void renderThreadOnce(String key, String message, Object... args) {
        logOnce(LogLevel.INFO, Branch.RENDER_THREAD, "[RENDER] ", key, message, args);
    }

    /**
     * Submits the first warning for a key while warnings are admitted.
     * A suppressed warning does not reserve the key.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void warnOnce(String key, String message, Object... args) {
        logOnce(LogLevel.WARN, Branch.GENERAL, "[WARN] ", key, message, args);
    }

    /**
     * Submits the first error for a key while its mode is admitted.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void errorOnce(String key, String message, Object... args) {
        logOnce(LogLevel.ERROR, Branch.GENERAL, "[ERROR] ", key, message, args);
    }

    /**
     * Submits a general DEBUG message on the first observation or a change in state text.
     * The history is updated even when the current mode suppresses dispatch.
     * @param key the shared state-history identity
     * @param state the observed value, converted to text; null is represented by the string {@code "null"}
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if a changed message is null and admitted
     */
    public static void debugOnChange(String key, Object state, String message, Object... args) {
        logOnChange(LogLevel.DEBUG, Branch.GENERAL, "", key, state, message, args);
    }

    /**
     * Submits a general INFO message on the first observation or a change in state text.
     * The history is updated even when the current mode suppresses dispatch.
     * @param key the shared state-history identity
     * @param state the observed value, converted to text; null is represented by the string {@code "null"}
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if a changed message is null and admitted
     */
    public static void infoOnChange(String key, Object state, String message, Object... args) {
        logOnChange(LogLevel.INFO, Branch.GENERAL, "", key, state, message, args);
    }

    /**
     * Submits a configuration message on the first observation or a change in state text.
     * The history is updated even when the current mode suppresses dispatch.
     * @param key the shared state-history identity
     * @param state the observed value, converted to text; null is represented by the string {@code "null"}
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if a changed message is null and admitted
     */
    public static void configOnChange(String key, Object state, String message, Object... args) {
        logOnChange(LogLevel.INFO, Branch.CONFIG, "[CONFIG] ", key, state, message, args);
    }

    /**
     * Submits a render-category message on the first observation or a change in state text.
     * The history is updated even when the current mode suppresses dispatch.
     * @param key the shared state-history identity
     * @param state the observed value, converted to text; null is represented by the string {@code "null"}
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if a changed message is null and admitted
     */
    public static void renderThreadOnChange(String key, Object state, String message, Object... args) {
        logOnChange(LogLevel.INFO, Branch.RENDER_THREAD, "[RENDER] ", key, state, message, args);
    }

    /**
     * Submits a warning on the first observation or a change in state text.
     * The history is updated even when the current mode suppresses dispatch.
     * @param key the shared state-history identity
     * @param state the observed value, converted to text; null is represented by the string {@code "null"}
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if a changed message is null and admitted
     */
    public static void warnOnChange(String key, Object state, String message, Object... args) {
        logOnChange(LogLevel.WARN, Branch.GENERAL, "[WARN] ", key, state, message, args);
    }

    /**
     * Submits an error on the first observation or a change in state text.
     * The history is updated even when the current mode suppresses dispatch.
     * @param key the shared state-history identity
     * @param state the observed value, converted to text; null is represented by the string {@code "null"}
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if a changed message is null and admitted
     */
    public static void errorOnChange(String key, Object state, String message, Object... args) {
        logOnChange(LogLevel.ERROR, Branch.GENERAL, "[ERROR] ", key, state, message, args);
    }

    private static void logInfo(LogLevel level, Branch branch, String prefix, String message, Object... args) {
        if (!admitted(level, branch)) return;
        log(level, prefix, message, args);
    }

    /** Captures the mode once for a complete logging operation. */
    private static boolean admitted(LogLevel level, Branch branch) {
        DebugMode current = mode;
        return switch (level) {
            case ERROR -> current != DebugMode.OFF;
            case WARN -> current != DebugMode.OFF && current != DebugMode.ERROR_ONLY;
            case DEBUG, INFO -> branchEnabled(current, branch);
        };
    }

    private static boolean branchEnabled(DebugMode current, Branch branch) {
        return switch (current) {
            case OFF, ERROR_ONLY, ERROR_AND_WARNINGS -> false;
            case INFO -> branch == Branch.GENERAL;
            case CONFIG -> branch == Branch.CONFIG;
            case RENDER_THREAD -> branch == Branch.RENDER_THREAD;
            case SERVERDEBUG -> branch == Branch.SERVER;
            case ALL -> true;
        };
    }

    private static void logOnce(LogLevel level, Branch branch, String prefix, String key,
                                String message, Object... args) {
        if (admitted(level, branch) && ONCE_KEYS.remember(key, Boolean.TRUE) == null) {
            log(level, prefix, message, args);
        }
    }

    private static void logOnChange(LogLevel level, Branch branch, String prefix, String key,
                                    Object state, String message, Object... args) {
        boolean allowed = admitted(level, branch);
        String next = String.valueOf(state);
        String previous = LAST_STATES.remember(key, next);
        if (allowed && !next.equals(previous)) log(level, prefix, message, args);
    }

    /** Formats and dispatches an already admitted message without rechecking the mode. */
    private static void log(LogLevel level, String prefix, String message, Object... args) {
        Objects.requireNonNull(message, "message");

        String pattern = ROOT_PREFIX + prefix + message;
        Object[] safeArgs = args == null ? new Object[0] : args;

        if (safeArgs.length > 0 && !containsSlf4jPlaceholder(message) && containsPrintfPlaceholder(message)) {
            LegacyMessage legacy = formatLegacy(pattern, safeArgs);
            emit(level, legacy.message(), legacy.throwable());
            return;
        }

        emit(level, pattern, safeArgs);
    }

    private static void emit(LogLevel level, String pattern, Object... args) {
        switch (level) {
            case DEBUG -> LOGGER.debug(pattern, args);
            case INFO -> LOGGER.info(pattern, args);
            case WARN -> LOGGER.warn(pattern, args);
            case ERROR -> LOGGER.error(pattern, args);
        }
    }

    private static void emit(LogLevel level, String message, Throwable throwable) {
        if (throwable == null) {
            emit(level, message);
            return;
        }
        switch (level) {
            case DEBUG -> LOGGER.debug(message, throwable);
            case INFO -> LOGGER.info(message, throwable);
            case WARN -> LOGGER.warn(message, throwable);
            case ERROR -> LOGGER.error(message, throwable);
        }
    }

    /**
     * Formats with the root locale after separating a trailing throwable.
     * Invalid format specifications retain the original pattern and a textual argument list.
     */
    private static LegacyMessage formatLegacy(String pattern, Object[] args) {
        Throwable throwable = trailingThrowable(args);
        Object[] formatArgs = throwable == null ? args : Arrays.copyOf(args, args.length - 1);
        try {
            return new LegacyMessage(String.format(Locale.ROOT, pattern, formatArgs), throwable);
        } catch (IllegalFormatException ignored) {
            return new LegacyMessage(pattern + " [args=" + Arrays.toString(formatArgs) + "]", throwable);
        }
    }

    private static Throwable trailingThrowable(Object[] args) {
        if (args.length == 0) return null;
        Object last = args[args.length - 1];
        return last instanceof Throwable throwable ? throwable : null;
    }

    /** Returns the normalized input array or a new array with a non-null throwable appended. */
    private static Object[] appendThrowable(Object[] args, Throwable throwable) {
        Object[] safeArgs = args == null ? new Object[0] : args;
        if (throwable == null) return safeArgs;
        Object[] result = Arrays.copyOf(safeArgs, safeArgs.length + 1);
        result[safeArgs.length] = throwable;
        return result;
    }

    /** Detects braces preceded by an even number of consecutive backslashes. */
    private static boolean containsSlf4jPlaceholder(String message) {
        for (int i = 0; i + 1 < message.length(); i++) {
            if (message.charAt(i) == '{' && message.charAt(i + 1) == '}') {
                int backslashes = 0;
                for (int j = i - 1; j >= 0 && message.charAt(j) == '\\'; j--) backslashes++;
                if ((backslashes & 1) == 0) return true;
            }
        }
        return false;
    }

    /** Heuristically recognizes printf conversions; syntax validation is deferred to the formatter. */
    private static boolean containsPrintfPlaceholder(String message) {
        for (int i = 0; i < message.length(); i++) {
            if (message.charAt(i) != '%') continue;
            if (i + 1 >= message.length()) continue;
            if (message.charAt(i + 1) == '%') {
                i++;
                continue;
            }

            int j = i + 1;
            while (j < message.length() && Character.isDigit(message.charAt(j))) j++;
            if (j < message.length() && message.charAt(j) == '$') j++;
            while (j < message.length() && "-#+ 0,(<".indexOf(message.charAt(j)) >= 0) j++;
            while (j < message.length() && Character.isDigit(message.charAt(j))) j++;
            if (j < message.length() && message.charAt(j) == '.') {
                j++;
                while (j < message.length() && Character.isDigit(message.charAt(j))) j++;
            }
            if (j < message.length() && (message.charAt(j) == 't' || message.charAt(j) == 'T')) j++;
            if (j < message.length() && Character.isLetter(message.charAt(j))) return true;
        }
        return false;
    }

    /** Bounded history; values and keys are retained only until least-recently-used eviction. */
    static final class History<V> {
        private final int limit;
        private final LinkedHashMap<String, V> entries = new LinkedHashMap<>(16, 0.75f, true);

        /**
         * Creates an empty history with a positive entry-count bound.
         * @param limit maximum retained entries
         * @throws IllegalArgumentException if the limit is not positive
         */
        History(int limit) {
            if (limit <= 0) throw new IllegalArgumentException("History limit must be positive");
            this.limit = limit;
        }

        /**
         * Records a non-null value, refreshing recency, and evicts the eldest entry if necessary.
         * @param key history identity; null shares the literal {@code <null>} key
         * @param value value to remember, not null
         * @return the previous value, or null if absent or evicted
         * @throws NullPointerException if value is null
         */
        synchronized V remember(String key, V value) {
            V previous = entries.put(key == null ? "<null>" : key, Objects.requireNonNull(value, "value"));
            if (entries.size() > limit) entries.pollFirstEntry();
            return previous;
        }
    }

    private record LegacyMessage(String message, Throwable throwable) {
    }

    private enum Branch {
        GENERAL,
        CONFIG,
        RENDER_THREAD,
        SERVER
    }

    private enum LogLevel {
        DEBUG,
        INFO,
        WARN,
        ERROR
    }
}
