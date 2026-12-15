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
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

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
 * across branches and severities. Neither is cleared by mode changes. Use stable, distinct keys;
 * these collections have no eviction policy. A null key shares the literal {@code <null>} key.
 * In a stable mode, one-shot methods reserve a key only after passing mode admission,
 * but before formatting or backend dispatch. A failed or backend-filtered dispatch still
 * consumes the key. Mode changes do not replay suppressed messages.
 * State changes are detected by the result of {@link String#valueOf(Object)}, not object identity
 * or equality. A non-null state must return non-null text from its {@code toString()} method.
 * Updates to individual keys are thread-safe, but admission, history mutation and
 * dispatch are not atomic with respect to mode changes or concurrent logging calls.</p>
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
    private static final Set<String> ONCE_KEYS = ConcurrentHashMap.newKeySet();
    private static final ConcurrentMap<String, String> LAST_STATES = new ConcurrentHashMap<>();
    private static volatile DebugMode mode = DebugMode.OFF;

    /**
     * Changes the diagnostic admission policy without resetting one-shot keys or state histories.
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

    /** Returns whether the render-thread branch is admitted by the current mode. */
    public static boolean isRenderThreadDebugEnabled() {
        return branchEnabled(Branch.RENDER_THREAD);
    }

    /** Returns whether the configuration branch is admitted by the current mode. */
    public static boolean isConfigDebugEnabled() {
        return branchEnabled(Branch.CONFIG);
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
        if (!warnEnabled()) return;
        log(LogLevel.WARN, "[WARN] ", message, args);
    }

    /**
     * Submits an error unless diagnostics are off.
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the message is null and admitted
     */
    public static void error(String message, Object... args) {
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
        if (branchEnabled(Branch.GENERAL) && once(key)) debug(message, args);
    }

    /**
     * Submits the first general INFO message for a key while its mode is admitted.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void infoOnce(String key, String message, Object... args) {
        if (branchEnabled(Branch.GENERAL) && once(key)) info(message, args);
    }

    /**
     * Submits the first configuration message for a key while its mode is admitted.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void configOnce(String key, String message, Object... args) {
        if (branchEnabled(Branch.CONFIG) && once(key)) config(message, args);
    }

    /**
     * Submits the first render-category message for a key while its mode is admitted.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void renderThreadOnce(String key, String message, Object... args) {
        if (branchEnabled(Branch.RENDER_THREAD) && once(key)) renderThread(message, args);
    }

    /**
     * Submits the first warning for a key while warnings are admitted.
     * In a stable mode, a suppressed warning does not reserve the key.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void warnOnce(String key, String message, Object... args) {
        // A disabled warning must not consume its one-shot key before diagnostics are enabled.
        if (warnEnabled() && once(key)) warn(message, args);
    }

    /**
     * Submits the first error for a key while its mode is admitted.
     * @param key the shared one-shot identity
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if the first message is null and admitted
     */
    public static void errorOnce(String key, String message, Object... args) {
        if (isEnabled() && once(key)) error(message, args);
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
        if (changed(key, state)) debug(message, args);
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
        if (changed(key, state)) info(message, args);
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
        if (changed(key, state)) config(message, args);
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
        if (changed(key, state)) renderThread(message, args);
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
        if (changed(key, state)) warn(message, args);
    }

    /**
     * Submits a error on the first observation or a change in state text.
     * The history is updated even when the current mode suppresses dispatch.
     * @param key the shared state-history identity
     * @param state the observed value, converted to text; null is represented by the string {@code "null"}
     * @param message the diagnostic pattern
     * @param args the formatting arguments, optionally ending in a throwable
     * @throws NullPointerException if a changed message is null and admitted
     */
    public static void errorOnChange(String key, Object state, String message, Object... args) {
        if (changed(key, state)) error(message, args);
    }

    private static void logInfo(LogLevel level, Branch branch, String prefix, String message, Object... args) {
        if (!branchEnabled(branch)) return;
        log(level, prefix, message, args);
    }

    private static boolean warnEnabled() {
        return mode != DebugMode.OFF && mode != DebugMode.ERROR_ONLY;
    }

    private static boolean branchEnabled(Branch branch) {
        return switch (mode) {
            case OFF, ERROR_ONLY, ERROR_AND_WARNINGS -> false;
            case INFO -> branch == Branch.GENERAL;
            case CONFIG -> branch == Branch.CONFIG;
            case RENDER_THREAD -> branch == Branch.RENDER_THREAD;
            case SERVERDEBUG -> branch == Branch.SERVER;
            case ALL -> true;
        };
    }

    /** Returns whether the normalized key was absent before this atomic insertion. */
    private static boolean once(String key) {
        String safeKey = key == null ? "<null>" : key;
        return ONCE_KEYS.add(safeKey);
    }

    /** Replaces the last state text and compares it with the previous entry for the key. */
    private static boolean changed(String key, Object state) {
        String safeKey = key == null ? "<null>" : key;
        String next = String.valueOf(state);
        String previous = LAST_STATES.put(safeKey, next);
        return !next.equals(previous);
    }

    private static void log(LogLevel level, String prefix, String message, Object... args) {
        if (!isEnabled()) return;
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
